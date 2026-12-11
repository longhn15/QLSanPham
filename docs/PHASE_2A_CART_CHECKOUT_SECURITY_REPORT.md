# PHASE 2A – CART & CHECKOUT SECURITY REPORT

Ngày thực hiện: 2026-12-11

## 1. Executive Summary

Phase 2A đã củng cố quyền sở hữu cart và tính toàn vẹn dữ liệu checkout trong phạm vi source hiện có.

Đã xử lý:
- Selected cart item IDs được truy vấn theo user hoặc guest session.
- Update/remove cart kiểm tra identity trước khi thay đổi dữ liệu.
- Checkout chỉ nhận cart item ID; không nhận hoặc sử dụng `price`, `quantity`, `productId`, `subtotal` do client gửi.
- Checkout lấy quantity và giá nghiệp vụ từ `CartItem`/`Product` trong database.
- Checkout reject cart ID khác identity, ID trùng, product inactive/missing, quantity không hợp lệ và danh sách rỗng.
- OrderDetail lưu giá đã xác minh và cleanup chỉ xóa các CartItem đã checkout thành công.

Trạng thái: **PARTIAL**.
- Cart/checkout unit security tests: PASS.
- Application context/security tests: PASS.
- Compile: PASS.
- SQL Server thật: NOT RUN vì môi trường không có SQL Server tại `localhost:1433`.
- Browser end-to-end: NOT RUN.

## 2. Before State

Trước thay đổi đã được xác minh:
- `CartApiController.getSelectedItems()` truy cập Repository trực tiếp và ban đầu dùng `findAllById(selectedIds)` không ownership.
- `CartServiceImpl` update/remove đã có một số kiểm tra ownership, nhưng selected-item flow chưa thống nhất ở service.
- `OrderService.createOrder()` có thể nhận `productId`, `quantity`, `price` và tính tổng từ dữ liệu client.
- Checkout không verify đầy đủ identity hoặc database cart item trước khi tạo order.
- Cart cleanup có thể xóa dữ liệu không thuộc selected-owned list hoặc nuốt exception ở các nhánh cũ.
- `CreateOrderRequest.OrderItemRequest` chứa `productId`, `quantity`, `price` kiểu `Double`.

## 3. Root Cause Analysis

### IDOR selected cart items
- File: `CartApiController.java`, `CartServiceImpl.java`, `CartItemRepository.java`.
- Root cause: selected IDs được truy vấn mà không liên kết `User` hoặc `sessionId`.
- Ảnh hưởng: người dùng có thể đoán ID và nhận dữ liệu cart item thuộc identity khác.
- Khắc phục: repository query `findByIdInAndUserId` / `findByIdInAndSessionId`, service verify count và exact returned items.

### Client-trusted checkout data
- File: `CreateOrderRequest.java`, `OrderService.java`, `Checkout.html`.
- Root cause: request từng chứa `price`, `quantity`, `productId`; service tính/substitute dữ liệu tài chính và quantity từ request.
- Ảnh hưởng: giả mạo giá hoặc quantity có thể tạo Order/OrderDetail sai.
- Khắc phục: request chỉ giữ cart item ID; quantity lấy từ `CartItem`; giá lấy snapshot hoặc Product fallback; BigDecimal tính tổng.

### Ownership của checkout
- Root cause: `OrderService` không verify CartItem trước bằng identity repository và không verify returned item exact.
- Ảnh hưởng: authenticated/guest có thể checkout CartItem không thuộc identity.
- Khắc phục: ownership query theo user/session và thêm exact ID/identity checks trước khi tạo order detail.

### Cart cleanup transaction
- Root cause: cleanup tách khỏi luồng verify/calculation và có thể nuốt lỗi ở implementation trước.
- Ảnh hưởng: Cart có thể bị xóa hoặc order không nhất quán khi lỗi giữa chừng.
- Khắc phục: giữ toàn bộ create-order/validate/save/delete trong `@Transactional`; chỉ `deleteAll(cartItems)` sau `save(order)` thành công.

## 4. Cart Ownership Design

### Authenticated user
- Identity lấy từ `CustomUserDetails.getId()` trong `CartApiController` và `OrderApiController`.
- Không lấy `userId` từ JSON/query.
- Repository query:
  - `findByIdInAndUserId(ids, userId)` cho selected/checkout.
  - `findByUserId`, `findByUserIdAndProductId` cho các thao tác user cart.
- `belongsToIdentity()` verify lại `cartItem.user.id == userId` cho update/remove.

### Guest
- Identity lấy từ `HttpSession.getId()`.
- Repository query:
  - `findByIdInAndSessionId(ids, sessionId)`.
  - `findBySessionId` và `findBySessionIdAndProductId` cho add/get/guest cart.
- Guest ownership yêu cầu `CartItem.user == null` và `CartItem.sessionId == sessionId`.

### Guest cart merge
- `mergeSessionCartToUser(sessionId, userId)` chuyển hoặc merge đúng session cart khi login.
- Merge validate Product active và kiểm tra stock trước cộng quantity.
- Không thay đổi cơ chế merge hiện có sang identity mới.

## 5. Checkout API Contract

### Request trước
`CreateOrderRequest.OrderItemRequest` từng có thể nhận:
- `id`
- `productId`
- `cartItemId`
- `quantity`
- `price`

### Request sau
Frontend gửi chỉ cart item identity:

```json
{
  "fullName": "Nguyen Van A",
  "phone": "0900000000",
  "email": "user@example.com",
  "shippingAddress": "Dia chi giao hang",
  "paymentMethod": "cod",
  "shippingMethod": "standard",
  "note": "Giao buoi sang",
  "cartItems": [
    { "cartItemId": 10 },
    { "cartItemId": 11 }
  ]
}
```

`id` được giữ duy nhất cho backward compatibility như legacy cart-item ID. `productId`, `quantity`, `price` đã loại khỏi DTO. Backend không đọc các field tài chính hoặc quantity qua request; DTO cũng không giữ field để người gọi thêm giá giả.

## 6. Price and Quantity Integrity

### Nguồn giá chính thức
- Nguồn giá ưu tiên: `CartItem.priceSnapshot`.
- Fallback: `Product.price` nếu snapshot là null.
- Lý do: entity `CartItem` đã có cơ chế snapshot giá tại thời điểm add cart và `getTotalPrice()` dựa trên snapshot; fallback bảo toàn cart cũ/null snapshot.

### Nguồn quantity
- Chỉ lấy `CartItem.quantity`.
- Reject quantity null hoặc `<= 0`.

### Tính tiền
- Tất cả tài chính dùng `BigDecimal`.
- Purchase price chuẩn hóa scale 2 với `RoundingMode.HALF_UP`.
- Subtotal và shipping chuẩn hóa scale 2.
- Shipping hiện trạng: standard 30,000; express 60,000.
- Không tạo discount mới vì source không xác định discount engine rõ ràng.

### Chống giả mạo
- Không tồn tại trường `price` hoặc `quantity` trong `CreateOrderRequest.OrderItemRequest`.
- Backend lấy lại quantity/price từ CartItem/Product.
- Một request quantity/price bổ sung không được dùng để tính tiền.

## 7. Transaction and Cart Cleanup

- `OrderService.createOrder()` có `@Transactional` bao trùm validate, build Order/OrderDetails, save Order và delete selected cart items.
- Validate xong mới tạo Order; validate detail thất bại trước save thì không tạo order.
- `orderRepository.save(order)` trước `cartItemRepository.deleteAll(cartItems)`.
- Nếu save/delete thất bại với unchecked exception trong transaction, transaction sẽ rollback theo mặc định.
- Chỉ CartItem query theo đúng ownership/selected IDs được truyền vào cleanup.
- Không xóa toàn bộ cart của user/session.

## 8. Files Changed

| File | Change | Reason | Impact |
|---|---|---|---|
| `CartApiController.java` | Tách selected-item query sang CartService | Ownership validation ở service/repository | IDOR selected cart bị giảm |
| `CartService.java` | Thêm `getSelectedCartItems` | Contract dùng chung cho selected items | Service boundary rõ hơn |
| `CartItemRepository.java` | Thêm bulk queries theo user/session | Hạn chế dữ liệu bị truy vấn theo owner | User/guest isolation |
| `CartServiceImpl.java` | Ownership query, duplicate rejection, inactive/quantity validation | Bảo vệ selected/update/remove/merge | Cart security |
| `CartItem.java` | Tính total an toàn với snapshot/null | Tránh NPE legacy cart item | Data integrity |
| `CreateOrderRequest.java` | Loại `productId`, `quantity`, `price` | Backend không tin client financial data | API contract thay đổi |
| `OrderService.java` | Rebuild order từ owned cart items/database | Backend price/quantity integrity | Checkout security |
| `Checkout.html` | Chỉ gửi `cartItemId` | Tương thích DTO mới | Không gửi quantity/price |
| `CartCheckoutSecurityTests.java` | Bổ sung ownership/checkout tests | Regression và test evidence | 12 tests |

## 9. API Changes

### Selected cart
- Endpoint hiện có: `POST /api/cart/get-selected-items`.
- Request: `{ "selectedItemIds": [10, 11] }`.
- Behavior: reject empty, null, duplicate, missing hoặc ID thuộc identity khác.
- Không trả partial data.

### Cart update/remove
- Update/remove vẫn dùng endpoint hiện có.
- Backend verify identity trước update/delete.

### Checkout
- `POST /api/order/create` giữ path và response format.
- Request không còn dùng `productId`, `quantity`, `price` trong cart item subobjects.
- Backend trả 400 cho validation/ownership/business rule và 500 cho unexpected infrastructure/server error.

## 10. Test Results

| Test | Expected | Actual | Status |
|---|---|---|---|
| Selected cart partial ownership | Reject toàn bộ | `IllegalArgumentException` | PASS |
| Guest selected cart foreign session | Reject | `IllegalArgumentException` | PASS |
| Duplicate selected IDs | Reject trước repository lookup | `IllegalArgumentException` | PASS |
| Checkout database quantity/snapshot price | Quantity và snapshot được dùng | 3 quantity, 90.00 snapshot, 30270.00 total | PASS |
| Checkout foreign user | Reject, không save/delete | No save/delete | PASS |
| Guest checkout owned session | Allowed | 75.00 snapshot, 30150.00 total, only selected deleted | PASS |
| Inactive product | Reject, không save/delete | No save/delete | PASS |
| Missing product | Reject, không save/delete | No save/delete | PASS |
| Quantity zero | Reject, không save/delete | No save/delete | PASS |
| Checkout save failure | Cart không bị xóa | No delete | PASS |
| Update foreign user cart | Reject | No repository save | PASS |
| Remove foreign guest cart | Reject | No repository delete | PASS |
| Unauthenticated admin route | 3xx/denied | 3xx | PASS |
| ROLE_USER admin route | 403 | 403 | PASS |
| ROLE_ADMIN admin route | 200 | 200 | PASS |
| POST without CSRF | 403 | 403 | PASS |
| POST with CSRF | Allowed | 3xx/redirect | PASS |
| Application context | Loads | Context loaded | PASS |

Unit test report: 12 `CartCheckoutSecurityTests` pass.
Security report: 6 `SecurityPhase1Tests` pass.
Application context report: 1 `QlSanPhamApplicationTests` pass.

## 11. Build Results

| Command | Result | Notes |
|---|---|---|
| `mvn clean test` | PASS | 19 tests total across report classes, 0 failures/errors. Test-only H2 profile used. |
| `mvn -DskipTests compile` | PASS | 71 source files compiled. |
| Maven wrapper `mvnw.cmd test` | NOT RUN/FAIL | Wrapper không khởi động trong terminal: cannot start maven from wrapper. |
| SQL Server integration | NOT RUN | Không có SQL Server tại `localhost:1433`. |
| Browser E2E/manual smoke | NOT RUN | Không thực hiện browser verification. |

H2 test không chứng minh SQL Server-specific behavior hoặc live schema compatibility.

## 12. Security Review

- IDOR selected cart: đã giảm bằng ownership repository và exact count/identity check.
- Cart update/remove: đã verify ownership.
- Guest isolation: session ID hiện là scope cho guest cart; không truy cập cart của session khác.
- Price tampering: backend không dùng price từ request.
- Quantity tampering: backend không dùng quantity từ request.
- Product validation: reject missing/inactive product.
- Transaction: order/save/detail và selected cleanup nằm trong `@Transactional`.
- CSRF: giữ Phase 1 active protection; không bỏ qua endpoint.
- Information disclosure: API selected cart không trả partial hoặc foreign item.

## 13. Out of Scope Findings

Không triển khai:
- Atomic stock decrement.
- Pessimistic/optimistic locking retry.
- Overselling/concurrency prevention.
- FlashSale sold quantity update.
- Order idempotency.
- Duplicate order prevention/retry key.
- Cancellation stock restoration.
- Redis/WebSocket/Docker.
- Database schema/migration changes.
- Promotion/discount engine.

## 14. Remaining Risks

- SQL Server integration chưa chạy; native/schema behavior chưa chứng minh.
- Browser E2E chưa chạy nên checkout fetch/form với CSRF chưa được smoke test live.
- Checkout chưa trừ stock; overselling vẫn có thể xảy ra.
- Concurrent checkout của cùng cart hoặc cùng product chưa có lock/atomic update.
- Retry có thể tạo nhiều đơn vì chưa có idempotency.
- Shipping method chưa được giới hạn enum; unknown method hiện fallback standard. Có thể cần validation trong Phase tiếp theo.
- `CartItem.getTotalPrice()` dùng snapshot/fallback hiện tại nhưng nếu quantity/price invalid có thể throw domain `IllegalStateException`.

## 15. Acceptance Checklist

- [x] Selected Cart API kiểm tra ownership.
- [x] Các thao tác Cart có kiểm tra ownership.
- [x] Guest cart được cách ly theo session.
- [x] Không thể truy cập Cart của user khác trong unit coverage.
- [x] Checkout không tin giá client gửi.
- [x] Checkout không tin quantity client gửi.
- [x] Backend lấy dữ liệu từ database.
- [x] Product được kiểm tra hợp lệ.
- [x] BigDecimal được sử dụng cho tính tiền.
- [x] OrderDetail lưu dữ liệu đã xác minh.
- [x] Cart cleanup đúng ownership.
- [x] Transaction được kiểm tra cơ bản bằng rollback-on-save-failure test.
- [x] Frontend tương thích API mới.
- [x] Security tests PASS.
- [ ] Regression tests browser E2E PASS — NOT RUN.
- [x] Báo cáo được tạo đầy đủ.

## 16. Recommendation for Phase 2B

Phase 2B nên tập trung:
1. Validate stock cuối cùng tại checkout.
2. Implement atomic stock decrement hoặc locking phù hợp.
3. Xử lý concurrent last-item purchase.
4. Thêm idempotency cho order creation/retry.
5. Thêm trạng thái rollback/stock restoration nếu checkout thất bại.
6. Chạy integration test trên SQL Server thật.
7. Chạy browser smoke test cho Cart/Checkout/CSRF/guest/login merge.

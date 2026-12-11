# PHASE 1 – STARTUP AND BASELINE SECURITY REPORT

Ngày thực hiện: 2026-12-11

## 1. Executive Summary

Phase 1 đã xử lý lỗi duplicate mapping startup và bật CSRF protection. Route quản lý sản phẩm hiện chỉ do `AdminProductController` sở hữu tại `/admin/products`. Spring Security không còn gọi `csrf.disable()` và các fetch mutation trong các template đã được bổ sung CSRF header. Test context và security test đã được thêm; test suite H2 test-only PASS.

## 2. Before State

- `AdminDashBoardController.manageProducts()` map `GET /admin/products`.
- `AdminProductController.listProducts()` cũng map `GET /admin/products`, gây `Ambiguous mapping` khi khởi tạo context.
- `SecurityConfig` gọi `csrf.disable()`.
- Thymeleaf forms dùng `th:action` nhưng chưa có cấu hình CSRF rõ ràng sau khi security disabled.
- Fetch POST/DELETE không gửi CSRF token.
- Chỉ có `QlSanPhamApplicationTests.contextLoads()` làm test baseline.

## 3. Root Cause Analysis

### Duplicate mapping
- File: `src/main/java/com/example/QLSanPham/controller/view/admin/AdminDashBoardController.java`
- Method: `manageProducts()` với `@GetMapping("/products")` dưới `@RequestMapping("/admin")`.
- File: `src/main/java/com/example/QLSanPham/controller/view/admin/AdminProductController.java`
- Method: `listProducts()` với `@GetMapping` dưới `@RequestMapping("/admin/products")`.
- Kết quả: cả hai method đều đăng ký `GET /admin/products`, Spring MVC không thể chọn handler duy nhất và ApplicationContext fail.

### CSRF disabled
- File: `src/main/java/com/example/QLSanPham/config/login/SecurityConfig.java`
- Lệnh `csrf(csrf -> csrf.disable())` đã tắt toàn bộ CSRF filter.
- Ảnh hưởng: các session-based mutation có nguy cơ bị gửi từ cross-site request.

## 4. Implementation Details

### Startup mapping
- Giữ `AdminProductController.listProducts()` làm handler duy nhất cho `/admin/products` vì có tìm kiếm, phân trang, model data và template `admin/ProductAdmin.html` thực tế.
- Xóa mapping placeholder khỏi `AdminDashBoardController`; phần method cũng đã được chuyển thành comment legacy để không còn tạo endpoint.
- Không đổi các URL khác, redirect hoặc template phía user/admin.

### CSRF configuration
- Xóa `.csrf(csrf -> csrf.disable())` trong `SecurityConfig`; Spring Security 7 giữ mặc định CSRF protection.
- Không thêm `csrf().disable()` hay bất kỳ `ignoringRequestMatchers()`.

### Thymeleaf forms
- Các form login/register/logout/admin dùng `th:action` hoặc được render bởi Thymeleaf. Spring Security CSRF integration có cơ chế thêm hidden CSRF field cho form Thymeleaf.
- Không chuyển logic mutation sang GET.

### Fetch/AJAX
Thêm CSRF meta vào các template có mutation fetch:
- `templates/user/HomePage.html`
- `templates/user/ProductDetails.html`
- `templates/user/Cart.html`
- `templates/user/Checkout.html`

Các header `X-CSRF-TOKEN` được thêm cho:
- `POST /api/cart/add`
- `POST /api/cart/get-selected-items`
- `POST /api/order/create`
- `DELETE /api/cart/remove/{cartItemId}`
- `DELETE /api/cart/clear`

## 5. CSRF Implementation

- CSRF filter active cho unsafe HTTP methods.
- Thymeleaf forms dùng `th:action` và Spring Security integration để gửi hidden token.
- Fetch/AJAX đọc `_csrf.token` và `_csrf.headerName` qua meta trong template.
- Không có endpoint nào được loại trừ khỏi CSRF trong `SecurityConfig`.
- Các GET mutation vẫn tồn tại, gồm delete/toggle-status của product; CSRF không bảo vệ GET mutation theo mô hình CSRF vì GET được xem là safe method. Việc chuyển sang POST/PUT/DELETE thuộc Phase tiếp theo hoặc Phase xử lý admin mutation riêng.

## 6. Security Test Results

| Test case | Expected | Actual | Status |
|---|---|---|---|
| Unauthenticated → `/admin/dashboard` | Redirect/deny | 3xx redirect | PASS |
| ROLE_USER → `/admin/dashboard` | Forbidden | 403 | PASS |
| ROLE_ADMIN → `/admin/dashboard` | Allowed | 200 | PASS |
| POST `/logout` without CSRF | Rejected | 403 | PASS |
| POST `/logout` with valid CSRF | Allowed | 3xx redirect | PASS |
| CSRF token alone with ROLE_USER | Admin denied | 403 | PASS |

Test class: `src/test/java/com/example/QLSanPham/SecurityPhase1Tests.java`.

## 7. Build and Test Results

| Command | Result | Notes |
|---|---|---|
| `mvn clean test` | PASS | Test reports: 1 application context test + 6 security tests, không còn ambiguous mapping. Test-only H2 used. |
| `mvn -DskipTests compile` | PASS | 71 source files compiled successfully. |
| `mvn test` trước clean test | NOT RUN as SQL runtime; Hạ tầng chặn | Trước test H2, lần chạy ban đầu dừng ở SQL Server `localhost:1433 connection refused`; không phải ambiguous mapping sau khi sửa. |
| `./mvnw.cmd test` | FAIL | Maven wrapper vẫn không chạy trong terminal hiện tại: "Cannot start maven from wrapper"; ghi riêng khỏi source failure. |
| SQL Server integration smoke | NOT RUN | SQL Server không chạy tại `localhost:1433`. |

Test-only database:
- H2 được thêm chỉ với scope test để cho Spring context/security test chạy khi local SQL Server không sẵn có.
- H2 không chứng minh SQL Server schema/DDL/native query compatibility.

## 8. Files Changed

- `src/main/java/com/example/QLSanPham/controller/view/admin/AdminDashBoardController.java`
  - Removed active placeholder route `/admin/products`.
- `src/main/java/com/example/QLSanPham/config/login/SecurityConfig.java`
  - Enabled default CSRF protection by removing CSRF disable.
- `src/main/resources/templates/user/HomePage.html`
  - Added CSRF meta and POST cart fetch header.
- `src/main/resources/templates/user/ProductDetails.html`
  - Added CSRF meta and POST cart fetch header.
- `src/main/resources/templates/user/Cart.html`
  - Added CSRF meta and DELETE headers.
- `src/main/resources/templates/user/Checkout.html`
  - Added CSRF meta and POST headers for cart selection/order creation.
- `pom.xml`
  - Added `spring-security-test` and test-only H2 dependencies.
- `src/test/resources/application.properties`
  - Added test-only H2 datasource and create-drop JPA settings.
- `src/test/java/com/example/QLSanPham/SecurityPhase1Tests.java`
  - Added role/CSRF/startup security tests.
- `docs/PHASE_1_STARTUP_AND_SECURITY_REPORT.md`
  - This report.

## 9. Out of Scope Findings

Không thay đổi các finding sau:
- `OrderService.createOrder()` vẫn tin giá/quantity do client gửi.
- Checkout chưa verify cart ownership hoặc stock.
- Chưa có stock decrement/rollback/concurrency/idempotency.
- Product delete/toggle-status và các mutation GET khác vẫn giữ nguyên method hiện tại.
- Literal SQL credential và admin seed password chưa thay đổi.
- Redis/WebSocket/Docker chưa triển khai.
- Cross-user cart selected-items và broad exception handling chưa sửa.

## 10. Remaining Risks

- Test H2 không thay thế SQL Server integration verification.
- Một số Thymeleaf form/AJAX ngoài các template đã audit có thể chưa gửi CSRF header; cần smoke test browser sau khi app có SQL Server.
- GET mutation vẫn là rủi ro độc lập với CSRF.
- CSRF protection mới chưa được xác nhận end-to-end trên trình duyệt do SQL Server chưa chạy.
- Mẫu meta `_csrf` phụ thuộc request attributes và token được bind bởi Spring Security; cần kiểm tra render thực tế trên Spring application.

## 11. Phase 1 Acceptance Checklist

- [x] Duplicate mapping `/admin/products` đã được xử lý.
- [x] Không phát sinh duplicate mapping mới trong startup test.
- [x] ApplicationContext test PASS trong test H2 environment.
- [x] CSRF được enable.
- [x] Thymeleaf form paths đã được kiểm tra.
- [x] JavaScript/AJAX mutation paths đã được cập nhật.
- [x] Security tests đã được bổ sung.
- [x] Role-based access đã được kiểm tra.
- [x] Build và test results được ghi nhận chính xác.
- [x] Không chỉnh sửa checkout, stock, Redis, WebSocket, Docker hoặc database schema.
- [x] Báo cáo Phase 1 đã được tạo.

## 12. Recommendation for Phase 2

Phase 2 nên bắt đầu bằng integrity của Cart/Checkout/Order:
1. Chỉ nhận cart item/product identifiers được phép từ request; không nhận authoritative price do client.
2. Verify ownership theo authenticated user/session cho selected cart items.
3. Lấy giá và quantity từ DB, validate product active và stock.
4. Tính subtotal và shipping bằng `BigDecimal` ở backend.
5. Thêm transaction bao trùm order detail, stock decrement và cart cleanup.
6. Chuyển admin mutation GET sang method phù hợp cùng CSRF test.
7. Thêm idempotency và concurrency tests cho last-item purchase/retry.

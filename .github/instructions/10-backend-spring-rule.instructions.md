---
applyTo: "{src/main/java/**/*.java,pom.xml}"
---

# 10 - Backend / Spring Boot Rule

Áp dụng cho backend Java/Spring Boot trong `com.example.QLSanPham`.

## 1. Đọc source theo luồng

Với mỗi endpoint/use case, lần theo:
`Controller → Service → Repository → Entity/Database`.
Đồng thời kiểm tra DTO, mapper, exception handler, SecurityConfig và frontend caller nếu API được UI sử dụng.

Các package hiện có (xác nhận lại trước khi dùng):
- `controller.api`: REST/API controllers.
- `controller.view`: MVC controllers trả Thymeleaf view.
- `service` và `service.impl`: nghiệp vụ.
- `repository`: Spring Data repositories.
- `entity`: JPA entities.
- `dto.request`, `dto.response`: API/form contracts.
- `mapper`: mapping.
- `security`, `config.login`: authentication/authorization.

Không tự ý đổi toàn bộ package layout. Giữ naming/convention đang có nếu không có lý do migration rõ ràng.

## 2. Controller và Service

Controller nên chịu trách nhiệm:
- Nhận HTTP input, binding và validation.
- Lấy principal/session identity qua cơ chế an toàn.
- Gọi Service.
- Trả HTTP status, DTO hoặc view.

Service chịu trách nhiệm:
- Business rules và orchestration.
- Kiểm tra quyền sở hữu resource ở server-side.
- Tính toán nghiệp vụ.
- Quản lý transaction ở ranh giới use case.

Không gọi Repository trực tiếp trong Controller để né Service. Không đưa business logic vào Thymeleaf/JavaScript.

Không tạo interface cho mọi Service theo máy móc. Tạo abstraction khi có nhiều implementation, boundary rõ hoặc lợi ích test/coupling cụ thể.

## 3. API, DTO và validation

- Duy trì API contract hiện tại trừ khi task yêu cầu thay đổi.
- Request DTO chỉ nhận dữ liệu client thực sự được phép quyết định.
- Không tin `price`, `discount`, `totalAmount`, `userId`, `role`, `stock` hoặc owner ID do client gửi.
- Dùng Bean Validation (`@Valid`, `@NotNull`, `@Positive`, giới hạn length/range) tại boundary; Service vẫn bảo vệ invariant quan trọng.
- Dùng response DTO; tránh serialize Entity/JPA lazy relations trực tiếp.
- Dùng HTTP status phù hợp; không trả mọi lỗi thành 200 hoặc 500.
- Error response không lộ SQL, stack trace, credential hoặc nội dung nội bộ.

## 4. Transaction và nghiệp vụ E-commerce

- Đặt `@Transactional` ở application/service method bao trùm một use case.
- Dùng `readOnly = true` cho luồng chỉ đọc khi phù hợp.
- Hiểu rollback rule: mặc định rollback với unchecked exception; nếu cần checked exception phải cấu hình rõ.
- Không bắt exception rồi tiếp tục như thể nghiệp vụ thành công.
- Không gọi WebSocket/HTTP/email side effect trước commit; cân nhắc `@TransactionalEventListener(AFTER_COMMIT)` hoặc Outbox khi phù hợp.
- Checkout phải lấy giá và thông tin sản phẩm từ DB, xác minh cart item thuộc user/session, kiểm tra trạng thái sản phẩm và tồn kho, tính tổng ở backend.
- Cart item chỉ được xóa sau khi đơn hàng hợp lệ được tạo trong cùng transaction; không bỏ qua lỗi xóa dữ liệu.
- Kiểm tra state transition của OrderStatus; không cho phép chuyển trạng thái tùy ý.
- Hủy đơn/hoàn tiền/hoàn tồn kho phải có quy tắc idempotent, tránh hoàn kho hai lần.
- Không coi `@Version` là giải pháp hoàn chỉnh nếu chưa xử lý optimistic-lock exception/retry và test đồng thời.

## 5. Tiền và tồn kho

- Dùng `BigDecimal` xuyên suốt cho tiền; không chuyển qua `double`/`float` hoặc phép nhân floating-point.
- Xác định scale/rounding và quy tắc phí ship/discount một cách nhất quán.
- Client chỉ gửi product/cart identifiers, quantity hoặc lựa chọn được phép; backend xác thực và tính lại.
- Cart stock check chỉ mang tính tham khảo; kiểm tra cuối cùng phải diễn ra tại checkout/hold-stock.
- Với concurrent purchase, chọn cơ chế có căn cứ: atomic conditional SQL update, pessimistic lock hoặc optimistic lock. Kiểm tra row count/version và rollback đúng.
- Không dùng Redis decrement đơn lẻ làm nguồn tồn kho chuẩn nếu chưa thiết kế đồng bộ DB, rollback, retry, idempotency và crash recovery.

## 6. Error handling và logging

- Ưu tiên exception domain có ý nghĩa và một Global Exception Handler nếu dự án có/được yêu cầu bổ sung.
- Không lặp try-catch ở mọi Controller.
- Không dùng `System.out/err` cho production logging; dùng SLF4J.
- Log đủ correlation/resource ID cần thiết nhưng không log password, session ID, token, payment data hoặc thông tin cá nhân không cần thiết.

## 7. Kiểm tra

Sau thay đổi backend, chọn lệnh phù hợp với wrapper có thật trong repo:

```bash
mvn -DskipTests compile
mvn test
```

Nếu có `mvnw`, ưu tiên `./mvnw` (Windows: `mvnw.cmd`). Không tự tạo wrapper nếu task không yêu cầu.

Test tối thiểu theo scope: validation, service business rules, repository query, controller/security, transaction rollback và concurrency nếu có thay đổi tồn kho/checkout.

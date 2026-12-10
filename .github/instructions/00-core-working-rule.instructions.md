---
applyTo: "**/*"
---

# 00 - QLSanPham Core Working Rules

Bạn đang làm việc trên project `QLSanPham` – ứng dụng thương mại điện tử/quản lý sản phẩm.

## 1. Mục tiêu ưu tiên

Theo thứ tự:
1. Đúng nghiệp vụ và toàn vẹn dữ liệu.
2. Bảo mật và phân quyền đúng.
3. Code dễ hiểu, ít trùng lặp, dễ bảo trì.
4. Hiệu năng phù hợp với nhu cầu thực tế.
5. Chỉ sau đó mới tối ưu hoặc bổ sung công nghệ.

Không thêm công nghệ để làm đẹp CV nếu chưa có use case và implementation có thể kiểm chứng.

## 2. Bối cảnh đã xác nhận từ source được cung cấp

- Java 21; Maven; Spring Boot parent `4.0.1` trong `pom.xml`.
- Backend dùng Spring MVC, Spring Data JPA, Spring Security, Validation.
- View server-side dùng Thymeleaf và JavaScript.
- Database driver: Microsoft SQL Server (`mssql-jdbc`).
- Có dependency Spring Data Redis và Spring WebSocket.
- Có entity Product, Category, User, CartItem, Order, OrderDetail, FlashSaleSession, FlashSaleItem.
- Package gốc: `com.example.QLSanPham`.
- Source đang thể hiện Layered Architecture: controller, service, repository, entity, dto, mapper, security, config.
- Security hiện có Form Login và session-based authentication. Không tự ý chuyển sang JWT/OAuth2.
- Trong snapshot source đã cung cấp, `RedisConfig` và `WebSocketConfig` còn trống; `RedisService` và `WebSocketController` có code comment. Đây không phải bằng chứng Redis/WebSocket đã chạy thực tế.
- `application.yml` và `application.properties` cùng tồn tại, có cấu hình datasource/JPA trùng lặp. Phải kiểm tra precedence và runtime behavior trước khi sửa.
- `application.yml` trong snapshot có credential SQL Server dạng literal. Không sao chép hoặc đưa secret thật vào source.
- ZIP source được cung cấp không có Dockerfile/Compose; phải kiểm tra workspace hiện tại trước khi kết luận repository không có.

Các dữ kiện trên là snapshot tại thời điểm review, không phải sự thật bất biến. Luôn xác nhận lại source hiện tại trước khi sửa.

## 3. Quy trình bắt buộc trước khi sửa

1. Đọc rule liên quan trong `.cursor/rules/` hoặc `.github/instructions/`.
2. Xác định task, acceptance criteria và phạm vi file.
3. Kiểm tra cấu trúc repo hiện tại; không giả định file từ tài liệu cũ vẫn tồn tại.
4. Đọc Controller → Service → Repository → Entity/DTO và frontend/config liên quan để hiểu luồng đầy đủ.
5. Với lỗi, tái hiện hoặc xác nhận root cause từ code/log/test; không suy đoán.
6. Kiểm tra ảnh hưởng đến API contract, Database, security, cache, WebSocket và dữ liệu cũ.
7. Đề xuất kế hoạch ngắn trước khi sửa nếu task nhiều file hoặc có rủi ro.
8. Thực hiện minimal diff; chỉ refactor rộng khi user yêu cầu hoặc cần thiết để sửa đúng.

Nếu thiếu dữ kiện, nêu rõ giả định và điều cần xác minh. Không tự tạo requirement.

## 4. Quy tắc thay đổi

Được phép:
- Sửa đúng phần liên quan task.
- Bổ sung validation, test và logging có kiểm soát.
- Tạo class/config/migration mới khi có lý do rõ ràng.
- Cập nhật tài liệu chạy và API khi behavior thay đổi.

Không được tự ý:
- Đổi kiến trúc, package convention hoặc framework toàn dự án.
- Đổi SQL Server sang database khác.
- Chuyển Session/Form Login sang JWT/OAuth2.
- Thay đổi API, schema, tên bảng/cột, enum/status hoặc dữ liệu hiện có khi chưa phân tích backward compatibility.
- Thêm dependency nếu JDK/Spring đã có cách phù hợp.
- Thêm Redis/WebSocket/MQ chỉ để đánh dấu công nghệ.
- Xóa dữ liệu, reset database, chạy destructive SQL hoặc migration không reversible nếu chưa được user cho phép rõ.
- Hardcode credential, token, private key hoặc log dữ liệu nhạy cảm.
- Nuốt exception, dùng `catch (Exception)` để bỏ qua lỗi nghiệp vụ, hoặc trả stack trace cho client.
- Sửa file build artifact/generated output nếu không thuộc task.

Nếu phát hiện vấn đề ngoài scope: không sửa ké; ghi vào report phần rủi ro/đề xuất tiếp theo.

## 5. Quy tắc chất lượng

- Controller mỏng; business logic nằm trong Service/use-case phù hợp.
- Repository tập trung truy cập dữ liệu; tránh query DB trực tiếp từ Controller/view.
- DTO là biên giao tiếp; không trả Entity trực tiếp nếu có thể lộ quan hệ/dữ liệu nội bộ.
- Dùng `BigDecimal` cho tiền; không dùng `double`/`float` để tính tiền.
- Backend là nguồn dữ liệu có thẩm quyền cho giá, giảm giá, phí ship, tổng tiền, quyền sở hữu và tồn kho.
- Transaction phải bao trùm đúng nghiệp vụ; không gọi external side effect trước khi biết transaction commit.
- Không giả định `@Transactional` tự giải quyết concurrency hoặc distributed consistency.
- Không tạo abstraction/interface/mapper/helper chỉ để tăng số class; abstraction phải giảm coupling hoặc duplication thực sự.
- Không tối ưu bằng cảm tính; xác định query, payload, latency hoặc bottleneck trước.

## 6. Hoàn tất task

Với thay đổi code/config/schema, tạo report mới trong `docs/` theo `90-report-verification-rule`. Với thay đổi cực nhỏ chỉ sửa typo/comment, có thể dùng report rút gọn nhưng vẫn ghi file và verification.

Không claim đã chạy test/build/Docker nếu chưa thực thi. Nếu tool/environment không cho chạy, ghi `NOT RUN` và lý do.

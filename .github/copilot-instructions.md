# QLSanPham – GitHub Copilot Workspace Instructions

Đây là project Java 21 / Spring Boot 4.0.1, Spring MVC, Spring Data JPA, Spring Security Form Login + Session, Thymeleaf, SQL Server; Redis và WebSocket cần được xác minh implementation thực tế.

## Quy tắc bắt buộc
- Đọc source và lần theo luồng Controller → Service → Repository → Entity trước khi sửa.
- Ưu tiên tính đúng nghiệp vụ, bảo mật và toàn vẹn dữ liệu trước hiệu năng/tính năng mới.
- Minimal diff; không tự ý đổi framework, database, auth model, API contract hoặc schema.
- Backend quyết định giá, tổng tiền, tồn kho, quyền sở hữu và trạng thái đơn hàng.
- Dùng BigDecimal cho tiền; xử lý concurrency tồn kho bằng chiến lược DB/locking có kiểm chứng.
- Không coi Redis cache là nguồn tồn kho mặc định; không coi WebSocket là durable messaging.
- Không claim test/build/Redis/WebSocket/Docker đã chạy nếu chưa verify.
- Với thay đổi kỹ thuật, tạo report trong docs theo rule 90.

## Hướng dẫn chuyên môn theo file
Các instruction theo phạm vi nằm trong `.github/instructions/` và được tự động áp dụng qua `applyTo`. Nếu môi trường Copilot không tự nạp file đó, mở instruction tương ứng và yêu cầu Copilot tuân thủ.

## Bảo vệ dữ liệu
Không commit `.env`, credential, token, session secret; không chạy lệnh destructive với SQL Server hoặc Docker volumes nếu chưa được user cho phép.

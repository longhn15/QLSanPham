---
applyTo: "{src/main/resources/templates/**/*,src/main/resources/static/**/*,src/main/java/**/controller/view/**/*.java}"
---

# 20 - Frontend / Thymeleaf Rule

Frontend hiện được tổ chức theo server-rendered Thymeleaf templates và JavaScript/CSS. Không tự ý chuyển sang React/Vue hoặc thêm frontend build tool nếu task không yêu cầu.

## 1. Trước khi sửa UI

- Tìm View Controller render template và model attributes.
- Đọc đúng template, fragment/layout được include.
- Tìm JavaScript/CSS liên quan và endpoint backend mà UI gọi.
- Xác định dữ liệu đến từ Model, form binding, fetch/AJAX hay WebSocket.
- Kiểm tra desktop/mobile và các state: loading, empty, success, validation error, server error.

## 2. Nguyên tắc giao tiếp backend

- Backend là nguồn quyết định cuối cùng cho giá, discount, shipping fee, total, order status, authorization và stock.
- Không tin dữ liệu localStorage/sessionStorage hoặc hidden input như nguồn dữ liệu có thẩm quyền.
- Không gửi userId/role/ownerId để backend tin tưởng; server lấy identity từ SecurityContext/session.
- Không tạo API mới hoặc đổi request/response contract mà không rà soát tất cả caller.
- Xử lý HTTP status và lỗi rõ ràng; tránh chỉ `console.log` rồi bỏ qua.
- Ngăn double-submit ở UI nhưng vẫn phải có server-side idempotency/validation khi nghiệp vụ cần.

## 3. Thymeleaf và XSS

- Ưu tiên `th:text` cho text; chỉ dùng `th:utext` khi nội dung HTML đã được kiểm soát và sanitize có chủ đích.
- Khi render dữ liệu động qua JavaScript, ưu tiên `textContent`, DOM APIs hoặc JSON serialization an toàn.
- Tránh nối chuỗi dữ liệu không tin cậy vào `innerHTML`, inline script hoặc HTML attribute.
- Không hardcode credential, API secret hoặc quyền truy cập trong template.
- Không expose entity object đầy đủ nếu view chỉ cần một số field.

## 4. Cart và Checkout UI

- UI có thể hiển thị subtotal/ước tính nhưng backend phải tính lại toàn bộ khi đặt hàng.
- Khi quantity thay đổi, hiển thị lỗi tồn kho từ backend và đồng bộ trạng thái UI.
- Không cho phép sửa hidden price rồi gửi lên như giá chính thức.
- Không xóa cart ở browser trước khi server xác nhận checkout thành công.
- Refresh/retry không được tạo cảm giác đơn hàng đã thành công nếu server chưa xác nhận.

## 5. JavaScript và maintainability

- Tránh duplicate fetch logic; tái sử dụng helper khi thực sự có nhiều caller.
- Tránh event listener đăng ký lặp khi fragment/page được khởi tạo nhiều lần.
- Có cleanup cho timer, listener và WebSocket khi page rời đi.
- Không tạo polling liên tục nếu có event push phù hợp; cũng không dùng WebSocket cho dữ liệu không cần realtime.
- Không đưa business rules quan trọng vào JS.
- Không thay đổi toàn bộ UI/style khi task chỉ sửa một lỗi chức năng.

## 6. Security và session

- Project hiện dùng Spring Security Form Login/session theo source snapshot. Giữ tương thích session và CSRF strategy hiện tại.
- Không tự ý tắt CSRF hoặc thêm `credentials: include`/cookie behavior mà không phân tích.
- Nếu backend bật CSRF, form/AJAX phải gửi token đúng cách.
- Không lưu session identifier hoặc sensitive token trong localStorage.

## 7. Kiểm tra

- Chạy app và kiểm tra luồng UI nếu môi trường cho phép.
- Kiểm tra browser console/network, form validation, unauthorized/forbidden và responsive layout.
- Nếu không có test frontend riêng, ghi rõ kiểm tra thủ công nào đã chạy và phần nào `NOT RUN`.

---
applyTo: "**/*"
---

# 90 - Report / Verification Rule

Sau mỗi task thay đổi code/config/schema/deployment hoặc tài liệu có ảnh hưởng kỹ thuật, tạo report mới trong `docs/`.
Tên file ngắn, mô tả task, không ghi đè report cũ. Ví dụ: `docs/2026-12-10-checkout-stock-validation.md`.

## 1. Mức độ chi tiết theo quy mô

- Bug nhỏ, 1–2 file: report gọn nhưng phải có root cause, files, diff summary, test và risk.
- Feature/refactor nhiều file: report đầy đủ các mục dưới đây.
- Không tạo report dài vô ích; không bịa nội dung để đủ mục.

## 2. Report đầy đủ cần có

1. Task summary và acceptance criteria.
2. Mức độ hiểu task: phần chắc chắn, giả định, dữ kiện còn thiếu.
3. Hiện trạng trước sửa.
4. Root cause có bằng chứng từ source/log/test (nếu là bug).
5. Luồng hiện tại và luồng sau sửa.
6. Chiến lược sửa và lý do chọn.
7. File đã đọc: path và mục đích/kết luận.
8. File đã tạo/sửa/xóa: path, lý do và layer bị ảnh hưởng.
9. Diff summary theo từng file; trích diff quan trọng, không cần copy toàn bộ file dài.
10. API/DB/config compatibility và ảnh hưởng dữ liệu cũ.
11. Edge cases và security/concurrency considerations liên quan.
12. Verification: command, PASS/FAIL/NOT RUN, output/tóm tắt và lý do.
13. Rủi ro còn lại, giới hạn chưa xử lý.
14. Đề xuất bước tiếp theo (chỉ khi thực sự cần).

## 3. Verification honesty

- Chỉ ghi PASS khi command/test thực sự chạy và thành công.
- Ghi NOT RUN khi không chạy; giải thích thiếu DB/Redis/env/tool/dependency hoặc giới hạn môi trường.
- Không suy luận test pass từ compile pass.
- Không claim Redis/WebSocket/Docker hoạt động chỉ vì dependency/config/class đã được thêm.
- Không claim performance improvement nếu chưa đo baseline và after trong điều kiện có thể so sánh.
- Phân biệt static code review, unit test, integration test, manual smoke test và production verification.
- Ghi rõ nếu SQL Server thật chưa được dùng; H2 không chứng minh hoàn toàn hành vi SQL Server-specific.

## 4. Checklist theo task

| Scope | Verification cần xem xét |
|---|---|
| Backend | Maven compile, unit/integration tests |
| API/Security | status code, validation, unauthenticated/forbidden, ownership |
| Checkout/Stock | price tampering, invalid cart, rollback, concurrent last-item purchase |
| SQL Server/JPA | schema compatibility, query behavior, indexes, migration/rollback |
| Redis | hit/miss, TTL, invalidation, Redis unavailable, consistency |
| WebSocket | auth, subscription isolation, after-commit, reconnect, duplicate event |
| Thymeleaf/JS | page flow, console/network, XSS-safe rendering, double submit |
| Docker | compose config, build, container health, DB/Redis connectivity, smoke test |

## 5. Chat summary

Kết thúc task bằng tóm tắt ngắn:
- Task/Root cause.
- Files created/modified.
- Report path.
- Verification PASS/FAIL/NOT RUN.
- Remaining risks.

Không ghi phần trăm hiểu task nếu không có giá trị đo lường; có thể ghi `Scope understood` và liệt kê giả định.

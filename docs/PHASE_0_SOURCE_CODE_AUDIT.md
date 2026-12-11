# PHASE 0 – SOURCE CODE AUDIT & BASELINE

Ngày audit: 2026-12-11

## 1. Tổng quan và công nghệ thực tế

### Công nghệ được xác nhận
- Java 21 và Maven; `pom.xml` dùng Spring Boot parent `4.0.1`.
- Spring MVC/WebMVC, Spring Data JPA, Validation, Thymeleaf, Spring Security, Actuator và SQL Server JDBC.
- JPA entities dùng Lombok, `@Version` trên `Product` và `FlashSaleItem`, và `BaseEntity` có JPA auditing.
- Form Login/session-based authentication đang được triển khai trong `SecurityConfig`.
- Dependency Redis và WebSocket tồn tại trong `pom.xml`, nhưng chưa có implementation runtime thực tế.
- Không tìm thấy Dockerfile, compose file hoặc `.env.example` trong workspace.

### Cấu hình cần lưu ý
- `application.properties` và `application.yml` đều cấu hình datasource/JPA và trùng nhau.
- `application.properties` đặt `ddl-auto=none`; `application.yml` đặt `ddl-auto=validate`. Vì cả hai file tồn tại, precedence runtime cần được xác nhận bằng startup thực tế sau khi sửa lỗi mapping.
- Cả hai file chứa credential SQL Server literal (`sa/123`) và URL localhost. Đây là secret test credential nhưng vẫn vi phạm quy tắc bảo mật cấu hình.
- Maven wrapper (`mvnw.cmd`) hiện không chạy trong môi trường PowerShell hiện tại: wrapper ghi "Cannot start maven from wrapper". Maven system `mvn` có sẵn và được dùng cho baseline.

## 2. Kiến trúc và luồng source

Project có layered structure:
- View/API controllers: `controller/view`, `controller/api`.
- Business logic: `service`, `service.impl`.
- Data access: `repository`.
- Persistence: `entity`, `entity/base`.
- Input/output: `dto/request`, `dto/response`.
- Security: `security`, `config/login`.
- Server rendering: `src/main/resources/templates` và JavaScript inline trong Thymeleaf.

Luồng chính:
- Cart: `CartApiController` → `CartServiceImpl` → `CartItemRepository/ProductRepository/UserRepository` → SQL Server.
- Checkout: `Checkout.html` đọc selected IDs từ localStorage, gọi `/api/cart/get-selected-items`, rồi POST `/api/order/create`.
- Order: `OrderApiController` → `OrderService` → `OrderRepository` + `CartItemRepository` + `ProductRepository` → SQL Server.
- Admin: các `Admin*Controller` → service/repository; bảo vệ route bằng `SecurityConfig` và một số `@PreAuthorize`.
- Authentication: form login → `CustomAuthenticationProvider`/`UserDetailsServiceImpl` → Spring Security session.

## 3. Đánh giá các module nghiệp vụ

### Product
- CRUD sản phẩm nằm trong `AdminProductController` và `ProductAdminService`.
- `ProductRepository` dùng `@EntityGraph(category)` để giảm lazy-loading tại các truy vấn phù hợp.
- Có kiểm tra sản phẩm đang được sử dụng trong OrderDetail trước khi xóa.
- `ProductRequest` và mapper là đường đi chủ yếu cho update/create; cần kiểm chứng toàn bộ validation.
- `toggle-status` và `delete` là POST/GET: delete dùng `GET /admin/products/delete/{id}` và toggle dùng `GET`, tăng rủi ro thao tác ngoài ý muốn khi CSRF bị tắt.

### Category
- CRUD và truy vấn category qua `CategoryService/CategoryRepository`.
- Có xác nhận hiện trạng phải đọc service/repository còn vấn đề entity/cascade ngoài scope chưa thể kết luận.

### Cart
- `CartServiceImpl` hỗ trợ giỏ theo user hoặc session và merge giỏ session khi đăng nhập.
- Kiểm tra tồn kho chỉ tham khảo tại thời điểm add/update; không có reservation khi checkout.
- Merge cart cộng quantity nhưng chưa kiểm tra lại tồn kho sau khi merge, có thể tạo cart quantity vượt stock.
- `CartApiController` truy cập `CartItemRepository` trực tiếp để lấy selected items; điều này làm ranh giới controller-service không nhất quán.

### Checkout và Order
- `CreateOrderRequest` nhận `quantity`, `price`, `productId` và `cartItemId` do client gửi.
- `OrderService.createOrder()` tính lại tổng bằng `item.getPrice()` do client gửi và `shippingMethod`, không lấy giá hoặc quantity authoritative từ `CartItem/Product`.
- Không kiểm tra cart item thuộc user/session.
- Không kiểm tra stock, không trừ `Product.stockQuantity` hoặc cập nhật `FlashSaleItem.soldQuantity`.
- Không tạo idempotency key; retry có thể tạo thêm đơn.
- Không ghi giá/shipping rule nhất quán từ backend; dùng `BigDecimal.valueOf(double)` cho giá trong một nhánh và `Double` trong DTO.
- Cart cleanup bắt `Exception` rộng và log, sau đó không rollback khi xóa cart thất bại.

### Order status
- Có state transition PENDING → CONFIRMED → SHIPPED → DELIVERED và CANCELLED trong `OrderService`.
- Hủy PENDING không hoàn kho vì không có stock decrement ở checkout; do đó hiện không rõ lịch sử tồn kho nên chưa thể xác nhận cơ chế hoàn kho.
- Cancel hoặc status update không có kiểm tra lịch sử phiên bản/stock restoration/idempotency.

### Flash Sale
- Entity và repository được tạo, nhưng service/REST controller chủ yếu là code bị comment toàn bộ.
- Không có endpoint mua thật, không có Redis stock key hoạt động, không có WebSocket publish.
- `FlashSaleStatus` không được định nghĩa public trong file riêng; package-private enum trong `FlashSaleSession.java` có thể làm giới hạn truy cập, cần kiểm chứng caller.

## 4. Entity Relationship, database và transaction

- `Order` có `@OneToMany(cascade=ALL, orphanRemoval=true)` tới `OrderDetail`, phù hợp với aggregate snapshot đơn hàng nhưng nên xem xét cascade dài hạn.
- `OrderDetail` lưu `priceAtPurchase`, giúp lịch sử đơn hàng ổn định theo giá hiện tại.
- `CartItem` lưu `priceSnapshot` và có quan hệ user/session.
- `Product` có `@Version`; Flash sale item cũng có `@Version`, nhưng chưa có implementation kiểm soát optimistic lock conflict/retry.
- `CartServiceImpl` dùng transaction ở class-level và `@Transactional(readOnly=true)` cho read methods.
- `OrderService.createOrder()` là transaction nghiệp vụ nhưng chưa chứa stock decrement hoặc verify cart ownership.
- `@Transactional` không bảo vệ external side effect và chưa có Redis/WebSocket.
- Không có migration tool (Flyway/Liquibase) hoặc migration SQL trong workspace; `ddl-auto=validate/none` phụ thuộc schema ngoài source.
- Không có schema constraint/migration source để xác nhận các tên bảng/cột thực tế.
- `OrderRepository.findTopSpenders()` là native SQL MySQL-style `LIMIT 5`, không phù hợp SQL Server. Chức năng dashboard dùng method này chưa được controller gọi hiện tại, nhưng đây là query sai khi dùng.

## 5. Authentication và authorization

### Hiện trạng đã xác nhận
- Form Login, BCrypt password encoder và session migration được cấu hình.
- Route `/admin/**` yêu cầu `ROLE_ADMIN`, `/user/**` yêu cầu `ROLE_USER` và cấu hình login được permit.
- Tài khoản admin mặc khai sinh bởi `DataSeeder` với username `admin`, password literal `123456`.
- `CustomAuthenticationProvider` xác thực active và BCrypt password; không lưu raw password trong authentication.
- CAPTHA trong `CaptchaAuthenticationFilter` kích hoạt sau ba lần thất bại theo session.

### Vấn đề bảo mật
- P0: `SecurityConfig` gọi `csrf().disable()`. Toàn bộ mutation POST/PUT/DELETE/GET admin mutation không được bảo vệ bởi CSRF.
- P0: `/api/cart/get-selected-items` dùng `findAllById(selectedIds)` và không lọc theo user/session hiện tại. User có thể đọc giỏ của cart item ID thuộc user khác.
- P0: order endpoint public tùy SecurityConfig (`/api/order/**` không được permit nhưng nằm trong `anyRequest().authenticated()`), tuy nhiên authenticated guest có thể gửi cart item thuộc user/session khác; service không xác minh ownership.
- P0: `OrderService` tin giá và quantity do client gửi, cho phép thay đổi tổng tiền và detail đơn hàng.
- P1: mutation admin dùng GET cho delete/toggle; kết hợp CSRF disabled làm nhiều thao tác trở thành link-based state change.
- P1: success/failure handlers có debug `System.out`, `System.err` và `e.printStackTrace()` chứa session ID/stack trace.
- P1: hardcoded admin seed và SQL Server credentials làm môi trường phát triển dễ bị lộ secret nếu dùng lại ngoài local.
- P1: CAPTCHA chỉ dùng session attribute dễ test và so sánh text; login brute-force vẫn chưa có rate limit phân tán hoặc khóa tài khoản.
- P1: register chỉ kiểm tra email, chưa có kiểm tra username; `existsByEmail` không chống race và có thể phát sinh lỗi DB nếu concurrent registration.

## 6. Chất lượng code và technical debt

### P0/P1 đã xác nhận
- Ứng dụng không khởi động do duplicate request mapping `/admin/products` trong `AdminDashBoardController` và `AdminProductController`. `mvn test` xác nhận lỗi `Ambiguous mapping`.
- Có nhiều controller bắt `Exception` chung và trả message exception ra client trong cart/order/category/admin.
- `CartApiController` vừa điều phối service vừa truy cập repository; cũng có helper mapping entity thay vì chỉ dùng DTO/service.
- `OrderApiController` còn dùng `@Autowired` field injection thay constructor injection.
- Order, cart và dashboard có code/comment/planning rời rạc.
- `Double` được dùng trong `CreateOrderRequest.price`, trái quy tắc tiền tệ của project.
- Có nhiều `System.out/err`, e.printStackTrace và debug logs trong runtime path.
- Documentation claims features (checkout, cart) nhưng source và tests thực tế không chứng minh tính hoàn chỉnh.

### P2 maintainability
- Các tên tài liệu và source có dấu legacy/backup: `OrderHistory_old.html`, `OrderHistory.html.backup` và comment compatibility.
- Có package/planning structure trong `history.txt` không đồng bộ hoàn toàn với source hiện tại.
- Repository trộn derived query và native query; native dashboard query SQL Server compatibility chưa chắc chắn.
- Thiếu global exception handler/API error contract thống nhất.
- Thiếu test cho cart, checkout, ownership, stock, security, order transitions và concurrency.
- MapStruct dependency tồn tại và mapper có, nhưng implementation chưa được audit hết; không có căn cứ để kết luận lỗi.

## 7. Redis, WebSocket và Docker

### Redis
- Dependency `spring-boot-starter-data-redis` có trong POM.
- `application.yml` có Redis host/port/timeout.
- `RedisConfig` trống; `RedisService` và logic Flash Sale đều bị comment.
- Kết luận: Redis chưa triển khai business flow, chưa có cache use case thực tế, chưa có TTL/invalidation/failure policy được kiểm chứng.

### WebSocket
- Dependency starter có trong POM.
- `WebSocketConfig` trống; `WebSocketController` bị comment toàn bộ.
- Kết luận: chưa có real-time feature hoạt động.

### Docker
- Không tìm thấy Dockerfile hoặc compose file trong workspace.
- Không thể kiểm tra Docker build/compose/container/DB connectivity.
- Kết luận: Docker chưa được cấu hình trong repository hiện tại.

## 8. Build và Testing baseline

| Command | Kết quả | Chi tiết |
|---|---|---|
| `./mvnw.cmd test`/wrapper test | FAIL | Trình wrapper không chạy trong terminal; báo "Cannot start maven from wrapper". |
| `mvn test` | FAIL | Compile xong nhưng test context load thất bại do ambiguous mapping: `/admin/products` được map ở cả `AdminDashBoardController.manageProducts` và `AdminProductController.listProducts`. |
| `mvn -DskipTests compile` | PASS | 71 source files compile thành công với Java 21. |
| SQL Server connection | NOT RUN | Không chạy SQL Server thật trong audit; test chưa qua context mapping nên không xác nhận datasource/schema. |
| Redis connection | NOT RUN | Redis chỉ là dependency/config, chưa có implementation hoặc Redis runtime. |
| WebSocket smoke test | NOT RUN | Không có WebSocket config/endpoint hoạt động. |
| Docker verification | NOT RUN | Không có Dockerfile/Compose trong workspace. |
| Unit/integration test suite | FAIL/thiếu coverage | Chỉ có `QlSanPhamApplicationTests.contextLoads`; test fail trước khi context load xong. Không có test nghiệp vụ cart/checkout/order/security/concurrency. |

## 9. Danh sách vấn đề P0/P1/P2

### P0 – nghiêm trọng
1. **Ứng dụng không khởi động** – hai mapping `/admin/products` mâu thuẫn.
   - Căn cứ: `AdminDashBoardController.java` và `AdminProductController.java`.
   - Ảnh hưởng: toàn bộ Spring context không load.
   - Khắc phục: chọn duy nhất một handler cho route hoặc đặt route khác.

2. **Checkout tin giá do client gửi** – `CreateOrderRequest.OrderItemRequest.price` được dùng trong `OrderService.createOrder()`.
   - Căn cứ: `CreateOrderRequest.java`, `OrderService.java`.
   - Ảnh hưởng: attacker có thể đặt tổng tiền tùy ý.
   - Khắc phục: lấy cart item/product từ DB, dùng snapshot/giá hiện hành theo quy tắc, tính BigDecimal ở backend.

3. **Không kiểm tra stock và không trừ kho** – checkout không lấy quantity authoritative và không cập nhật stock.
   - Căn cứ: `OrderService.createOrder()` không có repository update stock hoặc kiểm tra stock.
   - Ảnh hưởng: oversell và đặt đơn vượt tồn kho.
   - Khắc phục: kiểm tra ownership/cart, kiểm tra stock và atomic decrement trong cùng transaction.

4. **Cross-user cart item disclosure** – `/api/cart/get-selected-items` dùng `findAllById` không lọc owner.
   - Căn cứ: `CartApiController.java`.
   - Ảnh hưởng: IDOR có thể đọc tên, hình, quantity và cart snapshot của cart item người khác.
   - Khắc phục: query chỉ theo userId/sessionId và selected IDs, trả DTO tối thiểu.

5. **CSRF bị vô hiệu hóa** – `csrf.disable()` trong `SecurityConfig`.
   - Căn cứ: `SecurityConfig.java`.
   - Ảnh hưởng: cross-site state-changing request cho authenticated session.
   - Khắc phục: bật CSRF và cấu hình Thymeleaf/form/AJAX gửi token.

### P1 – ổn định/hiệu năng/kiến trúc
1. Không có idempotency/retry protection cho tạo đơn.
2. Cart cleanup bị nuốt exception, không đảm bảo toàn vẹn cart sau order.
3. Cancel/status transition chưa hoàn kho và không có stock restoration/idempotency.
4. Merge cart cộng quantity không kiểm tra tồn kho và có thể xảy ra oversell.
5. Admin mutate bằng GET và dữ liệu có thể thay đổi qua link/crawler.
6. SQL Server native query dùng `LIMIT 5` trong `findTopSpenders()`.
7. Credential literal trong both application config files.
8. Broad exception/log và debug print làm API leaks/operational noise.
9. Redis/WebSocket no implementation; flash sale service/comment-only không có use case runtime.
10. Không có migration/schema source để xác nhận ddl/constraint compatibility.
11. `System.currentTimeMillis()` tạo orderNumber không bền vững và không unique guarantee.

### P2 – maintainability/future
1. Thiếu global exception handler và API status/error standard.
2. Thiếu unit/integration/concurrency/security tests.
3. Có nhiều comment/chức năng cũ và file backup; documentation không đồng bộ source.
4. Repository/controller boundary chưa nhất quán.
5. Native and derived queries chưa được đo N+1/query count.
6. Actuator/OpenAPI được thêm nhưng chưa có cấu hình exposure/security/documentation xác nhận.

## 10. Hướng khắc phục đề xuất

Phase khuyến nghị bắt đầu từ tính đúng để ứng dụng có thể chạy:

1. Sửa duplicate mapping `/admin/products` và xác nhận application context khởi động.
2. Thiết kế lại `CreateOrderRequest`: chỉ nhận cartItem IDs/quantity được phép hoặc selected cart IDs; không nhận price.
3. Trong `OrderService.createOrder()`, verify ownership theo user/session, lấy product/cart từ DB, validate active/stock và tính subtotal/ship bằng `BigDecimal`.
4. Thêm stock decrement atomic và rollback cùng transaction tạo order/detail/cart delete; bổ sung optimistic/pessimistic/conditional update phù hợp.
5. Bật lại CSRF, chuyển mutation admin sang POST/DELETE/PUT và kiểm tra security tests.
6. Chuẩn hóa ownership check cho selected cart, order history/detail/cancel và selected item endpoint.
7. Thêm idempotency cho order creation và quy tắc state/stock restoration có kiểm chứng.
8. Chuyển SQL credential sang environment variables hoặc secret config; loại bỏ literal seed password.
9. Chỉ sau khi checkout/stock hoàn chỉnh mới triển khai Redis cache hoặc Redis stock reservation/Flash Sale.
10. Chỉ sau khi use case rõ mới triển khai WebSocket với handshake/subscription auth và AFTER_COMMIT event.
11. Tạo Docker/Compose khi cấu hình môi trường và DB/Redis thật đã được xác nhận.

## 11. Roadmap Phase tiếp theo và acceptance criteria

### Phase 1 – Restore startup and baseline security
- Chấp nhận: `mvn test` hoặc ít nhất application context test pass; `/admin/products` chỉ có một mapping; CSRF enabled.
- Kiểm tra: unauthenticated/USER/ADMIN route; cross-site mutation basic tests.

### Phase 2 – Cart/Checkout/Order integrity
- Chấp nhận: server tính lại giá/tổng/ship; price tampering bị từ chối; ownership 100% enforced; stock không âm; transaction rollback đúng; retry không tạo đơn trùng.
- Kiểm tra: unit/integration/concurrency tests cho last-item purchase.

### Phase 3 – Order lifecycle and admin operations
- Chấp nhận: state transitions hợp lệ; cancel idempotent; stock restoration đúng khi nghiệp vụ quy định; admin mutations dùng method phù hợp.

### Phase 4 – Flash Sale/Redis
- Chấp nhận: Redis use case và failure mode đã định nghĩa; DB là nguồn chuẩn; stock reservation không oversell; TTL/invalidation/recovery tested.

### Phase 5 – WebSocket/Docker/operations
- Chấp nhận: handshake/auth/subscription isolation tested; after-commit events; reconnect/resync; Docker compose health và smoke test thực tế.

## 12. Rủi ro và dữ kiện chưa đủ

- Chưa truy cập SQL Server thật nên không xác nhận schema/constraint/generated SQL/runtime mapping đã phù hợp hay chưa.
- Chưa chạy application vì P0 ambiguous mapping, nên chưa kiểm chứng precedence giữa properties/yml hay datasource behavior.
- Chưa xác nhận Redis server hoặc Docker hiện trường.
- Chưa xác nhận tính tương thích của native SQL với SQL Server và schema hiện có.
- Chưa chạy UI browser để xác nhận double submit, localStorage tampering và end-to-end checkout.
- Không kết luận chức năng Flash Sale hoạt động vì toàn bộ implementation mang tính scaffolding/comment.
- Không claim performance bottleneck do chưa đo query count/latency/baseline.

## 13. File đã đọc trong audit

- Rules: toàn bộ `.github/instructions/*.instructions.md` và `.github/copilot-instructions.md`.
- Build/config: `pom.xml`, `application.properties`, `application.yml`.
- Application and security: `QlSanPhamApplication.java`, `SecurityConfig.java`, `SecurityAppConfig.java`, `CustomAuthenticationProvider.java`, `CustomAuthenticationFailureHandler.java`, `CaptchaAuthenticationFilter.java`, `CustomAuthenticationSuccessHandler.java`, `UserDetailsServiceImpl.java`, `DataSeeder.java`.
- Cart/checkout/order: `CartApiController.java`, `OrderApiController.java`, `CartServiceImpl.java`, `OrderService.java`, `CreateOrderRequest.java`, `CartItemRepository.java`, `OrderRepository.java`.
- Entity: `User`, `Product`, `Category`, `CartItem`, `Order`, `OrderDetail`, `FlashSaleSession`, `FlashSaleItem`, `BaseEntity`, `OrderStatus`.
- Admin/product: `AdminDashBoardController.java`, `AdminProductController.java`, `AdminOrderController.java`, `ProductAdminService.java`.
- Realtime/cache: `RedisConfig.java`, `RedisService.java`, `WebSocketConfig.java`, `WebSocketController.java`, `FlashSaleService.java`, `FlashSaleApiController.java`.
- Documentation: `QUICK_START.md`, `CHECKOUT_IMPLEMENTATION.md`, `CART_CHECKOUT_IMPLEMENTATION.md`, `history.txt`.
- Test: `QlSanPhamApplicationTests.java`.

## 14. File tạo mới

- `docs/PHASE_0_SOURCE_CODE_AUDIT.md`: báo cáo baseline này.

Không có source code application được sửa hoặc xóa trong Phase 0.

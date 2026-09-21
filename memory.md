# BỘ NHỚ DỰ ÁN VIETLINEAGE

> Cập nhật lần cuối: 2026-09-21 (task 6: GET /api/v1/users/me qua @AuthenticationPrincipal Long userId + tái dùng getUserById, không sửa SecurityConfig; 72/72 test xanh)

## TỔNG QUAN DỰ ÁN

- **Ứng dụng**: VietLineage — nền tảng gia phả số và quản lý họ tộc Việt Nam (repo `github.com/phonglvn21204/VietLineage`, branch `main`)
- **Máy chủ**: Spring Boot 3.2.5 / Java 17 / Maven (`src/main/java/com/company/project/`)
- **DB**: H2 in-memory dev (`ddl-auto: update`, chạy 1-click) / PostgreSQL profile `postgres` (**tạm** `ddl-auto: update`, Flyway **tắt tạm** — xem quyết định bên dưới)
- **Cache**: đã gỡ toàn bộ giai đoạn base (trước đó `ConcurrentMapCache` 5 vùng, không TTL) — cần thì thêm lại (xem quyết định)
- **Chưa có**: Security filter / JWT / login, Redis, CI/CD

## KIẾN TRÚC SLICE CHUẨN (mọi module mới tuân thủ)

`Controller (DTO + ApiResponse)` → `Service interface` → `Impl (@Transactional(readOnly=true)` ở class, ghi đè `@Transactional` + `@CacheEvict(allEntries)` khi ghi, `@Cacheable` cho get-by-id) → `Repository` (100% derived query, không `@Query` custom) → `Entity`; MapStruct `componentModel="spring"` chuyển đổi.
Style chi tiết: `.agent/rules/code-style-guide.md`. Hiện trạng full: `docs/codebase-report-2026-09-16.md`.

## TRẠNG THÁI HIỆN TẠI (đã chạy thật)

- ✅ 5 vertical slice: **User** (`/api/v1/users`), **Clan + ClanRole + ClanMembership** (`/api/v1/clans`, gồm `POST /{id}/members/{userId}`, `PUT .../role`, `GET/POST /{id}/roles`), **FamilyTree** (`/api/v1/family-trees`), **FamilyMember** (`/api/v1/family-members`, validate `dateOfDeath ≥ dateOfBirth`), **Invitation** (`/api/v1/invitations`, code 12 ký tự, hết hạn 7 ngày, hỗ trợ `inviteeId`)
- ✅ Password hash BCrypt (`spring-security-crypto`, bean ở `config/PasswordEncoderConfig`, hash trong `UserServiceImpl.createUser` — mapper KHÔNG đụng `passwordHash`)
- ✅ `acceptInvitation` tự tạo `ClanMembership (ACTIVE, joinedAt=now)` khi có `invitee`; chưa có `invitee` (chỉ email) thì `log.warn`, không tạo (chờ luồng liên kết sau — chưa code)
- ✅ Bảng `subscription_orders` (số nhiều, V1 baseline đã đúng tên từ đầu); 17 enum đã tách sang `entity/enums/`
- ✅ Test: 72/72 xanh (Clan 3, Member 1, Tree 1, Invitation 4, User 3, Auth service 19, Auth controller 5, JWT validator 2, refresh integration 10, security integration 15, users/me integration 9 — Mockito + standalone MockMvc + `@SpringBootTest` H2/MockMvc; `@WebMvcTest` không dùng được vì `@EnableJpaAuditing` đòi JPA metamodel trong slice; test cũ không phải sửa)
- ✅ GET `/api/v1/users/me` (`UserController.getMe(@AuthenticationPrincipal Long userId)` → tái dùng `getUserById`, không thêm service/DTO, không sửa `SecurityConfig`/`JwtAuthenticationFilter`): mapping literal `/me` ưu tiên hơn `/{id}` nên không conflict; trả `UserResponse` qua `ApiResponse.success()`, không lộ `passwordHash`
- ✅ Refresh token rotation `POST /api/v1/auth/refresh` (`RefreshRequest`/`RefreshResponse`, entity `RefreshToken` + `RefreshTokenRepository`): login cấp thêm refresh JWT (`type=REFRESH`, jti ngẫu nhiên, hạn 7 ngày qua `JWT_REFRESH_EXPIRATION`); DB chỉ lưu SHA-256 hash + jti (không plaintext); mỗi refresh thu hồi cũ + cấp mới; khóa bi quan `PESSIMISTIC_WRITE` chống reuse đồng thời; sai/hết hạn/sai type/đã thu hồi/INACTIVE đều 401 chung chung
- ✅ Test: 63/63 xanh (thêm integration `AuthSecurityIntegrationTest` TC01-TC15 qua chain thật: public auth+swagger mở, protected 401 khi thiếu/sai/hết-hạn/sai-chữ-ký/méo/lạ/INACTIVE/dùng-refresh, principal đúng userId, path auth lạ không tự public, api-docs có bearerAuth requirement; kèm controller test-only `/api/test/principal` chỉ tồn tại ở src/test), verify sống H2 đủ 5 bước (register 201, login 200, không-token 401, access 200, refresh 401)
- ✅ JWT filter + `SecurityConfig` stateless (`JwtAuthenticationFilter` check ACCESS + user ACTIVE mỗi request, principal là userId; 401/403 JSON theo ApiResponse; Swagger `bearerAuth`; public chỉ POST `/auth/**` + health + swagger/actuator + H2-console-khi-không-phải-postgres; còn lại authenticated — User/Clan/Tree/Member/Invitation giờ yêu cầu đăng nhập, đúng mục tiêu task)
- ✅ Logout `POST /api/v1/auth/logout` (tái dùng `RefreshRequest`, không thêm bảng): verify chữ-ký/type/row/chưa-thu-hồi rồi set `revokedAt` giữ lịch sử, trả 200 `Logged out`; cùng lock bi quan với refresh nên đua logout-refresh đúng 1 bên thắng, sau đó refresh luôn 401
- ✅ Login có `@Transactional` read-write riêng (fix review: trước đó ăn theo `readOnly` của class trong khi `storeRefreshToken` ghi DB)
- ✅ Refresh rotation verify trên **PostgreSQL 16 thật** (container tạm, đã xóa): profile postgres active, register/login/refresh 200 + rotation + reuse 401; bảng `refresh_tokens` đủ UNIQUE(token_hash, jti) + FK users, 2 rows/1 revoked, hash dài 64
- ⚠️ Bảng `refresh_tokens` hiện do `ddl-auto: update` tự tạo — khi viết lại `V1__baseline.sql` nhớ gồm bảng này (không thêm migration lẻ giai đoạn base, theo quyết định đã chốt)
- ✅ Đăng ký public `POST /api/v1/auth/register` (slice `AuthController` → `AuthService` → `AuthServiceImpl`, tái dùng `CreateUserRequest`/`UserService.createUser`): email trim+lowercase chống trùng biến thể, trùng báo 409 chung chung `Email already registered` (không echo địa chỉ), log không ghi PII, response `UserResponse` không chứa passwordHash, HTTP 201 + body status 201 qua `ApiResponse.created()`
- ✅ Đăng nhập `POST /api/v1/auth/login` (`LoginRequest`/`LoginResponse`, `JwtTokenProvider` HS256 + claim `type=ACCESS`, hạn 15p qua `JWT_EXPIRATION`, secret qua `JWT_SECRET` env): email trim+lowercase, `matches()` BCrypt, chỉ `ACTIVE`, sai trả 401 `Invalid email or password`, log không PII/token
- ✅ Gỡ cache: xóa `config/CacheConfig.java`, `@EnableCaching`, mọi `@Cacheable/@CacheEvict` ở 5 impl, dep `starter-cache`, property `spring.cache` — lý do: chưa đo thấy cần, cache cũ không TTL + evict allEntries dễ stale-data
- ✅ Swagger: `springdoc-openapi-starter-webmvc-ui:2.5.0` (tương thích Boot 3.2.x) + `config/OpenApiConfig.java` (title VietLineage API) — UI `/swagger-ui.html`, JSON `/v3/api-docs`; chưa gắn security scheme (chờ JWT)
- ✅ ERD `Untitled Diagram.drawio.xml`: 36 node khớp 36 entity; còn thiếu/sai cạnh (xem VIỆC TIẾP THEO)

## VIỆC TIẾP THEO (ưu tiên từ cao xuống thấp)

1. **Security/JWT/login** — tiền điều kiện mọi API (hiện mọi endpoint public trừ auth; đã xong register + login + refresh-rotation, còn filter xác thực JWT/logout/verify-email — khi làm lấy mẫu ONLEEZ: refresh HttpOnly xoay vòng + blacklist, rate-limit auth, fail-fast prod)
2. **Ổn định schema → viết lại `V1__baseline.sql` khớp cuối cùng → bật lại `flyway.enabled=true` + `ddl-auto:validate`** ở profile postgres (không cộng dồn V2/V3 cho sửa đổi giai đoạn base)
3. **ERD**: bổ sung cạnh thiếu (CCM ×2, `CLAN→CLAN_ROLE`, `CLAN→DONATION`, `USER(invitee)→INVITATION`) + rà 4 cạnh đỏ — chủ dự án tự làm
4. **28 entity backlog** theo giá trị nghiệp vụ: `FamilyRelationship` → `Event/Location` → `ChangeProposal/ChangeReview` → `MediaAlbum/MediaAsset` → `Notification*` → `Subscription*/Donation` → còn lại (`Post*`, `AccessCode/Log`, `Report`, `AuditLog/SecurityLog`, `RestorationRequest`, `DuplicateSuggestion`, `SourceEvidence`, `ModificationHistory`, `ClanCommitteeTerm/Membership`)
5. `@Index` cho FK/cột lọc khi vào vận hành thật; test controller/repo/integration

## LỖI ĐÃ BIẾT / RỦI RO

- ❌ CORS dev permissive (`allowedOriginPatterns="*"`, chờ domain FE)
- ❌ `ErrorResponse` định nghĩa nhưng chưa dùng (handler trả `ApiResponse`)
- ❌ `GET /code/{code}` của invitation chưa từng cache (trước đây chỉ `getById` cache) — không còn liên quan sau khi gỡ cache
- ⚠️ PowerShell 5.1: không dùng `rg`; tham số `mvn -D...` chứa `=` phải bọc quote; `Get-ChildItem` không có `-File` thì dùng cách khác
- ⚠️ Profile postgres chưa verify trên DB thật (mới verify Flyway+validate trên H2 MODE=PostgreSQL)

## QUYẾT ĐỊNH ĐÃ CHỐT

- Tắt tạm Flyway + dùng `update` cả 2 profile trong giai đoạn dựng base (schema còn đổi nhiều, chưa có dữ liệu thật); giữ file `V1__baseline.sql` + dep `flyway-core` trong repo để dùng lại sau
- Không cộng dồn migration cho từng lần sửa giai đoạn base — baseline lại 1 lần khi ổn định
- Không sửa ERD bằng AI — chủ dự án tự bổ sung
- Không code luồng tự-liên kết `invitee` đăng ký sau (mới chỉ `log.warn`)
- Cache: gỡ hết giai đoạn base; khi đo thấy endpoint nào chậm mới thêm lại — và phải có TTL/giới hạn (Caffeine/Redis), không dùng `ConcurrentMapCache` không TTL + evict allEntries như cũ
- Chỉ commit/push khi được yêu cầu rõ

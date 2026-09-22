# BỘ NHỚ DỰ ÁN VIETLINEAGE

> Cập nhật lần cuối: 2026-09-22 (task 9 double-resend fix: resend giữ order OTP→user + re-read OTP sau user-lock rồi mới quyết định cooldown/supersede — loser thấy OTP tươi của winner nên im lặng, đúng 1 mail/1 OTP live; test double-resend đồng thời; H2 mới chạy `mvn clean verify` 199/199 PASS BUILD SUCCESS, JaCoCo overall line 57.5%/branch 43.5% — AuthServiceImpl 96.7%/84.0%; PG16 không chạy được ở đây nên chưa verify; chưa push)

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
- ✅ Test: 199/199 xanh H2 PASS mới chạy ngày 2026-09-22 (`mvn clean verify`, BUILD SUCCESS; 198 cũ + double-resend đồng thời mails==1/1-OTP-live/không-500; JaCoCo overall line 57.5%/branch 43.5%, AuthServiceImpl 96.7%/84.0% — miss còn lại là nhánh defensive)
- ✅ Final review task 9: resend giữ order OTP-rows → user-row giống verify (serialize thay vì deadlock; gate verified/active đọc row tươi, mail thừa sau verify-chốt không còn); single-arg OTP hash giữ nguyên plain-HMAC nên reset OTP phát hành trước nâng cấp vẫn verify được (domain separation chỉ cho flow mới); legacy chứng minh bằng native INSERT bỏ cột → DDL default true + login OK (PG cùng cú pháp nhưng chưa chạy thật)
- ✅ Refresh-token family + reuse detection (task 8.1): mỗi login 1 `family_id` UUID, rotation kế thừa family + link `replaced_by_token_hash`; reuse token đã rotate → revoke toàn family + 401 (kill COMMIT nhờ `noRollbackFor`, tiền lệ như verify-OTP); token revoke không-successor (logout/change/reset/kill) reuse → 401 thường, không kill; chữ ký sai/hash lạ/hết hạn/user lạ/INACTIVE → 401, không chạm DB family
- ✅ Chính sách concurrent refresh STRICT + single-flight FE: đua cùng token → đúng 1 successor, loser 401 và kill family (kể cả retry легит — fail-safe về phía bắt login lại, không bao giờ fork nhánh thứ hai); TC13 chốt `unrevoked==0` cuối race; không grace period
- ✅ Lock order: refresh user → token row → family rows (không lock, serialize nhờ user lock; không flow nào khác khóa family rows nên vô cycle); login/change/reset giữ nguyên; logout chỉ token row. Mọi `@Lock(PESSIMISTIC_WRITE)` đều là database locking (`SELECT ... FOR UPDATE`), không phải JVM-local — cùng user-row lock serialize được các request ngay cả khi nhiều instance chung một PostgreSQL; ngược lại limiter global và `SmtpOutageGuard` là in-memory theo từng JVM, chưa chia sẻ giữa instances
- ⚠️ PG16 CHƯA verify task 8.1 (Docker pipe missing, không dùng kết quả cũ); baseline `V1__baseline.sql` khi viết lại phải gồm thêm `family_id NOT NULL` + `replaced_by_token_hash NULL` trên `refresh_tokens`
- ✅ Quên/đặt lại mật khẩu bằng OTP Gmail (`POST /auth/forgot-password|verify-reset-otp|reset-password`, public tường minh — không wildcard): OTP 6 số `SecureRandom` hạn 5p + cooldown 60s + tối đa 5/h + khóa sau 5 lần sai, resetToken 32B hạn 10p dùng 1 lần; OTP lưu HMAC-SHA256 với OTP_PEPPER, reset/refresh token lưu SHA-256; email gửi multipart có CẢ plain-text và HTML, cả 2 phần đều chứa mã OTP + hạn 5 phút (không log OTP/PII); sai OTP/token → 400, INACTIVE → 401, spam → 429, SMTP lỗi → 503 + rollback OTP
- ✅ Email verification Task 9: `User.emailVerified` (DDL default true cho row cũ, `false` tường minh khi register) + `EmailVerificationOtp` (bảng riêng, HMAC domain `EMAIL_VERIFY`, không share quota/row với reset) + `POST /auth/verify-email` + `POST /auth/resend-verification-otp` (public tường minh; silent-200 + cooldown 60s + 5/h + limiter global riêng + outage-guard chung) + login gate 403 `Email verification required` SAU matches (sai pass vẫn 401 chung, không family/token trước gate); verify khóa OTP-row rồi user-row, `noRollbackFor` cho attempts, không kích hoạt lại INACTIVE; template Gmail VI (HTML+plain đều có OTP + 5 phút); UserResponse KHÔNG lộ field mới
- ✅ PG16 CHƯA verify task 8.1 lẫn task 9 ở môi trường này (Docker pipe missing từ 2026-09-21) — không dùng kết quả cũ làm kết quả mới
- ✅ Bài học lock mới: verify-OTP đổi `attempts` rồi throw `BadRequestException` sẽ rollback luôn counter → dùng `@Transactional(noRollbackFor=BadRequestException.class)`; locked finder `@Lock` gọi ngoài TX sẽ nổ `TransactionRequiredException` → repo có thêm bản unlocked cho test/maintenance
- ✅ Rà stale-entity cho verify-OTP (đối chiếu bài học Task 7): scalar `findIdByEmail` bằng `@Query("select u.id ...")` — ngoại lệ có chủ ý khỏi convention derived-only vì derived/projection đều nạp entity; id scalar → locked OTP row (first touch) → sau mã đúng mới khóa user row bằng `findByIdAndStatus` rồi check ACTIVE trên row tươi; không còn `entityManager.clear()` trong code
- ✅ Verify **PostgreSQL 16 thật** (container tạm, đã xóa): 28/28 (change-password 17 + rollback 1 + refresh 10, gồm tc15 refresh-vs-CP và tc17 login-vs-CP); bảng `refresh_tokens` đủ UNIQUE(token_hash, jti) + FK users, 99 rows/50 revoked sau run
- ✅ Đổi mật khẩu `PUT /api/v1/users/me/password` (`UserController` → `AuthService.changePassword`, `ChangePasswordRequest` + `PasswordPolicy` dùng chung với `CreateUserRequest`): verify `matches()` + cấm trùng + `encode()` mới, thu hồi mọi refresh chưa revoked (giữ lịch sử, `saveAll`), cùng 1 transaction; sai current → 401 `Invalid current password`, trùng → 400; access cũ stateless còn hiệu lực đến hết 15p (không blacklist theo task)
- ✅ Chống race change-password vs refresh/login bằng khóa `PESSIMISTIC_WRITE` dòng user (derived + `@Lock`, không `@Query`): login dùng `existsByEmail` + `findByEmailAndStatus` (locked FIRST touch — entity đọc trước bằng `findByEmail` sẽ làm query lock sau trả về instance stale trong persistence context dù row lock vẫn block đúng; bài học đã trả giá bằng tc17 flaws=10), refresh dùng `findByIdAndStatus` theo `sub` + check sở hữu sub==row; cả 3 cùng thứ tự user→token nên serialize, không deadlock (logout chỉ khóa token nên ngoài chu trình); regression qua TC15/TC17 + suite refresh/logout cũ vẫn xanh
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

1. **Security/JWT/login** — tiền điều kiện mọi API (đã xong register + login + refresh-rotation + filter + logout + users/me + change-password; còn verify-email — khi làm lấy mẫu ONLEEZ: refresh HttpOnly xoay vòng + blacklist, rate-limit auth, fail-fast prod)
2. **Ổn định schema → viết lại `V1__baseline.sql` khớp cuối cùng → bật lại `flyway.enabled=true` + `ddl-auto:validate`** ở profile postgres (không cộng dồn V2/V3 cho sửa đổi giai đoạn base)
3. **ERD**: bổ sung cạnh thiếu (CCM ×2, `CLAN→CLAN_ROLE`, `CLAN→DONATION`, `USER(invitee)→INVITATION`) + rà 4 cạnh đỏ — chủ dự án tự làm
4. **28 entity backlog** theo giá trị nghiệp vụ: `FamilyRelationship` → `Event/Location` → `ChangeProposal/ChangeReview` → `MediaAlbum/MediaAsset` → `Notification*` → `Subscription*/Donation` → còn lại (`Post*`, `AccessCode/Log`, `Report`, `AuditLog/SecurityLog`, `RestorationRequest`, `DuplicateSuggestion`, `SourceEvidence`, `ModificationHistory`, `ClanCommitteeTerm/Membership`)
5. `@Index` cho FK/cột lọc khi vào vận hành thật; test controller/repo/integration
6. **Production hardening (backlog Task 8 — KHÔNG làm trong base)**: gửi mail bất đồng bộ/outbox để forgot-password trả đồng nhất + không lộ thời gian (async send + cùng response shape/delay cho mọi địa chỉ); rate-limit dùng store chia sẻ (Redis) khi chạy nhiều instance (limiter hiện in-memory theo từng JVM)

## LỖI ĐÃ BIẾT / RỦI RO

- ❌ CORS dev permissive (`allowedOriginPatterns="*"`, chờ domain FE)
- ❌ `ErrorResponse` định nghĩa nhưng chưa dùng (handler trả `ApiResponse`)
- ❌ `GET /code/{code}` của invitation chưa từng cache (trước đây chỉ `getById` cache) — không còn liên quan sau khi gỡ cache
- ⚠️ PowerShell 5.1: không dùng `rg`; tham số `mvn -D...` chứa `=` phải bọc quote; `Get-ChildItem` không có `-File` thì dùng cách khác
- ⚠️ Profile postgres chưa verify trên DB thật (mới verify Flyway+validate trên H2 MODE=PostgreSQL)
- ⚠️ Sau change-password, access token cũ còn hiệu lực đến hết hạn 15p (stateless, không blacklist — FE phải xóa token + về Login)
- ⚠️ Bảng `password_reset_otps` + `password_reset_tokens` hiện do `ddl-auto: update` tự tạo — khi viết lại `V1__baseline.sql` nhớ gồm cả 2 bảng này (cùng `refresh_tokens`, không thêm migration lẻ giai đoạn base)
- ⚠️ Forgot-password double-send đồng thời có race tương tự resend (cooldown tính trên snapshot cũ → 2 mail/2 OTP live) — backlog riêng, KHÔNG sửa trong Task 9; muốn bịt phải redesign forgot theo pattern resend (locked re-read sau user lock), nhưng forgot hiện nạp entity trước (bẫy stale) và chưa khóa user nên không thể copy-paste
- ⚠️ Chạy test profile postgres cần 3 thứ (rút ra từ lần verify PG16): container postgres:16 (`POSTGRES_PASSWORD=password`, `POSTGRES_DB=vietlineage`, port 5432) + `JWT_SECRET` env khác default (fail-fast bởi `JwtSecurityValidator`) + `-Duser.timezone=UTC` (JVM Windows gửi `Asia/Saigon`, PG16 từ chối)
- ⚠️ Chống enumeration forgot-password (follow-up) — GIẢM nhưng CHƯA HẾT (ghi nhận đúng ở final review): limit theo email (cooldown 60s, 5 mail/giờ) im lặng 200 + không gửi mail; 429 duy nhất từ limiter global 60/phút (in-memory, email-độc lập); outage-flag `SmtpOutageGuard` 5p CHỈ làm đồng nhất các request SAU ĐÓ trong cửa sổ (503 trước mọi lookup); verify gộp mọi lỗi thành 1 message 400; OTP dùng HMAC-SHA256 pepper (`OTP_PEPPER`, fail-fast ở profile postgres như JWT)
- ⚠️ Enumeration CÒN DƯ ở forgot-password (không tuyên bố đã xử lý tuyệt đối): (a) request ĐẦU TIÊN gây SMTP failure vẫn phân biệt được — email ĐÃ đăng ký (gửi mail nổ → 503) vs email LẠ (→ 200 generic), guard chỉ đồng nhất các request sau trong 5 phút; (b) timing side-channel còn nguyên — nhánh đã đăng ký đi qua HMAC + ghi DB + SMTP (chậm hơn hẳn) vs nhánh lạ/cooldown/over-cap trả về ngay → đo latency là phân biệt được. Xử lý triệt để để backlog production hardening (async/outbox + response shaping), KHÔNG làm trong Task 8
- ⚠️ verify/reset trả 400-vs-401 theo nhánh (INACTIVE 401) nhưng nhánh 401 không tới được nếu không có OTP/token thật — không khai thác được
- ⚠️ Deploy prod cần 3 env mới ngoài JWT_SECRET: `MAIL_USERNAME` + `MAIL_PASSWORD` (App Password) + `OTP_PEPPER` (ngẫu nhiên dài, fail-fast nếu thiếu ở profile postgres)

## QUYẾT ĐỊNH ĐÃ CHỐT

- Tắt tạm Flyway + dùng `update` cả 2 profile trong giai đoạn dựng base (schema còn đổi nhiều, chưa có dữ liệu thật); giữ file `V1__baseline.sql` + dep `flyway-core` trong repo để dùng lại sau
- Không cộng dồn migration cho từng lần sửa giai đoạn base — baseline lại 1 lần khi ổn định
- Không sửa ERD bằng AI — chủ dự án tự bổ sung
- Không code luồng tự-liên kết `invitee` đăng ký sau (mới chỉ `log.warn`)
- Cache: gỡ hết giai đoạn base; khi đo thấy endpoint nào chậm mới thêm lại — và phải có TTL/giới hạn (Caffeine/Redis), không dùng `ConcurrentMapCache` không TTL + evict allEntries như cũ
- verify-OTP khóa OTP row trước, rồi SAU mã đúng mới khóa dòng user để check ACTIVE trên row tươi (thứ tự OTP-table → user-row không thể cycle vì không flow nào khác chạm bảng OTP; resetPassword kiểm lại ACTIVE dưới user lock); cấm trùng mật khẩu trong reset đặt TRƯỚC mọi mutation nên token không bị consume và refresh không bị revoke khi thất bại
- Chỉ commit/push khi được yêu cầu rõ

# BỘ NHỚ DỰ ÁN VIETLINEAGE

> Cập nhật lần cuối: 2026-10-01 — CLAN-MEM-01A: bootstrap MEMBER và chuyển API thêm thành viên sang request body; H2 383/383 PASS.
>
> - CLAN-MEM-01A: tạo clan sinh vai trò LEADER + MEMBER, chủ clan giữ membership ACTIVE/LEADER. `POST /api/v1/clans/{id}/members` nhận `userId` bắt buộc và `roleId` tùy chọn; chỉ persisted owner được thêm, mặc định MEMBER, role chỉ thuộc clan đó, thiếu default role thì fail closed. Focused tests 39/39 PASS; `mvn -q clean install "-Duser.timezone=UTC"` H2 383/383 PASS. Không đổi FamilyMember/FamilyTree/Invitation/schema; chưa verify PG16 cho phần này.
>
> Lịch sử AUTH-01 và Storage/S3/R2 khi merge main vào nhánh AUTH-01:
>
> - Triển khai tính năng cấp Presigned URL upload ảnh trực tiếp lên Cloudflare R2 / AWS S3 qua S3-compatible API:
>   AWS SDK Java v2 (`software.amazon.awssdk:s3:2.25.16`), `S3Presigner` ký PUT URL có thời hạn (mặc định 10 phút);
>   `POST /api/v1/storage/presigned-upload-url` (JWT-protected); kiểm tra MIME type ảnh allowlist
>   (`image/jpeg`, `image/png`, `image/webp`, `image/gif`), loại bỏ file nguy hại / SVG;
>   sinh UUID object key ngẫu nhiên dạng `{folderPrefix}/{userId}/{yyyy-MM}/{uuid}.{ext}` chống path traversal và ghi đè;
>   giới hạn kích thước theo `UploadTargetType` (Avatar: 5MB, Media: 20MB, Document: 25MB);
>   fallback 503 khi chưa cấu hình credentials storage; hỗ trợ custom domain CDN cho `publicUrl`.
> - Test mới: **13/13 PASS** (`StorageServiceTest` 7/7, `StorageControllerSecurityIntegrationTest` 6/6).
> - Toàn bộ test suite H2: `mvn test "-Duser.timezone=UTC"` — **366/366 PASS, BUILD SUCCESS** (353 cũ + 13 mới). Không commit/push.
>
> - AUTH-01: `GET /api/v1/users/{id}` now compares the path ID with the JWT-filter
>   principal in `UserController`; self and `/me` remain 200, cross-user reads are
>   403 without target PII. `getUserById` remains a generic internal service lookup,
>   preserving its `/me` and internal-service safety. `GET /api/v1/users` previously
>   returned PII-bearing `UserResponse` records to every authenticated user, so it now
>   fails closed with 403 pending a deliberately designed admin/public-profile contract.
>   `Auth01UserPrivacyIntegrationTest` covers self/cross/no-JWT/invalid-JWT read,
>   PATCH `/me`, PUT/DELETE regression, and list PII denial through the real filter
>   chain. H2 `mvn clean verify "-Duser.timezone=UTC"`: **362/362 PASS, BUILD SUCCESS**.
>   PG16 Auth-01 focused run was attempted with the `postgres` profile and dedicated
>   `vietlineage_test`; its Surefire JVM ended during Spring context startup before a
>   JDBC session or test result, so **PG16 AUTH-01 NOT TESTED** (no compatibility change
>   made; retry required).
>
> - Prior Task 12C FINAL (Dashboard VERIFIED, chuẩn bị commit):
> - Áp dụng ZIP `VietLineage_Task12C_Goong_FullCode_Patch` (snapshot `bf2ca8d` +
>   tree sạch khớp; đọc README + toàn bộ 10 file mới; 11 đích đều chưa tồn tại —
>   không xung đột, không ghi đè, không STOP): 7 main
>   (`GoongRestClientConfig` timeout 3s/5s, `GoongMapsController`
>   `/api/v1/maps/*`, `GoongMapsService`/`GoongMapsServiceImpl` host cố định
>   `rsapi.goong.io`, key server-side, lỗi sanitize 503, `GoongRateLimiter`
>   in-JVM 20/user + 100/global, 2 response DTO allowlist) + 3 test
>   (impl 10 TC mock upstream, controller 6 TC chain thật + mock Goong, limiter
>   1 TC) + `docs/task12c/README_REVIEW_AND_TEST.md`. Không sửa `.env`/yml/
>   `SecurityConfig`/JWT-OTP-Google/Location-Clan-Invitation/pom/V1/PG16/Flyway.
> - `mvn clean verify "-Duser.timezone=UTC"` (H2) — **353/353 PASS, BUILD SUCCESS**
>   (336 cũ + 17 mới: impl 10/10, controller 6/6, limiter 1/1; upstream mock
>   hoàn toàn, key dummy, không gọi Goong thật, không trừ quota; flaky OTP `099`
>   không nổ). Không commit/push.

> - PG16 12C: **6/6 PASS, BUILD SUCCESS** (thực thi 2026-09-23 sau duyệt:
>   `GoongMapsControllerTest` trên PG16 thật, profile `postgres` +
>   `ddl-auto=validate`; Goong mock).
> - Task 12C **LIVE VERIFIED** (thực thi 2026-09-23, key do chủ dự án cấu hình
>   trong `.env`, AI chỉ kiểm tra tồn tại TRUE/FALSE và nạp RAM — không in/không
>   lưu key/JWT/URI): temp test `GoongLiveSmokeTempTest` (đã xóa sau chạy) qua
>   JWT + controller/service thật trên PG test DB, đúng 4 request Goong thật:
>   A autocomplete "Nhà thờ Đức Bà" 200/5 gợi ý (placeId thật),
>   B detail 200 + tọa độ HCMC hợp lệ, C geocode Chợ Bến Thành 200/1 kết quả,
>   D reverse-geocode 10.7798,106.6991 200/5 kết quả. Không retry/stress,
>   không quota hàng loạt. DB: +1 user test (không xóa); không SQL/schema đổi.
> - Task 12C **DASHBOARD VERIFIED** (chủ dự án xác nhận): Goong Dashboard ghi nhận
>   **12 request API V2** (Autocomplete 3, Place Detail 3, Forward Geocode 3,
>   Reverse Geocode 3) = 4 live smoke (AI) + 4 curl E2E (AI, backend IntelliJ) +
>   4 Postman thủ công (chủ dự án). Khớp số lượng hai phía; "0 request" trước đó
>   là trễ thống kê/lọc dashboard. Curl E2E 6/6 qua `curl.exe` đo status thật
>   (TC01-04 200 + dữ liệu, TC05 401, TC06 400; đúng 4 request Goong).
> - Lịch sử giữ nguyên: H2 12B.1 **329/329**, PG16 12B.1 schema VERIFIED (backup
>   dump 142987 bytes, 379 TOC, COMMIT sạch, owner_id bigint NULL,
>   trusted_issuance boolean NOT NULL default false, fk_clans_owner +
>   idx_clans_owner) + smoke **21/21 PASS** (chi tiết ở bullet 12B.1 bên dưới).
> - Theo Task 11 prompt: manual Google token thật đã xác nhận qua user id=21
>   (không lưu token/PII).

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

- ✅ **Presigned URL Upload Cloudflare R2 / AWS S3 (2026-09-29, H2 366/366 PASS)**: `POST /api/v1/storage/presigned-upload-url` (JWT-protected), AWS SDK v2 (`software.amazon.awssdk:s3:2.25.16`), hỗ trợ `endpointOverride` cho Cloudflare R2 / S3 / MinIO; `S3Presigner` ký PUT URL có thời hạn (mặc định 10 phút); kiểm tra MIME type allowlist (`image/jpeg`, `image/png`, `image/webp`, `image/gif`), loại bỏ file nguy hại / SVG; sinh UUID object key ngẫu nhiên dạng `{folderPrefix}/{userId}/{yyyy-MM}/{uuid}.{ext}` chống path traversal và ghi đè; giới hạn dung lượng theo `UploadTargetType` (`USER_AVATAR`/`CLAN_AVATAR` 5MB, `MEDIA_ASSET` 20MB, `DOCUMENT_EVIDENCE` 25MB); fallback 503 khi chưa cấu hình credentials; `publicUrl` linh hoạt theo custom domain CDN; Test: 13/13 mới (service 7/7, controller security integration 6/6), toàn bộ test suite H2 `mvn test "-Duser.timezone=UTC"` **366/366 PASS BUILD SUCCESS**. Không commit/push.

- ✅ **Task 12C curl HTTP E2E VERIFIED (2026-09-23, 6/6 qua backend IntelliJ standalone)**: user chạy backend bằng IntelliJ (AI KHÔNG tự chạy mvn/kill/chiếm port; tiến trình mvn của AI đã chết, port 8080 của IntelliJ). Login bằng tài khoản test có sẵn trên PG (BCrypt + verified + pwd-changed, pass convention repo; token chỉ trong RAM, không in). `curl.exe` đo status thật qua `-w`: TC01 autocomplete 200/5 gợi ý + placeId thật, TC02 detail 200 + tọa độ HCMC (placeId nối từ TC01), TC03 geocode 200/1, TC04 reverse 200/5, TC05 thiếu JWT 401 (không gọi Goong), TC06 lat=999 → 400 (không gọi Goong). Đúng 4 request Goong thật, không ghi DB (toàn GET), không sửa code/config. **Dashboard VERIFIED**: 12 request API V2 (3/3/3/3) = 4 live smoke + 4 curl E2E + 4 Postman thủ công.

- ✅ **Task 12C Goong REST proxy (2026-09-23, H2 353/353, additive-only)**: `GET /api/v1/maps/*` (autocomplete/detail/geocode/reverse-geocode) qua JWT chain cũ, key `GOONG_REST_API_KEY` server-side (thiếu → 503, không gọi upstream); host cố định `rsapi.goong.io` (chống SSRF), timeout 3s/5s, lỗi sanitize 503 (không lộ key/URI/body), `placeId` query-param (chứa `/=`), rate limit in-JVM 20/user + 100/global → 429, allowlist DTO, `ZERO_RESULTS` → `[]`, không ghi DB/không cascade locations. H2 **353/353 PASS** (impl 10/10 mock upstream, controller 6/6, limiter 1/1). PG16 12C 6/6 + live Goong call **LIVE VERIFIED** (2026-09-23, 4 request thật — xem header).

- ✅ **Task 12B.2 Location CRUD hoàn chỉnh (2026-09-23, H2 336/336)**: owner `owner_id` = manager/write/PRIVATE duy nhất (không theo role); ACTIVE member của clan có owner = PUBLIC + MEMBERS_ONLY; legacy null-owner/banned/stranger PUBLIC-only; owner-only POST/PATCH/DELETE (201/200/204); DELETE khi Event tham chiếu → 409 `LOCATION_IN_USE` (check + catch race, giữ Event); PATCH atomic sau merge; allowlist + coords/enum 400. H2 **336/336 PASS BUILD SUCCESS** (location security 16/16). PG16 12B.2 **28/28 PASS** (2026-09-23, có duyệt).

- ✅ **Task 12B.1 Clan Authorization (2026-09-23, H2 329/329 + PG16 21/21) — lịch sử, CRUD hoàn thành ở 12B.2 (bullet trên)**: `clans.owner_id` nullable + `invitations.trusted_issuance` default false (server-set; legacy NULL/false → fail-closed, không backfill từ role); `ClanAuthorization` đọc principal server-side; createClan bootstrap owner+LEADER+membership 1 TX; update/addMember/assignRole/createRole/getMembers/getRoles/getInvitationsByClan/createInvitation = owner-only; accept/decline = lock row + trusted + inviter==owner + đúng JWT/email (email-only bind sau check); viewer = owner/addressee; owner DELETE = 409. [Tại thời điểm 12B.1: Location GET PUBLIC-only, writes fail-closed — đã mở ở 12B.2, xem bullet trên.] H2 **329/329 PASS BUILD SUCCESS**. PG16: schema VERIFIED (upgrade thủ công của Phong + Hibernate validate PASS) và functional smoke **21/21 PASS** (audit 12/12 + location 9/9 trên PG16 thật, xem header). FamilyTree/FamilyMember CRUD vẫn mở — backlog.
- ✅ **Task 12B security review patch — READ PUBLIC-ONLY / WRITE BLOCKED (2026-09-23, H2 324/324)**: xem bullet lịch sử — ZIP review siết GET về PUBLIC-only; POST/PATCH/DELETE fail-closed; `LocationSecurityIntegrationTest` 9/9, repo visibility 4/4. review chỉ ra matrix đọc cũ vẫn thủng (role forge được → PRIVATE đọc lén; self-join → MEMBERS_ONLY). GET list/detail siết PUBLIC-only cho mọi caller (1 predicate SQL, MEMBERS_ONLY/PRIVATE → 404 kể cả LEADER/tự leo thang — có TC leo thang thật rồi đọc vẫn 404); writes tiếp tục fail-closed; không đụng Clan/Invitation/`.env`/yml/`SecurityConfig`/SQL 12A. H2 **324/324 PASS BUILD SUCCESS** (9 location security + 4 repo visibility + 6 audit giữ lỗ hổng đã biết). Mở lại matrix đầy đủ + writes chỉ sau follow-up gate (`SECURITY_REVIEW_PATCH.md`).
- ✅ **Task 12B audit + hướng B ban đầu (2026-09-23, đã bị review siết lại)**: audit thực thi 6/6 (`ClanPrivilegeEscalationAuditTest`) chứng minh JWT bất kỳ leo thang LEADER qua Clan/Invitation APIs mở → không có trusted manager → hướng B. `GET /api/v1/clans/{clanId}/locations` + `/{id}` lọc visibility trong SQL (stranger/banned=PUBLIC; member=+MEMBERS_ONLY; ACTIVE LEADER/CO_LEADER=all; cross-clan/không quyền=404); POST/PATCH/DELETE fail-closed 403 (401 khi thiếu token), validate-trước-403 nên 400 vẫn phủ validation; DTO allowlist JsonNode (bean binding bỏ qua unknown fields); không đụng file cũ nào, không đổi SecurityConfig (guest chưa mở). H2 `mvn clean verify "-Duser.timezone=UTC"` **322/322 PASS BUILD SUCCESS** (305 cũ + 17 mới). Rủi ro tồn dư đã ghi công khai: PRIVATE đọc được phụ thuộc role integrity đang thủng; mở writes = vá đường tự cấp quyền + thay `requireTrustedManager`. [ĐÃ SUPERSEDE bởi review patch cùng ngày: matrix đọc member/manager đã gỡ, hiện tại PUBLIC-only cho mọi caller — xem bullet trên.]
- ✅ **Task 12A Ancestral Location Database & Model (2026-09-23)**: `Location` + `locationType` (default OTHER) + `visibility` (default MEMBERS_ONLY, không public legacy); FK `Clan.locations`/`Event.location` giữ nguyên; `V1__baseline.sql` khối `locations` + `idx_locations_clan_type`; SQL upgrade PG16 thủ công trong `docs/task12a/` đã VERIFIED gián tiếp qua smoke 12B.1 (persist + đọc lọc đúng trên PG16) — không cần chạy lại, không cần 6 output nữa. H2 `mvn clean verify "-Duser.timezone=UTC"` **305/305 PASS BUILD SUCCESS** lần 2 (`AncestralLocationModelTest` 5/5). Không endpoint/controller/service mới — access control + Goong để Task 12B/12C.
- ✅ **Task 11 My Profile Management (2026-09-22)**: `PATCH /api/v1/users/me` (Bearer access, allowlist `fullName`/`avatarUrl`; `{}`/non-object/unknown/sensitive → 400 atomic; `fullName` trim 2-100, null → 400; `avatarUrl` http(s) absolute ≤255, null/blank → clear); lock `findByIdAndStatus` ACTIVE else 401; `UserResponse` + `emailVerified`, không lộ `passwordHash`/`googleSubject`/`verifiedPhone`; `PUT /{id}` giữ owner-only + thống nhất validate (avatar 255); Google re-login không ghi đè profile tự sửa; H2 `mvn clean verify "-Duser.timezone=UTC"` **300/300 PASS BUILD SUCCESS** (`MyProfileIntegrationTest` 17/17 + `MyProfileServiceTest` 5/5). PG16 Task 11 CHƯA verify.
- ✅ **Google Login Task (Google ID Token → VietLineage JWT)**: `POST /api/v1/auth/google`; verify Google ID token qua `GoogleIdTokenVerifierPort` (adapter: `google-api-client-gson:2.9.0`); không auto-link email trùng → 409; Google-only user nhận BCrypt hash 32-byte ngẫu nhiên; `googleSubject` nullable unique (`uk_users_google_subject`) trên bảng `users`; `GOOGLE_CLIENT_ID` rỗng → 503; `emailVerified=true` tự động; `phoneVerified=false`; `GoogleAccountProvisioningService` dùng `REQUIRES_NEW` để rollback insert thất bại mà không poison outer TX; `AuthServiceImpl.googleLogin` retry by subject sau `DataIntegrityViolationException`; `SecurityConfig` permit `/api/v1/auth/google`; H2 `mvn clean verify "-Duser.timezone=UTC"` **278/278 PASS BUILD SUCCESS** (2026-09-22). PG16 schema: `ddl-auto:update` sẽ ADD COLUMN `google_subject` + unique constraint — chưa verify thủ công trên container 15433 (container có thể đã down). Manual Google token thật: PENDING.
- ✅ **Phone verification Task 9.2 + 9.2.1 final security/db/region checks**: `User.phoneVerified` + cột riêng `verified_phone` với named DB unique constraint `uk_users_verified_phone` (H2 integration test xác nhận constraint tồn tại và DB tự chặn 2 user cùng non-null verifiedPhone khi bypass Java precheck); generic profile update nếu gửi `phone` trả 400 hướng về OTP workflow; `DELETE /api/v1/users/{id}` owner-only như `PUT` (user khác 403, target vẫn ACTIVE; self-delete 204 và INACTIVE); `PhoneNormalizer` chỉ nhận số Việt Nam country code 84 sau khi parse/validate (`0912345678`/`+84912345678` → `+84912345678`, valid non-Vietnam như `+1`/`+44` trả 400 trước Twilio); `PhoneVerificationRequest` có UUID `request_id` + `status` (`RESERVED`/`SENT`/`FAILED`; verify chỉ chấp nhận `SENT`) + nullable `pendingPhone` giữ quota sau verify; Phase A reserve/quota COMMIT → Phase B gọi Twilio ngoài TX → Phase C finalize ngắn chỉ khi `request_id` còn khớp; `commitVerification` dịch unique violation theo constraint name/SQLSTATE hỗ trợ, không đổi lỗi DB khác thành 409; H2 `mvn clean verify "-Duser.timezone=UTC"` 265/265 PASS BUILD SUCCESS
- ✅ **Task 9.2 PostgreSQL 16 VERIFIED** (2026-09-22): Docker container `vietlineage-pg16-test` image `postgres:16` UP port 15433 → `jdbc:postgresql://localhost:15433/vietlineage_test` user `vl_test`, volume `vietlineage_pg16_task92_data`; `PhoneVerificationSecurityIntegrationTest` **10/10 PASS** (unauthenticated 401, invalid token 401, authenticated send/verify success, cross-user 403, phone-field-update 400, non-Vietnam number 400 before Twilio, self-delete 204, cross-delete 403) + `PhoneVerificationTransactionIntegrationTest` **8/8 PASS** (SENT state commit, FAILED state commit + quota preservation, FAILED→verify rejected, stale requestId protection, concurrent same-phone 409 loser + one owner, hourly quota blocks after cap, named constraint `uk_users_verified_phone` in DB, DB rejects duplicate verifiedPhone bypassing Java precheck); TwilioVerifyClient mocked — không gửi SMS thật; không thay đổi code
- ✅ 5 vertical slice: **User** (`/api/v1/users`), **Clan + ClanRole + ClanMembership** (`/api/v1/clans`, gồm `POST /{id}/members` với body, `PUT .../role`, `GET/POST /{id}/roles`), **FamilyTree** (`/api/v1/family-trees`), **FamilyMember** (`/api/v1/family-members`, validate `dateOfDeath ≥ dateOfBirth`), **Invitation** (`/api/v1/invitations`, code 12 ký tự, hết hạn 7 ngày, hỗ trợ `inviteeId`)
- ✅ Password hash BCrypt (`spring-security-crypto`, bean ở `config/PasswordEncoderConfig`, hash trong `UserServiceImpl.createUser` — mapper KHÔNG đụng `passwordHash`)
- ✅ `acceptInvitation` tự tạo `ClanMembership (ACTIVE, joinedAt=now)` khi có `invitee`; chưa có `invitee` (chỉ email) thì `log.warn`, không tạo (chờ luồng liên kết sau — chưa code)
- ✅ Bảng `subscription_orders` (số nhiều, V1 baseline đã đúng tên từ đầu); 17 enum đã tách sang `entity/enums/`
- ✅ Test: 213/213 xanh H2 PASS mới chạy ngày 2026-09-22 (`mvn clean verify`, BUILD SUCCESS; 199 cũ + 14 forgot-concurrency TC01-TC14: double-forgot 1-mail/1-OTP-live, khác-email không ảnh hưởng, cooldown/cap im lặng, forgot-vs-verify đúng-không-deadlock/sai-giữ-attempts, OTP cũ không sống lại, SMTP-rollback giữ OTP cũ, unknown/inactive generic, global-limit, full-reset, refresh-family; JaCoCo overall line 57.1%/branch 44.0%, AuthServiceImpl 96.4%/84.5% — miss còn lại là nhánh defensive)
- ✅ Final review task 9: resend giữ order OTP-rows → user-row giống verify (serialize thay vì deadlock; gate verified/active đọc row tươi, mail thừa sau verify-chốt không còn); single-arg OTP hash giữ nguyên plain-HMAC nên reset OTP phát hành trước nâng cấp vẫn verify được (domain separation chỉ cho flow mới); legacy chứng minh bằng native INSERT bỏ cột → DDL default true + login OK (PG cùng cú pháp nhưng chưa chạy thật)
- ✅ Refresh-token family + reuse detection (task 8.1): mỗi login 1 `family_id` UUID, rotation kế thừa family + link `replaced_by_token_hash`; reuse token đã rotate → revoke toàn family + 401 (kill COMMIT nhờ `noRollbackFor`, tiền lệ như verify-OTP); token revoke không-successor (logout/change/reset/kill) reuse → 401 thường, không kill; chữ ký sai/hash lạ/hết hạn/user lạ/INACTIVE → 401, không chạm DB family
- ✅ Chính sách concurrent refresh STRICT + single-flight FE: đua cùng token → đúng 1 successor, loser 401 và kill family (kể cả retry легит — fail-safe về phía bắt login lại, không bao giờ fork nhánh thứ hai); TC13 chốt `unrevoked==0` cuối race; không grace period
- ✅ Lock order: refresh user → token row → family rows (không lock, serialize nhờ user lock; không flow nào khác khóa family rows nên vô cycle); login/change/reset giữ nguyên; logout chỉ token row. Mọi `@Lock(PESSIMISTIC_WRITE)` đều là database locking (`SELECT ... FOR UPDATE`), không phải JVM-local — cùng user-row lock serialize được các request ngay cả khi nhiều instance chung một PostgreSQL; ngược lại limiter global và `SmtpOutageGuard` là in-memory theo từng JVM, chưa chia sẻ giữa instances
- ⚠️ PG16 CHƯA verify task 8.1 (Docker pipe missing, không dùng kết quả cũ); baseline `V1__baseline.sql` khi viết lại phải gồm thêm `family_id NOT NULL` + `replaced_by_token_hash NULL` trên `refresh_tokens`
- ✅ Quên/đặt lại mật khẩu bằng OTP Gmail (`POST /auth/forgot-password|verify-reset-otp|reset-password`, public tường minh — không wildcard): OTP 6 số `SecureRandom` hạn 5p + cooldown 60s + tối đa 5/h + khóa sau 5 lần sai, resetToken 32B hạn 10p dùng 1 lần; OTP lưu HMAC-SHA256 với OTP_PEPPER, reset/refresh token lưu SHA-256; email gửi multipart có CẢ plain-text và HTML, cả 2 phần đều chứa mã OTP + hạn 5 phút (không log OTP/PII); sai OTP/token → 400, INACTIVE → 401, spam → 429, SMTP lỗi → 503 + rollback OTP
- ✅ Forgot-password concurrency hardening Task 9.1: forgot viết lại theo pattern resend — scalar `findIdByEmail` (không nạp entity) → `lockUnusedIds` ID-only `SELECT id … FOR UPDATE` (giữ order OTP→user như verify, không nạp entity nên re-read sau user-lock luôn tươi) → `findByIdAndStatus` khóa user-row (điểm serialize, kể cả khi chưa có OTP row) → đọc lại `findFirst…OrderByIdDesc` + `count…After` sau lock để quyết định cooldown/cap (loser thấy OTP của winner nên im lặng) → `supersedeUnused` bulk `UPDATE … SET usedAt` chỉ chạm usedAt (giữ attempts của verify-sai đồng thời) → tạo OTP mới → SMTP trong TX (lỗi rollback như cũ); lock order cuối: forgot OTP→user == verify OTP→user, không chạm bảng token nên vô cycle với login/refresh/change/reset/logout
- ✅ Email verification Task 9: `User.emailVerified` (DDL default true cho row cũ, `false` tường minh khi register) + `EmailVerificationOtp` (bảng riêng, HMAC domain `EMAIL_VERIFY`, không share quota/row với reset) + `POST /auth/verify-email` + `POST /auth/resend-verification-otp` (public tường minh; silent-200 + cooldown 60s + 5/h + limiter global riêng + outage-guard chung) + login gate 403 `Email verification required` SAU matches (sai pass vẫn 401 chung, không family/token trước gate); verify khóa OTP-row rồi user-row, `noRollbackFor` cho attempts, không kích hoạt lại INACTIVE; template Gmail VI (HTML+plain đều có OTP + 5 phút); UserResponse KHÔNG lộ field mới
- ✅ PG16 CHƯA verify task 8.1 lẫn task 9 lẫn task 9.1 ở môi trường này (Docker pipe missing từ 2026-09-21, vẫn missing 2026-09-22) — không dùng kết quả cũ làm kết quả mới
- ⚠️ H2-vs-Postgres khác blocking ở race forgot-vs-verify-sai: H2 `SELECT … FOR UPDATE` không chờ bulk `UPDATE` chưa commit nên verify có thể thấy 0 live và 400 mà không tăng attempts (không có gì để mất — benign); Postgres sẽ chờ rồi thấy successor và tăng attempts (tổng 1). TC07 bao cả hai: phần tuần tự chứng minh supersede giữ attempts, phần đồng thời cho tổng 0-hoặc-1 + không-deadlock/500 + đúng 1 live/1 mail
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

**CLAN-MEM-01B (riêng):** đánh giá xử lý status/rejoin/concurrency và dữ liệu clan cũ thiếu MEMBER role; không tự backfill trong 01A. PG16 cho 01A chưa chạy.
1. **Ổn định schema → viết lại `V1__baseline.sql` khớp cuối cùng → bật lại `flyway.enabled=true` + `ddl-auto:validate`** ở profile postgres (không cộng dồn V2/V3 cho sửa đổi giai đoạn base); nhớ gồm `google_subject` nullable unique + `uk_users_google_subject` constraint (Task 11 không đổi schema — `avatarUrl` vẫn VARCHAR(255)) + khối `locations` Task 12A (`location_type`/`visibility` + `idx_locations_clan_type`)
2. **PG16 Task 12A locations schema: VERIFIED gián tiếp 2026-09-23** qua smoke 12B.1 (rows typed persist + đọc lọc đúng trên PG16); 6 output thủ công vẫn chưa được dán nhưng chức năng đã chứng minh — không cần chạy lại
3. **Sau 12B.2 (PG16 smoke PASS 2026-09-23)**: vá FamilyTree/FamilyMember CRUD theo caller (cần duyệt riêng); guest GET nếu chốt policy; CO_LEADER delegation + owner recovery (thiết kế riêng)
4. **PG16 verify Google Login**: chạy lại container `vietlineage-pg16-test` và kiểm tra `\d users` có cột `google_subject` + unique constraint; test concurrency first-login cùng sub; test email collision → 409
5. **Manual Google token thật**: cấu hình `GOOGLE_CLIENT_ID` trong `.env`, thêm Authorized JS Origins trên GCP Console, test FE GIS → `POST /api/v1/auth/google` → JWT
6. **ERD**: bổ sung cạnh thiếu (CCM ×2, `CLAN→CLAN_ROLE`, `CLAN→DONATION`, `USER(invitee)→INVITATION`) + rà 4 cạnh đỏ — chủ dự án tự làm
7. **Security/JWT/login** (còn lại): rate-limit auth, fail-fast prod
8. **28 entity backlog** theo giá trị nghiệp vụ: `FamilyRelationship` → `Event/Location` → `ChangeProposal/ChangeReview` → `MediaAlbum/MediaAsset` → `Notification*` → `Subscription*/Donation` → còn lại (`Post*`, `AccessCode/Log`, `Report`, `AuditLog/SecurityLog`, `RestorationRequest`, `DuplicateSuggestion`, `SourceEvidence`, `ModificationHistory`, `ClanCommitteeTerm/Membership`)
9. `@Index` cho FK/cột lọc khi vào vận hành thật; test controller/repo/integration
10. **Production hardening (backlog Task 8 — KHÔNG làm trong base)**: gửi mail bất đồng bộ/outbox; rate-limit dùng store chia sẻ (Redis)

## LỖI ĐÃ BIẾT / RỦI RO

- ⚠️ Clan cũ chưa có MEMBER role: thêm thành viên không chỉ định `roleId` sẽ fail closed; cần kế hoạch khôi phục/backfill được duyệt riêng.
- ❌ CORS dev permissive (`allowedOriginPatterns="*"`, chờ domain FE)
- ❌ `ErrorResponse` định nghĩa nhưng chưa dùng (handler trả `ApiResponse`)
- ❌ `GET /code/{code}` của invitation chưa từng cache (trước đây chỉ `getById` cache) — không còn liên quan sau khi gỡ cache
- ⚠️ Flaky test có sẵn (KHÔNG do Task 12A, không sửa để che lỗi): `PhoneVerificationTransactionIntegrationTest.sendOtp_oldTwilioResponseCannotOverwriteNewerRequest` dùng `uniqueLocalPhone()` random `"09"+8 số`; libphonenumber coi đầu `0992*` là invalid (scratch 2000 số: 22 invalid, 100% đầu `099` → ~21% fail/run). Gặp 2026-09-23 (2 run lỗi ở 2 nhánh random khác nhau, full re-run sau đó 305/305 xanh). Backlog: sinh prefix hợp lệ (091/098/...) trong helper test.
- ⚠️ PowerShell 5.1: không dùng `rg`; tham số `mvn -D...` chứa `=` phải bọc quote; `Get-ChildItem` không có `-File` thì dùng cách khác; `curl.exe -d '{"a":"b"}'` inline bị cắt/mangle body (login 400 giả) → dùng `-d @file` UTF-8 rồi xóa file
- ✅ Profile postgres **đã verify Task 9.2 / 9.2.1** trên PostgreSQL 16 thật: `PhoneVerificationSecurityIntegrationTest` 10/10 + `PhoneVerificationTransactionIntegrationTest` 8/8 = **18/18 PASS** trên `jdbc:postgresql://localhost:15433/vietlineage_test` (2026-09-22); H2 `mvn clean verify "-Duser.timezone=UTC"` 265/265 BUILD SUCCESS (cùng ngày, sau PG16)
- ⚠️ Sau change-password, access token cũ còn hiệu lực đến hết hạn 15p (stateless, không blacklist — FE phải xóa token + về Login)
- ⚠️ Bảng `password_reset_otps` + `password_reset_tokens` hiện do `ddl-auto: update` tự tạo — khi viết lại `V1__baseline.sql` nhớ gồm cả 2 bảng này (cùng `refresh_tokens`, không thêm migration lẻ giai đoạn base)
- ✅ Forgot-password double-send đồng thời Task 9.1 đã bịt (trước là backlog của Task 9): nguyên nhân cooldown/count đọc trên snapshot trước lock → 2 OTP live/2 mail; giờ serialize bằng user-row lock + quyết định trên re-read sau lock, loser im lặng — KHÔNG dùng synchronized/JVM-lock, chỉ database `SELECT … FOR UPDATE` nên đa-instance chung PostgreSQL vẫn serialize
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
- Task 9.1: forgot-password giữ NGUYÊN order OTP→user của verify (scalar id → `lockUnusedIds` ID-only `SELECT id … FOR UPDATE` → user-row `findByIdAndStatus` → re-read sau lock) nên hai flow serialize thay vì deadlock; `SELECT FOR UPDATE` trên tập rỗng không khóa gì nên user-row là điểm serialize khi chưa có OTP row; supersede dùng bulk `UPDATE … SET usedAt` chỉ chạm usedAt để không ghi đè attempts của verify-sai đồng thời (read-modify-write `saveAll` cũ gây lost update qua stale persistence-context); `lockUnusedIds`/`supersedeUnused` là ngoại lệ có chủ ý khỏi convention derived-only (như scalar `findIdByEmail`); verify-OTP giữ nguyên, không refactor Authentication
- Upload file ảnh: sử dụng mô hình Direct-to-Cloud qua Presigned PUT URL với AWS Java SDK v2 (`software.amazon.awssdk:s3`), tương thích cả Cloudflare R2 và AWS S3; Spring Boot chỉ đóng vai trò cấp URL có thời hạn, không nhận stream nhị phân của file qua server.
- Chỉ commit/push khi được yêu cầu rõ

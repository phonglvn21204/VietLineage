# VietLineage — Tổng quan API cho Frontend

> Tạo tự động từ source code. Ngày: 2026-10-19.

---

## 1. Base URL & Quy ước chung

| Mục | Giá trị |
|-----|---------|
| Base URL | `http://localhost:8080` (dev) |
| Prefix | `/api/v1` |
| Content-Type mặc định | `application/json; charset=UTF-8` |
| Encoding | UTF-8 (server không hỗ trợ gzip nén body request) |
| CORS | Cho phép mọi origin (`allowedOriginPatterns("*")`), mọi method (`GET, POST, PUT, PATCH, DELETE, OPTIONS`), mọi header. `allowCredentials = false`. `maxAge = 3600s`. _(Nguồn: `WebConfig.java`)_ |

### Header chuẩn cho mọi request

```http
Content-Type: application/json
Authorization: Bearer <access_token>
```

_(Các endpoint cho phép truy cập ẩn danh thì không cần `Authorization` — xem danh sách ở mục 2.)_

---

## 2. Xác thực & Phân quyền

### 2.1 Endpoint KHÔNG cần đăng nhập (permitAll)

Các path sau được cấu hình `permitAll` trong `SecurityConfig.java`:

| HTTP | Path | Mô tả |
|------|------|-------|
| POST | `/api/v1/auth/register` | Đăng ký tài khoản |
| POST | `/api/v1/auth/login` | Đăng nhập bằng email/password |
| POST | `/api/v1/auth/google` | Đăng nhập bằng Google |
| POST | `/api/v1/auth/refresh` | Làm mới access token |
| POST | `/api/v1/auth/logout` | Đăng xuất (vô hiệu refresh token) |
| POST | `/api/v1/auth/forgot-password` | Yêu cầu OTP reset mật khẩu |
| POST | `/api/v1/auth/verify-reset-otp` | Xác minh OTP reset |
| POST | `/api/v1/auth/reset-password` | Đặt lại mật khẩu mới |
| POST | `/api/v1/auth/verify-email` | Xác minh email bằng OTP |
| POST | `/api/v1/auth/resend-verification-otp` | Gửi lại OTP xác minh email |
| GET | `/api/v1/health` | Health check |
| GET | `/api/v1/public/clan-websites/*` | Xem website dòng họ công khai |
| GET | `/api/v1/public/clan-websites/*/posts` | Danh sách bài viết công khai |
| GET | `/api/v1/public/clan-websites/*/posts/*` | Xem bài viết công khai |
| POST | `/api/v1/public/clan-websites/*/access` | Đổi access code lấy token xem website bảo vệ |
| POST | `/api/v1/integrations/sepay/ipn` | Provider callback; bắt buộc `Authorization: Apikey …`, FE không gọi |
| POST | `/api/v1/integrations/sepay/bank-events` | Provider callback; bắt buộc `X-Secret-Key`, FE không gọi |
| GET | `/swagger-ui/**`, `/v3/api-docs/**` | Swagger UI & OpenAPI JSON |
| GET | `/actuator/health`, `/actuator/info` | Spring Boot actuator |

Tất cả request khác đều yêu cầu JWT hợp lệ (`anyRequest().authenticated()`).

> Khi `spring.h2.console.enabled=true` (mặc định trong `application.yml` dev), `/h2-console/**` cũng được `permitAll`.

### 2.2 Luồng xác thực

```
┌─────────────┐    ┌─────────────────┐    ┌──────────────┐
│   Register   │───▶│  Verify Email   │───▶│    Login     │
│  POST /auth/ │    │  POST /auth/    │    │  POST /auth/ │
│   register   │    │  verify-email   │    │    login     │
└─────────────┘    └─────────────────┘    └──────┬───────┘
                                                  │
                          ┌───────────────────────┼────────────────────┐
                          ▼                       ▼                    ▼
                   Access Token (15p)      Refresh Token (7d)    expiresIn (s)
                          │                       │
                          ▼                       ▼
                   Gắn vào header          POST /auth/refresh
                   Authorization:          khi access token hết hạn
                   Bearer <token>                 │
                          │                       ▼
                          ▼                 New access token
                   Gọi API bình thường
                          │
                          ▼
                   POST /auth/logout
                   (gửi refreshToken để vô hiệu)
```

### 2.3 JWT — Chi tiết

| Thuộc tính | Giá trị | Nguồn |
|-----------|---------|-------|
| Algorithm | HS256 | `JwtTokenProvider.java:41` |
| Access Token TTL | **900 000 ms (15 phút)** | `application.yml:71` (`app.jwt.expiration`) |
| Refresh Token TTL | **604 800 000 ms (7 ngày)** | `application.yml:72` (`app.jwt.refresh-expiration`) |
| Subject (sub) | userId (Long) | `JwtTokenProvider.java:37` |
| Claim `type` | `"ACCESS"` hoặc `"REFRESH"` | `JwtTokenProvider.java:38,49` |
| Header vị trí | `Authorization: Bearer <token>` | `JwtAuthenticationFilter.java` |

> **FE lưu ý**: Access token hết hạn sau **15 phút**. Khi nhận HTTP 401, gọi `POST /api/v1/auth/refresh` với `refreshToken` để lấy token mới. Nếu refresh cũng hết hạn (7 ngày), chuyển về màn hình đăng nhập.

### 2.4 Luồng quên mật khẩu

```
POST /auth/forgot-password { "email": "..." }
        ↓
POST /auth/verify-reset-otp { "email": "...", "otp": "123456" }
        ↓ trả về resetToken
POST /auth/reset-password { "resetToken": "...", "newPassword": "..." }
```

### 2.5 Google Login

```
POST /auth/google { "idToken": "<Google ID Token>" }
```

Trả về `LoginResponse` giống đăng nhập thường.

### 2.6 Xác minh số điện thoại (yêu cầu JWT)

```
POST /api/v1/users/me/phone/otp { "phone": "0912345678" }
POST /api/v1/users/me/phone/verify { "code": "123456" }
```

Giới hạn: cooldown 60 giây giữa các lần gửi, tối đa 5 OTP/giờ/user, tổng 30 OTP/phút toàn hệ thống.

---

## 3. Format Response

### 3.1 ApiResponse — Response chuẩn

Các endpoint thông thường dùng `ApiResponse<T>` (trừ 204 No Content); health và callback provider có thể trả JSON chuyên biệt. SePay IPN trả `{ "success": true }` sau durable admission:

```json
{
  "status": 200,
  "message": "Success",
  "errorCode": null,
  "data": { ... },
  "timestamp": "2026-10-19T10:00:00"
}
```

| Field | Kiểu | Mô tả |
|-------|------|-------|
| `status` | `int` | HTTP status code **trong body** |
| `message` | `String` | Thông điệp mô tả |
| `errorCode` | `String?` | Mã lỗi nghiệp vụ (null khi thành công). Ví dụ: `BUSINESS_ERROR`, `VERSION_CONFLICT` |
| `data` | `T?` | Dữ liệu trả về (null khi lỗi hoặc void) |
| `timestamp` | `String` (ISO 8601) | Thời điểm server tạo response |

> **Lưu ý**: Field `null` sẽ **bị ẩn** trong JSON nhờ `@JsonInclude(NON_NULL)`. Ví dụ response thành công sẽ không có field `errorCode`.

### 3.2 Quy ước status trong body vs HTTP status

| Trường hợp | HTTP status | `body.status` |
|------------|-------------|---------------|
| Tạo mới — nhóm dùng `ApiResponse.created()` | **201** | **201** |
| Tạo mới — nhóm `@ResponseStatus(CREATED)` + `ApiResponse.success()` | **201** | **200** |
| Thành công | **200** | **200** |
| No Content | **204** | _(không có body)_ |
| Validation lỗi | **400** | **400** |
| Lỗi nghiệp vụ | Tùy (`BusinessException.httpStatus`) | Tùy |

> **FE nên**: Kiểm tra **HTTP status** trước, rồi đọc `body.errorCode` để phân biệt lỗi cụ thể. **Không** dùng `body.status` để suy ra HTTP status.
> Các create trả HTTP 201 nhưng `body.status=200`: `ClanController` (create/addMember/createRole), `FamilyTreeController.create`, `UserController.create`, `InvitationController.create`. Các create còn lại (auth register, family member/relationship, evidence, location, event, donation, website, post, access code, reminder rule...) dùng `ApiResponse.created()` → `body.status=201`.
> Riêng `DuplicateReviewController` (POST duplicate-reviews) và `ReportController` (POST reports) trả `ResponseEntity` với HTTP 200/201 tùy logic replay — xem chi tiết trong tài liệu từng module.

### 3.3 PageResponse — Phân trang

```json
{
  "content": [ ... ],
  "pageNumber": 0,
  "pageSize": 20,
  "totalElements": 150,
  "totalPages": 8,
  "last": false
}
```

| Field | Kiểu | Mô tả |
|-------|------|-------|
| `content` | `T[]` | Danh sách item trang hiện tại |
| `pageNumber` | `int` | **Bắt đầu từ 0** |
| `pageSize` | `int` | Số item mỗi trang |
| `totalElements` | `long` | Tổng số item |
| `totalPages` | `int` | Tổng số trang |
| `last` | `boolean` | `true` nếu là trang cuối |

> **Quy ước phân trang**: `page` bắt đầu từ **0**. `size` giới hạn tối đa **100** (một số endpoint là 20, một số là 50 — xem từng endpoint). Mặc định thường là `page=0, size=20`.

---

## 4. Xử lý lỗi

### 4.1 Bảng HTTP status và cách FE nên xử lý

| HTTP Status | Ý nghĩa | FE nên |
|-------------|---------|--------|
| **200** | Thành công | Hiển thị dữ liệu |
| **201** | Tạo mới thành công | Hiển thị thông báo thành công + redirect/refresh |
| **204** | Thành công, không có body | Đóng modal / refresh danh sách |
| **400** | Bad Request — validation / input sai | Hiển thị lỗi trên form. Xem `data` cho map field → message |
| **401** | Unauthorized — JWT hết hạn / không hợp lệ | Thử refresh token. Nếu refresh thất bại → đăng nhập lại |
| **403** | Forbidden — không có quyền | Hiển thị "Bạn không có quyền thực hiện thao tác này" |
| **404** | Not Found | Hiển thị "Không tìm thấy" |
| **409** | Conflict — trùng lặp hoặc xung đột version/state | Nếu optimistic lock: reload dữ liệu mới. Nếu trùng: thông báo |
| **415** | Unsupported Media Type | Kiểm tra Content-Type header |
| **429** | Too Many Requests — rate limit | Hiển thị "Vui lòng thử lại sau" |
| **500** | Internal Server Error | Thông báo lỗi hệ thống, liên hệ admin |
| **503** | Service Unavailable — email/SMS/tính năng chưa mở | Thông báo dịch vụ tạm ngưng |

### 4.2 Format lỗi validation (400)

```json
{
  "status": 400,
  "message": "Validation failed",
  "data": {
    "email": "must not be blank",
    "password": "size must be between 8 and 2147483647"
  },
  "timestamp": "2026-10-19T10:00:00"
}
```

`data` là một **map** `{ fieldName: errorMessage }`. FE nên map từng field vào input tương ứng.

### 4.3 Format lỗi nghiệp vụ (BusinessException)

```json
{
  "status": 404,
  "message": "User not found: 123",
  "errorCode": "USER_NOT_FOUND",
  "timestamp": "2026-10-19T10:00:00"
}
```

### 4.4 Lỗi JSON body không hợp lệ (400)

```json
{
  "status": 400,
  "message": "Invalid request body",
  "timestamp": "2026-10-19T10:00:00"
}
```

### 4.5 Email service lỗi (503)

```json
{
  "status": 503,
  "message": "Email service temporarily unavailable",
  "timestamp": "2026-10-19T10:00:00"
}
```

---

## 5. Optimistic Locking

Nhiều endpoint sử dụng `expectedVersion` để tránh ghi đè đồng thời:

- Khi GET, response chứa field `version` (hoặc tương đương).
- Khi PUT/PATCH/POST command, gửi `expectedVersion` trong body (một vài endpoint nhận qua query, ví dụ `DELETE .../posts/{postId}?version=`, `DELETE .../events/{eventId}?expectedVersion=` — xem tài liệu từng module).
- Nếu `version` hiện tại ≠ `expectedVersion`, server trả **409 Conflict**. `errorCode` **khác nhau theo module**:

| Module | errorCode |
|--------|-----------|
| familytree | `VERSION_CONFLICT` |
| event | `EVENT_VERSION_CONFLICT` |
| notification (reminder rule) | `NOTIFICATION_RULE_VERSION_CONFLICT` (+ `EVENT_VERSION_CONFLICT` cho event version) |
| donation | `DONATION_VERSION_CONFLICT` |
| website/post/access code | `WEBSITE_VERSION_CONFLICT` |
| moderation | `REPORT_VERSION_CONFLICT` (+ `REPORT_TARGET_CHANGED`) |

**FE nên**: Khi nhận 409, reload dữ liệu mới nhất và yêu cầu user xác nhận lại; đọc `errorCode` để phân biệt xung đột version với xung đột trạng thái (`*_STATE_CONFLICT`).

---

## 6. Upload / Download file

### 6.1 Presigned URL (public media)

```
POST /api/v1/storage/presigned-upload-url
{
  "targetType": "USER_AVATAR",
  "fileName": "photo.jpg",
  "contentType": "image/jpeg",
  "fileSize": 204800
}
```

Response `data` chứa `uploadUrl`, `publicUrl`, `objectKey`, `httpMethod` (PUT), `expiresAt`, `requiredHeaders`. FE upload trực tiếp lên S3/R2 bằng PUT vào `uploadUrl` kèm `Content-Type` đúng, rồi dùng `publicUrl` để hiển thị. Chi tiết giới hạn MIME/kích thước theo `targetType`: xem [06-storage.md](06-storage.md).

### 6.2 Presigned URL (private media — evidence, event media, donation proof)

Một số module (evidence, event media, donation proof) có endpoint riêng trả presigned upload URL → FE upload → gọi endpoint `finalize`/`verify-file` để xác nhận. Flow:

```
1. POST .../uploads hoặc .../upload-url   → presigned URL + ticket/id
2. PUT <uploadUrl> (body = file binary)
3. POST .../finalize hoặc .../verify-file → xác nhận upload thành công
```

Download tương tự: gọi endpoint `download` / `download-url` để lấy presigned download URL.

> **Hiện trạng14/11**: có adapter S3 private opt-in qua `DONATION_PROOF_PROVIDER=s3`; mặc định unavailable và local chưa có bucket/credentials nên endpoint chứng từ donation vẫn trả503. Event Finance dùng cùng hạ tầng kho riêng tư cho phiếu thu/hóa đơn. User chọn cấu hình kho sau; không bỏ bước minh chứng. Xem [Donation](11-donation.md) và [Event Finance](15-event-finance.md).

### 6.3 Giới hạn

- Presigned URL có thời hạn **10 phút** mặc định (`STORAGE_PRESIGNED_DURATION_MINUTES`; cấu hình `<= 0` fallback về 10).
- Dung lượng file kiểm tra phía server theo `targetType` (5–25 MB: `ImageUploadPolicy`), **không** được S3 enforce — FE tự đảm bảo kích thước đúng.
- Không có Spring-level limit upload trong `application.yml`; không có handler 413.

---

## 7. Tính năng đang bị khóa / mock

Theo `memory.md` (đối chiếu lại code):

| Tính năng | Trạng thái | Mô tả cho FE |
|-----------|-----------|---------------|
| **Report intake + review** | Trả **503/403** | `UnapprovedReportPolicy` (không phải quota policy) → `POST /api/v1/clans/{clanId}/reports` trả **503 `REPORT_POLICY_UNAVAILABLE`**. Report cũng không bao giờ đạt `reviewAvailability=AVAILABLE` → `start-review`/`conclusion` trả 403, `.../history` trả 404. Quota/rate limit (429) **chưa kích hoạt** (`UnapprovedReportQuotaPolicy`). |
| **Website sharing (PUBLIC/PROTECTED)** | Trả **503** | `UnapprovedWebsiteSharingPolicy` → **toàn bộ** 4 endpoint guest, tạo access code, đổi visibility non-private, publish website/post trên website non-private đều **503 `WEBSITE_SHARING_UNAVAILABLE`**. Hiện chưa luồng công khai nào chạy được. |
| **Donation SePay/manual/proof** | SePay opt-in; manual/proof giữ gate | `DONATION_SEPAY_ENABLED=false` mặc định. Khi bật, create/instructions dùng linked account được owner hiện tại cấp quyền, có payment code/QR và provider receipt; thiếu link trả `DONATION_BANK_LINK_REQUIRED`. Khi tắt, create/instructions và thao tác manual cần bank policy vẫn `409 DONATION_BANK_POLICY_UNAPPROVED`. Kho proof thật vẫn `503 DONATION_PROOF_UNAVAILABLE`. Implementation chưa thay nghiệm thu sandbox/live; xem [Donation](11-donation.md) và [SePay backend](../sepay-bank-hub-backend.md). |
| **Report recovery (moderation)** | Chưa implement | Không có endpoint phục hồi report sau sự cố. |

> **FE nên**: Xử lý gracefully khi nhận 503 — hiển thị thông báo "Tính năng này đang được phát triển" thay vì thông báo lỗi.

---

## 8. Swagger UI & OpenAPI

Swagger UI và OpenAPI JSON **đang bật** (cấu hình trong `OpenApiConfig.java`):

| Mục | URL |
|-----|-----|
| Swagger UI | `http://localhost:8080/swagger-ui.html` |
| OpenAPI JSON | `http://localhost:8080/v3/api-docs` |

SecurityConfig cho phép truy cập không cần JWT.

---

## 9. Health Check

```
GET /api/v1/health
```

Response (không dùng `ApiResponse` wrapper):

```json
{
  "status": "UP",
  "service": "VietLineage",
  "timestamp": "2026-10-19T10:00:00"
}
```

---

## 10. Điểm không nhất quán FE cần biết

1. **HTTP 201 nhưng `body.status` có thể là 200**: phần lớn create dùng `ApiResponse.created()` → `body.status=201`; nhưng `ClanController` (create/addMember/createRole), `FamilyTreeController.create`, `UserController.create`, `InvitationController.create` dùng `@ResponseStatus(CREATED)` + `ApiResponse.success()` → HTTP 201 nhưng `body.status=200`. Luôn kiểm tra HTTP status, không đọc `body.status`.
2. **HTTP 204 không có body**: Các endpoint DELETE và một số POST (mark as read) trả 204 hoàn toàn không có body.
3. **Một số endpoint trả `ResponseEntity` trực tiếp** (Report submit, Duplicate review decide) — HTTP status có thể là 200 hoặc 201 tùy logic replay (200 khi trả lại kết quả cũ).
4. **Donation idempotency dùng header `Idempotency-Key`** (không phải `X-Idempotency-Key`), bắt buộc với **12 lệnh tài chính**; phạm vi `principal + operation + key`. Report dùng `requestId` (UUID) trong body, không dùng header.
5. **Website guest endpoints sử dụng header `X-Website-Access-Token`**: Không phải JWT, mà là token nhận được từ endpoint `/access`.
6. **Rate limit**: Geocoding (`/api/v1/maps/*`) 20/phút/user + 100/phút toàn hệ thống; phone verification cooldown 60 giây, 5/giờ/user, 30/phút toàn hệ thống; website guest 30/phút/IP shard + 500/phút toàn hệ thống (khi sharing được mở). Vượt giới hạn trả 429.
7. **Moderation có filter chain riêng** (`ReportQuotaRequestFilter`, `ReportQuotaPrincipalFilter`) chạy trước/sau JWT filter, nhưng **tự bỏ qua** khi quota chưa kích hoạt (`UnapprovedReportQuotaPolicy`). 503 hiện tại của POST report đến từ `ReportPolicy.requireIntake`, không phải filter.

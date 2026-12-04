# 01 — Auth (đăng ký, đăng nhập, OTP, token) + xác minh số điện thoại

> Nguồn: `module/auth/controller/AuthController.java`, `PhoneVerificationController.java`, các DTO trong `module/auth/dto`, `AuthServiceImpl.java`, `PhoneVerificationServiceImpl.java`, `PasswordPolicy.java`, `PasswordResetPolicy.java`, `SecurityConfig.java`.
> Ngày: 2026-10-19.

## Tổng quan

Module auth gồm 2 controller, **12 endpoint**:

| Controller | Số endpoint |
|-----------|-------------|
| `AuthController` (`/api/v1/auth`) | 10 |
| `PhoneVerificationController` (`/api/v1/users/me/phone`) | 2 |

- 10 endpoint `/auth/*` được `permitAll` trong `SecurityConfig.java:51-61`.
- 2 endpoint phone yêu cầu JWT (`anyRequest().authenticated()`, `SecurityConfig.java:72`), userId lấy **duy nhất** từ JWT principal (`@AuthenticationPrincipal Long userId`), không đọc từ body.

## Luồng gọi điển hình

### Đăng ký tài khoản email/password

```
1. POST /api/v1/auth/register            → tạo user (emailVerified=false) + gửi OTP 6 số qua email
2. POST /api/v1/auth/verify-email        → xác minh OTP, emailVerified=true
3. POST /api/v1/auth/login               → nhận accessToken + refreshToken
4. GET  /api/v1/users/me                 → lấy hồ sơ người dùng
5. POST /api/v1/auth/refresh             → làm mới access token khi hết hạn
6. POST /api/v1/auth/logout              → thu hồi refresh token hiện tại
```

Nếu người dùng chưa nhận được OTP: `POST /api/v1/auth/resend-verification-otp` (cooldown 60 giây, tối đa 5 lần/giờ).

### Quên mật khẩu

```
1. POST /api/v1/auth/forgot-password     → gửi OTP 6 số (nếu email tồn tại; luôn trả 200)
2. POST /api/v1/auth/verify-reset-otp    → nhận resetToken (hiệu lực 10 phút)
3. POST /api/v1/auth/reset-password      → đặt mật khẩu mới, thu hồi toàn bộ refresh token
```

### Xác minh số điện thoại (đã đăng nhập)

```
1. POST /api/v1/users/me/phone/otp       → gửi OTP qua Twilio Verify
2. POST /api/v1/users/me/phone/verify    → xác minh, gắn phone + verifiedPhone vào user
```

## Enum dùng trong module

`PhoneVerificationStatus` (`module/auth/enums/PhoneVerificationStatus.java`):

| Giá trị | Ý nghĩa |
|---------|---------|
| `RESERVED` | Đã tạo yêu cầu, chưa gửi OTP |
| `SENT` | Twilio đã gửi OTP thành công |
| `FAILED` | Gửi OTP thất bại |

`UserStatus` (dùng trong response user): `ACTIVE`, `INACTIVE`, `PENDING`, `BANNED`.

## Quy tắc mật khẩu (áp dụng cho register / change / reset)

Nguồn: `PasswordPolicy.java`.

- Độ dài **8–100 ký tự**.
- Phải có ít nhất **1 chữ hoa**, **1 chữ thường**, **1 chữ số**.
- Message lỗi: `Password must contain at least one uppercase letter, one lowercase letter and one digit`.

## Giới hạn OTP email (áp dụng cho verify-email & forgot-password)

Nguồn: `PasswordResetPolicy.java`.

| Quy tắc | Giá trị |
|---------|---------|
| OTP | 6 chữ số |
| Hiệu lực OTP | 5 phút |
| Cooldown gửi lại | 60 giây |
| Tối đa gửi / giờ / email | 5 |
| Tối đa nhập sai | 5 lần (sau đó OTP bị khóa) |
| resetToken | 32 byte ngẫu nhiên, hiệu lực 10 phút |

---

## 1. POST /api/v1/auth/register: Đăng ký tài khoản

- Tạo user mới với `status=ACTIVE`, `emailVerified=false`, sinh OTP và nhận việc gửi vào hàng đợi trong bộ nhớ. Resend API được gọi ở luồng nền **sau khi transaction commit**; HTTP 201 không chờ Resend và không bảo đảm mail đã tới hộp thư.
- Nếu hàng đợi đầy/đã dừng, API trả 503 và rollback user/OTP để FE thử đăng ký lại. Nếu Resend lỗi sau khi nhận việc, user/OTP vẫn được lưu; FE hướng dẫn người dùng gửi lại OTP sau cooldown, không đăng ký lại. Mail đang chờ có thể mất khi server tắt đột ngột; chưa có tự retry hoặc lưu bền.
- Xác thực/quyền: **Không cần đăng nhập** (`permitAll`).
- Path params / Query params: không.
- Request body (`CreateUserRequest`):

| Field | Kiểu | Bắt buộc | Ràng buộc validation |
|-------|------|----------|----------------------|
| `email` | string | Có | `@NotBlank`, `@Email`, `@Size(max=255)`; tự trim + lowercase |
| `password` | string | Có | 8–100 ký tự; ít nhất 1 hoa, 1 thường, 1 số |
| `fullName` | string | Có | `@NotBlank`, `@Size(min=2, max=100)` |
| `phone` | string | Không | `@Size(max=20)`; **không** dùng để verify — muốn verify phải qua luồng phone OTP |

Ví dụ:

```json
{
  "email": "nguyenvana@example.com",
  "password": "SecurePass1",
  "fullName": "Nguyễn Văn A",
  "phone": "0912345678"
}
```

- Response thành công: **HTTP 201**, `ApiResponse<UserResponse>` (hàm controller dùng `@ResponseStatus(CREATED)` + `ApiResponse.created()` → HTTP 201 và `body.status=201`).

```json
{
  "status": 201,
  "message": "Created",
  "data": {
    "id": 101,
    "email": "nguyenvana@example.com",
    "fullName": "Nguyễn Văn A",
    "phone": "0912345678",
    "avatarUrl": null,
    "status": "ACTIVE",
    "phoneVerified": false,
    "emailVerified": false
  },
  "timestamp": "2026-10-19T10:00:00"
}
```

- Lỗi có thể gặp:

| HTTP | errorCode | Khi nào |
|------|-----------|---------|
| 400 | `VALIDATION_ERROR`? / — | Bean validation thất bại → `message="Validation failed"`, `data` là map field → message |
| 409 | `DUPLICATE_RESOURCE` | Email đã tồn tại (message `Email already registered`) |
| 503 | (không có errorCode) | Hàng đợi từ chối nhận mail (`MailDeliveryException`) → user bị rollback |

- Lưu ý cho FE:
  - Xử lý lỗi 400 theo `data` (map field → message).
  - Sau register **chưa đăng nhập được** — phải verify email trước, nếu không login trả 403.
  - Nếu nhận 503, có thể cho người dùng bấm đăng ký lại (email chưa được lưu).

---

## 2. POST /api/v1/auth/login: Đăng nhập email/password

- Xác thực email + password, trả cặp access/refresh token và hồ sơ user.
- Xác thực/quyền: **Không cần đăng nhập**.
- Path params / Query params: không.
- Request body (`LoginRequest`):

| Field | Kiểu | Bắt buộc | Ràng buộc |
|-------|------|----------|-----------|
| `email` | string | Có | `@NotBlank`, `@Email`; trim + lowercase |
| `password` | string | Có | `@NotBlank` |

Ví dụ:

```json
{ "email": "nguyenvana@example.com", "password": "SecurePass1" }
```

- Response thành công: **HTTP 200**, `ApiResponse<LoginResponse>`:

```json
{
  "status": 200,
  "message": "Success",
  "data": {
    "accessToken": "<jwt-access-token>",
    "refreshToken": "<jwt-refresh-token>",
    "tokenType": "Bearer",
    "expiresIn": 900,
    "user": {
      "id": 101,
      "email": "nguyenvana@example.com",
      "fullName": "Nguyễn Văn A",
      "phone": "0912345678",
      "avatarUrl": null,
      "status": "ACTIVE",
      "phoneVerified": true,
      "emailVerified": true
    }
  },
  "timestamp": "2026-10-19T10:00:00"
}
```

`expiresIn` tính bằng **giây** (900 = 15 phút, từ `app.jwt.expiration=900000ms`).

- Lỗi có thể gặp:

| HTTP | errorCode | Khi nào |
|------|-----------|---------|
| 400 | — | Validation / JSON sai |
| 401 | `UNAUTHORIZED` | Email không tồn tại, sai mật khẩu, hoặc tài khoản không `ACTIVE` |
| 403 | `ACCESS_DENIED` | Đúng mật khẩu nhưng **email chưa xác minh** (`Email verification required`) |

- Lưu ý cho FE:
  - Message 401 cố tình giống nhau (`Invalid email or password` / `Account is not active`) để tránh dò tài khoản.
  - Khi 403 với message `Email verification required`: chuyển sang màn hình nhập OTP xác minh email.

---

## 3. POST /api/v1/auth/google: Đăng nhập bằng Google

- Xác minh Google ID Token, tìm hoặc tạo tài khoản theo `sub` của Google, trả token như login thường.
- Xác thực/quyền: **Không cần đăng nhập**.
- Request body (`GoogleLoginRequest`):

| Field | Kiểu | Bắt buộc | Ràng buộc |
|-------|------|----------|-----------|
| `idToken` | string | Có | `@NotBlank`, `@Size(max=8192)` |

```json
{ "idToken": "<google-id-token>" }
```

- Response thành công: **HTTP 200**, `ApiResponse<LoginResponse>` — cùng cấu trúc mục 2.
- Lỗi có thể gặp:

| HTTP | errorCode | Khi nào |
|------|-----------|---------|
| 400 | — | Validation / JSON sai |
| 401 | `UNAUTHORIZED` | Token Google sai/hết hạn/audience sai/email chưa verify phía Google |
| 403 | `ACCESS_DENIED` | Tài khoản tìm thấy nhưng email chưa xác minh |
| 409 | `DUPLICATE_RESOURCE` | Email đã tồn tại bằng phương thức khác (`Account already exists. Sign in with your existing method`) |
| 503 | `SERVICE_UNAVAILABLE` | Chưa cấu hình `GOOGLE_CLIENT_ID` (`Google login is not configured`) hoặc không tải được public key Google |

- Lưu ý cho FE:
  - Hệ thống **không tự liên kết** tài khoản email/password sẵn có theo email; nếu trùng email sẽ trả 409.
  - Cần lấy `idToken` từ Google Identity Services (web) hoặc google_sign_in (mobile) ở client.

---

## 4. POST /api/v1/auth/refresh: Làm mới token

- Đổi refresh token còn hiệu lực lấy access token mới + refresh token mới (rotation). Refresh token cũ bị thu hồi.
- Xác thực/quyền: **Không cần access token**, nhưng cần refresh token hợp lệ trong body.
- Request body (`RefreshRequest`):

| Field | Kiểu | Bắt buộc | Ràng buộc |
|-------|------|----------|-----------|
| `refreshToken` | string | Có | `@NotBlank` |

```json
{ "refreshToken": "<jwt-refresh-token>" }
```

- Response thành công: **HTTP 200**, `ApiResponse<RefreshResponse>`:

```json
{
  "status": 200,
  "message": "Success",
  "data": {
    "accessToken": "<new-access-token>",
    "refreshToken": "<new-refresh-token>",
    "tokenType": "Bearer",
    "expiresIn": 900
  },
  "timestamp": "2026-10-19T10:00:00"
}
```

- Lỗi có thể gặp:

| HTTP | errorCode | Khi nào |
|------|-----------|---------|
| 400 | — | Thiếu body / JSON sai |
| 401 | `UNAUTHORIZED` | Token sai/hết hạn/không phải loại `REFRESH`/đã logout/đã dùng; tài khoản không `ACTIVE` |

- Lưu ý cho FE:
  - **Bắt buộc lưu refresh token mới** trả về; token cũ không dùng lại được.
  - Dùng lại refresh token đã bị rotate sẽ bị coi là bị đánh cắp → server thu hồi **toàn bộ family** (mọi token của phiên đăng nhập đó) và trả 401.
  - Chỉ gọi refresh khi access token hết hạn (401) để tránh rotate thừa.

---

## 5. POST /api/v1/auth/logout: Đăng xuất

- Thu hồi refresh token hiện tại. Access token vẫn còn hiệu lực đến khi hết hạn (stateless JWT).
- Xác thực/quyền: **Không cần access token**; cần refresh token trong body.
- Request body (`RefreshRequest`): như mục 4.
- Response thành công: **HTTP 200**, `ApiResponse<Void>`:

```json
{
  "status": 200,
  "message": "Logged out",
  "timestamp": "2026-10-19T10:00:00"
}
```

- Lỗi có thể gặp:

| HTTP | errorCode | Khi nào |
|------|-----------|---------|
| 400 | — | Thiếu body / JSON sai |
| 401 | `UNAUTHORIZED` | Refresh token sai/hết hạn/đã thu hồi |

- Lưu ý cho FE: xóa token khỏi storage ngay cả khi API trả lỗi.

---

## 6. POST /api/v1/auth/forgot-password: Yêu cầu OTP đặt lại mật khẩu

- Gửi OTP 6 số tới email **nếu email tồn tại và tài khoản `ACTIVE`**. Luôn trả 200 giống nhau để tránh dò email.
- Xác thực/quyền: **Không cần đăng nhập**.
- Request body (`ForgotPasswordRequest`):

| Field | Kiểu | Bắt buộc | Ràng buộc |
|-------|------|----------|-----------|
| `email` | string | Có | `@NotBlank`, `@Email`, `@Size(max=255)`; trim + lowercase |

```json
{ "email": "nguyenvana@example.com" }
```

- Response thành công: **HTTP 200**, `ApiResponse<Void>`:

```json
{
  "status": 200,
  "message": "If the email is registered, a reset code will be sent",
  "timestamp": "2026-10-19T10:00:00"
}
```

- Lỗi có thể gặp:

| HTTP | errorCode | Khi nào |
|------|-----------|---------|
| 400 | — | Validation / JSON sai |
| 429 | `RATE_LIMITED` | Vượt rate limit **toàn cục** in-memory (`ForgotPasswordRateLimiter`) |
| 503 | `SERVICE_UNAVAILABLE` | Hàng đợi mail đang được đánh dấu không khả dụng (`Email service temporarily unavailable`) |
| 503 | — | Hàng đợi từ chối nhận mail; rollback thay đổi OTP trong request này |

- Lưu ý cho FE:
  - Cooldown 60 giây và cap 5 lần/giờ được xử lý **âm thầm** (vẫn 200, không gửi mail) — không có 429 cho các giới hạn này.
  - Chỉ hiển thị thông báo chung, không khẳng định email có tồn tại.
  - Resend chạy nền sau commit. Lỗi Resend không đổi response 200 hoặc rollback OTP; người dùng yêu cầu mã mới sau cooldown nếu không nhận được mail.

---

## 7. POST /api/v1/auth/verify-reset-otp: Xác minh OTP đặt lại mật khẩu

- Kiểm tra OTP, trả `resetToken` dùng cho bước đặt mật khẩu mới.
- Xác thực/quyền: **Không cần đăng nhập**.
- Request body (`VerifyResetOtpRequest`):

| Field | Kiểu | Bắt buộc | Ràng buộc |
|-------|------|----------|-----------|
| `email` | string | Có | `@NotBlank`, `@Email`, `@Size(max=255)` |
| `otp` | string | Có | `@NotBlank`, `@Pattern("[0-9]{6}")` — message `OTP must be 6 digits` |

```json
{ "email": "nguyenvana@example.com", "otp": "123456" }
```

- Response thành công: **HTTP 200**, `ApiResponse<VerifyResetOtpResponse>`:

```json
{
  "status": 200,
  "message": "OTP verified",
  "data": {
    "resetToken": "<opaque-reset-token>",
    "expiresIn": 600,
    "passwordChangedAt": "2026-09-01T08:30:00Z"
  },
  "timestamp": "2026-10-19T10:00:00"
}
```

`expiresIn` tính bằng **giây** (600 = 10 phút). `passwordChangedAt` có thể `null` với tài khoản cũ chưa từng đổi mật khẩu.

- Lỗi có thể gặp:

| HTTP | errorCode | Khi nào |
|------|-----------|---------|
| 400 | `BAD_REQUEST` | OTP sai/hết hạn/quá 5 lần sai/email không tồn tại — tất cả message `Invalid verification code` |
| 401 | `UNAUTHORIZED` | OTP đúng nhưng tài khoản không `ACTIVE` |

- Lưu ý: OTP đúng nhưng user không active sẽ **không** tiết lộ trạng thái nếu OTP sai (kiểm tra OTP trước).

---

## 8. POST /api/v1/auth/reset-password: Đặt mật khẩu mới

- Dùng `resetToken` từ bước 7 để đặt mật khẩu mới; thu hồi toàn bộ refresh token đang hoạt động.
- Xác thực/quyền: **Không cần đăng nhập**.
- Request body (`ResetPasswordRequest`):

| Field | Kiểu | Bắt buộc | Ràng buộc |
|-------|------|----------|-----------|
| `resetToken` | string | Có | `@NotBlank` |
| `newPassword` | string | Có | 8–100 ký tự; ít nhất 1 hoa, 1 thường, 1 số |

```json
{ "resetToken": "<opaque-reset-token>", "newPassword": "NewSecure2" }
```

- Response thành công: **HTTP 200**, `ApiResponse<Void>`:

```json
{
  "status": 200,
  "message": "Password reset successfully",
  "timestamp": "2026-10-19T10:00:00"
}
```

- Lỗi có thể gặp:

| HTTP | errorCode | Khi nào |
|------|-----------|---------|
| 400 | `BAD_REQUEST` | Token rỗng/sai/hết hạn/đã dùng; hoặc mật khẩu mới trùng mật khẩu hiện tại |
| 400 | — | Validation mật khẩu mới |
| 401 | `UNAUTHORIZED` | Tài khoản không `ACTIVE` |

- Lưu ý cho FE: đặt mật khẩu xong phải đăng nhập lại (mọi refresh token cũ đã bị thu hồi). `resetToken` chỉ dùng được **một lần**.

---

## 9. POST /api/v1/auth/verify-email: Xác minh email bằng OTP

- Xác minh OTP đã gửi khi register/resend; bật `emailVerified=true`.
- Xác thực/quyền: **Không cần đăng nhập**.
- Request body (`VerifyEmailRequest`):

| Field | Kiểu | Bắt buộc | Ràng buộc |
|-------|------|----------|-----------|
| `email` | string | Có | `@NotBlank`, `@Email`, `@Size(max=255)` |
| `otp` | string | Có | `@NotBlank`, `@Pattern("[0-9]{6}")` |

```json
{ "email": "nguyenvana@example.com", "otp": "123456" }
```

- Response thành công: **HTTP 200**, `ApiResponse<Void>`:

```json
{
  "status": 200,
  "message": "Email verified",
  "timestamp": "2026-10-19T10:00:00"
}
```

- Lỗi có thể gặp:

| HTTP | errorCode | Khi nào |
|------|-----------|---------|
| 400 | `BAD_REQUEST` | OTP sai/hết hạn/quá 5 lần sai/email không tồn tại (`Invalid verification code`) |
| 401 | `UNAUTHORIZED` | OTP đúng nhưng tài khoản không `ACTIVE` |

- Lưu ý: xác minh email **không** thay đổi `status` (không tự mở khóa tài khoản bị ban/inactive).

---

## 10. POST /api/v1/auth/resend-verification-otp: Gửi lại OTP xác minh email

- Gửi lại OTP nếu email tồn tại, tài khoản `ACTIVE` và **chưa** xác minh. Luôn trả 200 chung.
- Xác thực/quyền: **Không cần đăng nhập**.
- Request body (`ResendVerificationOtpRequest`):

| Field | Kiểu | Bắt buộc | Ràng buộc |
|-------|------|----------|-----------|
| `email` | string | Có | `@NotBlank`, `@Email`, `@Size(max=255)` |

```json
{ "email": "nguyenvana@example.com" }
```

- Response thành công: **HTTP 200**, `ApiResponse<Void>`:

```json
{
  "status": 200,
  "message": "If the email is registered and not yet verified, a verification code will be sent",
  "timestamp": "2026-10-19T10:00:00"
}
```

- Lỗi có thể gặp:

| HTTP | errorCode | Khi nào |
|------|-----------|---------|
| 400 | — | Validation / JSON sai |
| 429 | `RATE_LIMITED` | Vượt rate limit toàn cục in-memory (`EmailVerificationRateLimiter`) |
| 503 | `SERVICE_UNAVAILABLE` | Hàng đợi mail đang được đánh dấu không khả dụng |
| 503 | — | Hàng đợi từ chối nhận mail; rollback thay đổi OTP trong request này |

- Lưu ý: cooldown 60 giây / 5 lần mỗi giờ **không** trả lỗi, chỉ bỏ qua việc gửi.
- Resend API gửi nền sau commit; response 200 không bảo đảm mail đã tới. Nếu gửi lỗi, OTP mới vẫn thay thế OTP cũ; người dùng yêu cầu mã mới sau cooldown.

---

## 11. POST /api/v1/users/me/phone/otp: Gửi OTP xác minh số điện thoại

- Gửi OTP qua **Twilio Verify** tới số điện thoại, lưu trạng thái chờ xác minh. Nếu số đã được xác minh bởi user hiện tại với cùng số → trả 200, không gửi lại.
- Xác thực/quyền: **Có** — JWT hợp lệ; userId lấy từ token.
- Request body (`SendPhoneOtpRequest`):

| Field | Kiểu | Bắt buộc | Ràng buộc |
|-------|------|----------|-----------|
| `phone` | string | Có | `@NotBlank(message="Phone number must not be blank")`; server chuẩn hóa (mặc định Việt Nam +84 nếu không có mã quốc gia — xem `PhoneNormalizer`) |

```json
{ "phone": "0912345678" }
```

- Response thành công: **HTTP 200**, `ApiResponse<Void>`:

```json
{
  "status": 200,
  "message": "Verification code sent. Please check your SMS.",
  "timestamp": "2026-10-19T10:00:00"
}
```

- Lỗi có thể gặp:

| HTTP | errorCode | Khi nào |
|------|-----------|---------|
| 400 | `BAD_REQUEST` | Số điện thoại không hợp lệ (từ `PhoneNormalizer`) |
| 401 | `UNAUTHORIZED` | JWT thiếu/hết hạn hoặc tài khoản không `ACTIVE` |
| 409 | `DUPLICATE_RESOURCE` | Số đã được xác minh bởi tài khoản khác (`Phone number already registered`) |
| 429 | `RATE_LIMITED` | Cooldown 60 giây, quá 5 lần/giờ/user, hoặc quá 30 request/phút toàn hệ thống |
| 503 | `SERVICE_UNAVAILABLE` | Twilio chưa cấu hình/không khả dụng (`SMS service temporarily unavailable` / `SMS service not configured`) |

- Lưu ý cho FE:
  - Cooldown **vẫn tính** khi Twilio gửi thất bại (trạng thái `FAILED`).
  - Các message 429 khác nhau: `Please wait before requesting another verification code` (cooldown), `Too many verification attempts, please try again later` (cap giờ), `Too many requests, please try again later` (global).

---

## 12. POST /api/v1/users/me/phone/verify: Xác minh OTP số điện thoại

- Kiểm tra OTP với Twilio; nếu đúng, gắn `phone` và `verifiedPhone`, bật `phoneVerified=true`.
- Xác thực/quyền: **Có** — JWT hợp lệ.
- Request body (`VerifyPhoneOtpRequest`):

| Field | Kiểu | Bắt buộc | Ràng buộc |
|-------|------|----------|-----------|
| `code` | string | Có | `@NotBlank`, `@Size(min=4, max=10)` |

```json
{ "code": "123456" }
```

- Response thành công: **HTTP 200**, `ApiResponse<Void>`:

```json
{
  "status": 200,
  "message": "Phone number verified successfully.",
  "timestamp": "2026-10-19T10:00:00"
}
```

- Lỗi có thể gặp:

| HTTP | errorCode | Khi nào |
|------|-----------|---------|
| 400 | `BAD_REQUEST` | Không có yêu cầu chờ (`No pending phone verification`), yêu cầu đã đổi, hoặc OTP sai/hết hạn (`Invalid or expired verification code`) |
| 401 | `UNAUTHORIZED` | JWT thiếu/hết hạn hoặc tài khoản không `ACTIVE` |
| 409 | `DUPLICATE_RESOURCE` | Số vừa được tài khoản khác xác minh đồng thời |
| 503 | `SERVICE_UNAVAILABLE` | Twilio không khả dụng |

- Lưu ý: gọi verify khi chưa gửi OTP sẽ trả 400. OTP do Twilio quản lý thời hạn (không phải hằng số trong code backend).

---

## Điểm cần xác nhận

- `[CẦN XÁC NHẬN]` Thời hạn OTP Twilio (Twilio Verify quyết định, backend không cấu hình).
- `[CẦN XÁC NHẬN]` Rate limit email (`ForgotPasswordRateLimiter`, `EmailVerificationRateLimiter`) là in-memory theo JVM; giá trị cụ thể đọc trong 2 class này nếu cần hiển thị cho FE. Xem `99-open-questions.md`.
- Lỗi validation: `GlobalExceptionHandler` trả `errorCode=null` (không set) cho `MethodArgumentNotValidException`; bảng trên ghi `—`.

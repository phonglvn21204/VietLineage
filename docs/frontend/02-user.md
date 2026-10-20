# 02 — User (hồ sơ người dùng)

> Nguồn: `module/user/controller/UserController.java`, `module/user/dto/*`, `UserServiceImpl.java`, `AuthServiceImpl.java`.
> Ngày: 2026-10-19.

## Tổng quan

`UserController` có **8 endpoint**, tất cả yêu cầu JWT (`anyRequest().authenticated()`, `SecurityConfig.java:72`). Không có `@PreAuthorize`; kiểm tra quyền được làm thủ công trong controller (`id` phải trùng userId trong JWT).

> Lưu ý: `POST /api/v1/users` là endpoint tạo user **đã đăng nhập**, không gửi OTP xác minh email. FE thông thường nên dùng `POST /api/v1/auth/register` (xem [01-auth.md](01-auth.md)) thay vì endpoint này.

## Enum dùng trong module

`UserStatus` (`module/user/enums/UserStatus.java`): `ACTIVE`, `INACTIVE`, `PENDING`, `BANNED`.

## Response DTO dùng chung

`UserResponse`:

| Field | Kiểu | Ghi chú |
|-------|------|---------|
| `id` | number (Long) | |
| `email` | string | |
| `fullName` | string | |
| `phone` | string \| null | Số đã lưu (có thể chưa verify) |
| `avatarUrl` | string \| null | URL tuyệt đối http/https |
| `status` | `UserStatus` | `ACTIVE`, `INACTIVE`, `PENDING`, `BANNED` |
| `phoneVerified` | boolean | |
| `emailVerified` | boolean | |

## Luồng gọi điển hình

```
Đăng nhập → GET /api/v1/users/me → PATCH /api/v1/users/me (đổi tên/avatar)
                                 → PUT /api/v1/users/me/password (đổi mật khẩu)
                                 → POST /api/v1/users/me/phone/otp → verify (xem 01-auth.md)
```

---

## 1. POST /api/v1/users: Tạo user (đã đăng nhập)

- Tạo user trực tiếp qua `UserService.createUser`. **Không** sinh/gửi OTP xác minh email; `emailVerified=false`.
- Xác thực/quyền: Có — JWT hợp lệ (không kiểm tra thêm role).
- Request body (`CreateUserRequest`):

| Field | Kiểu | Bắt buộc | Ràng buộc |
|-------|------|----------|-----------|
| `email` | string | Có | `@NotBlank`, `@Email`, `@Size(max=255)`; trim + lowercase |
| `password` | string | Có | 8–100 ký tự; ≥1 hoa, ≥1 thường, ≥1 số |
| `fullName` | string | Có | `@NotBlank`, `@Size(min=2, max=100)` |
| `phone` | string | Không | `@Size(max=20)` |

```json
{
  "email": "tranthib@example.com",
  "password": "SecurePass1",
  "fullName": "Trần Thị B",
  "phone": "0987654321"
}
```

- Response thành công: **HTTP 201** (`@ResponseStatus(CREATED)`), nhưng body dùng `ApiResponse.success()` nên `body.status = 200`:

```json
{
  "status": 200,
  "message": "Success",
  "data": {
    "id": 102,
    "email": "tranthib@example.com",
    "fullName": "Trần Thị B",
    "phone": "0987654321",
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
| 400 | — | Validation / JSON sai |
| 401 | `UNAUTHORIZED` | Thiếu/hết hạn JWT |
| 409 | `DUPLICATE_RESOURCE` | Email đã tồn tại (`Email already exists: <email>`) |

- Lưu ý cho FE: **HTTP 201 nhưng `body.status=200`** — đây là điểm không nhất quán, xử lý theo HTTP status.

---

## 2. GET /api/v1/users/me: Lấy hồ sơ của tôi

- Trả hồ sơ user tương ứng JWT.
- Xác thực/quyền: Có — JWT; userId lấy từ token.
- Response thành công: **HTTP 200**, `ApiResponse<UserResponse>`:

```json
{
  "status": 200,
  "message": "Success",
  "data": {
    "id": 101,
    "email": "nguyenvana@example.com",
    "fullName": "Nguyễn Văn A",
    "phone": "0912345678",
    "avatarUrl": "https://cdn.example.com/avatar/a.png",
    "status": "ACTIVE",
    "phoneVerified": true,
    "emailVerified": true
  },
  "timestamp": "2026-10-19T10:00:00"
}
```

- Lỗi: 401 `UNAUTHORIZED` (thiếu/hết hạn JWT); 404 `RESOURCE_NOT_FOUND` nếu user không còn tồn tại.

---

## 3. PATCH /api/v1/users/me: Cập nhật hồ sơ của tôi

- Cập nhật **chỉ** `fullName` và/hoặc `avatarUrl`. Field khác bị từ chối 400.
- Controller nhận `JsonNode` (raw JSON), tự parse bằng `UpdateMyProfileRequest.fromJson`.
- Xác thực/quyền: Có — JWT.
- Request body: object chứa tối thiểu 1 trong 2 field:

| Field | Kiểu | Bắt buộc | Ràng buộc |
|-------|------|----------|-----------|
| `fullName` | string | Không | Nếu có: phải là string, sau trim dài 2–100; **không được null** |
| `avatarUrl` | string \| null | Không | Nếu có: string hoặc null; URL tuyệt đối `http(s)://`, có host, không có userinfo, ≤255 ký tự; chuỗi rỗng/blank → xóa avatar (`null`) |

- Ngữ nghĩa PATCH:
  - Field **vắng mặt** → giữ nguyên.
  - `avatarUrl: null` hoặc `""` → xóa avatar.
  - `fullName: null` → 400 `fullName must be a string` (không cho xóa tên).
  - Object rỗng `{}` → 400 `Provide fullName and/or avatarUrl`.
  - Field lạ (ví dụ `email`, `phone`, `status`, `password`) → 400 `Profile field cannot be updated: <field>`.

Ví dụ:

```json
{ "fullName": "Nguyễn Văn An", "avatarUrl": "https://cdn.example.com/avatar/new.png" }
```

- Response thành công: **HTTP 200**, `ApiResponse<UserResponse>` (cấu trúc như mục 2).
- Lỗi có thể gặp:

| HTTP | errorCode | Khi nào |
|------|-----------|---------|
| 400 | `BAD_REQUEST` | Object rỗng, field lạ, fullName null/không phải string, độ dài sai, avatarUrl sai định dạng |
| 401 | `UNAUTHORIZED` | JWT thiếu/hết hạn hoặc tài khoản không `ACTIVE` |

- Lưu ý: không thể đổi email/phone qua endpoint này; phone phải qua luồng OTP.

---

## 4. PUT /api/v1/users/me/password: Đổi mật khẩu

- Đổi mật khẩu khi đang đăng nhập; thu hồi **toàn bộ** refresh token đang hoạt động (các phiên khác bị đăng xuất).
- Xác thực/quyền: Có — JWT.
- Request body (`ChangePasswordRequest`):

| Field | Kiểu | Bắt buộc | Ràng buộc |
|-------|------|----------|-----------|
| `currentPassword` | string | Có | `@NotBlank` |
| `newPassword` | string | Có | 8–100 ký tự; ≥1 hoa, ≥1 thường, ≥1 số; phải khác mật khẩu hiện tại |

```json
{ "currentPassword": "SecurePass1", "newPassword": "NewSecure2" }
```

- Response thành công: **HTTP 200**, `ApiResponse<Void>`:

```json
{
  "status": 200,
  "message": "Password changed",
  "timestamp": "2026-10-19T10:00:00"
}
```

- Lỗi có thể gặp:

| HTTP | errorCode | Khi nào |
|------|-----------|---------|
| 400 | `BAD_REQUEST` | Mật khẩu mới trùng mật khẩu hiện tại |
| 400 | — | Validation (thiếu field, sai policy) |
| 401 | `UNAUTHORIZED` | JWT sai/hết hạn, sai `currentPassword` (`Invalid current password`), tài khoản không `ACTIVE` |

- Lưu ý: refresh token hiện tại cũng bị thu hồi → FE nên đăng nhập lại hoặc chủ động refresh **trước** khi đổi mật khẩu.

---

## 5. GET /api/v1/users/{id}: Lấy user theo id (chỉ chính mình)

- Chỉ trả hồ sơ nếu `id` trùng userId trong JWT.
- Xác thực/quyền: Có — JWT; kiểm tra `id.equals(userId)` trong controller.
- Path params:

| Tên | Kiểu | Bắt buộc | Ràng buộc |
|-----|------|----------|-----------|
| `id` | number (Long) | Có | Phải bằng userId trong JWT |

- Response thành công: **HTTP 200**, `ApiResponse<UserResponse>`.
- Lỗi có thể gặp:

| HTTP | errorCode | Khi nào |
|------|-----------|---------|
| 401 | `UNAUTHORIZED` | Thiếu/hết hạn JWT |
| 403 | `ACCESS_DENIED` | `id` khác user trong JWT |
| 404 | `RESOURCE_NOT_FOUND` | User không tồn tại (`User not found: <id>`) |

---

## 6. GET /api/v1/users: Liệt kê user

- Endpoint **luôn trả 403** (`throw new AccessDeniedException("Forbidden")`), không có chức năng liệt kê cho FE.
- Xác thực/quyền: Có — JWT, sau đó luôn bị từ chối.
- Response thành công: không có.
- Lỗi:

| HTTP | errorCode | Khi nào |
|------|-----------|---------|
| 401 | `UNAUTHORIZED` | Thiếu/hết hạn JWT |
| 403 | `ACCESS_DENIED` | Luôn luôn |

- Lưu ý: không dùng endpoint này; tìm kiếm thành viên dùng API clan/familytree.

---

## 7. PUT /api/v1/users/{id}: Cập nhật user (chỉ chính mình)

- Cập nhật `fullName`/`avatarUrl` của chính mình (tương tự PATCH nhưng theo PUT và có thể bỏ trống field).
- Xác thực/quyền: Có — JWT; `id` phải trùng userId.
- Path params:

| Tên | Kiểu | Bắt buộc | Ràng buộc |
|-----|------|----------|-----------|
| `id` | number (Long) | Có | Phải bằng userId trong JWT |

- Request body (`UpdateUserRequest`):

| Field | Kiểu | Bắt buộc | Ràng buộc |
|-------|------|----------|-----------|
| `fullName` | string | Không | `@Size(min=2, max=100)`; nếu gửi thì trim và phải 2–100 |
| `phone` | string | Không | `@Size(max=20)`; **nếu gửi bất kỳ giá trị nào → 400** `Use the phone OTP workflow to change phone number` |
| `avatarUrl` | string | Không | `@Size(max=255)`; nếu gửi thì phải URL tuyệt đối http(s) |

```json
{ "fullName": "Nguyễn Văn An", "avatarUrl": "https://cdn.example.com/avatar/new.png" }
```

- Response thành công: **HTTP 200**, `ApiResponse<UserResponse>`.
- Lỗi có thể gặp:

| HTTP | errorCode | Khi nào |
|------|-----------|---------|
| 400 | `BAD_REQUEST` | `phone` được gửi; fullName/avatarUrl sai ràng buộc |
| 401 | `UNAUTHORIZED` | JWT sai/hết hạn hoặc tài khoản không `ACTIVE` |
| 403 | `ACCESS_DENIED` | `id` khác user trong JWT |

- Lưu ý: `avatarUrl: null` ở PUT nghĩa là **không đổi** (khác PATCH, nơi null nghĩa là xóa).

---

## 8. DELETE /api/v1/users/{id}: Vô hiệu hóa tài khoản (chỉ chính mình)

- Chuyển `status` của user sang `INACTIVE` (không xóa cứng). Không thu hồi refresh token ngay trong method này.
- Xác thực/quyền: Có — JWT; `id` phải trùng userId.
- Path params:

| Tên | Kiểu | Bắt buộc | Ràng buộc |
|-----|------|----------|-----------|
| `id` | number (Long) | Có | Phải bằng userId trong JWT |

- Response thành công: **HTTP 204 No Content** — **không có body**.
- Lỗi có thể gặp:

| HTTP | errorCode | Khi nào |
|------|-----------|---------|
| 401 | `UNAUTHORIZED` | Thiếu/hết hạn JWT |
| 403 | `ACCESS_DENIED` | `id` khác user trong JWT |
| 404 | `RESOURCE_NOT_FOUND` | User không tồn tại |

- Lưu ý cho FE: sau khi nhận 204, xóa token và điều hướng về đăng nhập. Các API sau đó với token cũ có thể vẫn qua JWT nhưng service sẽ trả 401 `Account is not active`.

---

## Điểm cần xác nhận

- `[CẦN XÁC NHẬN]` Endpoint `POST /api/v1/users` không gửi OTP và không có tài liệu nghiệp vụ đi kèm; có vẻ chỉ dùng nội bộ/legacy. FE nên dùng `POST /api/v1/auth/register`.
- `[CẦN XÁC NHẬN]` Không có API đổi email; hiện chỉ đổi được fullName/avatarUrl/phone (qua OTP).

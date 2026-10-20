# 04 — Invitation (lời mời tham gia clan)

> Nguồn: `module/invitation/controller/InvitationController.java`, DTO, `InvitationServiceImpl.java`, entity `Invitation.java`.
> Ngày: 2026-10-19.

## Tổng quan

`InvitationController` có **6 endpoint**, tất cả yêu cầu JWT.

- Chỉ **owner clan** được tạo lời mời và xem danh sách lời mời của clan.
- Lời mời được gửi tới **email**; mã `inviteCode` sinh tự động (12 ký tự hex uppercase từ UUID). **Backend không gửi email** trong module này — FE phải tự gửi link/mã cho người được mời.
- Lời mời có hiệu lực **7 ngày** (`expiredAt = now + 7 days`).
- Người nhận phải đăng nhập bằng tài khoản có **email trùng** `inviteeEmail` để xem/accept/decline.
- Các lời mời cũ (trước khi hardening) có `trustedIssuance=false` → luôn 403.

## Enum dùng trong module

`InvitationStatus` (`module/invitation/enums/InvitationStatus.java`):

| Giá trị | Ý nghĩa |
|---------|---------|
| `PENDING` | Đang chờ |
| `ACCEPTED` | Đã chấp nhận |
| `DECLINED` | Đã từ chối |
| `EXPIRED` | Đã hết hạn (được set khi accept/decline một lời mời quá hạn) |
| `CANCELLED` | Đã hủy (chưa có endpoint set trạng thái này) |

## Luồng gọi API điển hình

```
Owner:
  POST /api/v1/clans/{id}/member-candidates?email=...   (kiểm tra user, xem 03-clan.md)
  POST /api/v1/invitations {clanId, inviterId, inviteeEmail, inviteeId?}
  GET  /api/v1/invitations?clanId=...&status=PENDING

Người được mời (đã đăng nhập đúng email):
  GET  /api/v1/invitations/code/{code}
  POST /api/v1/invitations/code/{code}/accept
  POST /api/v1/invitations/code/{code}/decline
```

---

## 1. POST /api/v1/invitations: Tạo lời mời

- Tạo lời mời `PENDING`, sinh `inviteCode`, hết hạn sau 7 ngày. Nếu truyền `inviteeId`, email phải khớp với user đó (không phân biệt hoa/thường, trim).
- Xác thực/quyền: Có — JWT; **owner clan**; `inviterId` **phải bằng** userId trong JWT.
- Request body (`CreateInvitationRequest`):

| Field | Kiểu | Bắt buộc | Ràng buộc |
|-------|------|----------|-----------|
| `clanId` | number (Long) | Có | `@NotNull`; clan tồn tại |
| `inviterId` | number (Long) | Có | `@NotNull`; phải bằng user trong JWT |
| `inviteeEmail` | string | Có | `@NotBlank`, `@Email`, `@Size(max=255)` |
| `inviteeId` | number (Long) | Không | Nếu có: user tồn tại và email khớp `inviteeEmail` |

```json
{
  "clanId": 10,
  "inviterId": 101,
  "inviteeEmail": "tranthib@example.com",
  "inviteeId": 102
}
```

- Response thành công: **HTTP 201** (`@ResponseStatus(CREATED)`), body `ApiResponse<InvitationResponse>` với `body.status=200` (do `ApiResponse.success()`):

```json
{
  "status": 200,
  "message": "Success",
  "data": {
    "id": 300,
    "clanId": 10,
    "inviterId": 101,
    "inviteeEmail": "tranthib@example.com",
    "inviteeId": 102,
    "inviteCode": "A1B2C3D4E5F6",
    "status": "PENDING",
    "expiredAt": "2026-10-26T10:00:00"
  },
  "timestamp": "2026-10-19T10:00:00"
}
```

- Lỗi có thể gặp:

| HTTP | errorCode | Khi nào |
|------|-----------|---------|
| 400 | `BAD_REQUEST` | `inviteeEmail` không khớp email của `inviteeId` |
| 400 | — | Validation / JSON sai |
| 401 | `UNAUTHORIZED` | JWT thiếu/hết hạn |
| 403 | `ACCESS_DENIED` | Không phải owner clan; `inviterId` khác caller |
| 404 | `RESOURCE_NOT_FOUND` | Clan hoặc invitee không tồn tại |
| 409 | `DUPLICATE_RESOURCE` | Sinh mã trùng (cực hiếm) — FE có thể retry |

- Lưu ý:
  - Lời mời tới email **chưa có tài khoản** vẫn tạo được (`inviteeId` bỏ trống); người đó phải đăng ký đúng email rồi mới accept được.
  - Backend không chặn tạo nhiều lời mời PENDING cho cùng email/clan.

---

## 2. GET /api/v1/invitations/{id}: Lấy lời mời theo id

- Chỉ owner clan hoặc đúng người được mời xem được.
- Xác thực/quyền: Có — JWT; owner clan **hoặc** email caller trùng `inviteeEmail` (và nếu có `inviteeId` thì phải đúng user).
- Path params:

| Tên | Kiểu | Bắt buộc | Ràng buộc |
|-----|------|----------|-----------|
| `id` | number (Long) | Có | id invitation |

- Response thành công: **HTTP 200**, `ApiResponse<InvitationResponse>`.
- Lỗi có thể gặp:

| HTTP | errorCode | Khi nào |
|------|-----------|---------|
| 401 | `UNAUTHORIZED` | JWT thiếu/hết hạn |
| 403 | `ACCESS_DENIED` | Không phải owner/người được mời; lời mời untrusted |
| 404 | `RESOURCE_NOT_FOUND` | Không tìm thấy lời mời |

---

## 3. GET /api/v1/invitations/code/{code}: Lấy lời mời theo mã

- Dùng để màn hình "bạn được mời" hiển thị thông tin trước khi accept.
- Xác thực/quyền: Có — JWT; owner clan hoặc đúng người được mời.
- Path params:

| Tên | Kiểu | Bắt buộc | Ràng buộc |
|-----|------|----------|-----------|
| `code` | string | Có | `inviteCode` 12 ký tự |

- Response thành công: **HTTP 200**, `ApiResponse<InvitationResponse>`.
- Lỗi: 401; 403 `ACCESS_DENIED`; 404 `RESOURCE_NOT_FOUND` (`Invitation with code <code>`).

---

## 4. GET /api/v1/invitations: Danh sách lời mời của clan (phân trang)

- Lọc theo `status` nếu có; sắp xếp `id DESC`.
- Xác thực/quyền: Có — JWT; **owner clan**.
- Query params:

| Tên | Kiểu | Bắt buộc | Mặc định | Ràng buộc |
|-----|------|----------|----------|-----------|
| `clanId` | number (Long) | Có | — | `@RequestParam Long clanId` (thiếu → 400) |
| `status` | `InvitationStatus` | Không | — | `PENDING`, `ACCEPTED`, `DECLINED`, `EXPIRED`, `CANCELLED`; sai enum → 400 |
| `page` | int | Không | `0` | Bắt đầu từ 0 |
| `size` | int | Không | `20` | Không validate giới hạn |

- Response thành công: **HTTP 200**, `ApiResponse<PageResponse<InvitationResponse>>`:

```json
{
  "status": 200,
  "message": "Success",
  "data": {
    "content": [
      {
        "id": 300,
        "clanId": 10,
        "inviterId": 101,
        "inviteeEmail": "tranthib@example.com",
        "inviteeId": 102,
        "inviteCode": "A1B2C3D4E5F6",
        "status": "PENDING",
        "expiredAt": "2026-10-26T10:00:00"
      }
    ],
    "pageNumber": 0,
    "pageSize": 20,
    "totalElements": 1,
    "totalPages": 1,
    "last": true
  },
  "timestamp": "2026-10-19T10:00:00"
}
```

- Lỗi: 400 (thiếu clanId/sai enum); 401; 403 `ACCESS_DENIED` (không phải owner); 404 clan không tồn tại.

---

## 5. POST /api/v1/invitations/code/{code}/accept: Chấp nhận lời mời

- Chuyển lời mời sang `ACCEPTED` và tạo membership `ACTIVE` cho caller.
- Xác thực/quyền: Có — JWT; caller phải đúng người được mời (email trùng, và `inviteeId` nếu có); lời mời phải `trustedIssuance=true`.
- Path params:

| Tên | Kiểu | Bắt buộc | Ràng buộc |
|-----|------|----------|-----------|
| `code` | string | Có | `inviteCode` |

- Request body: không.
- Response thành công: **HTTP 200**, `ApiResponse<InvitationResponse>` với `status="ACCEPTED"`.
- Lỗi có thể gặp:

| HTTP | errorCode | Khi nào |
|------|-----------|---------|
| 400 | `VALIDATION_ERROR` | Lời mời không còn `PENDING` (`Invitation is no longer pending: <code>`) hoặc đã hết hạn (`Invitation has expired: <code>`) |
| 401 | `UNAUTHORIZED` | JWT thiếu/hết hạn |
| 403 | `ACCESS_DENIED` | Lời mời untrusted/không gửi cho account này |
| 404 | `RESOURCE_NOT_FOUND` | Mã không tồn tại |
| 409 | `DUPLICATE_RESOURCE` | Đã có membership (bất kỳ status) với clan (`Membership already exists`) — lời mời **vẫn PENDING** do transaction rollback |

- Lưu ý cho FE:
  - Membership tạo bởi accept **không gán role** (`role_id = null`) trong code hiện tại. Nếu UI cần role, owner phải gọi `PUT /clans/{id}/members/{userId}/role` sau.
  - Lời mời hết hạn khi accept sẽ bị set `EXPIRED` (transaction `noRollbackFor` không áp dụng ở đây — trạng thái EXPIRED có thể bị rollback cùng exception; `[CẦN XÁC NHẬN]` hành vi thực tế khi đọc lại).

---

## 6. POST /api/v1/invitations/code/{code}/decline: Từ chối lời mời

- Chuyển lời mời sang `DECLINED`; không tạo membership.
- Xác thực/quyền: Có — JWT; đúng người được mời.
- Path params: `code` (string, bắt buộc).
- Request body: không.
- Response thành công: **HTTP 200**, `ApiResponse<InvitationResponse>` với `status="DECLINED"`.
- Lỗi có thể gặp:

| HTTP | errorCode | Khi nào |
|------|-----------|---------|
| 400 | `VALIDATION_ERROR` | Lời mời không `PENDING` hoặc đã hết hạn |
| 401 | `UNAUTHORIZED` | JWT thiếu/hết hạn |
| 403 | `ACCESS_DENIED` | Không đúng người được mời / untrusted |
| 404 | `RESOURCE_NOT_FOUND` | Mã không tồn tại |

---

## Điểm cần xác nhận

- `[CẦN XÁC NHẬN]` Không có API hủy lời mời (`CANCELLED`) dù enum có giá trị này.
- `[CẦN XÁC NHẬN]` Membership sau accept có `role_id = null` (xem `InvitationServiceImpl.java:133-135`) — có phải chủ đích?
- `[CẦN XÁC NHẬN]` Backend không gửi email lời mời; FE tự chia sẻ `inviteCode`.
- `[CẦN XÁC NHẬN]` Khi accept lời mời hết hạn, status `EXPIRED` được save trước khi ném `ValidationException`; transaction mặc định rollback nên có thể không được lưu. Cần kiểm chứng bằng test/DB.

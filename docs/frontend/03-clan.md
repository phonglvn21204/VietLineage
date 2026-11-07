# 03 — Clan (dòng họ)

> Nguồn: `module/clan/controller/ClanController.java`, DTO trong `module/clan/dto`, `ClanServiceImpl.java`, `ClanAuthorization.java`, entity `Clan.java`.
> Ngày: 2026-10-19.

## Tổng quan

`ClanController` có **11 endpoint**, tất cả yêu cầu JWT. Không có `@PreAuthorize`; quyền được kiểm tra trong service qua `ClanAuthorization`:

- `requireOwner(clan)`: chỉ **owner** (`clans.owner_id`) được thao tác. Các clan cũ có `owner_id = NULL` sẽ luôn bị 403 (`Clan management is unavailable for this account`).
- Một số endpoint đọc (`GET /clans`, `GET /clans/{id}`) **không** kiểm tra membership — bất kỳ user đăng nhập nào cũng đọc được.

Khi tạo clan, hệ thống tự tạo 2 role `LEADER` và `MEMBER`, và gán creator làm owner + membership `ACTIVE` với role `LEADER`.

## Enum dùng trong module

`ClanRoleType` (`module/clan/enums/ClanRoleType.java`):

| Giá trị | Ý nghĩa |
|---------|---------|
| `CLAN_ADMINISTRATOR` | Quản trị viên dòng họ (quyền quản lý cao nhất sau Owner) |
| `CLAN_MANAGER` | Điều phối viên dòng họ (quản lý cây/nội dung/album) |
| `CLAN_MEMBER` | Thành viên dòng họ thông thường (mặc định khi gia nhập) |

*(Hệ thống đã chuẩn hóa từ bộ 5 role cũ sang 3 role chuẩn. Khi tạo clan, hệ thống tự động sinh `CLAN_ADMINISTRATOR` và `CLAN_MEMBER`).*

`MembershipStatus` (`module/clan/enums/MembershipStatus.java`):

| Giá trị |
|---------|
| `ACTIVE` |
| `PENDING` |
| `INACTIVE` |
| `REMOVED` |
| `BANNED` |

## Luồng gọi API điển hình

```
POST /api/v1/clans                            → tạo clan (creator = owner/LEADER)
GET  /api/v1/clans/{id}/roles                 → lấy danh sách role
GET  /api/v1/clans/{id}/member-candidates?email=... → tìm user theo email
POST /api/v1/clans/{id}/members               → thêm thành viên (roleId = MEMBER mặc định)
PUT  /api/v1/clans/{id}/members/{userId}/role → đổi role
GET  /api/v1/clans/{id}/members?status=ACTIVE → danh sách thành viên
POST /api/v1/family-trees {clanId}            → tạo cây gia phả (xem 05-familytree-*)
```

---

## 1. POST /api/v1/clans: Tạo clan

- Tạo clan; creator trở thành owner và có membership `LEADER`. Tự tạo role `LEADER` ("Leader") và `MEMBER` ("Member").
- Xác thực/quyền: Có — JWT; user phải `ACTIVE`.
- Request body (`CreateClanRequest`):

| Field | Kiểu | Bắt buộc | Ràng buộc |
|-------|------|----------|-----------|
| `name` | string | Có | `@NotBlank`, `@Size(min=2, max=255)` |
| `code` | string | Không (theo annotation) | `@Size(max=50)` |
| `description` | string | Không | `@Size(max=2000)` |
| `avatarUrl` | string | Không | `@Size(max=512)` |
| `coverUrl` | string | Không | `@Size(max=512)` |

```json
{
  "name": "Dòng họ Nguyễn Văn",
  "code": "NGUYENVAN",
  "description": "Dòng họ tại Hà Nội",
  "avatarUrl": "https://cdn.example.com/clan/avatar.png",
  "coverUrl": "https://cdn.example.com/clan/cover.png"
}
```

- Response thành công: **HTTP 201** (`@ResponseStatus(CREATED)`), nhưng body status là 200 vì dùng `ApiResponse.success()`:

```json
{
  "status": 200,
  "message": "Success",
  "data": {
    "id": 10,
    "name": "Dòng họ Nguyễn Văn",
    "code": "NGUYENVAN",
    "description": "Dòng họ tại Hà Nội",
    "avatarUrl": "https://cdn.example.com/clan/avatar.png",
    "coverUrl": "https://cdn.example.com/clan/cover.png"
  },
  "timestamp": "2026-10-19T10:00:00"
}
```

- Lỗi có thể gặp:

| HTTP | errorCode | Khi nào |
|------|-----------|---------|
| 400 | — | Validation / JSON sai |
| 401 | `UNAUTHORIZED` | JWT thiếu/hết hạn, user không `ACTIVE` |
| 409 | `DUPLICATE_RESOURCE` | `code` đã tồn tại |

- Lưu ý cho FE:
  - `code` là **NOT NULL + UNIQUE** ở entity (`Clan.java:29-30`) dù DTO không đánh `@NotBlank`. Nếu bỏ trống có thể lỗi DB → 500. **Luôn gửi `code`**.
  - `code` không được cập nhật qua API update.

---

## 2. GET /api/v1/clans/{id}: Lấy clan theo id

- Trả thông tin clan. **Không** kiểm tra membership/owner.
- Xác thực/quyền: Có — JWT (bất kỳ user đăng nhập).
- Path params:

| Tên | Kiểu | Bắt buộc | Ràng buộc |
|-----|------|----------|-----------|
| `id` | number (Long) | Có | id clan |

- Response thành công: **HTTP 200**, `ApiResponse<ClanResponse>` (các field như ví dụ mục 1).
- Lỗi có thể gặp:

| HTTP | errorCode | Khi nào |
|------|-----------|---------|
| 401 | `UNAUTHORIZED` | Thiếu/hết hạn JWT |
| 404 | `RESOURCE_NOT_FOUND` | Clan không tồn tại (`Clan not found: <id>`) |

---

## 3. GET /api/v1/clans: Danh sách clan (phân trang)

- Trả **toàn bộ** clan trong hệ thống, sắp xếp `id DESC`. **Không** lọc theo membership.
- Xác thực/quyền: Có — JWT (bất kỳ user đăng nhập).
- Query params:

| Tên | Kiểu | Bắt buộc | Mặc định | Ràng buộc |
|-----|------|----------|----------|-----------|
| `page` | int | Không | `0` | Bắt đầu từ 0; **không** validate âm/giới hạn |
| `size` | int | Không | `20` | Không validate giới hạn |

- Response thành công: **HTTP 200**, `ApiResponse<PageResponse<ClanResponse>>`:

```json
{
  "status": 200,
  "message": "Success",
  "data": {
    "content": [
      {
        "id": 10,
        "name": "Dòng họ Nguyễn Văn",
        "code": "NGUYENVAN",
        "description": "Dòng họ tại Hà Nội",
        "avatarUrl": null,
        "coverUrl": null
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

- Lỗi: 401 `UNAUTHORIZED`.
- Lưu ý: không có endpoint "clan của tôi"; FE phải tự lọc hoặc dùng dữ liệu membership từ nơi khác (hiện chưa có API trả membership của chính mình).

---

## 4. PUT /api/v1/clans/{id}: Cập nhật clan

- Cập nhật các field **khác null**; field null giữ nguyên.
- Xác thực/quyền: Có — JWT; **owner** của clan.
- Path params:

| Tên | Kiểu | Bắt buộc | Ràng buộc |
|-----|------|----------|-----------|
| `id` | number (Long) | Có | id clan |

- Request body (`UpdateClanRequest`):

| Field | Kiểu | Bắt buộc | Ràng buộc |
|-------|------|----------|-----------|
| `name` | string | Không | Nếu có: `@Size(min=2, max=255)` |
| `description` | string | Không | `@Size(max=2000)` |
| `avatarUrl` | string | Không | `@Size(max=512)` |
| `coverUrl` | string | Không | `@Size(max=512)` |

```json
{ "name": "Dòng họ Nguyễn Văn (Hà Nội)", "description": "Cập nhật mô tả" }
```

- Response thành công: **HTTP 200**, `ApiResponse<ClanResponse>`.
- Lỗi có thể gặp:

| HTTP | errorCode | Khi nào |
|------|-----------|---------|
| 400 | — | Validation / JSON sai |
| 401 | `UNAUTHORIZED` | Thiếu/hết hạn JWT |
| 403 | `ACCESS_DENIED` | Không phải owner (hoặc clan cũ owner null) |
| 404 | `RESOURCE_NOT_FOUND` | Clan không tồn tại |

- Lưu ý: không thể đổi `code`; để xóa giá trị (description/avatar/cover) API **không hỗ trợ** vì null = giữ nguyên.

---

## 5. DELETE /api/v1/clans/{id}: Xóa clan

- **Hiện luôn thất bại** với 409. Code kiểm tra owner rồi ném `CLAN_DELETE_BLOCKED` vì cần dọn dữ liệu phụ thuộc (cây, sự kiện, website...).
- Xác thực/quyền: Có — JWT; owner (nhưng sau đó vẫn 409).
- Path params: `id` (Long, bắt buộc).
- Response thành công: không có.
- Lỗi:

| HTTP | errorCode | Khi nào |
|------|-----------|---------|
| 401 | `UNAUTHORIZED` | Thiếu/hết hạn JWT |
| 403 | `ACCESS_DENIED` | Không phải owner |
| 404 | `RESOURCE_NOT_FOUND` | Clan không tồn tại |
| 409 | `CLAN_DELETE_BLOCKED` | Luôn luôn (với owner) — `Clan deletion requires dependency-aware cleanup` |

- Lưu ý cho FE: ẩn/khóa nút xóa clan cho đến khi backend mở tính năng.

---

## 6. POST /api/v1/clans/{id}/members: Thêm thành viên

- Owner thêm user đã tồn tại vào clan với role chỉ định; `roleId` bỏ trống → role `MEMBER` mặc định. Thêm trực tiếp với `status=ACTIVE`, `joinedAt=now`.
- Xác thực/quyền: Có — JWT; **owner**.
- Path params:

| Tên | Kiểu | Bắt buộc | Ràng buộc |
|-----|------|----------|-----------|
| `id` | number (Long) | Có | id clan |

- Request body (`AddClanMemberRequest`):

| Field | Kiểu | Bắt buộc | Ràng buộc |
|-------|------|----------|-----------|
| `userId` | number (Long) | Có | `@NotNull`; user phải tồn tại |
| `roleId` | number (Long) | Không | Nếu có: role phải thuộc clan |

```json
{ "userId": 102, "roleId": 21 }
```

- Response thành công: **HTTP 201** (body status 200 do `ApiResponse.success()`), `ApiResponse<MembershipResponse>`:

```json
{
  "status": 200,
  "message": "Success",
  "data": {
    "id": 55,
    "userId": 102,
    "clanId": 10,
    "roleId": 21,
    "roleName": "Member",
    "status": "ACTIVE",
    "joinedAt": "2026-10-19T10:00:00"
  },
  "timestamp": "2026-10-19T10:00:00"
}
```

- Lỗi có thể gặp:

| HTTP | errorCode | Khi nào |
|------|-----------|---------|
| 400 | `VALIDATION_ERROR` | `roleId` không thuộc clan |
| 400 | — | Thiếu `userId` / JSON sai |
| 401 | `UNAUTHORIZED` | JWT thiếu/hết hạn |
| 403 | `ACCESS_DENIED` | Không phải owner |
| 404 | `RESOURCE_NOT_FOUND` | Clan/user/role không tồn tại; không tìm thấy role `MEMBER` mặc định |
| 409 | `ALREADY_MEMBER` | Đã là thành viên `ACTIVE` |
| 409 | `MEMBERSHIP_PENDING` / `MEMBERSHIP_BANNED` / `MEMBERSHIP_REMOVED` / `MEMBERSHIP_INACTIVE` | Membership đang ở trạng thái tương ứng |
| 409 | `MEMBERSHIP_EXISTS` | Xung đột membership không xác định trạng thái |

- Lưu ý: endpoint này **không gửi lời mời**; muốn mời người dùng qua mã/link dùng module invitation (xem [04-invitation.md](04-invitation.md)).

---

## 7. GET /api/v1/clans/{id}/member-candidates: Tìm user ứng viên theo email

- Tìm user theo email và cho biết đã là thành viên clan chưa.
- Xác thực/quyền: Có — JWT; **owner**.
- Path params: `id` (Long, bắt buộc).
- Query params:

| Tên | Kiểu | Bắt buộc | Mặc định | Ràng buộc |
|-----|------|----------|----------|-----------|
| `email` | string | Có (thực tế) | — | Nếu thiếu/không hợp lệ → 400 `Valid email is required`; trim + lowercase |

- Response thành công: **HTTP 200**, `ApiResponse<ClanMemberCandidateResponse>`:

```json
{
  "status": 200,
  "message": "Success",
  "data": {
    "userId": 102,
    "fullName": "Trần Thị B",
    "email": "tranthib@example.com",
    "avatarUrl": null,
    "alreadyMember": true,
    "membershipStatus": "ACTIVE",
    "roleId": 21,
    "roleName": "Member"
  },
  "timestamp": "2026-10-19T10:00:00"
}
```

Nếu chưa là thành viên: `alreadyMember=false`, `membershipStatus=null`, `roleId=null`, `roleName=null`.

- Lỗi có thể gặp:

| HTTP | errorCode | Khi nào |
|------|-----------|---------|
| 400 | `VALIDATION_ERROR` | `email` thiếu/sai định dạng (`Valid email is required`) |
| 401 | `UNAUTHORIZED` | Thiếu/hết hạn JWT |
| 403 | `ACCESS_DENIED` | Không phải owner |
| 404 | `RESOURCE_NOT_FOUND` | Clan không tồn tại; không có user với email đó (`Member candidate not found`) |

---

## 8. PUT /api/v1/clans/{id}/members/{userId}/role: Gán role cho thành viên

- Đổi role của một membership đã tồn tại (không đổi `status`).
- Xác thực/quyền: Có — JWT; **owner**.
- Path params:

| Tên | Kiểu | Bắt buộc | Ràng buộc |
|-----|------|----------|-----------|
| `id` | number (Long) | Có | id clan |
| `userId` | number (Long) | Có | user của membership |

- Request body (`AssignRoleRequest`):

| Field | Kiểu | Bắt buộc | Ràng buộc |
|-------|------|----------|-----------|
| `roleId` | number (Long) | Có | `@NotNull`; role phải thuộc clan |

```json
{ "roleId": 22 }
```

- Response thành công: **HTTP 200**, `ApiResponse<MembershipResponse>`.
- Lỗi có thể gặp:

| HTTP | errorCode | Khi nào |
|------|-----------|---------|
| 400 | `VALIDATION_ERROR` | Role không thuộc clan |
| 400 | — | Thiếu `roleId` / JSON sai |
| 401 | `UNAUTHORIZED` | Thiếu/hết hạn JWT |
| 403 | `ACCESS_DENIED` | Không phải owner |
| 404 | `RESOURCE_NOT_FOUND` | Clan/membership/role không tồn tại |

---

## 9. GET /api/v1/clans/{id}/members: Danh sách thành viên (phân trang)

- Lọc theo `status` nếu có; sắp xếp `id DESC`.
- Xác thực/quyền: Có — JWT; **owner**.
- Path params: `id` (Long, bắt buộc).
- Query params:

| Tên | Kiểu | Bắt buộc | Mặc định | Ràng buộc |
|-----|------|----------|----------|-----------|
| `status` | `MembershipStatus` | Không | — | `ACTIVE`, `PENDING`, `INACTIVE`, `REMOVED`, `BANNED`; sai enum → 400 |
| `page` | int | Không | `0` | Bắt đầu từ 0 |
| `size` | int | Không | `20` | Không validate giới hạn |

- Response thành công: **HTTP 200**, `ApiResponse<PageResponse<MembershipResponse>>`:

```json
{
  "status": 200,
  "message": "Success",
  "data": {
    "content": [
      {
        "id": 55,
        "userId": 102,
        "clanId": 10,
        "roleId": 21,
        "roleName": "Member",
        "status": "ACTIVE",
        "joinedAt": "2026-10-19T10:00:00"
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

- Lỗi:

| HTTP | errorCode | Khi nào |
|------|-----------|---------|
| 400 | — | `status` không hợp lệ / page,size sai kiểu |
| 401 | `UNAUTHORIZED` | Thiếu/hết hạn JWT |
| 403 | `ACCESS_DENIED` | Không phải owner |
| 404 | `RESOURCE_NOT_FOUND` | Clan không tồn tại |

- Lưu ý: chỉ owner xem được danh sách thành viên; thành viên thường không có API xem đồng đội (ngoài dữ liệu cây).

---

## 10. GET /api/v1/clans/{id}/roles: Danh sách role của clan

- Trả tất cả role (không phân trang).
- Xác thực/quyền: Có — JWT; **owner**.
- Path params: `id` (Long, bắt buộc).
- Response thành công: **HTTP 200**, `ApiResponse<List<ClanRoleResponse>>`:

```json
{
  "status": 200,
  "message": "Success",
  "data": [
    {
      "id": 20,
      "clanId": 10,
      "name": "Leader",
      "code": "LEADER",
      "description": null
    },
    {
      "id": 21,
      "clanId": 10,
      "name": "Member",
      "code": "MEMBER",
      "description": null
    }
  ],
  "timestamp": "2026-10-19T10:00:00"
}
```

- Lỗi: 401, 403 `ACCESS_DENIED` (không phải owner), 404 clan không tồn tại.

---

## 11. POST /api/v1/clans/{id}/roles: Tạo role mới

- Tạo role tùy chỉnh trong clan. `clanId` lấy từ path (controller ghi đè `request.setClanId(id)`).
- Xác thực/quyền: Có — JWT; **owner**.
- Path params: `id` (Long, bắt buộc).
- Request body (`CreateClanRoleRequest`):

| Field | Kiểu | Bắt buộc | Ràng buộc |
|-------|------|----------|-----------|
| `clanId` | number (Long) | Không (bị path ghi đè) | `@NotNull` trên DTO nhưng controller set trước validate |
| `code` | `ClanRoleType` | Có | `@NotNull`; một trong 5 giá trị enum |
| `name` | string | Không | `@Size(min=2, max=255)`; null → dùng `code.name()` |
| `description` | string | Không | `@Size(max=2000)` |

```json
{ "code": "ELDER", "name": "Trưởng lão", "description": "Ban nghi lễ" }
```

- Response thành công: **HTTP 201** (body status 200), `ApiResponse<ClanRoleResponse>`.
- Lỗi có thể gặp:

| HTTP | errorCode | Khi nào |
|------|-----------|---------|
| 400 | — | `code` thiếu/sai enum, `name` sai độ dài, JSON sai |
| 401 | `UNAUTHORIZED` | Thiếu/hết hạn JWT |
| 403 | `ACCESS_DENIED` | Không phải owner |
| 404 | `RESOURCE_NOT_FOUND` | Clan không tồn tại |
| 409 | `DUPLICATE_RESOURCE` | `code` đã tồn tại trong clan |

- Lưu ý: vì `code` unique theo clan, mỗi clan chỉ có tối đa 1 role cho mỗi `ClanRoleType`.

---

## 12. POST /api/v1/clans/{id}/transfer-ownership: Chuyển quyền sở hữu Clan

- Chuyển giao toàn quyền sở hữu Clan (`clan.ownerId`) cho một thành viên khác trong dòng họ.
- **Xác thực / Quyền:** Bắt buộc JWT; chỉ **Owner hiện tại** của Clan mới có quyền gọi (`ClanAuthorization.requireOwner`).
- **Path params:** `id` (Long, bắt buộc) - ID của Clan.
- **Request body (`TransferClanOwnershipRequest`):**

| Field | Kiểu | Bắt buộc | Ràng buộc / Quy tắc |
|-------|------|----------|---------------------|
| `newOwnerUserId` | number (Long) | Có | `@NotNull`, `@Positive`. Phải là user `ACTIVE`, là thành viên `ACTIVE` của Clan này, và khác ID của chủ sở hữu hiện tại |

```json
{
  "newOwnerUserId": 15
}
```

- **Quy tắc xử lý:**
  1. Kiểm tra caller là chủ sở hữu hiện tại (`ownerId`). Nếu không phải trả về `403 ACCESS_DENIED`.
  2. Chặn chuyển quyền cho chính mình: Nếu `newOwnerUserId == currentOwnerId` trả về `400 CLAN_OWNER_SAME_USER`.
  3. Kiểm tra user mới tồn tại và có trạng thái `ACTIVE`.
  4. Kiểm tra user mới đã gia nhập Clan và có trạng thái `MembershipStatus.ACTIVE`. Nếu chưa hoặc đang PENDING/BANNED trả về `400 NEW_OWNER_NOT_CLAN_MEMBER`.
  5. Cập nhật `clan.ownerId = newOwnerUserId`.
  6. Tự động gán quyền `CLAN_ADMINISTRATOR` cho cả chủ sở hữu mới và chủ sở hữu cũ (đảm bảo chủ cũ vẫn có quyền quản trị dòng họ sau khi nhượng quyền).
  7. Toàn bộ lịch sử giao dịch và quyền lợi gói cước của Clan được giữ nguyên vẹn (xem endpoint 13).

- **Response thành công:** **HTTP 200** OK, `ApiResponse<ClanResponse>`:

```json
{
  "status": 200,
  "message": "Success",
  "data": {
    "id": 10,
    "name": "Dòng họ Nguyễn Văn",
    "code": "NGUYENVAN",
    "description": "Dòng họ tại Hà Nội",
    "avatarUrl": "https://cdn.example.com/clan/avatar.png",
    "coverUrl": "https://cdn.example.com/clan/cover.png",
    "ownerId": 15
  },
  "timestamp": "2026-11-07T15:00:00"
}
```

- **Lỗi có thể gặp:**

| HTTP | errorCode | Khi nào |
|------|-----------|---------|
| 400 | `CLAN_OWNER_SAME_USER` | `newOwnerUserId` trùng với ID của owner hiện tại |
| 400 | `NEW_OWNER_NOT_CLAN_MEMBER` | User nhận chuyển nhượng chưa phải là thành viên `ACTIVE` của Clan |
| 401 | `UNAUTHORIZED` | Thiếu hoặc hết hạn JWT |
| 403 | `ACCESS_DENIED` | Caller không phải là chủ sở hữu hiện tại của Clan |
| 404 | `RESOURCE_NOT_FOUND` | Clan hoặc User nhận chuyển nhượng không tồn tại |

---

## 13. GET /api/v1/clans/{clanId}/subscription-orders: Lịch sử gói cước của Clan

- Lấy danh sách toàn bộ các đơn hàng và giao dịch thanh toán gói cước (`SubscriptionOrder`) gắn liền với Clan.
- **Lưu ý FE quan trọng:** Toàn bộ đơn hàng gói cước được lưu trữ theo `clanId`, do đó khi dòng họ chuyển giao chủ sở hữu (`transfer-ownership`), lịch sử mua gói, quyền hạn và hạn mức của dòng họ **không bao giờ bị mất**.
- **Xác thực / Quyền:** Bắt buộc JWT; Caller phải là **Owner** hoặc mang role quản trị (`CLAN_ADMINISTRATOR`, `CLAN_MANAGER`) trong Clan.
- **Path params:** `clanId` (Long, bắt buộc) - ID của Clan.
- **Query params:**

| Param | Kiểu | Mặc định | Giới hạn |
|-------|------|----------|----------|
| `page` | number | 0 | ≥ 0 |
| `size` | number | 20 | 1 – 100 |

- **Response thành công:** **HTTP 200** OK, `ApiResponse<PageResponse<SubscriptionOrderResponse>>`:

```json
{
  "status": 200,
  "message": "Success",
  "data": {
    "content": [
      {
        "id": 101,
        "orderCode": "ORD-20261107-001",
        "clanId": 10,
        "planCode": "PRO_YEARLY",
        "planName": "Gói Chuyên Nghiệp 1 Năm",
        "amount": 1200000,
        "currency": "VND",
        "orderState": "COMPLETED",
        "paymentGateway": "VNPAY",
        "createdAt": "2026-11-01T08:30:00",
        "paidAt": "2026-11-01T08:35:00"
      }
    ],
    "pageNumber": 0,
    "pageSize": 20,
    "totalElements": 1,
    "totalPages": 1,
    "last": true
  },
  "timestamp": "2026-11-07T15:00:00"
}
```

- **Lỗi có thể gặp:** 401 (chưa đăng nhập), 403 (không phải quản trị viên clan), 404 (clan không tồn tại).

---

## Điểm cần xác nhận

- `[CẦN XÁC NHẬN]` `CreateClanRequest.code` không bắt buộc nhưng `Clan.code` là `nullable=false, unique=true`; bỏ trống `code` có thể gây 500 (DataIntegrityViolation chưa được handler bắt). FE nên luôn gửi `code`.
- `[CẦN XÁC NHẬN]` `GET /api/v1/clans` trả mọi clan cho mọi user đăng nhập — cần xác nhận đây là chủ đích (không có filter membership).
- `[CẦN XÁC NHẬN]` Không có API xem danh sách clan mà user thuộc về; cần bổ sung nếu FE cần màn hình "Clan của tôi".
- `[CẦN XÁC NHẬN]` Xóa clan hiện bị khóa hoàn toàn (`CLAN_DELETE_BLOCKED`).

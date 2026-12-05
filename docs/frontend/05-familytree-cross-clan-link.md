# 05g — FamilyTree: Liên kết và tra cứu họ hàng liên Clan (Cross-Clan Kinship)

> **2026-12-05 — Luồng cũ đã ngừng:** BE đã gỡ `genealogy-link-requests`, `linkedClanId` và quyền `ClanSharingGrant` ở runtime. Các bảng/migration lịch sử vẫn còn để đối soát. Nội dung bên dưới là tài liệu lịch sử; điều hướng cây hiện dùng `TREE_NAVIGATION_LINK`.

> **2026-11-14 — Luồng mã GLK đã bị gỡ khỏi backend.** Toàn bộ endpoint `genealogy-link-invitations`, service, DTO, repository và entity tương ứng đã xóa. Các phần GLK bên dưới chỉ là tài liệu lịch sử, không dùng để tích hợp. Luồng điều hướng cây hiện tại dùng `TNL-…`, xem [liên kết điều hướng cây](../tree-navigation-links-plan-2026-11-11.md). Migration V17 và dữ liệu lịch sử được giữ; API yêu cầu liên kết trực tiếp `genealogy-link-requests` là luồng riêng, không bị xóa trong thay đổi này.

> Nguồn: `GenealogyLinkInvitationController.java`, `GenealogyLinkController.java`, `ClanKinshipController.java`, `GenealogyLinkInvitation.java`, `GenealogyLinkRequest.java`, `ClanSharingGrant.java`.
> Cập nhật mới nhất: 2026-11-07 (Bổ sung cơ chế Mã Mời Liên Kết Gia Phả `GLK-XXXXXXXX`).

---

## Tổng quan kiến trúc

Trong văn hóa dòng họ Việt Nam, nhiều dòng họ có quan hệ thông gia (vợ - chồng), kết nghĩa, hoặc chia nhánh tổ tiên từ nhiều đời trước.
Hệ thống VietLineage cung cấp 2 cơ chế liên kết gia phả:

1. **Cơ chế Mã mời (Khuyến nghị cho Frontend / UX người dùng)**:
   - **Bên tạo mã (Clan B)**: Chọn một thành viên trong dòng họ mình (ví dụ bà *Trần Thị B*) rồi bấm **"Tạo mã liên kết"**. Hệ thống sinh một mã mời ngẫu nhiên an toàn (ví dụ: `GLK-K7X9PQ2A`) có thời hạn (mặc định 7 ngày).
   - **Chia sẻ mã**: Bên tạo mã gửi mã `GLK-K7X9PQ2A` cho bên đối tác qua Zalo/Tin nhắn. **Không bên nào cần phải biết trước `clanId` hay `targetMemberId` nội bộ của nhau**.
   - **Bên nhận mã (Clan A)**:
     - Nhập mã để **Xem trước thông tin (Preview)**: Tên dòng họ bên mời, tên & giới tính thành viên cần nối, quan hệ đề xuất, thời hạn mã.
     - Chọn thành viên tương ứng trong dòng họ mình (ví dụ ông *Lê Văn A*) và bấm **"Xác nhận liên kết"**.
   - **Kích hoạt tự động**: Khi bên nhận xác nhận, hệ thống tự động:
     - Đổi trạng thái mã mời sang `ACCEPTED`.
     - Tạo bản ghi yêu cầu liên kết `GenealogyLinkRequest` trạng thái `ACCEPTED`.
     - Kích hoạt quyền chia sẻ gia phả hai chiều `ClanSharingGrant` giữa 2 Clan.
     - Cho phép thành viên 2 bên tra cứu quan hệ họ hàng xuyên Clan (`GET /api/v1/clans/{clanId}/kinship?linkedClanId=...`).

2. **Cơ chế Gửi yêu cầu trực tiếp (Internal / Admin)**:
   - Chủ sở hữu Clan gửi yêu cầu qua `POST /api/v1/clans/{clanId}/genealogy-link-requests` khi đã biết `targetClanId` và `targetMemberId`.
   - Clan đối tác vào tab Yêu cầu đến để duyệt (`ACCEPT`) hoặc từ chối (`REJECT`).

3. **Thu hồi liên kết (Revocation)**:
   - Bất kỳ lúc nào, Chủ sở hữu của một trong hai Clan đều có quyền đơn phương thu hồi liên kết (`DELETE /api/v1/clans/{clanId}/genealogy-link-requests/{requestId}/sharing-grant`). Ngay lập tức, việc tra cứu liên Clan giữa 2 bên sẽ bị ngắt.

---

## Bảng đối chiếu Enums

### `GenealogyLinkInvitationStatus`
| Giá trị | Ý nghĩa |
|---------|---------|
| `PENDING` | Mã mời đang còn hiệu lực, chờ bên đối tác nhập và kết nối |
| `ACCEPTED` | Đã ghép đôi thành công, liên kết gia phả đang hoạt động |
| `EXPIRED` | Mã mời đã quá hạn sử dụng |
| `CANCELLED` | Bên tạo đã chủ động hủy mã mời trước khi có người nhận |

### `RelationshipType`
| Giá trị | Ý nghĩa |
|---------|---------|
| `SPOUSE` | Liên kết hôn nhân / thông gia (vợ - chồng) |
| `PARENT_CHILD` | Liên kết cha/mẹ - con giữa 2 dòng họ |

---

## Luồng gọi API chuẩn trên Frontend (Cơ chế Mã Mời)

```
[ Clan Trần (Bên tạo mã) ]
1. Chọn thành viên: Trần Thị B (ID: 205)
2. POST /api/v1/clans/2/genealogy-link-invitations
   Body: { memberId: 205, relationshipType: "SPOUSE", note: "Gả con gái họ Trần", expiresInDays: 7 }
   → Nhận được response chứa code: "GLK-K7X9PQ2A"
3. Gửi mã "GLK-K7X9PQ2A" cho chủ họ Lê

[ Clan Lê (Bên nhận mã) ]
4. Nhập mã để xem trước:
   GET /api/v1/genealogy-link-invitations/code/GLK-K7X9PQ2A
   → Hiển thị card: "Dòng họ Trần mời kết nối với bà Trần Thị B (Nữ)"
5. Chọn thành viên đối ứng: Lê Văn A (ID: 101)
6. Bấm kết nối:
   POST /api/v1/clans/1/genealogy-link-invitations/accept
   Body: { inviteCode: "GLK-K7X9PQ2A", myMemberId: 101, note: "Đón dâu về họ Lê" }
   → Response: 200 OK (status: ACCEPTED, linkRequestId: 12)

[ Thành viên cả 2 Clan ]
7. Tra cứu họ hàng liên dòng họ:
   GET /api/v1/clans/1/kinship?settingsTreeId=10&fromMemberId=101&toMemberId=205&linkedClanId=2
   → Phân giải danh xưng chính xác: Lê Văn A xưng "chồng", Trần Thị B xưng "vợ".
```

---

## Chi tiết các API Mã Mời Liên Kết (Genealogy Link Invitations)

### 1. POST /api/v1/clans/{clanId}/genealogy-link-invitations: Tạo mã mời liên kết

- **Xác thực / Quyền:** Bắt buộc Bearer Token; chỉ **Owner Clan** (`clanId`).
- **Path params:** `clanId` (Long, bắt buộc) - Clan phát hành mã.
- **Request body (`CreateGenealogyLinkInvitationRequest`):**

| Field | Kiểu | Bắt buộc | Ràng buộc / Ý nghĩa |
|-------|------|----------|---------------------|
| `memberId` | number (Long) | Có | `@NotNull`, `@Positive`. Phải thuộc `clanId`, không bị archived/merged |
| `relationshipType` | string | Có | Bắt buộc `"SPOUSE"` hoặc `"PARENT_CHILD"` |
| `parentRole` | string | Không | `"FATHER"` hoặc `"MOTHER"` (khi `PARENT_CHILD`, nếu bỏ trống hệ thống tự suy diễn từ giới tính) |
| `parentageKind` | string | Không | `"BIOLOGICAL"` (mặc định) hoặc `"ADOPTIVE"` |
| `note` | string | Không | Tối đa 1000 ký tự |
| `expiresInDays` | number | Không | Thời hạn mã: từ 1 đến 30 ngày (mặc định: 7 ngày) |

- **Request Example:**
```json
{
  "memberId": 205,
  "relationshipType": "SPOUSE",
  "note": "Mời liên kết hôn phối cụ bà Trần Thị B",
  "expiresInDays": 7
}
```

- **Response thành công:** **HTTP 201 Created**, `ApiResponse<GenealogyLinkInvitationResponse>`:
```json
{
  "status": 201,
  "message": "Created",
  "data": {
    "id": 1,
    "code": "GLK-K7X9PQ2A",
    "clanId": 2,
    "clanName": "Dòng họ Trần",
    "memberId": 205,
    "memberName": "Trần Thị B",
    "relationshipType": "SPOUSE",
    "parentRole": null,
    "parentageKind": null,
    "status": "PENDING",
    "revision": 1,
    "note": "Mời liên kết hôn phối cụ bà Trần Thị B",
    "expiresAt": "2026-11-14T19:30:00",
    "acceptedClanId": null,
    "acceptedClanName": null,
    "acceptedMemberId": null,
    "acceptedMemberName": null,
    "acceptedByUserId": null,
    "acceptedByUserName": null,
    "acceptedAt": null,
    "linkRequestId": null,
    "createdByUserId": 15,
    "createdByUserName": "Trần Văn Chủ",
    "createdAt": "2026-11-07T19:30:00",
    "updatedAt": "2026-11-07T19:30:00"
  },
  "timestamp": "2026-11-07T19:30:00"
}
```

---

### 2. GET /api/v1/genealogy-link-invitations/code/{code}: Xem trước thông tin mã mời (Preview)

- Sử dụng khi bên nhận nhập mã mời vào ô tìm kiếm/nhập mã để xem thông tin trước khi quyết định kết nối.
- Không để lộ các thông tin nội bộ của Clan mời ngoài các thông tin cần thiết để xác minh.
- **Xác thực:** Bắt buộc Bearer Token của người dùng.
- **Path params:** `code` (String, bắt buộc) - Mã mời (ví dụ: `GLK-K7X9PQ2A`).
- **Response thành công:** **HTTP 200 OK**, `ApiResponse<GenealogyLinkInvitationPreviewResponse>`:

```json
{
  "status": 200,
  "message": "Success",
  "data": {
    "code": "GLK-K7X9PQ2A",
    "inviterClanId": 2,
    "inviterClanName": "Dòng họ Trần",
    "inviterMemberId": 205,
    "inviterMemberName": "Trần Thị B",
    "inviterMemberGender": "FEMALE",
    "relationshipType": "SPOUSE",
    "parentRole": null,
    "parentageKind": null,
    "note": "Mời liên kết hôn phối cụ bà Trần Thị B",
    "status": "PENDING",
    "expiresAt": "2026-11-14T19:30:00",
    "createdAt": "2026-11-07T19:30:00",
    "expired": false
  },
  "timestamp": "2026-11-07T19:35:00"
}
```

*(Lưu ý: FE cũng có thể dùng endpoint tương đương trong ngữ cảnh Clan: `GET /api/v1/clans/{clanId}/genealogy-link-invitations/preview?code=GLK-...`)*.

---

### 3. POST /api/v1/clans/{clanId}/genealogy-link-invitations/accept: Nhập mã và chấp nhận ghép nối

- Dành cho Chủ sở hữu Clan bên nhận ghép nối thành viên của mình với thành viên bên mời.
- **Xác thực / Quyền:** Bắt buộc Bearer Token; chỉ **Owner Clan** nhận (`clanId`).
- **Path params:** `clanId` (Long, bắt buộc) - ID của Clan chấp nhận liên kết.
- **Request body (`AcceptGenealogyLinkInvitationRequest`):**

| Field | Kiểu | Bắt buộc | Ràng buộc / Ý nghĩa |
|-------|------|----------|---------------------|
| `inviteCode` | string | Có | Mã mời hợp lệ (`@NotBlank`) |
| `myMemberId` | number (Long) | Có | ID thành viên trong Clan nhận (`@NotNull`, `@Positive`) |
| `note` | string | Không | Lời nhắn / ghi chú khi chấp nhận (tối đa 1000 ký tự) |

- **Request Example:**
```json
{
  "inviteCode": "GLK-K7X9PQ2A",
  "myMemberId": 101,
  "note": "Xác nhận kết duyên cụ ông Lê Văn A và cụ bà Trần Thị B"
}
```

- **Response thành công:** **HTTP 200 OK**, `ApiResponse<GenealogyLinkInvitationResponse>`:
```json
{
  "status": 200,
  "message": "Success",
  "data": {
    "id": 1,
    "code": "GLK-K7X9PQ2A",
    "clanId": 2,
    "clanName": "Dòng họ Trần",
    "memberId": 205,
    "memberName": "Trần Thị B",
    "relationshipType": "SPOUSE",
    "status": "ACCEPTED",
    "revision": 2,
    "expiresAt": "2026-11-14T19:30:00",
    "acceptedClanId": 1,
    "acceptedClanName": "Dòng họ Lê",
    "acceptedMemberId": 101,
    "acceptedMemberName": "Lê Văn A",
    "acceptedByUserId": 10,
    "acceptedByUserName": "Lê Văn Chủ",
    "acceptedAt": "2026-11-07T19:40:00",
    "linkRequestId": 12
  },
  "timestamp": "2026-11-07T19:40:00"
}
```

- **Các trường hợp lỗi phổ biến:**

| HTTP | message | Nguyên nhân |
|------|---------|-------------|
| 400 | `Cannot accept an invitation created by your own clan` | Tự nhập mã của chính clan mình tạo ra |
| 400 | `Invitation has expired` | Mã đã quá thời hạn sử dụng (`expiresAt`) |
| 400 | `Invitation is not pending: ACCEPTED` | Mã này đã được một clan khác chấp nhận trước đó |
| 400 | `Selected member does not belong to your clan` | `myMemberId` không thuộc về `clanId` hiện tại |
| 409 | `ACTIVE_LINK_EXISTS` | Giữa 2 thành viên này đã có liên kết đang hoạt động từ trước |
| 403 | `Access denied` | Caller không phải là Owner của Clan đang nhận |
| 404 | `GenealogyLinkInvitation not found` | Mã mời không tồn tại |

---

### 4. POST /api/v1/clans/{clanId}/genealogy-link-invitations/{id}/cancel: Hủy mã mời

- Chủ sở hữu Clan phát hành có thể hủy mã mời khi chưa có ai chấp nhận (`PENDING`).
- **Xác thực / Quyền:** Bắt buộc Bearer Token; chỉ **Owner Clan** phát hành.
- **Path params:**
  - `clanId`: ID clan phát hành.
  - `id`: ID của bản ghi invitation.
- **Response thành công:** **HTTP 200 OK**, trả về invitation với `status: "CANCELLED"`.

---

### 5. GET /api/v1/clans/{clanId}/genealogy-link-invitations: Danh sách mã mời của Clan

- Xem lịch sử các mã mời do Clan mình phát hành.
- **Xác thực / Quyền:** Thành viên Clan (Owner hoặc thành viên active).
- **Query params:**
  - `status` (optional): `PENDING`, `ACCEPTED`, `EXPIRED`, `CANCELLED`.
  - `page` (default 0), `size` (default 20, max 100).
- **Response:** **HTTP 200 OK**, `ApiResponse<PageResponse<GenealogyLinkInvitationResponse>>`.

---

### 6. DELETE /api/v1/clans/{clanId}/genealogy-link-requests/{requestId}/sharing-grant: Thu hồi liên kết chia sẻ

- Dùng khi 2 bên muốn ngắt kết nối chia sẻ gia phả (dù được tạo qua mã mời hay qua request trực tiếp).
- **Xác thực / Quyền:** Owner của 1 trong 2 Clan liên kết đều có quyền đơn phương ngắt.
- **Path params:** `clanId`, `requestId` (lấy từ trường `linkRequestId` của invitation).
- **Response:** **HTTP 204 No Content**.

---

### 7. GET /api/v1/clans/{clanId}/kinship: Tra cứu quan hệ họ hàng liên Clan

- Tra cứu danh xưng tôn ti và sơ đồ đường đi họ hàng giữa 2 thành viên liên dòng họ.
- **Xác thực / Quyền:** Bắt buộc Bearer Token; thành viên `ACTIVE` của `clanId`.
- **Query params:**
  - `settingsTreeId` (Long, bắt buộc): ID cây dùng làm chuẩn xưng hô.
  - `fromMemberId` (Long, bắt buộc): ID người xưng.
  - `toMemberId` (Long, bắt buộc): ID người được xưng.
  - `linkedClanId` (Long, bắt buộc khi khác clan): **ID của Clan đối tác đã kết nối**.
  - `kinshipVocabulary` (optional): `NORTHERN`, `CENTRAL`, `SOUTHERN`.
- **Response:** **HTTP 200 OK**, `ApiResponse<ClanKinshipResponse>` (xem chi tiết ở mục 7 của tài liệu trước).

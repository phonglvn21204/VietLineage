# 05b — FamilyTree: quan hệ, liên kết tài khoản, thứ tự anh chị em

> Cập nhật 2026-12-12: [Validate quan hệ, tra cứu cận huyết và ghi nhận lịch sử](../vietnam-consanguinity-api.md) bổ sung kiểm tra khi tạo/sửa/duyệt/nhập, historicalRecordReason chỉ owner xác nhận, warnings và affectedPartnerships. Áp dụng hợp đồng mới này cho các phần tương ứng bên dưới.

> Nguồn: `FamilyRelationshipController.java`, `MemberAccountLinkController.java`, `SiblingOrderController.java`; service impl tương ứng; DTO/enum.
> Đối chiếu cập nhật: 2026-10-20. Xem thêm [hướng dẫn tích hợp FE](05-familytree-integration-guide.md).

## Tổng quan

Nhóm này có **12 endpoint**, tất cả yêu cầu JWT. Quy tắc quyền giống [05a](05-familytree-trees-members.md): đọc = owner hoặc clan member `ACTIVE`; ghi = owner clan.

## Enum dùng trong nhóm

`RelationshipType`:

| Giá trị |
|---------|
| `PARENT_CHILD` |
| `SPOUSE` |
| `PARTNER` |
| `GUARDIAN` |
| `FOSTER_CARE` |
| `SIBLING_ASSERTION` |
| `ANCESTOR_ASSERTION` |
| `ADOPTIVE_PARENT` |
| `ADOPTIVE_CHILD` |
| `SIBLING` |
| `GRANDPARENT_GRANDCHILD` |
| `OTHER` |

**Không dùng các enum legacy trong form mới:** `ADOPTIVE_PARENT`, `ADOPTIVE_CHILD`, `SIBLING`, `GRANDPARENT_GRANDCHILD` vẫn tồn tại trong enum nhưng bị invariant từ chối. Dùng `PARENT_CHILD` với parentageKind phù hợp hoặc sourced assertion.

`RelationshipStatus`: `PROPOSED`, `ACCEPTED`, `DISPUTED`, `REJECTED`
`ParentageKind`: `BIOLOGICAL`, `ADOPTIVE`, `LEGAL`
`ParentRole`: `FATHER`, `MOTHER`, `UNSPECIFIED`
`PartnershipState`: `ACTIVE`, `DIVORCED`, `SEPARATED`, `WIDOWED`, `ANNULLED`, `ENDED`, `UNKNOWN`
`AccountLinkStatus`: `PENDING`, `CONFIRMED`, `REVOKED`
`GenealogyVisibility`: `MEMBERS_ONLY`, `RESTRICTED`

## Luồng gọi API điển hình

```
POST /family-members (xem 05a) cho từng người
→ POST /family-trees/{treeId}/relationships {fromMemberId, toMemberId,
                                             relationshipType: "PARENT_CHILD", parentageKind, parentRole}
→ POST /family-trees/{treeId}/sibling-orders (nếu cần thứ tự anh/chị/em)
→ GET  /family-trees/{treeId}/graph (xem 05a)

Liên kết tài khoản:
owner POST /family-trees/{treeId}/account-links {memberId, targetUserId}
→ target user POST .../account-links/{id}/confirm {expectedVersion}
```

---

## 1. POST /api/v1/family-trees/{treeId}/relationships: Tạo quan hệ

- Tạo cạnh quan hệ giữa 2 member trong cùng cây. Mặc định `status=ACCEPTED`, `visibility=MEMBERS_ONLY`.
- Với quan hệ đối xứng (`SPOUSE`, `PARTNER`, `SIBLING_ASSERTION`), nếu `fromMemberId > toMemberId` server **tự hoán đổi** để chuẩn hóa.
- Xác thực/quyền: Có — JWT; **owner clan**.
- Path params: `treeId` (Long, bắt buộc).
- Request body (`CreateFamilyRelationshipRequest`):

| Field | Kiểu | Bắt buộc | Ràng buộc / ghi chú |
|-------|------|----------|---------------------|
| `fromMemberId` | number (Long) | Có | `@NotNull`; member thuộc cây; với `PARENT_CHILD` đây là **cha/mẹ** |
| `toMemberId` | number (Long) | Có | `@NotNull`; member thuộc cây; với `PARENT_CHILD` đây là **con** |
| `relationshipType` | `RelationshipType` | Có | `@NotNull` |
| `parentageKind` | `ParentageKind` | Không | Chỉ hợp lệ với `PARENT_CHILD`, `SIBLING_ASSERTION`, `ANCESTOR_ASSERTION` |
| `parentRole` | `ParentRole` | Với PARENT_CHILD | Bắt buộc cùng parentageKind; các loại khác không được có parentRole |
| `visibility` | `GenealogyVisibility` | Không | mặc định `MEMBERS_ONLY`; `@NotNull` |
| `status` | `RelationshipStatus` | Không | mặc định `ACCEPTED` |
| `partnershipState` | `PartnershipState` | Với SPOUSE/PARTNER | **BẮT BUỘC** khi `relationshipType` là `SPOUSE` hoặc `PARTNER` (`ACTIVE`, `DIVORCED`, `SEPARATED`, `WIDOWED`, `ANNULLED`, `ENDED`, `UNKNOWN`). Không được để trống (thiếu sẽ bị 400 `Partnership state is required for SPOUSE/PARTNER`). |
| `otherParentId` | number (Long) | Với con ruột (BIOLOGICAL) | **BẮT BUỘC** khi `relationshipType == PARENT_CHILD` và `parentageKind == BIOLOGICAL`. ID của người cha/mẹ còn lại (phải là vợ/chồng đã có quan hệ `SPOUSE`/`PARTNER` ACCEPTED với `fromMemberId` trong Clan). Hệ thống sẽ tự động tạo luôn cạnh cha/mẹ thứ hai đối ứng cho người con. Với con nuôi (`ADOPTIVE`, `LEGAL`), trường này **không bắt buộc** (hỗ trợ cha/mẹ đơn thân). |
| `validFrom` | `GenealogyDate` | Không | |
| `validUntil` | `GenealogyDate` | Không | |
| `episode` | string | Không | ≤100; chỉ hợp lệ với partnership hoặc `PARENT_CHILD` có `parentageKind != BIOLOGICAL`; bỏ trống → server sinh UUID |
| `sourceNote` | string | Có | `@NotBlank`, `@Size(max=2000)`; được trim |
| `description` | string | Không | `@Size(max=255)` |
| `assertedGenerations` | integer | Không | 1–50 |

Field lạ → 400 `Unsupported relationship field`.

```json
{
  "fromMemberId": 490,
  "toMemberId": 500,
  "relationshipType": "PARENT_CHILD",
  "parentageKind": "BIOLOGICAL",
  "parentRole": "FATHER",
  "otherParentId": 491,
  "visibility": "MEMBERS_ONLY",
  "sourceNote": "Gia phả bản 1990",
  "description": "Cha ruột"
}
```
*(Trong đó `491` là ID người mẹ, đã kết hôn với `490`. Server sẽ tạo cạnh `490 -> 500` (FATHER) và tự động tạo thêm cạnh `491 -> 500` (MOTHER)).*

Quan hệ con nuôi (cha/mẹ đơn thân):

```json
{
  "fromMemberId": 490,
  "toMemberId": 502,
  "relationshipType": "PARENT_CHILD",
  "parentageKind": "ADOPTIVE",
  "parentRole": "FATHER",
  "visibility": "MEMBERS_ONLY",
  "sourceNote": "Quyết định nhận con nuôi năm 2010"
}
```
*(Không yêu cầu `otherParentId`).*

Quan hệ vợ/chồng:

```json
{
  "fromMemberId": 500,
  "toMemberId": 501,
  "relationshipType": "SPOUSE",
  "partnershipState": "ACTIVE",
  "validFrom": { "calendar": "SOLAR", "precision": "YEAR", "qualifier": "EXACT", "year": 1975 },
  "sourceNote": "Giấy đăng ký kết hôn"
}
```

- Response thành công: **HTTP 201**, body `ApiResponse<FamilyRelationshipResponse>` với `body.status=201`:

```json
{
  "status": 201,
  "message": "Created",
  "data": {
    "id": 700,
    "familyTreeId": 100,
    "version": 0,
    "fromMemberId": 490,
    "toMemberId": 500,
    "relationshipType": "PARENT_CHILD",
    "parentageKind": "BIOLOGICAL",
    "parentRole": "FATHER",
    "visibility": "MEMBERS_ONLY",
    "status": "ACCEPTED",
    "partnershipState": null,
    "validFrom": null,
    "validUntil": null,
    "episode": null,
    "sourceNote": "Gia phả bản 1990",
    "description": "Cha ruột",
    "assertedGenerations": null,
    "warnings": []
  },
  "timestamp": "2026-10-19T10:00:00"
}
```

- Lỗi có thể gặp:

| HTTP | errorCode | Khi nào |
|------|-----------|---------|
| 400 | `BAD_REQUEST` | Input sai; loại legacy; `episode`/`partnershipState` sai ngữ cảnh; thiếu parentageKind/parentRole; from/to trùng nhau |
| 400 | — | Field lạ / JSON sai |
| 401 | `UNAUTHORIZED` | Thiếu/hết hạn JWT |
| 403 | `ACCESS_DENIED` | Không phải owner |
| 404 | `RESOURCE_NOT_FOUND` | Cây hoặc member không tồn tại |
| 409 | `ANCESTRY_CYCLE` | Tạo vòng lặp tổ tiên |
| 409 | `DUPLICATE_RELATIONSHIP` | Trùng quan hệ ACCEPTED theo khóa nghiệp vụ |
| 409 | `PARENT_CONFLICT` | Đã có cha/mẹ ruột ACCEPTED với cùng vai trò FATHER/MOTHER |
| 409 | `PARENT_DATE_CONFLICT` | Ngày sinh cha/mẹ ruột không thể trước con |
| 409 | `MEMBER_ARCHIVED` | Đầu quan hệ đã archive hoặc merge |

- Lưu ý:
  - `warnings` do server tính (owner mới thấy): `UNUSUAL_BIOLOGICAL_PARENT_AGE_REVIEW_SOURCE`, `PARTNERSHIP_PERIODS_MAY_OVERLAP`.
  - Quy tắc chống trùng/vòng lặp nằm trong `FamilyRelationshipInvariantServiceImpl`. PATCH cũng có thể trả các mã 409 này. `GENEALOGY_CONFLICT` là lỗi ràng buộc DB được nhận diện.
  - Warning là cảnh báo, không chặn lưu. GET list dùng mapper trực tiếp nên không bảo đảm tính warning như GET detail/create/update.

---

## 2. PATCH /api/v1/family-trees/{treeId}/relationships/{id}: Sửa quan hệ

- PATCH theo mô hình merge: lấy response hiện tại làm nền, ghi đè các field gửi lên, validate lại toàn bộ.
- Xác thực/quyền: Có — JWT; **owner clan**.
- Path params: `treeId`, `id` (Long, bắt buộc).
- Request body: object có **`expectedVersion`** + ít nhất 1 field cần đổi:

| Field | Kiểu | Bắt buộc | Ràng buộc |
|-------|------|----------|-----------|
| `expectedVersion` | number (long) | Có | phải bằng `version` hiện tại |
| `fromMemberId` / `toMemberId` | number | Không | member cùng cây |
| `relationshipType` | `RelationshipType` | Không | |
| `parentageKind` | `ParentageKind` | Không | |
| `parentRole` | `ParentRole` | Không | |
| `visibility` | `GenealogyVisibility` | Không | |
| `status` | `RelationshipStatus` | Không | |
| `partnershipState` | `PartnershipState` | Không | |
| `validFrom` / `validUntil` | `GenealogyDate` | Không | |
| `episode` | string | Không | ≤100 |
| `sourceNote` | string | Không | 1–2000 |
| `description` | string | Không | ≤255 |
| `assertedGenerations` | integer | Không | 1–50 |

```json
{ "expectedVersion": 0, "status": "DISPUTED", "description": "Đang xác minh lại" }
```

- Response thành công: **HTTP 200**, `ApiResponse<FamilyRelationshipResponse>` với `version` mới.
- Lỗi có thể gặp:

| HTTP | errorCode | Khi nào |
|------|-----------|---------|
| 400 | `BAD_REQUEST` | Thiếu expectedVersion/không đủ field; field/kiểu sai; quan hệ không hợp lệ |
| 401 | `UNAUTHORIZED` | Thiếu/hết hạn JWT |
| 403 | `ACCESS_DENIED` | Không phải owner |
| 404 | `RESOURCE_NOT_FOUND` | Cây/quan hệ/member không tồn tại |
| 409 | `VERSION_CONFLICT` | Version không khớp (`Relationship has changed`) |

---

## 3. GET /api/v1/family-trees/{treeId}/relationships/{id}: Lấy quan hệ theo id

- Xác thực/quyền: Có — JWT; đọc được cây. Non-owner chỉ xem được quan hệ `ACCEPTED` + `MEMBERS_ONLY` và 2 member đều `MEMBERS_ONLY`, chưa archive; ngược lại **404**.
- Path params: `treeId`, `id` (Long, bắt buộc).
- Response thành công: **HTTP 200**, `ApiResponse<FamilyRelationshipResponse>`.
- Lỗi: 401; 404 (không tồn tại/không có quyền).

---

## 4. GET /api/v1/family-trees/{treeId}/relationships: Danh sách quan hệ (phân trang)

- Xác thực/quyền: Có — JWT; đọc được cây.
- Path params: `treeId` (Long, bắt buộc).
- Query params:

| Tên | Kiểu | Bắt buộc | Mặc định | Ràng buộc |
|-----|------|----------|----------|-----------|
| `page` | int | Không | `0` | `@Min(0)` |
| `size` | int | Không | `20` | `@Min(1)`, `@Max(100)` |

- Response thành công: **HTTP 200**, `ApiResponse<PageResponse<FamilyRelationshipResponse>>`, sắp xếp `id ASC`.
- Lọc tự động:
  - Owner: thấy tất cả quan hệ của cây (2 member chưa archive).
  - Non-owner: chỉ quan hệ `ACCEPTED`, `visibility=MEMBERS_ONLY`, cả 2 member `MEMBERS_ONLY`, chưa archive.
- Lỗi: 400; 401; 404.

---

## 5. GET /api/v1/family-trees/{treeId}/account-links: Danh sách liên kết tài khoản

- Owner thấy tất cả; user thường chỉ thấy link có `targetUserId = mình` và member `MEMBERS_ONLY`, chưa archive.
- Xác thực/quyền: Có — JWT; đọc được cây.
- Path params: `treeId` (Long, bắt buộc).
- Query params: `page` (mặc định 0, `@Min(0)`), `size` (mặc định 20, 1–100).
- Response thành công: **HTTP 200**, `ApiResponse<PageResponse<AccountLinkResponse>>` (sắp xếp `id ASC`):

```json
{
  "status": 200,
  "message": "Success",
  "data": {
    "content": [
      {
        "id": 800,
        "version": 0,
        "treeId": 100,
        "memberId": 500,
        "targetUserId": 102,
        "status": "PENDING",
        "confirmedAt": null,
        "revokedAt": null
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

- Lỗi: 400; 401; 404.

---

## 6. POST /api/v1/family-trees/{treeId}/account-links: Đề xuất liên kết member ↔ tài khoản

- Owner tạo đề xuất liên kết một member với một user. Link ở trạng thái `PENDING`; **chỉ user đích được confirm**.
- Xác thực/quyền: Có — JWT; **owner clan**.
- Path params: `treeId` (Long, bắt buộc).
- Request body (`AccountLinkRequest`):

| Field | Kiểu | Bắt buộc | Ràng buộc |
|-------|------|----------|-----------|
| `memberId` | number (Long) | Có | `@NotNull`; member cùng cây, chưa archive/chưa merge |
| `targetUserId` | number (Long) | Có | `@NotNull`; user `ACTIVE` |

```json
{ "memberId": 500, "targetUserId": 102 }
```

- Response thành công: **HTTP 201**, `ApiResponse<AccountLinkResponse>` (`body.status=201`), `status="PENDING"`.
- Lỗi có thể gặp:

| HTTP | errorCode | Khi nào |
|------|-----------|---------|
| 400 | — | Thiếu field/field lạ/JSON sai |
| 401 | `UNAUTHORIZED` | Thiếu/hết hạn JWT |
| 403 | `ACCESS_DENIED` | Không phải owner |
| 404 | `RESOURCE_NOT_FOUND` | Cây/member/user không tồn tại hoặc user không `ACTIVE` |
| 409 | `MEMBER_INACTIVE` | Member archived/đã merge |
| 409 | `LINK_TARGET_CANNOT_READ` | User đích không phải Owner và (không có membership ACTIVE **hoặc** hồ sơ không MEMBERS_ONLY) |
| 409 | `LINK_EXISTS` | Member đã có link confirmed; user đã có link confirmed trong cây; hoặc đã có PENDING cho cặp này |

---

## 7. GET /api/v1/family-trees/{treeId}/account-links/{id}: Lấy liên kết

- Owner hoặc đúng user đích được xem.
- Xác thực/quyền: Có — JWT.
- Path params: `treeId`, `id` (Long, bắt buộc).
- Response thành công: **HTTP 200**, `ApiResponse<AccountLinkResponse>`.
- Lỗi: 401; 404 (không tồn tại/không có quyền).

---

## 8. POST /api/v1/family-trees/{treeId}/account-links/{id}/confirm: Xác nhận liên kết

- **Chỉ user đích** (`targetUserId`) được confirm. Link chuyển `CONFIRMED`.
- Xác thực/quyền: Có — JWT; user đích.
- Path params: `treeId`, `id` (Long, bắt buộc).
- Request body (`ExpectedVersionRequest`):

| Field | Kiểu | Bắt buộc | Ràng buộc |
|-------|------|----------|-----------|
| `expectedVersion` | number (Long) | Có | `@NotNull`, `@Min(0)` |

```json
{ "expectedVersion": 0 }
```

- Response thành công: **HTTP 200**, `ApiResponse<AccountLinkResponse>` với `status="CONFIRMED"`, `confirmedAt` có giá trị.
- Lỗi có thể gặp:

| HTTP | errorCode | Khi nào |
|------|-----------|---------|
| 400 | — | Thiếu expectedVersion/field lạ |
| 401 | `UNAUTHORIZED` | Thiếu/hết hạn JWT hoặc caller không `ACTIVE` |
| 403 | `ACCESS_DENIED` | Không phải user đích (`Only the target account can confirm`) |
| 404 | `RESOURCE_NOT_FOUND` | Cây/link/member không tồn tại/không đọc được |
| 409 | `VERSION_CONFLICT` | Version không khớp |
| 409 | `LINK_NOT_PENDING` | Link không còn `PENDING` |
| 409 | `MEMBER_INACTIVE` | Member archived/merge |
| 409 | `LINK_EXISTS` | Member/user đã có link confirmed khác |

---

## 9. POST /api/v1/family-trees/{treeId}/account-links/{id}/revoke: Thu hồi liên kết

- User đích **hoặc owner clan** được revoke. Link chuyển `REVOKED`, xóa `confirmedUser/confirmedMember`.
- Xác thực/quyền: Có — JWT; user đích hoặc owner.
- Path params: `treeId`, `id` (Long, bắt buộc).
- Request body: `ExpectedVersionRequest` như mục 8.
- Response thành công: **HTTP 200**, `ApiResponse<AccountLinkResponse>` với `status="REVOKED"`, `revokedAt` có giá trị.
- Lỗi có thể gặp:

| HTTP | errorCode | Khi nào |
|------|-----------|---------|
| 400 | — | Thiếu expectedVersion |
| 401 | `UNAUTHORIZED` | Thiếu/hết hạn JWT |
| 403 | `ACCESS_DENIED` | Không phải user đích và không phải owner |
| 404 | `RESOURCE_NOT_FOUND` | Cây/link không tồn tại |
| 409 | `VERSION_CONFLICT` | Version không khớp |
| 409 | `LINK_REVOKED` | Link đã revoke trước đó |

---

## 10. POST /api/v1/family-trees/{treeId}/sibling-orders: Tạo thứ tự anh/chị/em

- Ghi nhận `olderMemberId` sinh trước `youngerMemberId` trong cùng nhóm con của `parentId`. Cả 2 phải có quan hệ `PARENT_CHILD` `ACCEPTED` với parent.
- Xác thực/quyền: Có — JWT; **owner clan**.
- Path params: `treeId` (Long, bắt buộc).
- Request body (`SiblingOrderRequest`):

| Field | Kiểu | Bắt buộc | Ràng buộc |
|-------|------|----------|-----------|
| `parentId` | number (Long) | Có | `@NotNull`; member cùng cây |
| `olderMemberId` | number (Long) | Có | `@NotNull`; member cùng cây |
| `youngerMemberId` | number (Long) | Có | `@NotNull`; member cùng cây, khác older |
| `sourceNote` | string | Có | `@NotBlank`, `@Size(max=2000)`; trim |
| `visibility` | `GenealogyVisibility` | Không | mặc định `MEMBERS_ONLY` |

```json
{
  "parentId": 490,
  "olderMemberId": 500,
  "youngerMemberId": 501,
  "sourceNote": "Gia phả 1990 ghi anh An sinh trước",
  "visibility": "MEMBERS_ONLY"
}
```

- Response thành công: **HTTP 201**, body `ApiResponse<SiblingOrderResponse>` với `body.status=201`:

```json
{
  "status": 201,
  "message": "Created",
  "data": {
    "id": 850,
    "version": 0,
    "parentId": 490,
    "olderMemberId": 500,
    "youngerMemberId": 501,
    "visibility": "MEMBERS_ONLY",
    "sourceNote": "Gia phả 1990 ghi anh An sinh trước"
  },
  "timestamp": "2026-10-19T10:00:00"
}
```

- Lỗi có thể gặp:

| HTTP | errorCode | Khi nào |
|------|-----------|---------|
| 400 | — | Thiếu field/field lạ/validation |
| 401 | `UNAUTHORIZED` | Thiếu/hết hạn JWT |
| 403 | `ACCESS_DENIED` | Không phải owner |
| 404 | `RESOURCE_NOT_FOUND` | Cây/member không tồn tại |
| 409 | `ORDER_SELF` | older = younger |
| 409 | `ORDER_PARENT_GROUP_REQUIRED` | Thiếu cạnh `PARENT_CHILD ACCEPTED` từ parent tới older/younger |
| 409 | `ORDER_DUPLICATE` | Cặp older→younger đã tồn tại |
| 409 | `ORDER_CYCLE` | Tạo vòng lặp thứ tự |
| 409 | `MEMBER_INACTIVE` | Member archived/merge |

---

## 11. GET /api/v1/family-trees/{treeId}/sibling-orders: Danh sách thứ tự anh/chị/em

- Xác thực/quyền: Có — JWT; đọc được cây.
- Path params: `treeId` (Long, bắt buộc).
- Query params: `page` (mặc định 0, `@Min(0)`), `size` (mặc định 20, 1–100).
- Response thành công: **HTTP 200**, `ApiResponse<PageResponse<SiblingOrderResponse>>` (sắp xếp `id ASC`).
- Lọc:
  - Owner: tất cả (3 member chưa archive).
  - Non-owner: chỉ `visibility=MEMBERS_ONLY`, 3 member đều `MEMBERS_ONLY`, chưa archive; `sourceNote` bị trả `null`.
- Lỗi: 400; 401; 404.

---

## 12. DELETE /api/v1/family-trees/{treeId}/sibling-orders/{id}: Xóa thứ tự

- Xác thực/quyền: Có — JWT; **owner clan**.
- Path params: `treeId`, `id` (Long, bắt buộc).
- Query params:

| Tên | Kiểu | Bắt buộc | Mặc định | Ràng buộc |
|-----|------|----------|----------|-----------|
| `expectedVersion` | long | Có | — | `@Min(0)`; thiếu → 400 |

- Response thành công: **HTTP 204 No Content**.
- Lỗi có thể gặp:

| HTTP | errorCode | Khi nào |
|------|-----------|---------|
| 400 | — | Thiếu/âm expectedVersion (ConstraintViolation) |
| 401 | `UNAUTHORIZED` | Thiếu/hết hạn JWT |
| 403 | `ACCESS_DENIED` | Không phải owner |
| 404 | `RESOURCE_NOT_FOUND` | Cây/order không tồn tại |
| 409 | `VERSION_CONFLICT` | Version không khớp |

---

---

## 13. POST /api/v1/clans/{clanId}/relationships: Tạo quan hệ cấp Clan (hỗ trợ xuyên cây)

- Tạo quan hệ giữa hai thành viên trong cùng một Clan. Đặc biệt hỗ trợ **quan hệ xuyên cây** (ví dụ cha ở Cây Chi 1, con hoặc vợ ở Cây Chi 2).
- **Xác thực / Quyền:** Bắt buộc JWT; chỉ **Owner Clan**.
- **Path params:** `clanId` (Long, bắt buộc).
- **Request body (`CreateFamilyRelationshipRequest`):** Tương tự endpoint 1 ở trên, áp dụng đầy đủ các business rules:
  - Thêm con ruột (`BIOLOGICAL`): bắt buộc có `otherParentId` (vợ/chồng đã kết hôn trong Clan), tự động tạo cạnh cha/mẹ thứ hai.
  - Con nuôi (`ADOPTIVE`, `LEGAL`): không bắt buộc vợ/chồng.
  - Thêm vợ/chồng (`SPOUSE`, `PARTNER`): bắt buộc có `partnershipState`.
- **Response:** HTTP 201 Created, `ApiResponse<FamilyRelationshipResponse>`.

---

## 14. GET /api/v1/clans/{clanId}/relationships: Danh sách quan hệ toàn Clan

- Liệt kê toàn bộ các quan hệ (nội bộ cây và xuyên cây) trong phạm vi dòng họ.
- **Xác thực / Quyền:** Bắt buộc JWT; Clan member `ACTIVE` hoặc Owner.
  - Thành viên thường: chỉ thấy quan hệ `MEMBERS_ONLY` và hai đầu mối chưa bị archive/ẩn.
  - Owner: thấy toàn bộ quan hệ (kể cả `RESTRICTED`).
- **Query params:** `page` (default 0), `size` (default 20, max 100).
- **Response:** HTTP 200 OK, `ApiResponse<PageResponse<FamilyRelationshipResponse>>`.

---

## 15. PATCH /api/v1/clans/{clanId}/relationships/{id}: Cập nhật quan hệ cấp Clan

- Sửa quan hệ cấp Clan (yêu cầu optimistic locking `expectedVersion`).
- **Xác thực / Quyền:** Bắt buộc JWT; chỉ **Owner Clan**.
- **Request body (JSON):** Chứa `expectedVersion` và các trường cần sửa (`sourceNote`, `description`, `status`, `partnershipState`,...).
- **Response:** HTTP 200 OK, `ApiResponse<FamilyRelationshipResponse>`.

---

## 16. GET /api/v1/clans/{clanId}/family-members: Tìm kiếm thành viên toàn Clan (Clan Member Picker)

- API chuyên dụng cho Frontend hiển thị Modal/Picker tìm kiếm thành viên trên toàn bộ các cây gia phả của Clan (dùng khi liên kết quan hệ xuyên cây, tìm đối tượng gán kết hôn, con nuôi,...).
- **Xác thực / Quyền:** Bắt buộc JWT; Clan member `ACTIVE` hoặc Owner.
- **Path params:** `clanId` (Long, bắt buộc).
- **Query params:**

| Param | Kiểu | Mặc định | Ý nghĩa |
|-------|------|----------|---------|
| `q` | string | `""` | Từ khóa tìm kiếm theo tên thành viên (không dấu/có dấu) |
| `treeId` | number | null | Lọc theo cây cụ thể (nếu để trống sẽ tìm trên mọi cây của Clan) |
| `page` | number | 0 | Số trang |
| `size` | number | 20 | Số lượng (max 100) |

- **Response:** HTTP 200 OK, `ApiResponse<PageResponse<ClanMemberSearchResponse>>`:

```json
{
  "status": 200,
  "message": "Success",
  "data": {
    "content": [
      {
        "member": {
          "id": 101,
          "familyTreeId": 10,
          "fullName": "Nguyễn Văn An",
          "gender": "MALE",
          "dateOfBirth": "1980-01-01"
        },
        "treeId": 10,
        "treeName": "Chi Trưởng - Hà Nội"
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

---

## Những điểm đã xác nhận từ code

- Các mã lỗi invariant đã liệt kê ở mục tạo quan hệ; FE xử lý cả ở PATCH và duyệt proposal.
- `AccountLinkResponse` không trả người đề xuất; không có field `proposedByUserId`.
- Sibling order yêu cầu hai cạnh PARENT_CHILD ACCEPTED cùng parent, không giới hạn parentageKind.
- Không có DELETE relationship hoặc PATCH sibling order; xóa khai báo thứ tự rồi tạo lại là hai request riêng, không phải một transaction.

# 05c — FamilyTree: yêu cầu xóa thông tin định danh & đề xuất thay đổi

> Nguồn: `MemberPrivacyController.java`, `ChangeProposalController.java`; `MemberPrivacyServiceImpl`, `ChangeProposalServiceImpl`; DTO/enum.
> Đối chiếu cập nhật: 2026-10-20. Xem [hướng dẫn luồng FE](05-familytree-integration-guide.md).

## Tổng quan

**9 endpoint**: 4 privacy request + 5 change proposal (bao gồm lịch sử thay đổi). Tất cả yêu cầu JWT. Proposal theo quyền đọc cây/người gửi, duyệt và audit chỉ Owner. Privacy dùng quyền Owner/người yêu cầu/self-link như từng endpoint dưới đây; không áp dụng một rule đọc/ghi chung cho cả nhóm.

## Enum

`PrivacyRequestStatus`: `PENDING`, `PROCESSING`, `REQUIRES_MANUAL_REVIEW`, `COMPLETED`
`ProposalAction`: `PATCH_MEMBER`, `CREATE_RELATIONSHIP`, `PATCH_RELATIONSHIP`
`ReviewDecision`: `APPROVED`, `REJECTED`, `REQUEST_CHANGES`
`ChangeProposalStatus`: `DRAFT`, `PENDING`, `APPROVED`, `REJECTED`, `CANCELLED`

---

## 1. POST /api/v1/family-trees/{treeId}/privacy-requests: Gửi yêu cầu xóa thông tin định danh

- Owner clan **hoặc user có account link `CONFIRMED`** với member được gửi. Tạo request `PENDING`; không xóa ngay.
- `scope` luôn là `DIRECT_IDENTIFIERS` (server không nhận scope từ client).
- Xác thực/quyền: Có — JWT; owner hoặc self-link confirmed.
- Path params: `treeId` (Long, bắt buộc).
- Request body (`MemberPrivacyRequestBody`):

| Field | Kiểu | Bắt buộc | Ràng buộc |
|-------|------|----------|-----------|
| `memberId` | number (Long) | Có | `@NotNull`; member cùng cây |
| `reason` | string | Có | `@NotBlank`, `@Size(max=2000)` |

Field lạ → 400 `Unsupported privacy field`.

```json
{ "memberId": 500, "reason": "Theo yêu cầu của gia đình" }
```

- Response thành công: **HTTP 201**, body `ApiResponse<PrivacyRequestResponse>` với `body.status=201`. **Lưu ý:** `ApiResponse.created()` đặt body.status=201, không phải 200.

```json
{
  "status": 201,
  "message": "Created",
  "data": {
    "id": 900,
    "version": 0,
    "memberId": 500,
    "memberVersion": 3,
    "status": "PENDING",
    "scope": "DIRECT_IDENTIFIERS",
    "externalCopiesAttested": false,
    "completedAt": null,
    "purgeNotBefore": null
  },
  "timestamp": "2026-10-19T10:00:00"
}
```

- Lỗi có thể gặp:

| HTTP | errorCode | Khi nào |
|------|-----------|---------|
| 400 | — | Validation/field lạ |
| 401 | `UNAUTHORIZED` | Thiếu/hết hạn JWT |
| 403 | `ACCESS_DENIED` | Không phải owner và không có self-link confirmed |
| 404 | `RESOURCE_NOT_FOUND` | Cây/member không tồn tại |
| 409 | `PRIVACY_REQUEST_EXISTS` | Member đã xóa định danh hoặc đang có request `PENDING`/`PROCESSING`/`REQUIRES_MANUAL_REVIEW` |

---

## 2. GET /api/v1/family-trees/{treeId}/privacy-requests/{id}: Chi tiết yêu cầu

- Owner xem mọi request; user thường chỉ xem request do mình tạo (ngược lại **404**).
- Xác thực/quyền: Có — JWT.
- Path params: `treeId`, `id` (Long, bắt buộc).
- Response thành công: **HTTP 200**, `ApiResponse<PrivacyRequestResponse>`.
- Lỗi: 401; 404.

---

## 3. GET /api/v1/family-trees/{treeId}/privacy-requests: Danh sách yêu cầu

- Owner: tất cả request của cây. Non-owner: chỉ request do mình tạo.
- Xác thực/quyền: Có — JWT; Owner xem tất cả, người yêu cầu xem của mình. Luồng list privacy không gọi requireRead membership của cây.
- Path params: `treeId` (Long, bắt buộc).
- Query params: `page` (mặc định 0, `@Min(0)`), `size` (mặc định 20, 1–100). Sắp xếp `id ASC`.
- Response thành công: **HTTP 200**, `ApiResponse<PageResponse<PrivacyRequestResponse>>`.
- Lỗi: 400; 401; 404.

---

## 4. POST /api/v1/family-trees/{treeId}/privacy-requests/{id}/process: Xử lý yêu cầu xóa

- **Owner clan** thực hiện. Quy trình:
  1. Kiểm tra version request + version member, `status != COMPLETED`, số reference ≤ 20.000.
  2. Đánh dấu member `archived=true`, `visibility=RESTRICTED`, `erasurePending=true`.
  3. Nếu `externalCopiesHandled=false` **hoặc** member đã merge **hoặc** có reference không an toàn → `REQUIRES_MANUAL_REVIEW` (chưa xóa dữ liệu).
  4. Nếu an toàn → `PROCESSING`; không có file private thì có thể gỡ định danh và trả `COMPLETED` ngay.
  5. Có file private: giữ hold, trả `PROCESSING` kèm `purgeNotBefore` (khoảng 6 phút để URL đã cấp hết hiệu lực, gồm dư thời gian lệch đồng hồ). Sau mốc này, GET lại request/version rồi gọi process để purge file và hoàn tất.
- Xác thực/quyền: Có — JWT; **owner clan**.
- Path params: `treeId`, `id` (Long, bắt buộc).
- Request body (`PrivacyProcessRequest`):

| Field | Kiểu | Bắt buộc | Ràng buộc |
|-------|------|----------|-----------|
| `expectedVersion` | number (Long) | Có | `@NotNull`, `@Min(0)`; version của request |
| `expectedMemberVersion` | number (Long) | Có | `@NotNull`, `@Min(0)`; version của member |
| `externalCopiesHandled` | boolean | Không | mặc định `false`; phải `true` để xóa tự động |
| `confirmation` | string | Có | `@NotBlank`, đúng chuỗi `REMOVE_DIRECT_IDENTIFIERS` |

Field lạ → 400 `Unsupported privacy process field`.

```json
{
  "expectedVersion": 0,
  "expectedMemberVersion": 3,
  "externalCopiesHandled": true,
  "confirmation": "REMOVE_DIRECT_IDENTIFIERS"
}
```

- Response thành công: **HTTP 200**, `ApiResponse<PrivacyRequestResponse>`:

```json
{
  "status": 200,
  "message": "Success",
  "data": {
    "id": 900,
    "version": 1,
    "memberId": 500,
    "memberVersion": 4,
    "status": "COMPLETED",
    "scope": "DIRECT_IDENTIFIERS",
    "externalCopiesAttested": true,
    "completedAt": "2026-10-19T10:05:00",
    "purgeNotBefore": null
  },
  "timestamp": "2026-10-19T10:05:00"
}
```

- Lỗi có thể gặp:

| HTTP | errorCode | Khi nào |
|------|-----------|---------|
| 400 | — | Validation/field lạ/`confirmation` sai |
| 401 | `UNAUTHORIZED` | Thiếu/hết hạn JWT |
| 403 | `ACCESS_DENIED` | Không phải owner |
| 404 | `RESOURCE_NOT_FOUND` | Cây/request không tồn tại |
| 409 | `VERSION_CONFLICT` | Request hoặc member version không khớp |
| 409 | `PRIVACY_ALREADY_COMPLETED` | Request đã `COMPLETED` |
| 409 | `PRIVACY_REFERENCE_LIMIT` | >20.000 evidence/quan hệ/sibling order/proposal liên quan |

- Lưu ý:
  - Xóa gồm: tên, evidence (title/description/url/file), quan hệ & sibling order (sourceNote), proposal (title/description/payload), merge snapshot, account link, media/event liên quan, thông tin cá nhân của member, `user=null`. Graph quan hệ **không** bị xóa — tài liệu không đảm bảo ẩn danh hoàn toàn.
  - Response `PROCESSING` + `purgeNotBefore` ≠ lỗi; GET chỉ đọc trạng thái, không tự hoàn tất. Cần gọi process tiếp với version mới.
  - `externalCopiesAttested` là xác nhận của người xử lý; backend không kiểm chứng bản sao bên ngoài. Lỗi storage có thể xảy ra sau khi hold đã commit: đọc lại request/member trước khi thử tiếp.

---

## 5. POST /api/v1/family-trees/{treeId}/proposals: Tạo đề xuất thay đổi

- Bất kỳ ai **đọc được cây** (owner hoặc member `ACTIVE`) đều có thể đề xuất; đề xuất ở trạng thái `PENDING`, owner duyệt sau.
- Xác thực/quyền: Có — JWT; đọc được cây.
- Path params: `treeId` (Long, bắt buộc).
- Request body (`ProposalRequest`):

| Field | Kiểu | Bắt buộc | Ràng buộc |
|-------|------|----------|-----------|
| `action` | `ProposalAction` | Có | `@NotNull` |
| `targetId` | number (Long) | Tùy action | `PATCH_MEMBER`/`PATCH_RELATIONSHIP`: bắt buộc; `CREATE_RELATIONSHIP`: phải null |
| `title` | string | Có | `@NotBlank`, `@Size(max=255)`; được chuẩn hóa hiển thị |
| `description` | string | Không | `@Size(max=4000)` |
| `payload` | JSON object | Có | `@NotNull`, phải là object, **≤ 32.768 ký tự** khi serialize |

Field lạ → 400 `Unsupported proposal field`.

Payload theo action:
- `PATCH_MEMBER`: payload có thể chứa bất kỳ field nào của body `PATCH /family-members/{id}` (xem 05a), gồm `expectedVersion`.
- `CREATE_RELATIONSHIP`: payload đúng schema `CreateFamilyRelationshipRequest`; **không được** có `status`.
- `PATCH_RELATIONSHIP`: phải có `expectedVersion` (số nguyên ≥0), **không được** có `status`; payload merge lên quan hệ hiện tại.

```json
{
  "action": "CREATE_RELATIONSHIP",
  "title": "Bổ sung quan hệ cha-con",
  "description": "Theo gia phả 1990",
  "payload": {
    "fromMemberId": 490,
    "toMemberId": 500,
    "relationshipType": "PARENT_CHILD",
    "parentageKind": "BIOLOGICAL",
    "parentRole": "FATHER",
    "sourceNote": "Gia phả bản 1990"
  }
}
```

- Response thành công: **HTTP 201**, body `ApiResponse<ProposalResponse>`:

```json
{
  "status": 201,
  "message": "Created",
  "data": {
    "id": 950,
    "version": 0,
    "treeId": 100,
    "proposerId": 101,
    "action": "CREATE_RELATIONSHIP",
    "targetId": null,
    "title": "Bổ sung quan hệ cha-con",
    "description": "Theo gia phả 1990",
    "status": "PENDING",
    "payloadJson": "{\"fromMemberId\":490,\"toMemberId\":500,\"relationshipType\":\"PARENT_CHILD\",\"parentageKind\":\"BIOLOGICAL\",\"parentRole\":\"FATHER\",\"sourceNote\":\"Gia phả bản 1990\"}"
  },
  "timestamp": "2026-10-19T10:00:00"
}
```

- Lỗi có thể gặp:

| HTTP | errorCode | Khi nào |
|------|-----------|---------|
| 400 | `BAD_REQUEST` | Payload không phải object/quá 32.768 ký tự serialize; sai schema; thiếu `targetId`/`expectedVersion`; proposal quan hệ có `status` |
| 400 | — | Validation DTO/field lạ |
| 401 | `UNAUTHORIZED` | Thiếu/hết hạn JWT |
| 404 | `RESOURCE_NOT_FOUND` | Cây/member/quan hệ không tồn tại/không đọc được |

- Lưu ý: `payloadJson` là **chuỗi JSON** (không phải object); FE cần `JSON.parse` lần nữa. Server chuẩn hóa `title` qua `VietnameseNameNormalizer.display`.
- Target và các member tham chiếu phải thuộc cây và đọc được. Tạo proposal không áp dụng thay đổi; các invariant được kiểm tra khi Owner approve.

---

## 6. GET /api/v1/family-trees/{treeId}/proposals/{id}: Chi tiết đề xuất

- Owner xem tất cả; non-owner chỉ xem proposal do mình tạo; nếu proposal gắn member/quan hệ không đọc được → **404**.
- Xác thực/quyền: Có — JWT.
- Path params: `treeId`, `id` (Long, bắt buộc).
- Response thành công: **HTTP 200**, `ApiResponse<ProposalResponse>` (`payloadJson` đầy đủ với owner/người đề xuất).
- Lỗi: 401; 404.

---

## 7. GET /api/v1/family-trees/{treeId}/proposals: Danh sách đề xuất

- Owner: tất cả; non-owner: chỉ proposal của mình và các member/quan hệ liên quan đều `MEMBERS_ONLY`, chưa archive, quan hệ `ACCEPTED`.
- Với cả Owner và non-owner, `payloadJson` **luôn null** trong list. Gọi GET detail để lấy payload.
- Xác thực/quyền: Có — JWT; đọc được cây.
- Path params: `treeId` (Long, bắt buộc).
- Query params: `page` (mặc định 0, `@Min(0)`), `size` (mặc định 20, 1–100). Sắp xếp `id ASC`.
- Response thành công: **HTTP 200**, `ApiResponse<PageResponse<ProposalResponse>>`.
- Lỗi: 400; 401; 404.

---

## 8. POST /api/v1/family-trees/{treeId}/proposals/{id}/review: Duyệt / từ chối đề xuất

- **Owner clan** duyệt. `APPROVED` sẽ áp dụng thay đổi thật (gọi service member/relationship); `REJECTED` từ chối; `REQUEST_CHANGES` đưa proposal về `DRAFT` (không có endpoint resubmit — FE tạo proposal mới).
- Xác thực/quyền: Có — JWT; **owner clan**.
- Path params: `treeId`, `id` (Long, bắt buộc).
- Request body (`ProposalReviewRequest`):

| Field | Kiểu | Bắt buộc | Ràng buộc |
|-------|------|----------|-----------|
| `expectedVersion` | number (Long) | Có | `@NotNull`, `@Min(0)` |
| `decision` | `ReviewDecision` | Có | `@NotNull` |
| `comment` | string | Có | `@NotBlank`, `@Size(max=2000)`; trim; lưu vào ChangeReview |

Field lạ → 400 `Unsupported review field`.

```json
{ "expectedVersion": 0, "decision": "APPROVED", "comment": "Đã đối chiếu gia phả" }
```

- Response thành công: **HTTP 200**, `ApiResponse<ProposalResponse>` với `status` mới (`APPROVED`/`REJECTED`/`DRAFT`) và `version` tăng.
- Lỗi có thể gặp:

| HTTP | errorCode | Khi nào |
|------|-----------|---------|
| 400 | `BAD_REQUEST` | Validation; proposal legacy `action=null`; payload lưu hỏng; khi approve mà dữ liệu áp dụng không hợp lệ |
| 401 | `UNAUTHORIZED` | Thiếu/hết hạn JWT |
| 403 | `ACCESS_DENIED` | Không phải owner |
| 404 | `RESOURCE_NOT_FOUND` | Cây/proposal không tồn tại |
| 409 | `VERSION_CONFLICT` | Version không khớp |
| 409 | `PROPOSAL_NOT_PENDING` | Proposal không còn `PENDING` |

- Lưu ý: approve `PATCH_MEMBER` gọi thẳng service update (bỏ qua kiểm tra quyền owner của người đề xuất — owner đang duyệt nên hợp lệ); approve `CREATE_RELATIONSHIP` ép `status=ACCEPTED`; approve `PATCH_RELATIONSHIP` dùng payload merge.
- Khi `REQUEST_CHANGES`: `finalProposalId=null`, status `DRAFT`.
- `comment` được lưu vào ChangeReview nhưng ProposalResponse không trả comment/review history, và chưa có GET review. FE không thể hiển thị nội dung phản hồi bằng các endpoint hiện tại.

---

## 9. GET /api/v1/family-trees/{treeId}/history: Lịch sử thay đổi của cây

- **Owner clan** xem audit trail (`ModificationHistory`) của cây.
- Xác thực/quyền: Có — JWT; **owner clan**.
- Path params: `treeId` (Long, bắt buộc).
- Query params: `page` (mặc định 0, `@Min(0)`), `size` (mặc định 20, 1–100). Sắp xếp `id DESC`.
- Response thành công: **HTTP 200**, `ApiResponse<PageResponse<GenealogyHistoryResponse>>`:

```json
{
  "status": 200,
  "message": "Success",
  "data": {
    "content": [
      {
        "id": 1200,
        "actorId": 101,
        "actionType": "REVIEW_APPROVED",
        "entityType": "PROPOSAL",
        "entityId": 950,
        "oldValue": "{\"version\":0}",
        "newValue": "{\"version\":1}",
        "createdAt": "2026-10-19T10:05:00"
      }
    ],
    "pageNumber": 0,
    "pageSize": 20,
    "totalElements": 1,
    "totalPages": 1,
    "last": true
  },
  "timestamp": "2026-10-19T10:05:00"
}
```

- Lỗi: 400; 401; 403 (`ACCESS_DENIED` nếu không phải owner); 404.

---

## Giới hạn đã xác nhận từ code

- REQUEST_CHANGES đưa về DRAFT, chưa có API sửa/resubmit. FE tạo proposal mới nếu gửi lại nội dung đã sửa.
- Title được chuẩn hóa Unicode NFC, gộp khoảng trắng và trim, giữ nguyên kiểu chữ; chặn ký tự điều khiển.
- Không có scheduler tự hoàn tất privacy process trong luồng này. GET không kích hoạt process.
- Audit là metadata, không phải bản diff đầy đủ để khôi phục mọi field.

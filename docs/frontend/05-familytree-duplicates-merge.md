# 05d — FamilyTree: phát hiện trùng lặp, review & gộp member

> Nguồn: `MemberDuplicateController.java`, `DuplicateReviewController.java`, `MemberLifecycleController.java` (phần merge); `MemberDuplicateServiceImpl`, `DuplicateReviewServiceImpl`, `MemberLifecycleServiceImpl`; DTO/enum/support.
> Đối chiếu cập nhật: 2026-10-20. Xem [luồng review/merge FE](05-familytree-integration-guide.md).

## Tổng quan

**7 endpoint**: 1 tìm ứng viên trùng, 3 review trùng lặp, 3 merge (preview/merge/recovery). Tất cả yêu cầu JWT và **quyền owner clan** (kể cả đọc).

Điểm cốt lõi cần hiểu:

- Điểm `rankingScore` **chỉ để xếp hạng review thủ công**, không phải xác suất trùng và không phải quyền được merge.
- Không có endpoint merge tự động từ review; review chỉ ghi nhận `CONFIRMED`/`REJECTED`/`PENDING`; muốn gộp phải gọi `POST /merge` riêng.
- Merge là hành động **không thể hoàn tác tự động**: source bị archive + `mergedInto=target`; snapshot recovery chỉ để review thủ công.

## Enum

`DuplicateStatus`: `PENDING`, `CONFIRMED`, `REJECTED`, `MERGED`
`DuplicateReviewAction`: `DISMISS` (→`REJECTED`), `CONFIRM` (→`CONFIRMED`), `REOPEN` (→`PENDING`)
`DuplicateReviewCurrentness`: `CURRENT`, `STALE_CONTEXT`, `STALE_REVIEWER`, `NOT_A_CANDIDATE`
`DuplicateMatchSignal`: `NORMALIZED_FULL_NAME_MATCH`, `ALIAS_NAME_MATCH`, `BIRTH_DATE_MATCH`, `BIRTH_YEAR_MATCH`, `DEATH_DATE_MATCH`, `SHARED_PARENT`, `SHARED_PARTNER`
`DuplicateMatchWarning`: `MANUAL_REVIEW_REQUIRED`, `BIRTH_DATE_CONFLICT`, `DEATH_DATE_CONFLICT`, `GENDER_CONFLICT`, `PARTIAL_BIRTH_DATE_ONLY`, `SHARED_FAMILY_IS_NOT_IDENTITY`, `DIRECT_RELATIONSHIP_BETWEEN_PROFILES`

Điều kiện member "eligible" của **duplicate candidates/review**: cùng cây, `archived=false`, `mergedInto=null`, `erasurePending=false`, `directIdentifiersRemoved=false`, `unknownName=false`. Merge có kiểm tra riêng, không dùng nguyên bộ điều kiện của detector; xem preview và conflicts.

---

## 1. GET /api/v1/family-trees/{treeId}/members/{memberId}/duplicate-candidates: Tìm ứng viên trùng

- Quét toàn cây (tối đa 10.000 member, 20.000 alias, 40.000 quan hệ), chấm điểm các member giống `memberId`; ẩn các cặp đã bị chính caller `REJECTED` còn hiệu lực.
- Xác thực/quyền: Có — JWT; **owner clan**.
- Path params: `treeId`, `memberId` (Long, `@Min(1)`).
- Query params:

| Tên | Kiểu | Bắt buộc | Mặc định | Ràng buộc |
|-----|------|----------|----------|-----------|
| `limit` | int | Không | `20` | `@Min(1)`, `@Max(50)` |

Query param khác → 400 `Unsupported duplicate detection parameter`.

- Response thành công: **HTTP 200**, `ApiResponse<MemberDuplicateCandidatesResponse>`:

```json
{
  "status": 200,
  "message": "Success",
  "data": {
    "treeId": 100,
    "treeVersion": 42,
    "sourceMemberId": 500,
    "sourceVersion": 3,
    "detectionMethod": "EXACT_NORMALIZED_NAME_CONTEXT_V1",
    "totalCandidates": 1,
    "limit": 20,
    "hasMore": false,
    "candidates": [
      {
        "memberId": 501,
        "version": 1,
        "fullName": "Nguyễn Văn An",
        "rankingScore": 100,
        "signals": ["NORMALIZED_FULL_NAME_MATCH", "BIRTH_YEAR_MATCH", "SHARED_PARENT"],
        "warnings": ["MANUAL_REVIEW_REQUIRED"]
      }
    ]
  },
  "timestamp": "2026-10-19T10:00:00"
}
```

- Lỗi có thể gặp:

| HTTP | errorCode | Khi nào |
|------|-----------|---------|
| 400 | `BAD_REQUEST` | `limit` ngoài 1–50; query param lạ |
| 401 | `UNAUTHORIZED` | Thiếu/hết hạn JWT |
| 403 | `ACCESS_DENIED` | Không phải owner |
| 404 | `RESOURCE_NOT_FOUND` | Cây/member không tồn tại hoặc member không eligible |
| 409 | `DUPLICATE_SCAN_LIMIT_REACHED` | Cây vượt 10k member / 20k alias / 40k quan hệ |

---

## 2. GET /api/v1/family-trees/{treeId}/duplicate-reviews/preview: Xem trước cặp trùng

- Trả context hiện tại của cặp (`treeVersion`, version 2 member), `snapshotKey` (SHA-256 hex 64 ký tự) để gửi kèm khi decide, review đã có (nếu có) và danh sách action được phép.
- Xác thực/quyền: Có — JWT; **owner clan**.
- Path params: `treeId` (Long, `@Min(1)`).
- Query params (bắt buộc đủ, không thừa):

| Tên | Kiểu | Bắt buộc | Ràng buộc |
|-----|------|----------|-----------|
| `memberAId` | Long | Có | `@Min(1)` |
| `memberBId` | Long | Có | `@Min(1)`; khác `memberAId` |

- Response thành công: **HTTP 200**, `ApiResponse<DuplicateReviewPreviewResponse>`:

```json
{
  "status": 200,
  "message": "Success",
  "data": {
    "treeId": 100,
    "treeVersion": 42,
    "memberAId": 500,
    "aVersion": 3,
    "memberBId": 501,
    "bVersion": 1,
    "detectionMethod": "EXACT_NORMALIZED_NAME_CONTEXT_V1",
    "snapshotKey": "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef",
    "review": null,
    "match": {
      "rankingScore": 100,
      "signals": ["NORMALIZED_FULL_NAME_MATCH", "BIRTH_YEAR_MATCH"],
      "warnings": ["MANUAL_REVIEW_REQUIRED"]
    },
    "allowedActions": ["DISMISS", "CONFIRM"]
  },
  "timestamp": "2026-10-19T10:00:00"
}
```

- `allowedActions`:
  - `match` khác null → có `DISMISS`, `CONFIRM`.
  - Đã có review → thêm `REOPEN`.
  - `match=null` và chưa có review → mảng rỗng (không thể decide, trừ khi reopen row cũ).
  - `review` khác null chứa `currentness` (`CURRENT`/`STALE_CONTEXT`/`STALE_REVIEWER`/`NOT_A_CANDIDATE`).
- Lỗi có thể gặp:

| HTTP | errorCode | Khi nào |
|------|-----------|---------|
| 400 | `BAD_REQUEST` | Thiếu/thừa/sai kiểu query; 2 ID trùng nhau |
| 401 | `UNAUTHORIZED` | Thiếu/hết hạn JWT |
| 403 | `ACCESS_DENIED` | Không phải owner |
| 404 | `RESOURCE_NOT_FOUND` | Cây/member không tồn tại/không eligible |
| 409 | `DUPLICATE_SCAN_LIMIT_REACHED` | Vượt giới hạn quét |

- Lưu ý: request body raw không dùng ở endpoint này.

---

## 3. POST /api/v1/family-trees/{treeId}/duplicate-reviews: Ghi nhận quyết định review

- Ghi `CONFIRMED`/`REJECTED`/`PENDING` cho cặp member. **Không merge dữ liệu.**
- Body là JSON **chính xác 9 field, không thừa không thiếu**, ≤4096 ký tự:
  - `memberAId`, `memberBId`: số nguyên ≥1, khác nhau.
  - `action`: `DISMISS` | `CONFIRM` | `REOPEN`.
  - `expectedTreeVersion`, `expectedAVersion`, `expectedBVersion`: số nguyên ≥0, phải khớp dữ liệu hiện tại.
  - `expectedReviewVersion`: số nguyên ≥ -1; `-1` nếu chưa có review; nếu có review phải bằng `version` của review.
  - `detectionMethod`: phải đúng `EXACT_NORMALIZED_NAME_CONTEXT_V1`.
  - `snapshotKey`: chuỗi hex 64 ký tự lấy từ preview.
- Xác thực/quyền: Có — JWT; **owner clan**.
- Path params: `treeId` (Long, `@Min(1)`).
- Query params: không được gửi thêm (ngoài path).
- Request body:

```json
{
  "memberAId": 500,
  "memberBId": 501,
  "action": "CONFIRM",
  "expectedTreeVersion": 42,
  "expectedAVersion": 3,
  "expectedBVersion": 1,
  "expectedReviewVersion": -1,
  "detectionMethod": "EXACT_NORMALIZED_NAME_CONTEXT_V1",
  "snapshotKey": "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef"
}
```

- Response thành công:
  - Lần đầu tạo review → **HTTP 201**, body `ApiResponse<DuplicateReviewResponse>` với `body.status=201`.
  - Cập nhật/reopen review đã có → **HTTP 200**, `body.status=200`.
  - Response là `DuplicateReviewResponse`:

```json
{
  "status": 201,
  "message": "Created",
  "data": {
    "id": 1100,
    "treeId": 100,
    "sourceMemberId": 500,
    "duplicateMemberId": 501,
    "version": 0,
    "status": "CONFIRMED",
    "reviewedAt": "2026-10-19T10:00:00Z",
    "observedTreeVersion": 42,
    "observedSourceVersion": 3,
    "observedDuplicateVersion": 1,
    "detectionMethod": "EXACT_NORMALIZED_NAME_CONTEXT_V1",
    "currentness": "CURRENT"
  },
  "timestamp": "2026-10-19T10:00:00"
}
```

- Lỗi có thể gặp:

| HTTP | errorCode | Khi nào |
|------|-----------|---------|
| 400 | `BAD_REQUEST` | JSON thừa/thiếu field, trùng key, trailing token, sai kiểu, ID trùng, method/snapshotKey sai định dạng |
| 401 | `UNAUTHORIZED` | Thiếu/hết hạn JWT hoặc user không `ACTIVE` |
| 403 | `ACCESS_DENIED` | Không phải owner |
| 404 | `RESOURCE_NOT_FOUND` | Cây/member không tồn tại/không eligible |
| 409 | `VERSION_CONFLICT` | Tree/member/review version không khớp; `REOPEN` nhưng chưa có review |
| 409 | `DUPLICATE_CONTEXT_CHANGED` | `detectionMethod`/`snapshotKey` không khớp context hiện tại |
| 409 | `DUPLICATE_NOT_A_CANDIDATE` | `DISMISS`/`CONFIRM` nhưng cặp không còn là ứng viên |
| 409 | `STATE_UNCHANGED` | Status không đổi, cùng context, cùng reviewer |
| 409 | `DUPLICATE_SCAN_LIMIT_REACHED` | Vượt giới hạn quét |

- Lưu ý: `sourceMemberId`/`duplicateMemberId` trong response luôn theo thứ tự id nhỏ → lớn; không nhất thiết trùng thứ tự A/B gửi lên.
- snapshotKey trong ví dụ chỉ minh họa định dạng. Request thật phải lấy nguyên detectionMethod/snapshotKey và các version từ preview mới nhất; không dùng chuỗi mẫu để POST.

---

## 4. GET /api/v1/family-trees/{treeId}/duplicate-reviews: Danh sách review

- Chỉ trả review `recordOrigin=MVP` với cả 2 member eligible. Có thể lọc status.
- Xác thực/quyền: Có — JWT; **owner clan**.
- Path params: `treeId` (Long, `@Min(1)`).
- Query params:

| Tên | Kiểu | Bắt buộc | Mặc định | Ràng buộc |
|-----|------|----------|----------|-----------|
| `status` | `DuplicateStatus` | Không | — | **không chấp nhận `MERGED`** |
| `page` | int | Không | `0` | ≥0; `page*size` ≤ `Integer.MAX_VALUE` |
| `size` | int | Không | `20` | 1–50 |

Sai/thiếu ràng buộc → 400 `Invalid duplicate review page`; query lạ → 400 `Unsupported duplicate review parameter`; query lặp (nhiều giá trị) cũng 400.

- Response thành công: **HTTP 200**, `ApiResponse<PageResponse<DuplicateReviewResponse>>` (sắp xếp `id ASC`), mỗi item có `currentness`.
- Lỗi: 400; 401; 403; 404 (cây không tồn tại/không đọc được); 409 (vượt giới hạn quét).

---

## 5. GET /api/v1/family-trees/{treeId}/merge-preview: Xem trước gộp member

- Tính toán kết quả gộp **không ghi DB**: hồ sơ target sau khi gộp, số reference sẽ chuyển, conflicts chặn merge, warnings cố định, có cần thu hồi consent không.
- Xác thực/quyền: Có — JWT; **owner clan**.
- Path params: `treeId` (Long, bắt buộc).
- Query params:

| Tên | Kiểu | Bắt buộc | Ghi chú |
|-----|------|----------|---------|
| `sourceMemberId` | Long | Có | member sẽ bị archive |
| `targetMemberId` | Long | Có | member giữ lại; phải khác source |
| `preferSourceFields` | Set<String> | Không | có thể lặp `?preferSourceFields=fullName&preferSourceFields=biography`; mặc định rỗng |

`preferSourceFields` chỉ nhận: `fullName`, `gender`, `birthDate`, `deathDate`, `deathAnniversary`, `lifeStatus`, `unknownName`, `biography`, `hometown`, `avatarUrl`, `generationLevel` (tối đa 11). Field khác → 400 `Unsupported source field`.

- Response thành công: **HTTP 200**, `ApiResponse<MemberMergePreviewResponse>`:

```json
{
  "status": 200,
  "message": "Success",
  "data": {
    "treeId": 100,
    "treeVersion": 42,
    "source": { "...": "FamilyMemberResponse đầy đủ (xem 05a)" },
    "target": { "...": "FamilyMemberResponse đầy đủ" },
    "projectedTarget": { "...": "FamilyMemberResponse sau gộp" },
    "referenceCounts": {
      "aliases": 2,
      "evidence": 3,
      "relationships": 5,
      "siblingOrders": 1,
      "media": 0,
      "events": 2,
      "duplicateSuggestions": 1
    },
    "conflicts": [],
    "warnings": [
      "MOST_RESTRICTIVE_VISIBILITY",
      "SOURCE_ID_RETAINED_ARCHIVED",
      "DUPLICATE_ASSERTIONS_RETAINED_DISPUTED",
      "MANUAL_RECOVERY_ONLY"
    ],
    "consentRevocationRequired": false
  },
  "timestamp": "2026-10-19T10:00:00"
}
```

- Các mã trong `conflicts` (nếu khác rỗng thì **không merge được**):
  `PROFILE_INVALID`, `MERGE_LEGACY_RELATIONSHIP_REQUIRES_REVIEW`, `MERGE_SELF_OR_INVALID_RELATIONSHIP`, `MERGE_ORDER_CONFLICT`, `MERGE_FOREIGN_EVENT_REFERENCE`, hoặc errorCode invariant như `ANCESTRY_CYCLE`, `PARENT_CONFLICT`, `PARENT_DATE_CONFLICT`, `DUPLICATE_RELATIONSHIP`.
- Lỗi có thể gặp:

| HTTP | errorCode | Khi nào |
|------|-----------|---------|
| 400 | `BAD_REQUEST` | Thiếu ID; source=target; field prefer không hỗ trợ |
| 401 | `UNAUTHORIZED` | Thiếu/hết hạn JWT |
| 403 | `ACCESS_DENIED` | Không phải owner |
| 404 | `RESOURCE_NOT_FOUND` | Cây/member không tồn tại |
| 409 | `MEMBER_INACTIVE` | Source/target archived hoặc đã merged |
| 409 | `MERGE_LIMIT_REACHED` | >20.000 quan hệ hoặc >10.000 sibling order trong cây |

- Lưu ý:
  - `referenceCounts` chỉ đếm, không đảm bảo chuyển hết (ví dụ event ngoài clan bị chặn).
  - `consentRevocationRequired=true` nghĩa là source đang có account link `CONFIRMED`; khi merge phải gửi `revokeSourceConsent=true`.
  - Visibility sau gộp = restrictive hơn trong 2 (`RESTRICTED` nếu một bên restricted).

---

## 6. POST /api/v1/family-trees/{treeId}/merge: Gộp member

- Gộp `sourceMemberId` vào `targetMemberId`: chuyển alias/evidence/event/media/quan hệ/sibling order theo kế hoạch, hủy proposal PENDING liên quan nguồn, archive source và ghi merge record.
- Xác thực/quyền: Có — JWT; **owner clan**.
- Path params: `treeId` (Long, bắt buộc).
- Request body (`MemberMergeRequest`):

| Field | Kiểu | Bắt buộc | Ràng buộc |
|-------|------|----------|-----------|
| `sourceMemberId` | number (Long) | Có | `@NotNull` |
| `targetMemberId` | number (Long) | Có | `@NotNull`; khác source |
| `expectedTreeVersion` | number (Long) | Có | `@NotNull`, `@Min(0)` |
| `expectedSourceVersion` | number (Long) | Có | `@NotNull`, `@Min(0)` |
| `expectedTargetVersion` | number (Long) | Có | `@NotNull`, `@Min(0)` |
| `preferSourceFields` | string[] | Có | `@NotNull`, `@Size(max=11)`; cùng danh sách field như preview |
| `revokeSourceConsent` | boolean | Không | mặc định `false`; phải `true` nếu preview báo `consentRevocationRequired` |

Field lạ → 400 `Unsupported merge field`.

```json
{
  "sourceMemberId": 501,
  "targetMemberId": 500,
  "expectedTreeVersion": 42,
  "expectedSourceVersion": 1,
  "expectedTargetVersion": 3,
  "preferSourceFields": ["biography", "avatarUrl"],
  "revokeSourceConsent": false
}
```

- Response thành công: **HTTP 200**, `ApiResponse<MemberMergeResponse>`:

```json
{
  "status": 200,
  "message": "Success",
  "data": {
    "mergeRecordId": 1300,
    "sourceMemberId": 501,
    "targetMemberId": 500,
    "sourceVersion": 2,
    "targetVersion": 4,
    "graphVersion": 43,
    "recoveryMode": "MANUAL_RECOVERY_FROM_RESTRICTED_SNAPSHOT"
  },
  "timestamp": "2026-10-19T10:00:00"
}
```

- Lỗi có thể gặp:

| HTTP | errorCode | Khi nào |
|------|-----------|---------|
| 400 | — | Validation/field lạ/source=target/field prefer sai |
| 401 | `UNAUTHORIZED` | Thiếu/hết hạn JWT |
| 403 | `ACCESS_DENIED` | Không phải owner |
| 404 | `RESOURCE_NOT_FOUND` | Cây/member không tồn tại |
| 409 | `VERSION_CONFLICT` | Tree/source/target version không khớp |
| 409 | `MEMBER_INACTIVE` | Source/target archived hoặc merged |
| 409 | `SOURCE_CONSENT_REVOCATION_REQUIRED` | Có link confirmed nhưng `revokeSourceConsent=false` |
| 409 | `MERGE_LIMIT_REACHED` | Vượt giới hạn |
| 409 | mã conflict khác | Lấy **phần tử đầu tiên** của `conflicts` từ preview |

- Lưu ý:
  - Sau merge: source `archived=true`, `mergedIntoId=target` trong response; không thể restore source (`MEMBER_MERGED` nếu version hợp lệ; version cũ có thể trả VERSION_CONFLICT trước).
  - Quan hệ trùng sau khi chuyển thành `DISPUTED`, giữ lại để review.
  - Account link `CONFIRMED`/`PENDING` của source bị `REVOKED`; proposal `PENDING` liên quan source bị `CANCELLED`.
  - Merge record lưu snapshot `before` (hồ sơ + quan hệ + order + id evidence/media/event/link/proposal) và `after` chỉ gồm version; **không có API tự động rollback**.

---

## 7. GET /api/v1/family-trees/{treeId}/merge-records/{id}: Lấy snapshot phục hồi

- Trả snapshot `before` của một lần merge để xử lý thủ công.
- Xác thực/quyền: Có — JWT; **owner clan**.
- Path params: `treeId`, `id` (Long, bắt buộc).
- Response thành công: **HTTP 200**, `ApiResponse<JsonNode>`:

```json
{
  "status": 200,
  "message": "Success",
  "data": {
    "id": 1300,
    "recoveryMode": "MANUAL_REVIEW_REQUIRED",
    "before": {
      "source": { "...": "FamilyMemberResponse" },
      "target": { "...": "FamilyMemberResponse" },
      "relationships": [],
      "orders": [],
      "evidence": [{ "id": 1, "memberId": 501 }],
      "mediaIds": [],
      "eventIds": [],
      "accountLinkIds": [],
      "proposalIds": []
    }
  },
  "timestamp": "2026-10-19T10:00:00"
}
```

- Lỗi có thể gặp:

| HTTP | errorCode | Khi nào |
|------|-----------|---------|
| 401 | `UNAUTHORIZED` | Thiếu/hết hạn JWT |
| 403 | `ACCESS_DENIED` | Không phải owner |
| 404 | `RESOURCE_NOT_FOUND` | Cây/merge record không tồn tại |
| 409 | `RECOVERY_UNAVAILABLE` | Snapshot `beforeJson` null/hỏng (ví dụ đã bị privacy scrub) |

---

## Những điểm đã xác nhận từ code

- Không có rollback merge tự động; recovery endpoint chỉ trả snapshot cho rà soát thủ công.
- Duplicate review POST trả `data` trực tiếp là DuplicateReviewResponse; HTTP 201/200 phân biệt tạo/cập nhật, không có `data.created` hoặc `data.review`.
- Suppression chỉ áp dụng cho REJECTED còn hiệu lực của caller hiện tại; đổi Owner/context thì không mặc nhiên ẩn cặp theo quyết định cũ.
- Review CONFIRMED không tự merge; merge không tự chuyển review thành MERGED.

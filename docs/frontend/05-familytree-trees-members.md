# 05a — Family Tree & Family Member (cây gia phả, thành viên, tìm kiếm, kinship, graph, archive)

> Nguồn: `module/familytree/controller/FamilyTreeController.java`, `FamilyMemberController.java`, `FamilyMemberSearchController.java`, `KinshipController.java`, `FamilyGraphController.java`, `MemberLifecycleController.java` (archive/restore); service impl tương ứng; DTO/enum.
> Đối chiếu cập nhật: 2026-10-20. Đọc [hướng dẫn tích hợp theo màn hình](05-familytree-integration-guide.md) trước khi nối API.

## Tổng quan

Nhóm này gồm **16 endpoint** thuộc module familytree. Tất cả yêu cầu JWT.

### Quy tắc quyền (áp dụng toàn module familytree)

Nguồn: `support/FamilyTreeAuthorization.java`.

| Thao tác | Điều kiện |
|----------|-----------|
| **Đọc cây** (`requireRead`) | caller là **owner clan** hoặc có membership clan `ACTIVE`. Nếu clan không có owner (legacy) → 404 như không tồn tại. |
| **Ghi cây** (`requireWrite`) | caller là **owner clan** (`clans.owner_id`). |
| **Đọc member** (`requireMemberRead`) | đọc được cây **và** (`visibility=MEMBERS_ONLY` hoặc caller là owner) **và** (`archived=false` hoặc caller là owner). Nếu không → **404** (không phải 403). |
| **Ghi member** | owner clan. |

Quyền là theo **clan**, không theo từng thành viên; mọi clan member `ACTIVE` đều đọc được member `MEMBERS_ONLY`.

## Enum dùng trong nhóm này

| Enum | Giá trị |
|------|---------|
| `Gender` | `MALE`, `FEMALE`, `OTHER`, `UNKNOWN` |
| `LifeStatus` | `ALIVE`, `DECEASED`, `UNKNOWN`, `MISSING` |
| `GenealogyVisibility` | `MEMBERS_ONLY`, `RESTRICTED` |
| `GenealogyCalendar` | `SOLAR`, `LUNAR`, `UNSPECIFIED` |
| `DatePrecision` | `DAY`, `MONTH`, `YEAR`, `UNKNOWN` |
| `DateQualifier` | `EXACT`, `APPROXIMATE`, `BEFORE`, `AFTER`, `RANGE`, `UNKNOWN` |
| `KinshipPolicy` | `DESCRIPTIVE`, `PARENT_ORDER`, `AGE_ORDER` |
| `KinshipVocabulary` | `NORTHERN`, `CENTRAL`, `SOUTHERN` |
| `KinshipJuniorAddress` | `CHAU`, `CON` |
| `AnniversaryLeapPolicy` | `UNSPECIFIED`, `LEAP_ONLY`, `REGULAR_MONTH`, `BOTH` |
| `AnniversaryDay30Policy` | `UNSPECIFIED`, `EXACT_ONLY`, `LAST_DAY` |
| `KinshipMode` | `BLOOD`, `FAMILY` |
| `GraphDirection` | `FAMILY`, `ANCESTORS`, `DESCENDANTS` |
| `KinshipTerm` | 16 giá trị: `PATERNAL_OLDER_BROTHER`, `PATERNAL_YOUNGER_BROTHER`, `PATERNAL_OLDER_SISTER`, `PATERNAL_YOUNGER_SISTER`, `MATERNAL_OLDER_BROTHER`, `MATERNAL_YOUNGER_BROTHER`, `MATERNAL_OLDER_SISTER`, `MATERNAL_YOUNGER_SISTER`, `PATERNAL_OLDER_BROTHER_SPOUSE`, `PATERNAL_YOUNGER_BROTHER_SPOUSE`, `PATERNAL_OLDER_SISTER_SPOUSE`, `PATERNAL_YOUNGER_SISTER_SPOUSE`, `MATERNAL_OLDER_BROTHER_SPOUSE`, `MATERNAL_YOUNGER_BROTHER_SPOUSE`, `MATERNAL_OLDER_SISTER_SPOUSE`, `MATERNAL_YOUNGER_SISTER_SPOUSE` |

## Cấu trúc `GenealogyDate`

Dùng cho `birthDate`, `deathDate`, `deathAnniversary`:

| Field | Kiểu | Ghi chú |
|-------|------|---------|
| `calendar` | `GenealogyCalendar` | Bắt buộc khi gửi object |
| `precision` | `DatePrecision` | Bắt buộc |
| `qualifier` | `DateQualifier` | Bắt buộc |
| `year` | integer \| null | 1–9999 |
| `month` | integer \| null | 1–12 |
| `day` | integer \| null | 1–31; nếu có `day` phải có `month` |
| `leapMonth` | boolean \| null | Chỉ `LUNAR` được `true` |
| `rangeStart` | date (yyyy-MM-dd) \| null | Chỉ khi `qualifier=RANGE`, phải `SOLAR`, `precision=UNKNOWN` |
| `rangeEnd` | date \| null | Như trên, không trước `rangeStart` |
| `rawText` | string \| null | ≤500 ký tự |

Quy tắc precision (validate trong `GenealogyDate.validate`):

- `YEAR`: chỉ `year`.
- `MONTH`: `year` + `month`.
- `DAY`: `month` + `day`, `year` có thể thiếu; riêng ngày giỗ hằng năm **không được có year**.
- `UNKNOWN`: không có year/month/day.
- `BEFORE`/`AFTER`: phải `SOLAR` và có `year`.
- `UNSPECIFIED` calendar: chỉ giữ `rawText`, không có year/month/day.

Ví dụ:

```json
{
  "calendar": "SOLAR",
  "precision": "DAY",
  "qualifier": "EXACT",
  "year": 1950,
  "month": 3,
  "day": 15,
  "leapMonth": false,
  "rawText": "15/03/1950"
}
```

## Luồng gọi API điển hình

```
POST /api/v1/family-trees {clanId, name}                  → tạo cây
GET  /api/v1/family-trees?clanId=...                      → danh sách cây
POST /api/v1/family-members {familyTreeId, fullName...}   → thêm thành viên
POST /api/v1/family-trees/{treeId}/relationships          → thêm quan hệ (xem 05b)
GET  /api/v1/family-trees/{treeId}/graph                  → vẽ sơ đồ
GET  /api/v1/family-trees/{treeId}/kinship?from...&to...  → xưng hô
GET  /api/v1/family-trees/{treeId}/members/search?q=...   → tìm kiếm
PATCH /api/v1/family-members/{id} {expectedVersion,...}   → sửa hồ sơ (optimistic lock)
```

---

## 1. POST /api/v1/family-trees: Tạo cây gia phả

- Tạo cây mới thuộc clan. Không kiểm tra trùng tên.
- Xác thực/quyền: Có — JWT; **owner clan**.
- Request body (`CreateFamilyTreeRequest`):

| Field | Kiểu | Bắt buộc | Ràng buộc |
|-------|------|----------|-----------|
| `clanId` | number (Long) | Có | `@NotNull`; clan tồn tại |
| `name` | string | Có | `@NotBlank`, `@Size(min=2, max=255)` |
| `description` | string | Không | `@Size(max=2000)` |
| `avatarUrl` | string | Không | `@Size(max=512)` |

```json
{ "clanId": 10, "name": "Phả hệ chi trưởng", "description": "Chi trưởng họ Nguyễn", "avatarUrl": null }
```

- Response thành công: **HTTP 201** (`@ResponseStatus(CREATED)`) nhưng body `status=200` do `ApiResponse.success()`:

```json
{
  "status": 200,
  "message": "Success",
  "data": {
    "id": 100,
    "version": 0,
    "kinshipPolicy": "DESCRIPTIVE",
    "kinshipVocabulary": "NORTHERN",
    "kinshipJuniorAddress": "CHAU",
    "kinshipTermOverrides": {},
    "anniversaryLeapPolicy": "UNSPECIFIED",
    "anniversaryDay30Policy": "UNSPECIFIED",
    "clanId": 10,
    "name": "Phả hệ chi trưởng",
    "description": "Chi trưởng họ Nguyễn",
    "avatarUrl": null
  },
  "timestamp": "2026-10-19T10:00:00"
}
```

- Lỗi có thể gặp:

| HTTP | errorCode | Khi nào |
|------|-----------|---------|
| 400 | — | Validation / JSON sai |
| 401 | `UNAUTHORIZED` | Thiếu/hết hạn JWT |
| 403 | `ACCESS_DENIED` | Không phải owner clan / clan legacy owner null |
| 404 | `RESOURCE_NOT_FOUND` | Clan không tồn tại |

- Lưu ý: response có `version` của cây — dùng cho `PATCH settings` và các thao tác optimistic-lock (merge...).

---

## 2. GET /api/v1/family-trees/{id}: Lấy cây theo id

- Xác thực/quyền: Có — JWT; owner hoặc clan member `ACTIVE`.
- Path params: `id` (Long, bắt buộc).
- Response thành công: **HTTP 200**, `ApiResponse<FamilyTreeResponse>` (như ví dụ mục 1).
- Lỗi: 401; 404 `RESOURCE_NOT_FOUND` (cây không tồn tại **hoặc** không có quyền đọc — `requireRead` ném 404).

---

## 3. GET /api/v1/family-trees: Danh sách cây theo clan

- Xác thực/quyền: Có — JWT; owner hoặc clan member `ACTIVE`.
- Query params:

| Tên | Kiểu | Bắt buộc | Mặc định | Ràng buộc |
|-----|------|----------|----------|-----------|
| `clanId` | number (Long) | Có | — | thiếu → 400 |
| `page` | int | Không | `0` | `@Min(0)` |
| `size` | int | Không | `20` | `@Min(1)`, `@Max(100)` |

- Response thành công: **HTTP 200**, `ApiResponse<PageResponse<FamilyTreeResponse>>`, sắp xếp `id DESC`.
- Lỗi: 400 (thiếu clanId / page,size ngoài khoảng); 401; 404 clan không tồn tại/không có quyền.

---

## 4. DELETE /api/v1/family-trees/{id}: Xóa cây

- Chỉ xóa được cây **rỗng** (không có member, proposal, history).
- Xác thực/quyền: Có — JWT; **owner clan**.
- Path params: `id` (Long, bắt buộc).
- Response thành công: **HTTP 204 No Content** (không body).
- Lỗi có thể gặp:

| HTTP | errorCode | Khi nào |
|------|-----------|---------|
| 401 | `UNAUTHORIZED` | Thiếu/hết hạn JWT |
| 403 | `ACCESS_DENIED` | Không phải owner |
| 404 | `RESOURCE_NOT_FOUND` | Không tìm thấy cây |
| 409 | `TREE_IN_USE` | Cây còn member/proposal/history hoặc bị tham chiếu FK (`Family tree is referenced`) |

---

## 5. PATCH /api/v1/family-trees/{id}/settings: Cập nhật cấu hình cây

- Cập nhật chính sách xưng hô/lịch/anniversary. Chỉ field gửi lên mới đổi (null = bỏ qua), riêng `kinshipTermOverrides` gửi object sẽ **thay toàn bộ** map.
- Xác thực/quyền: Có — JWT; **owner clan**.
- Path params: `id` (Long, bắt buộc).
- Request body (`TreeSettingsRequest`):

| Field | Kiểu | Bắt buộc | Ràng buộc |
|-------|------|----------|-----------|
| `expectedVersion` | number (Long) | Có | `@NotNull`, `@Min(0)`; phải bằng `version` hiện tại |
| `kinshipPolicy` | `KinshipPolicy` | Không | enum |
| `kinshipVocabulary` | `KinshipVocabulary` | Không | enum; gửi `null` → 400 (`Nulls.FAIL`) |
| `kinshipJuniorAddress` | `KinshipJuniorAddress` | Không | enum; gửi `null` → 400 |
| `kinshipTermOverrides` | object map `KinshipTerm` → string | Không | tối đa 16 entry; key phải thuộc `KinshipTerm`; value không rỗng, ≤40, không ký tự điều khiển/`<`/`>`; gửi `null` → 400 |
| `anniversaryLeapPolicy` | `AnniversaryLeapPolicy` | Không | enum |
| `anniversaryDay30Policy` | `AnniversaryDay30Policy` | Không | enum |

Ít nhất một field thay đổi (ngoài `expectedVersion`), nếu không → 400 `Provide a settings change`. Field lạ → 400 `Unsupported settings field`.

```json
{
  "expectedVersion": 3,
  "kinshipVocabulary": "SOUTHERN",
  "kinshipTermOverrides": {
    "PATERNAL_OLDER_BROTHER": "Anh hai",
    "PATERNAL_YOUNGER_BROTHER": "Em ba"
  }
}
```

- Response thành công: **HTTP 200**, `ApiResponse<FamilyTreeResponse>` với `version` mới (tăng sau flush).
- Lỗi có thể gặp:

| HTTP | errorCode | Khi nào |
|------|-----------|---------|
| 400 | — | Validation, field lạ, value null/không hợp lệ, không có thay đổi |
| 401 | `UNAUTHORIZED` | Thiếu/hết hạn JWT |
| 403 | `ACCESS_DENIED` | Không phải owner |
| 404 | `RESOURCE_NOT_FOUND` | Không tìm thấy cây |
| 409 | `VERSION_CONFLICT` | `expectedVersion` khác `version` hiện tại (`Tree has changed`) |

---

## 6. POST /api/v1/family-members: Thêm thành viên

- Tạo hồ sơ thành viên trong cây. `fullName` + `names` được chuẩn hóa tiếng Việt để tìm kiếm.
- Xác thực/quyền: Có — JWT; **owner clan**.
- Request body (`CreateFamilyMemberRequest`):

| Field | Kiểu | Bắt buộc | Ràng buộc / ghi chú |
|-------|------|----------|---------------------|
| `familyTreeId` | number (Long) | Có | `@NotNull`; cây tồn tại, caller có quyền ghi |
| `fullName` | string | Có | `@NotBlank`, `@Size(min=1, max=255)` |
| `gender` | `Gender` | Không | enum |
| `birthDate` | `GenealogyDate` | Không | xem cấu trúc phía trên |
| `deathDate` | `GenealogyDate` | Không | |
| `deathAnniversary` | `GenealogyDate` | Không | Ngày giỗ |
| `lifeStatus` | `LifeStatus` | Không | mặc định `UNKNOWN`; `@NotNull` |
| `visibility` | `GenealogyVisibility` | Không | mặc định `MEMBERS_ONLY`; `@NotNull` |
| `unknownName` | boolean | Không | mặc định `false` |
| `names` | `MemberNameRequest[]` | Không (mặc định `[]`) | tối đa 30; mỗi item xem bảng dưới |
| `dateOfBirth` | date (yyyy-MM-dd) | Không | trường legacy song song `birthDate` |
| `dateOfDeath` | date (yyyy-MM-dd) | Không | trường legacy song song `deathDate` |
| `biography` | string | Không | `@Size(max=5000)` |
| `hometown` | string | Không | `@Size(max=255)` |
| `avatarUrl` | string | Không | `@Size(max=512)` |
| `generationLevel` | integer | Không | 1–1000 |
| `userId` | number (Long) | Không | **Nếu gửi bất kỳ giá trị nào → 400** (`Account links require the separate confirmation workflow`) |

`MemberNameRequest`:

| Field | Kiểu | Bắt buộc | Ràng buộc |
|-------|------|----------|-----------|
| `value` | string | Có | `@NotBlank`, `@Size(max=255)` |
| `nameType` | string | Không | mặc định `ALIAS`; một trong `ALIAS`, `FORMER`, `TABOO`, `HOUSEHOLD`, `RELIGIOUS`, `ROMANIZED`, `COURTESY`, `PEN_NAME` |
| `visibility` | `GenealogyVisibility` | Không | mặc định `MEMBERS_ONLY` |
| `sourceNote` | string | Không | `@Size(max=2000)` |

Field lạ ở cấp member/name → 400 (`Unsupported member field` / `Unsupported name field`).

```json
{
  "familyTreeId": 100,
  "fullName": "Nguyễn Văn An",
  "gender": "MALE",
  "birthDate": {
    "calendar": "SOLAR", "precision": "DAY", "qualifier": "EXACT",
    "year": 1950, "month": 3, "day": 15, "rawText": "15/03/1950"
  },
  "lifeStatus": "ALIVE",
  "visibility": "MEMBERS_ONLY",
  "names": [
    { "value": "An", "nameType": "COURTESY", "visibility": "MEMBERS_ONLY", "sourceNote": "Tên gọi trong họ" }
  ],
  "hometown": "Nam Định",
  "biography": "Trưởng chi",
  "generationLevel": 1
}
```

- Response thành công: **HTTP 201**, body `ApiResponse<FamilyMemberResponse>` với `body.status=201` (`ApiResponse.created()`):

```json
{
  "status": 201,
  "message": "Created",
  "data": {
    "id": 500,
    "version": 0,
    "birthDate": { "calendar": "SOLAR", "precision": "DAY", "qualifier": "EXACT", "year": 1950, "month": 3, "day": 15, "leapMonth": null, "rangeStart": null, "rangeEnd": null, "rawText": "15/03/1950" },
    "deathDate": null,
    "deathAnniversary": null,
    "anniversarySchedulingStatus": "NOT_SCHEDULED",
    "lifeStatus": "ALIVE",
    "visibility": "MEMBERS_ONLY",
    "unknownName": false,
    "archived": false,
    "erasurePending": false,
    "directIdentifiersRemoved": false,
    "mergedIntoId": null,
    "names": [
      { "id": 900, "value": "An", "nameType": "COURTESY", "visibility": "MEMBERS_ONLY", "sourceNote": "Tên gọi trong họ" }
    ],
    "lunarConversionStatus": "NOT_CONVERTED",
    "familyTreeId": 100,
    "userId": null,
    "fullName": "Nguyễn Văn An",
    "gender": "MALE",
    "dateOfBirth": "1950-03-15",
    "dateOfDeath": null,
    "biography": "Trưởng chi",
    "hometown": "Nam Định",
    "avatarUrl": null,
    "generationLevel": 1
  },
  "timestamp": "2026-10-19T10:00:00"
}
```

- Lỗi có thể gặp:

| HTTP | errorCode | Khi nào |
|------|-----------|---------|
| 400 | `BAD_REQUEST` | `userId` được gửi; ngày không hợp lệ; profile không hợp lệ (quan hệ ngày tháng...) |
| 400 | — | Validation / field lạ / JSON sai |
| 401 | `UNAUTHORIZED` | Thiếu/hết hạn JWT |
| 403/404 | `ACCESS_DENIED` / `RESOURCE_NOT_FOUND` | Không phải owner / cây không tồn tại |

- Lưu ý:
  - `userId` (liên kết tài khoản) phải qua workflow account-link (xem 05b).
  - `names` thay thế toàn bộ alias khi update; alias trùng `nameType:value` có thể bị gộp khi merge.
  - `sourceNote` chỉ trả cho owner; member thường nhận `null`.

---

## 7. GET /api/v1/family-members/{id}: Lấy thành viên theo id

- Xác thực/quyền: Có — JWT; đọc được cây + visibility/archived hợp lệ (xem quy tắc đầu file).
- Path params: `id` (Long, bắt buộc).
- Response thành công: **HTTP 200**, `ApiResponse<FamilyMemberResponse>`.
- Lỗi: 401; 404 `RESOURCE_NOT_FOUND` (không tồn tại **hoặc** không có quyền xem — cố ý trả 404).

---

## 8. GET /api/v1/family-members: Danh sách thành viên theo cây

- Trả member **chưa archive**; member thường chỉ thấy `visibility=MEMBERS_ONLY`; owner thấy tất cả.
- Xác thực/quyền: Có — JWT; đọc được cây.
- Query params:

| Tên | Kiểu | Bắt buộc | Mặc định | Ràng buộc |
|-----|------|----------|----------|-----------|
| `familyTreeId` | number (Long) | Có | — | thiếu → 400 |
| `page` | int | Không | `0` | `@Min(0)` |
| `size` | int | Không | `20` | `@Min(1)`, `@Max(100)` |

- Response thành công: **HTTP 200**, `ApiResponse<PageResponse<FamilyMemberResponse>>`, sắp xếp `id DESC`.
- Lỗi: 400; 401; 404 cây không tồn tại/không có quyền.

---

## 9. PATCH /api/v1/family-members/{id}: Cập nhật hồ sơ thành viên

- PATCH theo allowlist, yêu cầu `expectedVersion`; validate bằng cách merge với hồ sơ hiện tại.
- Xác thực/quyền: Có — JWT; **owner clan**.
- Path params: `id` (Long, bắt buộc).
- Request body: object JSON, bắt buộc có **ít nhất 2 field** (thay đổi + `expectedVersion`):

| Field | Kiểu | Bắt buộc | Ràng buộc |
|-------|------|----------|-----------|
| `expectedVersion` | number (Long) | Có | số nguyên ≥ 0; phải bằng `version` hiện tại |
| `fullName` | string | Không | 1–255; null không hợp lệ |
| `gender` | `Gender` | Không | |
| `birthDate` | `GenealogyDate` | Không | |
| `deathDate` | `GenealogyDate` | Không | |
| `deathAnniversary` | `GenealogyDate` | Không | |
| `dateOfBirth` | date | Không | legacy; gửi cái này sẽ tự null `birthDate` và ngược lại |
| `dateOfDeath` | date | Không | legacy; tương tự |
| `lifeStatus` | `LifeStatus` | Không | |
| `unknownName` | boolean | Không | |
| `visibility` | `GenealogyVisibility` | Không | |
| `names` | `MemberNameRequest[]` | Không | gửi sẽ **thay toàn bộ** alias |
| `biography` | string | Không | ≤5000 |
| `hometown` | string | Không | ≤255 |
| `avatarUrl` | string | Không | ≤512 |
| `generationLevel` | integer | Không | 1–1000 |

Field lạ → 400 `Unsupported member field`. Object chỉ có `expectedVersion` → 400 `Provide a profile change and expectedVersion`.

```json
{ "expectedVersion": 2, "fullName": "Nguyễn Văn An", "biography": "Cập nhật tiểu sử", "visibility": "RESTRICTED" }
```

- Response thành công: **HTTP 200**, `ApiResponse<FamilyMemberResponse>` với `version` mới.
- Lỗi có thể gặp:

| HTTP | errorCode | Khi nào |
|------|-----------|---------|
| 400 | `BAD_REQUEST` | expectedVersion thiếu/âm/không nguyên; field lạ; giá trị sai kiểu; profile invalid |
| 401 | `UNAUTHORIZED` | Thiếu/hết hạn JWT |
| 403 | `ACCESS_DENIED` | Không phải owner |
| 404 | `RESOURCE_NOT_FOUND` | Member không tồn tại |
| 409 | `VERSION_CONFLICT` | Version không khớp (`Profile has changed`) |
| 409 | `MEMBER_ARCHIVED` | Member đang archive hoặc đã merge (`Restore the member before editing`) |

- Lưu ý:
  - Luôn GET member trước để lấy `version`.
  - Alias-only/no-op edit vẫn tăng version (PESSIMISTIC_FORCE_INCREMENT) — luôn dùng version mới trả về.

---

## 10. DELETE /api/v1/family-members/{id}: Xóa cứng thành viên

- Chỉ xóa được member **không còn tham chiếu** (alias, evidence, quan hệ, sự kiện, media...). Khuyến nghị dùng archive thay vì xóa.
- Xác thực/quyền: Có — JWT; **owner clan**.
- Path params: `id` (Long, bắt buộc).
- Response thành công: **HTTP 204 No Content**.
- Lỗi có thể gặp:

| HTTP | errorCode | Khi nào |
|------|-----------|---------|
| 401 | `UNAUTHORIZED` | Thiếu/hết hạn JWT |
| 403 | `ACCESS_DENIED` | Không phải owner |
| 404 | `RESOURCE_NOT_FOUND` | Member không tồn tại |
| 409 | `MEMBER_IN_USE` | Còn alias/evidence/quan hệ/event/media tham chiếu (`Family member is referenced`) |

---

## 11. GET /api/v1/family-trees/{treeId}/members/search: Tìm kiếm thành viên

- Tìm theo tên/alias, giới tính, trạng thái sống, quê, năm sinh; hỗ trợ lọc theo quan hệ/đồ thị. Trả `MemberSearchPage` (không phải `PageResponse`).
- Xác thực/quyền: Có — JWT; đọc được cây. `includeArchived=true` chỉ owner.
- Path params: `treeId` (Long, bắt buộc).
- Query params (`MemberSearchRequest`, tất cả không bắt buộc trừ khi ghi chú; **chỉ các tên dưới đây được chấp nhận**, tên khác → 400 `Unsupported search parameter`):

| Tên | Kiểu | Mặc định | Ràng buộc / ý nghĩa |
|-----|------|----------|----------------------|
| `q` | string | `""` | ≤255; tối đa 8 token; chuẩn hóa tiếng Việt |
| `page` | int | `0` | `@Min(0)` |
| `size` | int | `20` | `@Min(1)`, `@Max(100)` |
| `gender` | `Gender` | — | |
| `lifeStatus` | `LifeStatus` | — | |
| `hometown` | string | — | ≤255 |
| `birthYearFrom` | int | — | 1–9999 |
| `birthYearTo` | int | — | 1–9999; nếu cả hai và from > to → 400 `Birth year range is reversed` |
| `includeArchived` | boolean | `false` | chỉ owner |
| `referenceMemberId` | number | — | member tham chiếu cho lọc quan hệ |
| `direction` | `GraphDirection` | — | hướng duyệt quan hệ |
| `relationType` | string | — | một trong `PARENT`, `CHILD`, `FULL_SIBLINGS`, `HALF_SIBLINGS`, `SHARED_PARENT`, `COUSINS`, `UNCLE_AUNT`, `NEPHEW_NIECE`, `ANCESTOR`, `DESCENDANT`, `SPOUSE`, `PARTNER`, `GUARDIAN`, `FOSTER_CARE` |
| `rootMemberId` | number | — | gốc để tính generation |
| `generationFrom` | int | — | 0–40 |
| `generationTo` | int | — | 0–40 |
| `mode` | `KinshipMode` | `BLOOD` | `BLOOD`, `FAMILY` |
| `asOf` | date (yyyy-MM-dd) | — | thời điểm xét quan hệ |
| `maxDepth` | int | `20` | 1–40 |

Nếu vượt `page*size > Integer.MAX_VALUE` → 400 `Page offset is too large`.

Kết hợp filter: có `referenceMemberId` phải chọn đúng một trong `direction`/`relationType`; direction trong search chỉ nhận `ANCESTORS` hoặc `DESCENDANTS`. Có generation bounds phải có `rootMemberId`, và có root phải có ít nhất một bound. From không được lớn hơn to.

- Response thành công: **HTTP 200**, `ApiResponse<MemberSearchPage>`:

```json
{
  "status": 200,
  "message": "Success",
  "data": {
    "content": [
      {
        "id": 500,
        "fullName": "Nguyễn Văn An",
        "gender": "MALE",
        "birthYear": 1950,
        "lifeStatus": "ALIVE",
        "hometown": "Nam Định",
        "avatarUrl": null,
        "archived": false,
        "matchedBy": "FULL_NAME_EXACT"
      }
    ],
    "pageNumber": 0,
    "pageSize": 20,
    "totalElements": 1,
    "totalPages": 1,
    "last": true,
    "scopedTotalElements": 1,
    "completeness": "SCOPE_COMPLETE",
    "graphVersion": null,
    "generationDistances": {}
  },
  "timestamp": "2026-10-19T10:00:00"
}
```

Khi dùng filter quan hệ/đồ thị và chạm giới hạn: `totalElements/totalPages/last = null`, `completeness="LIMIT_REACHED"`, `graphVersion` có giá trị, `generationDistances` map memberId → danh sách khoảng cách thế hệ.

- Lỗi có thể gặp:

| HTTP | errorCode | Khi nào |
|------|-----------|---------|
| 400 | `BAD_REQUEST` | Param lạ, q >8 token, birth year ngược, page offset quá lớn, filter không hợp lệ |
| 400 | — | Sai kiểu enum/số, validation |
| 401 | `UNAUTHORIZED` | Thiếu/hết hạn JWT |
| 403 | `ACCESS_DENIED` | `includeArchived=true` nhưng không phải owner |
| 404 | `RESOURCE_NOT_FOUND` | Cây/member tham chiếu không tồn tại hoặc không có quyền |

- Lưu ý: `completeness` và `generationDistances` là trường riêng của search, không có trong `PageResponse` chung.

---

## 12. GET /api/v1/family-trees/{treeId}/members/suggestions: Gợi ý thành viên

- Trả tối đa `limit` kết quả tìm kiếm nhanh theo `q` (không phân trang, không filter khác).
- Xác thực/quyền: Có — JWT; đọc được cây.
- Path params: `treeId` (Long, bắt buộc).
- Query params:

| Tên | Kiểu | Bắt buộc | Mặc định | Ràng buộc |
|-----|------|----------|----------|-----------|
| `q` | string | Không | `""` | `@Size(max=255)` |
| `limit` | int | Không | `10` | `@Min(1)`, `@Max(20)` |

Chỉ chấp nhận `q`, `limit`; param khác → 400 `Unsupported search parameter`.

- Response thành công: **HTTP 200**, `ApiResponse<List<MemberSearchResponse>>`.
- Lỗi: 400; 401; 404.

---

## 13. GET /api/v1/family-trees/{treeId}/kinship: Xác định cách xưng hô

- Tính quan hệ huyết thống (`BLOOD`) và/hoặc gia đình (`FAMILY`) giữa 2 member, trả nhãn xưng hô tiếng Việt + đường đi.
- Xác thực/quyền: Có — JWT; đọc được cây.
- Path params: `treeId` (Long, bắt buộc).
- Query params (chỉ các tên dưới đây; tên khác → 400 `Unsupported kinship parameter`):

| Tên | Kiểu | Bắt buộc | Mặc định | Ràng buộc |
|-----|------|----------|----------|-----------|
| `fromMemberId` | number (Long) | Có | — | `@Positive` |
| `toMemberId` | number (Long) | Có | — | `@Positive` |
| `maxDepth` | int | Không | `20` | 1–40 |
| `maxPaths` | int | Không | `5` | 1–20 |
| `includeArchived` | boolean | Không | `false` | chỉ owner nếu `true` |
| `mode` | `KinshipMode` | Không | `BLOOD` | `BLOOD`, `FAMILY` |
| `asOf` | date (yyyy-MM-dd) | Không | hôm nay (Asia/Ho_Chi_Minh) | |
| `kinshipVocabulary` | `KinshipVocabulary` | Không | theo cây | gửi rỗng → 400 |
| `kinshipJuniorAddress` | `KinshipJuniorAddress` | Không | theo cây | gửi rỗng → 400 |

- Response thành công: **HTTP 200**, `ApiResponse<KinshipResponse>`:

```json
{
  "status": 200,
  "message": "Success",
  "data": {
    "treeId": 100,
    "graphVersion": 12,
    "fromMemberId": 500,
    "toMemberId": 501,
    "mode": "BLOOD",
    "asOf": "2026-10-19",
    "status": "UNDETERMINED",
    "message": "Chưa xác định được từ dữ liệu được phép xem.",
    "ruleSetVersion": "vn-descriptive-northern-chau-v5",
    "kinshipVocabulary": "NORTHERN",
    "kinshipJuniorAddress": "CHAU",
    "relations": [],
    "pathNodes": [
      { "id": 500, "fullName": "Nguyễn Văn An", "gender": "MALE", "lifeStatus": "UNKNOWN", "birthYear": null, "earliestBirth": null, "latestBirth": null, "earliestDeath": null, "latestDeath": null, "archived": false, "mergedIntoId": null },
      { "id": 501, "fullName": "Nguyễn Thị Bình", "gender": "FEMALE", "lifeStatus": "UNKNOWN", "birthYear": null, "earliestBirth": null, "latestBirth": null, "earliestDeath": null, "latestDeath": null, "archived": false, "mergedIntoId": null }
    ],
    "limitReached": false
  },
  "timestamp": "2026-10-19T10:00:00"
}
```

- Ví dụ trên là hai hồ sơ chưa xác định được quan hệ trong phạm vi được phép xem.
- `status`: `RESOLVED`, `AMBIGUOUS`, `UNDETERMINED`, `SEARCH_LIMIT_REACHED`. `ruleSetVersion` có dạng `vn-{policy}-{vocabulary}-{juniorAddress}-v5`, phần enum viết thường; dùng giá trị server trả.
- Từ v3, trực hệ 3 thế hệ có danh xưng cụ ông/cụ bà (SOUTHERN: ông cố/bà cố), nội/ngoại theo tuyến được chứng minh; chiều ngược là chắt. `*Description` vẫn giữ số thế hệ. Dùng `fromCallsTo`/`toCallsFrom` cho tiêu đề danh xưng và “gọi là”, xem [hướng dẫn kinship](05-familytree-integration-guide.md#73-kinship).
- Từ v4, trực hệ 4 thế hệ dùng kỵ/sơ ↔ chút, 5 thế hệ dùng tổ tiên ↔ chít; nhánh bên và cousin lệch đời được chọn danh xưng khi đủ vai/thứ bậc, không đổi type/basis/degree/removed hoặc đường dẫn. [Chi tiết và nguồn từ ngữ](../kinship-four-five-generations-2026-11-01.md).
- Khi có kết quả, mỗi relation có `type`, `basis`, `fromCallsTo`, `toCallsFrom`, `fromToDescription`, `toFromDescription`, `fromUp`, `toUp`, `cousinDegree`, `removed`, `commonAncestorIds`, `paths`, `fromSide`, `toSide`, `missingFacts`, `explanationsTruncated`, `temporalState`. Các số khoảng cách có thể null. Path có `commonAncestorId`, `fromMembers`, `toMembers`, `edgeIds`, `temporalState`; dùng `pathNodes` để hiển thị tên. `basis` không phải query mode: ví dụ `BIOLOGICAL` cho đường cha–con ruột.
- Lỗi có thể gặp:

| HTTP | errorCode | Khi nào |
|------|-----------|---------|
| 400 | `BAD_REQUEST` | Param lạ/rỗng, from/to thiếu hoặc ≤0, maxDepth/maxPaths ngoài khoảng |
| 401 | `UNAUTHORIZED` | Thiếu/hết hạn JWT |
| 403 | `ACCESS_DENIED` | `includeArchived=true` không phải owner |
| 404 | `RESOURCE_NOT_FOUND` | Cây hoặc member không tồn tại/không được xem |

- Lưu ý: tối đa **20 relations**; vượt → cắt bớt và `limitReached=true`. `fromCallsTo` = from gọi to; `toCallsFrom` = ngược lại.

---

## 14. GET /api/v1/family-trees/{treeId}/graph: Lấy đồ thị cây

- Trả node/edge để vẽ sơ đồ, có thể focus 1 member và giới hạn depth/số node/edge.
- Xác thực/quyền: Có — JWT; đọc được cây.
- Path params: `treeId` (Long, bắt buộc).
- Query params (chỉ các tên dưới đây; tên khác → 400 `Unsupported graph parameter`):

| Tên | Kiểu | Bắt buộc | Mặc định | Ràng buộc |
|-----|------|----------|----------|-----------|
| `focusMemberId` | number (Long) | Không | — | member trung tâm |
| `direction` | `GraphDirection` | Không | `FAMILY` | `FAMILY`, `ANCESTORS`, `DESCENDANTS` |
| `depth` | int | Không | `3` | 0–20 |
| `maxNodes` | int | Không | `500` | 1–1000 |
| `maxEdges` | int | Không | `1000` | 1–4000 |
| `includeArchived` | boolean | Không | `false` | chỉ owner nếu `true` |

- Response thành công: **HTTP 200**, `ApiResponse<FamilyGraphResponse>`:

```json
{
  "status": 200,
  "message": "Success",
  "data": {
    "treeId": 100,
    "version": 12,
    "focusMemberId": 500,
    "direction": "FAMILY",
    "depth": 3,
    "nodes": [
      { "id": 490, "fullName": "Nguyễn Văn Tổ", "gender": "MALE", "lifeStatus": "DECEASED", "birthYear": 1920, "earliestBirth": null, "latestBirth": null, "earliestDeath": null, "latestDeath": null, "archived": false, "mergedIntoId": null },
      { "id": 500, "fullName": "Nguyễn Văn An", "gender": "MALE", "lifeStatus": "ALIVE", "birthYear": 1950, "earliestBirth": "1950-03-15", "latestBirth": "1950-03-15", "earliestDeath": null, "latestDeath": null, "archived": false, "mergedIntoId": null }
    ],
    "edges": [
      { "id": 700, "version": 0, "fromMemberId": 490, "toMemberId": 500, "type": "PARENT_CHILD", "kind": "BIOLOGICAL", "role": "FATHER", "partnershipState": null, "episode": null, "assertedGenerations": null, "validFrom": null, "validUntil": null }
    ],
    "limitReached": false,
    "hasMore": false,
    "completeness": "SCOPE_COMPLETE"
  },
  "timestamp": "2026-10-19T10:00:00"
}
```

`completeness`: `SCOPE_COMPLETE` hoặc `LIMIT_REACHED`.

- Lỗi: 400; 401; 403 (includeArchived không phải owner); 404.
- Lưu ý: khi không truyền `focusMemberId`, graph lấy tối đa `maxNodes` node đầu theo id. Khi focus, BFS theo `direction` (ANCESTORS chỉ đi qua cạnh `PARENT_CHILD` theo hướng lên).

---

## 15. POST /api/v1/family-trees/{treeId}/members/{id}/archive: Lưu trữ thành viên

- Ẩn hồ sơ khỏi danh sách/tìm kiếm thông thường (giữ dữ liệu). Chỉ owner xem được member archived.
- Xác thực/quyền: Có — JWT; **owner clan**.
- Path params: `treeId` (Long), `id` (Long) — bắt buộc.
- Request body (`ExpectedVersionRequest`):

| Field | Kiểu | Bắt buộc | Ràng buộc |
|-------|------|----------|-----------|
| `expectedVersion` | number (Long) | Có | `@NotNull`, `@Min(0)` |

```json
{ "expectedVersion": 2 }
```

- Response thành công: **HTTP 200**, `ApiResponse<FamilyMemberResponse>` với `archived=true`.
- Lỗi có thể gặp:

| HTTP | errorCode | Khi nào |
|------|-----------|---------|
| 400 | — | Thiếu expectedVersion/field lạ/JSON sai |
| 401 | `UNAUTHORIZED` | Thiếu/hết hạn JWT |
| 403 | `ACCESS_DENIED` | Không phải owner |
| 404 | `RESOURCE_NOT_FOUND` | Cây/member không tồn tại |
| 409 | `VERSION_CONFLICT` | Version không khớp |
| 409 | `MEMBER_MERGED` | Member đã bị merge |
| 409 | `MEMBER_STATE_UNCHANGED` | Member đã archive sẵn |
| 409 | `PRIVACY_REMOVAL_CANNOT_RESTORE` | Hồ sơ đã xóa định danh/erasure pending |

---

## 16. POST /api/v1/family-trees/{treeId}/members/{id}/restore: Khôi phục thành viên

- Bỏ archive; validate lại ngày tháng với quan hệ hiện có.
- Xác thực/quyền: Có — JWT; **owner clan**.
- Path params: `treeId` (Long), `id` (Long) — bắt buộc.
- Request body: `ExpectedVersionRequest` như mục 15.
- Response thành công: **HTTP 200**, `ApiResponse<FamilyMemberResponse>` với `archived=false`.
- Lỗi: như mục 15, thay `MEMBER_STATE_UNCHANGED` = member chưa archive; `PARENT_DATE_CONFLICT` (409) nếu ngày sinh cha/mẹ ruột mâu thuẫn với con.

---

## Những điểm đã xác nhận từ code

- `matchedBy`: `FULL_NAME_EXACT`, `NORMALIZED_NAME`, `ALIAS`, `TOKENS`, `LIST`.
- Input hồ sơ do `MemberProfileValidator` kiểm tra; invariant quan hệ do `FamilyRelationshipInvariantServiceImpl` kiểm tra. Sửa ngày sinh có thể trả 409 `PARENT_DATE_CONFLICT`.
- `anniversarySchedulingStatus` mặc định `NOT_SCHEDULED`, không phải kết quả tra lịch event. `lunarConversionStatus=NOT_CONVERTED` ở response profile.
- `FamilyTreeResponse` chưa có visibility hoặc thông tin Owner; xem mục quyền trong hướng dẫn tích hợp.

Từ v5, thiếu thứ bậc nhưng đã biết giới tính và bên cha/mẹ thì trả các danh xưng có thể dùng, ví dụ `bác hoặc chú (anh/em trai của cha)`. Giữ `PARENT_SIBLING_ORDER_UNAVAILABLE`; FE không chọn một phương án thay server. Mô tả dùng giới tính đã biết; DESCRIPTIVE, nguồn mâu thuẫn và bộ từ chưa đủ vẫn giữ quy tắc mô tả.

# 05e — FamilyTree: nguồn chứng cứ & file đính kèm

> Nguồn: `SourceEvidenceController.java`, `SourceEvidenceServiceImpl`, `PrivateEvidenceFileStorage`; DTO/enum.
> Đối chiếu cập nhật: 2026-10-20. Xem [luồng upload FE](05-familytree-integration-guide.md).

## Tổng quan

**7 endpoint** quản lý `SourceEvidence` (nguồn chứng cứ) gắn với member và có thể gắn với quan hệ, kèm upload file private qua presigned S3 URL.

- Đọc danh sách/chi tiết: owner hoặc clan member `ACTIVE`; evidence `RESTRICTED` chỉ owner xem.
- Tạo/sửa/upload/verify: **owner clan**.
- File không đi qua backend: FE xin presigned URL rồi PUT trực tiếp lên S3 với đúng header; sau đó gọi verify để backend seal file.
- Trạng thái file (`fileState`): `NONE` (không có file), `UPLOAD_ISSUED` (đã cấp URL, chưa verify), `VERIFIED` (đã verify), `LEGACY_UNVERIFIED` (URL file cũ, không verify được).

---

## 1. POST /api/v1/family-trees/{treeId}/evidence: Tạo nguồn chứng cứ

- Xác thực/quyền: Có — JWT; **owner clan**.
- Path params: `treeId` (Long, bắt buộc).
- Request body (`EvidenceRequest`):

| Field | Kiểu | Bắt buộc | Ràng buộc / ghi chú |
|-------|------|----------|---------------------|
| `memberId` | number (Long) | Có | `@NotNull`; member cùng cây, chưa archive/merge |
| `title` | string | Có | `@NotBlank`, `@Size(max=255)`; server chuẩn hóa hiển thị |
| `description` | string | Không | `@Size(max=10000)` |
| `sourceType` | string | Có | `@NotBlank`, `@Size(max=100)`; được trim |
| `sourceUrl` | string | Không | `@Size(max=2000)`; nếu có phải là URL `http`/`https`, có host, **không** chứa user-info (`user:pass@`) |
| `visibility` | `GenealogyVisibility` | Không được null | `@NotNull`; **mặc định `RESTRICTED`** nếu client không gửi |
| `relationshipIds` | number[] | Không được null | Bỏ qua mặc định `[]`; tối đa 30 phần tử, không trùng; mỗi ID phải là quan hệ cùng cây |
| `expectedVersion` | number (Long) | Không | `@Min(0)`; **bị bỏ qua khi create** |

Field lạ → 400 `Unsupported evidence field`.

```json
{
  "memberId": 500,
  "title": "Gia phả họ Nguyễn 1990",
  "description": "Bản gốc do cụ Nguyễn Văn A giữ",
  "sourceType": "GIA_PHA",
  "sourceUrl": "https://example.com/gia-pha.pdf",
  "visibility": "MEMBERS_ONLY",
  "relationshipIds": [700]
}
```

- Response thành công: **HTTP 201**, body `ApiResponse<EvidenceResponse>` với `body.status=201`, `fileState="NONE"`.

```json
{
  "status": 201,
  "message": "Created",
  "data": {
    "id": 1400,
    "version": 0,
    "memberId": 500,
    "title": "Gia phả họ Nguyễn 1990",
    "description": "Bản gốc do cụ Nguyễn Văn A giữ",
    "sourceType": "GIA_PHA",
    "sourceUrl": "https://example.com/gia-pha.pdf",
    "visibility": "MEMBERS_ONLY",
    "providedById": 101,
    "checkedById": 101,
    "fileState": "NONE",
    "relationshipIds": [700]
  },
  "timestamp": "2026-10-19T10:00:00"
}
```

- Lỗi có thể gặp:

| HTTP | errorCode | Khi nào |
|------|-----------|---------|
| 400 | `BAD_REQUEST` | Validation; URL sai; relationshipIds trùng |
| 401 | `UNAUTHORIZED` | Thiếu/hết hạn JWT |
| 403 | `ACCESS_DENIED` | Không phải owner |
| 404 | `RESOURCE_NOT_FOUND` | Cây/member/quan hệ không tồn tại |
| 409 | `MEMBER_INACTIVE` | Member archived/đã merge |

- Lưu ý: `sourceType` là chuỗi tự do, không phải enum — FE nên thống nhất bộ giá trị với backend (ví dụ `GIA_PHA`, `GIAY_TO`, `ANH`, `KHAC`).

---

## 2. PUT /api/v1/family-trees/{treeId}/evidence/{id}: Cập nhật nguồn chứng cứ

- PUT **thay thế toàn bộ** metadata và danh sách quan hệ đính kèm (không phải PATCH).
- Xác thực/quyền: Có — JWT; **owner clan**.
- Path params: `treeId`, `id` (Long, bắt buộc).
- Request body: giống mục 1, nhưng:
  - `expectedVersion` **bắt buộc** (thiếu → 400 `expectedVersion is required`).
  - `memberId` phải bằng member hiện tại (không cho chuyển sang hồ sơ khác; sai → 400 `Evidence cannot move to another profile`).
  - `relationshipIds` gửi lên sẽ **thay thế** toàn bộ liên kết cũ.
- Response thành công: **HTTP 200**, `ApiResponse<EvidenceResponse>`, `version` tăng.
- Lỗi có thể gặp:

| HTTP | errorCode | Khi nào |
|------|-----------|---------|
| 400 | `BAD_REQUEST` | Validation; thiếu expectedVersion; đổi memberId; URL sai; relationship trùng |
| 401 | `UNAUTHORIZED` | Thiếu/hết hạn JWT |
| 403 | `ACCESS_DENIED` | Không phải owner |
| 404 | `RESOURCE_NOT_FOUND` | Cây/evidence/member/quan hệ không tồn tại/không đọc được |
| 409 | `VERSION_CONFLICT` | `expectedVersion` không khớp |
| 409 | `MEMBER_INACTIVE` | Member archived/đã merge |

---

## 3. GET /api/v1/family-trees/{treeId}/evidence/{id}: Chi tiết nguồn chứng cứ

- Xác thực/quyền: Có — JWT; đọc được member; evidence `RESTRICTED` chỉ owner (ngược lại **404**).
- Path params: `treeId`, `id` (Long, bắt buộc).
- Response thành công: **HTTP 200**, `ApiResponse<EvidenceResponse>`.
- Với non-owner: `providedById` và `checkedById` trả **null**; `relationshipIds` chỉ gồm quan hệ `ACCEPTED`, `MEMBERS_ONLY`, 2 member `MEMBERS_ONLY` chưa archive.
- Lỗi: 401; 404.

---

## 4. GET /api/v1/family-trees/{treeId}/evidence: Danh sách nguồn chứng cứ

- Xác thực/quyền: Có — JWT; đọc được cây.
- Path params: `treeId` (Long, bắt buộc).
- Query params:

| Tên | Kiểu | Bắt buộc | Mặc định | Ràng buộc |
|-----|------|----------|----------|-----------|
| `memberId` | Long | Không | — | nếu có, member phải đọc được |
| `page` | int | Không | `0` | `@Min(0)` |
| `size` | int | Không | `20` | `@Min(1)`, `@Max(100)` |

- Response thành công: **HTTP 200**, `ApiResponse<PageResponse<EvidenceResponse>>`, sắp xếp `id ASC`.
- Lọc:
  - Owner: toàn bộ evidence của cây.
  - Non-owner: chỉ evidence `MEMBERS_ONLY` thuộc member `MEMBERS_ONLY` chưa archive.
- Lỗi: 400; 401; 404 (cây/member không đọc được).

---

## 5. POST /api/v1/family-trees/{treeId}/evidence/{id}/upload-url: Xin URL upload file

- Owner xin presigned **PUT** URL (hết hạn sau **5 phút**) để upload trực tiếp lên bucket private.
- Xác thực/quyền: Có — JWT; **owner clan**.
- Path params: `treeId`, `id` (Long, bắt buộc).
- Request body (`EvidenceUploadRequest`):

| Field | Kiểu | Bắt buộc | Ràng buộc |
|-------|------|----------|-----------|
| `expectedVersion` | number (Long) | Có | `@NotNull`, `@Min(0)` |
| `contentType` | string | Có | một trong `application/pdf`, `image/jpeg`, `image/png`, `image/webp` |
| `fileSize` | number (Long) | Có | `@NotNull`, 1–26.214.400 byte (25 MiB) |

Field lạ → 400 `Unsupported upload field`.

```json
{ "expectedVersion": 0, "contentType": "application/pdf", "fileSize": 1048576 }
```

- Response thành công: **HTTP 200**, `ApiResponse<EvidenceFileResponse>`:

```json
{
  "status": 200,
  "message": "Success",
  "data": {
    "url": "https://s3...presigned-put...",
    "httpMethod": "PUT",
    "expiresAt": "2026-10-19T10:05:00Z",
    "requiredHeaders": {
      "Content-Type": "application/pdf"
    },
    "evidenceVersion": 1
  },
  "timestamp": "2026-10-19T10:00:00"
}
```

- Lỗi có thể gặp:

| HTTP | errorCode | Khi nào |
|------|-----------|---------|
| 400 | `BAD_REQUEST` | Validation/field lạ/contentType không hỗ trợ |
| 401 | `UNAUTHORIZED` | Thiếu/hết hạn JWT |
| 403 | `ACCESS_DENIED` | Không phải owner |
| 404 | `RESOURCE_NOT_FOUND` | Cây/evidence không tồn tại |
| 409 | `VERSION_CONFLICT` | `expectedVersion` không khớp |
| 409 | `MEMBER_INACTIVE` | Member archived/merge |
| 409 | `EVIDENCE_FILE_EXISTS` | Evidence đã `VERIFIED` hoặc có `fileUrl` legacy |
| 409 | `EVIDENCE_UPLOAD_METADATA_CHANGED` | Đã cấp URL trước đó nhưng contentType/fileSize khác |
| 503 | `SERVICE_UNAVAILABLE` | Chưa cấu hình S3 private hoặc S3 lỗi |

- Lưu ý:
  - `evidenceVersion` là version **sau** khi server lưu metadata pending; dùng giá trị này cho lần verify.
  - Gọi lại endpoint khi còn `UPLOAD_ISSUED` với **cùng** contentType/fileSize sẽ trả URL mới cho cùng object key.
  - FE phải PUT đúng `requiredHeaders`; S3 sẽ từ chối nếu sai.
  - Ví dụ header chỉ minh họa; dùng toàn bộ header thực tế trả về. Với `Content-Length`, browser tự quản lý: gửi đúng File/Blob có size đã khai báo, không cố set forbidden header. Không gửi JWT của backend hoặc multipart FormData tới URL này.

---

## 6. POST /api/v1/family-trees/{treeId}/evidence/{id}/verify-file: Xác minh file đã upload

- Owner gọi sau khi PUT thành công. Backend `HEAD` object, kiểm tra size/content-type, rồi **copy sang key sealed** (`evidence/...`) không thể PUT thêm, đánh dấu `fileVerifiedAt`.
- Xác thực/quyền: Có — JWT; **owner clan**.
- Path params: `treeId`, `id` (Long, bắt buộc).
- Request body (`ExpectedVersionRequest`):

| Field | Kiểu | Bắt buộc | Ràng buộc |
|-------|------|----------|-----------|
| `expectedVersion` | number (Long) | Có | `@NotNull`; dùng `evidenceVersion` từ upload-url |

```json
{ "expectedVersion": 1 }
```

- Response thành công: **HTTP 200**, `ApiResponse<EvidenceResponse>` với `fileState="VERIFIED"`, `version` tăng.
- Lỗi có thể gặp:

| HTTP | errorCode | Khi nào |
|------|-----------|---------|
| 400 | — | Thiếu expectedVersion/field lạ |
| 401 | `UNAUTHORIZED` | Thiếu/hết hạn JWT |
| 403 | `ACCESS_DENIED` | Không phải owner |
| 404 | `RESOURCE_NOT_FOUND` | Cây/evidence không tồn tại |
| 409 | `VERSION_CONFLICT` | `expectedVersion` không khớp |
| 409 | `MEMBER_INACTIVE` | Member archived/merge |
| 409 | `EVIDENCE_UPLOAD_REQUIRED` | Chưa từng gọi upload-url |
| 409 | `EVIDENCE_ALREADY_VERIFIED` | File đã verify |
| 409 | `EVIDENCE_FILE_MISMATCH` | Object không tồn tại/size/contentType khác metadata |
| 503 | `SERVICE_UNAVAILABLE` | S3 lỗi/không cấu hình |

- Lưu ý: nếu PUT URL còn hiệu lực nhưng verify đã chạy, ghi đè sau đó không ảnh hưởng bản sealed; tuy nhiên không nên tiếp tục PUT sau verify.

---

## 7. GET /api/v1/family-trees/{treeId}/evidence/{id}/download-url: Xin URL tải file

- Trả presigned **GET** URL hết hạn sau **60 giây**, không cần header.
- Xác thực/quyền: Có — JWT; đọc được evidence (owner hoặc member `MEMBERS_ONLY`; evidence `RESTRICTED` chỉ owner).
- Path params: `treeId`, `id` (Long, bắt buộc).
- Response thành công: **HTTP 200**, `ApiResponse<EvidenceFileResponse>`:

```json
{
  "status": 200,
  "message": "Success",
  "data": {
    "url": "https://s3...presigned-get...",
    "httpMethod": "GET",
    "expiresAt": "2026-10-19T10:01:00Z",
    "requiredHeaders": {},
    "evidenceVersion": null
  },
  "timestamp": "2026-10-19T10:00:00"
}
```

- Lỗi có thể gặp:

| HTTP | errorCode | Khi nào |
|------|-----------|---------|
| 401 | `UNAUTHORIZED` | Thiếu/hết hạn JWT |
| 404 | `RESOURCE_NOT_FOUND` | Cây/evidence không tồn tại/không có quyền |
| 409 | `MEMBER_PRIVACY_HOLD` | Member đang `erasurePending` hoặc đã xóa định danh |
| 409 | `EVIDENCE_FILE_UNVERIFIED` | File chưa verify (`NONE`/`UPLOAD_ISSUED`/`LEGACY_UNVERIFIED`) |
| 503 | `SERVICE_UNAVAILABLE` | S3 lỗi/không cấu hình |

- Lưu ý:
  - URL có hiệu lực ngắn (60 giây), **không phải token dùng một lần**; FE nên mở ngay, xin URL mới khi hết hạn.
  - `evidenceVersion=null` ở response download.
  - Evidence legacy có `fileUrl` (không phải private key) **không tải được** qua endpoint này (409 `EVIDENCE_FILE_UNVERIFIED`). Không tự dùng URL cũ để bỏ qua luồng kiểm tra; cần quy trình xử lý legacy riêng.

---

## Giới hạn và điểm cần thống nhất

- `[CẦN XÁC NHẬN]` sourceType là chuỗi tự do; product/BE cần thống nhất danh mục hiển thị nếu FE muốn dropdown chuẩn hóa. Không có query filter sourceType ở API list hiện tại.
- Không có DELETE evidence. Privacy request gỡ định danh là nghiệp vụ riêng, không dùng thay chức năng xóa một chứng cứ.
- PrivateEvidenceFileStorage hiện ký URL PUT 5 phút, GET 60 giây; dùng expiresAt thực tế. Cần kiểm thử S3 CORS trên môi trường triển khai.

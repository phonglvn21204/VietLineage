# 06 — Storage: presigned upload ảnh

> Nguồn: `StorageController.java`, `S3StorageServiceImpl`, `ImageUploadPolicy`, `UploadTargetType`, DTO.
> Ngày: 2026-10-19.

## Tổng quan

**1 endpoint** cấp presigned URL để FE upload file trực tiếp lên S3 public bucket. Sau khi upload, FE dùng `publicUrl` làm `avatarUrl`/media URL trong các API khác.

- JWT bắt buộc; `userId` lấy từ token (không nhận từ body).
- Endpoint **chưa** kiểm tra quyền theo clan/target — bất kỳ user đăng nhập nào cũng xin được URL cho bất kỳ `targetType`.
- Presigned URL hết hạn sau **10 phút** mặc định (`app.storage.s3.presigned-duration-minutes`, cấu hình ≤0 sẽ fallback 10).

## Enum `UploadTargetType`

| Giá trị | Kích thước tối đa | Prefix object key |
|---------|--------------------|-------------------|
| `USER_AVATAR` | 5 MB (5.242.880 byte) | `avatars/users` |
| `CLAN_AVATAR` | 5 MB | `avatars/clans` |
| `FAMILY_MEMBER_AVATAR` | 5 MB | `avatars/members` |
| `MEDIA_ASSET` | 20 MB (20.971.520 byte) | `media` |
| `DOCUMENT_EVIDENCE` | 25 MB (26.214.400 byte) | `documents` |

## POST /api/v1/storage/presigned-upload-url: Lấy URL upload

- Xác thực/quyền: Có — JWT (bất kỳ user `ACTIVE`).
- Request body (`PresignedUploadRequest`):

| Field | Kiểu | Bắt buộc | Ràng buộc |
|-------|------|----------|-----------|
| `targetType` | `UploadTargetType` | Có | `@NotNull` |
| `fileName` | string | Có | `@NotBlank`, `@Size(max=255)`; **chỉ lưu tên, không dùng trong object key** |
| `contentType` | string | Có | `@NotBlank`, `@Size(max=100)`; thực tế chỉ nhận `image/jpeg`, `image/png`, `image/webp`, `image/gif` (không phân biệt hoa/thường, được trim) |
| `fileSize` | number (Long) | Có | `@NotNull`, `@Min(1)`; phải ≤ giới hạn của `targetType` |

```json
{ "targetType": "USER_AVATAR", "fileName": "avatar.png", "contentType": "image/png", "fileSize": 204800 }
```

- Response thành công: **HTTP 200**, `ApiResponse<PresignedUploadResponse>`:

```json
{
  "status": 200,
  "message": "Success",
  "data": {
    "uploadUrl": "https://s3...presigned...",
    "publicUrl": "https://cdn.example.com/avatars/users/102/2026-10/8f1c....png",
    "objectKey": "avatars/users/102/2026-10/8f1c...png",
    "httpMethod": "PUT",
    "expiresAt": "2026-10-19T10:10:00Z",
    "requiredHeaders": { "Content-Type": "image/png" }
  },
  "timestamp": "2026-10-19T10:00:00"
}
```

- Lỗi có thể gặp:

| HTTP | errorCode | Khi nào |
|------|-----------|---------|
| 400 | — | Validation DTO; MIME không hỗ trợ; `fileSize` vượt giới hạn `targetType` |
| 401 | `UNAUTHORIZED` | Thiếu/hết hạn JWT |
| 503 | `SERVICE_UNAVAILABLE` | Chưa cấu hình S3 (thiếu access key/bucket) |

- Lưu ý quan trọng:
  - Object key do server sinh: `<prefix>/{userId}/yyyy-MM/{uuid}.{ext}`; `fileName` không xuất hiện.
  - Với `DOCUMENT_EVIDENCE` (25 MB) hiện **vẫn chỉ nhận MIME ảnh** — không upload được PDF. Evidence PDF phải dùng luồng `POST /family-trees/{treeId}/evidence/{id}/upload-url` (xem 05e).
  - Presigned PUT chỉ ký `Content-Type`, **không ký `Content-Length`**; giới hạn `fileSize` là kiểm tra phía server trước khi ký, không phải S3 enforce. FE phải tự đảm bảo đúng kích thước.
  - `publicUrl` được ghép từ `public-base-url`, hoặc endpoint S3, hoặc `https://{bucket}.s3.{region}.amazonaws.com/{key}`. Upload thành công chưa chắc file đã tồn tại ngay (S3 eventual consistency ở một số cấu hình).
  - Không có endpoint xóa file; FE đổi URL sẽ để lại file cũ.

## Luồng FE

```
1. POST /storage/presigned-upload-url
2. PUT  uploadUrl với header Content-Type đúng, body = file
3. Lưu publicUrl vào avatarUrl / media URL của module tương ứng
```

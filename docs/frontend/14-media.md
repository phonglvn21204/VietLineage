# 14 — Media: Album và Tài nguyên đa phương tiện dòng họ

> Nguồn: `ClanMediaAlbumController.java`, `ClanMediaAssetController.java`, `MediaAlbumServiceImpl.java`, `MediaAssetServiceImpl.java`, `MediaAuthorization.java`, `MediaInputValidator.java`, DTO/enums.
> Cập nhật: 2026-12-11. Bổ sung contract [Album theo chi và quyền hồ sơ](../media-branch-fe-api.md); dùng contract này cho bộ lọc chi, gán/gỡ chi, phân trang, ảnh bìa và quyền đọc tư liệu.

## Tổng quan

**15 endpoint** quản lý Media Album (bộ sưu tập ảnh/video/tài liệu dòng họ), Media Asset (tệp tin đa phương tiện) và liên kết hồ sơ thành viên dòng họ (`family_member_media`). Tất cả endpoint đều yêu cầu xác thực JWT.

### Phân quyền (MediaAuthorization)

1. **Xem (Read)**:
   - Thành viên dòng họ có trạng thái `ACTIVE` (`MembershipStatus.ACTIVE`) hoặc Owner của Clan (`clan.owner_id`).
   - Người ngoài dòng họ không có quyền xem (HTTP 404 `RESOURCE_NOT_FOUND`).

2. **Quản lý Album (Create/Update/Delete Album)**:
   - Owner của Clan hoặc thành viên ACTIVE có role `CLAN_MANAGER`.
   - Thành viên thường (`CLAN_MEMBER`) không có quyền tạo/sửa/xóa album.

3. **Thêm tài nguyên (Upload/Create Media Asset)**:
   - Bất kỳ thành viên `ACTIVE` nào trong Clan hoặc Owner đều có thể thêm asset vào album.

4. **Sửa / Xóa tài nguyên (Update/Delete Media Asset)**:
   - Chính người tải lên (`asset.uploaderId == currentUserId`) HOẶC Clan Owner; đồng thời phải được đọc tư liệu. CLAN_MANAGER không tự có quyền sửa/xóa file của người khác.

5. **Gán / Gỡ tài nguyên cho thành viên dòng họ (Assign/Remove Member Media)**:
   - CLAN_MANAGER ACTIVE hoặc Clan Owner, và phải đọc được hồ sơ/tư liệu.

### Ràng buộc kỹ thuật & Validation (MediaInputValidator)

- **Kích thước tối đa**: 20 MB (20.971.520 bytes). Vượt quá trả về HTTP 400 `MEDIA_FILE_TOO_LARGE`.
- **MIME Types hợp lệ**:
  - `IMAGE`: `image/jpeg`, `image/png`, `image/webp`, `image/gif`, `image/bmp`
  - `VIDEO`: `video/mp4`, `video/quicktime`, `video/x-msvideo`, `video/webm`
  - `AUDIO`: `audio/mpeg`, `audio/wav`, `audio/ogg`, `audio/mp4`
  - `DOCUMENT`: `application/pdf`
- **URL kiểm tra**: `fileUrl`, `thumbnailUrl`, `coverUrl` phải có format URL hợp lệ (`http://` hoặc `https://`).
- **Xóa Album có chứa Asset**:
  - Mặc định (`cascade=false`), nếu album còn chứa asset sẽ bị chặn với HTTP 409 `ALBUM_NOT_EMPTY`.
  - Nếu gửi `cascade=true`, BE kiểm tra quyền và tham chiếu từng asset; lỗi ở một asset sẽ rollback toàn bộ thao tác.
- **Xóa Asset đang được liên kết (In-Use)**:
  - Nếu asset đang được liên kết với thành viên gia phả (`family_member_media`) hoặc sự kiện (`event_media`), việc xóa asset đơn lẻ sẽ bị từ chối với HTTP 409 `MEDIA_ASSET_IN_USE`.

---

## Danh sách Enums

### `MediaType`
- `IMAGE`: Hình ảnh
- `VIDEO`: Video
- `AUDIO`: Bản ghi âm, âm thanh
- `DOCUMENT`: Tài liệu văn bản (PDF)

---

## 1. Album Endpoints (`/api/v1/clans/{clanId}/media-albums`)

### 1.1. GET /api/v1/clans/{clanId}/media-albums: Danh sách Album
- **Xác thực/quyền**: JWT (Clan Owner hoặc Member `ACTIVE`).
- **Path params**: `clanId` (Long).
- **Query params**:
  - `branchId` (Long dương, tùy chọn): đúng một chi trong dòng họ; không tự gồm chi con.
  - `unassigned` (boolean, mặc định false): chỉ album chưa phân chi; không kết hợp với branchId.
  - `keyword` (String, tùy chọn): Tìm kiếm album theo tên (không phân biệt hoa thường).
  - `page` (int, mặc định `0`): Chỉ số trang 0..10000.
  - `size` (int, mặc định `20`): Số lượng mỗi trang 1..100.
- **Response**: **HTTP 200**, `ApiResponse<PageResponse<MediaAlbumResponse>>` (sắp xếp theo `id DESC`).

```json
{
  "status": 200,
  "message": "Success",
  "data": {
    "content": [
      {
        "id": 1,
        "clanId": 10,
        "name": "Giỗ tổ năm 2026",
        "description": "Hình ảnh và video lễ giỗ tổ rằm tháng Giêng",
        "coverUrl": "https://cdn.vietlineage.com/albums/cover-1.jpg",
        "createdAt": "2026-10-29T08:00:00",
        "updatedAt": "2026-10-29T08:00:00"
      }
    ],
    "pageNumber": 0,
    "pageSize": 20,
    "totalElements": 1,
    "totalPages": 1,
    "last": true
  },
  "timestamp": "2026-10-29T08:30:00"
}
```

### 1.2. POST /api/v1/clans/{clanId}/media-albums: Tạo Album mới
- **Xác thực/quyền**: JWT (Clan Owner hoặc `CLAN_MANAGER` ACTIVE).
- **Path params**: `clanId` (Long).
- **Request body** (`CreateMediaAlbumRequest`):
  | Trường | Kiểu | Bắt buộc | Ràng buộc |
  |--------|------|----------|-----------|
  | `name` | String | Có | `@NotBlank`, `@Size(max=100)` |
  | `description` | String | Không | `@Size(max=1000)` |
  | `coverUrl` | String | Không | `@Size(max=500)`, format URL hợp lệ |

```json
{
  "name": "Ảnh nhà thờ họ",
  "description": "Quá trình trùng tu và khánh thành nhà thờ tổ",
  "coverUrl": "https://cdn.vietlineage.com/albums/temple.jpg"
}
```
- **Response**: **HTTP 201**, `ApiResponse<MediaAlbumResponse>`.
- **Lỗi có thể gặp**:
  - `400 BAD_REQUEST`: Tên album trùng lặp trong cùng một clan (`Album with this name already exists in the clan`), hoặc URL sai định dạng.
  - `403 FORBIDDEN`: Không có quyền quản trị album trong clan.

### 1.3. GET /api/v1/clans/{clanId}/media-albums/{albumId}: Chi tiết Album & danh sách Asset
- **Xác thực/quyền**: JWT (Clan Owner hoặc Member `ACTIVE`).
- **Path params**: `clanId` (Long), `albumId` (Long).
- **Query params**:
  - `page` (int, mặc định `0`): Trang danh sách assets con bên trong album.
  - `size` (int, mặc định `20`): Số lượng assets con mỗi trang.
- **Response**: **HTTP 200**, `ApiResponse<MediaAlbumDetailResponse>`.

```json
{
  "status": 200,
  "message": "Success",
  "data": {
    "id": 1,
    "clanId": 10,
    "name": "Giỗ tổ năm 2026",
    "description": "Hình ảnh và video lễ giỗ tổ rằm tháng Giêng",
    "coverUrl": "https://cdn.vietlineage.com/albums/cover-1.jpg",
    "totalAssets": 15,
    "assets": {
      "content": [
        {
          "id": 101,
          "albumId": 1,
          "uploaderId": 5,
          "fileUrl": "https://cdn.vietlineage.com/media/photo1.jpg",
          "thumbnailUrl": "https://cdn.vietlineage.com/media/thumb1.jpg",
          "mediaType": "IMAGE",
          "fileSize": 2048500,
          "mimeType": "image/jpeg",
          "caption": "Dâng hương ban thờ tổ",
          "createdAt": "2026-10-29T08:15:00",
          "updatedAt": "2026-10-29T08:15:00"
        }
      ],
      "pageNumber": 0,
      "pageSize": 20,
      "totalElements": 15,
      "totalPages": 1,
      "last": true
    },
    "createdAt": "2026-10-29T08:00:00",
    "updatedAt": "2026-10-29T08:00:00"
  },
  "timestamp": "2026-10-29T08:30:00"
}
```

### 1.4. PUT /api/v1/clans/{clanId}/media-albums/{albumId}: Cập nhật Album
- **Xác thực/quyền**: JWT (Clan Owner hoặc `CLAN_MANAGER` ACTIVE).
- **Path params**: `clanId` (Long), `albumId` (Long).
- **Request body** (`UpdateMediaAlbumRequest`):
  | Trường | Kiểu | Bắt buộc | Ràng buộc |
  |--------|------|----------|-----------|
  | `name` | String | Có | `@NotBlank`, `@Size(max=100)` |
  | `description` | String | Không | `@Size(max=1000)` |
  | `coverUrl` | String | Không | `@Size(max=500)`, format URL hợp lệ |
- **Response**: **HTTP 200**, `ApiResponse<MediaAlbumResponse>`.
- **Lỗi có thể gặp**:
  - `400 BAD_REQUEST`: Tên album trùng với album khác trong clan.
  - `404 NOT_FOUND`: Album không tồn tại hoặc không thuộc clan.

### 1.5. DELETE /api/v1/clans/{clanId}/media-albums/{albumId}: Xóa Album
- **Xác thực/quyền**: JWT (Clan Owner hoặc `CLAN_MANAGER` ACTIVE).
- **Path params**: `clanId` (Long), `albumId` (Long).
- **Query params**:
  - `cascade` (boolean, mặc định `false`): Nếu `false` và album còn asset sẽ ném lỗi 400. Nếu `true`, xóa sạch album cùng tất cả assets bên trong.
- **Response**: **HTTP 204 No Content**.
- **Lỗi có thể gặp**:
  - `409 CONFLICT`: `ALBUM_NOT_EMPTY` ("Album contains assets and cannot be deleted without cascade option").

---

## 2. Media Asset Endpoints (`/api/v1/clans/{clanId}/media-assets`)

### 2.1. GET /api/v1/clans/{clanId}/media-assets: Danh sách Asset theo Clan
- **Xác thực/quyền**: JWT (Clan Owner hoặc Member `ACTIVE`).
- **Path params**: `clanId` (Long).
- **Query params**:
  - `albumId` (Long, tùy chọn): Lọc theo album cụ thể.
  - `mediaType` (MediaType, tùy chọn): Lọc theo kiểu tệp (`IMAGE`, `VIDEO`, `AUDIO`, `DOCUMENT`).
  - `page` (int, mặc định `0`).
  - `size` (int, mặc định `20`).
- **Response**: **HTTP 200**, `ApiResponse<PageResponse<MediaAssetResponse>>` (sắp xếp theo `id DESC`).

### 2.2. POST /api/v1/clans/{clanId}/media-assets: Tạo Media Asset mới
- **Xác thực/quyền**: JWT (Clan Owner hoặc Member `ACTIVE`).
- **Path params**: `clanId` (Long).
- **Request body** (`CreateMediaAssetRequest`):
  | Trường | Kiểu | Bắt buộc | Ràng buộc |
  |--------|------|----------|-----------|
  | `albumId` | Long | Có | `@NotNull`, album phải tồn tại và thuộc `clanId` |
  | `fileUrl` | String | Có | `@NotBlank`, `@Size(max=500)`, format URL hợp lệ |
  | `thumbnailUrl` | String | Không | `@Size(max=500)`, format URL hợp lệ |
  | `mediaType` | MediaType | Có | `@NotNull` (`IMAGE`, `VIDEO`, `AUDIO`, `DOCUMENT`) |
  | `fileSize` | Long | Có | `@NotNull`, `@Min(1)`, `@Max(20971520)` (≤ 20 MB) |
  | `mimeType` | String | Có | `@NotBlank`, `@Size(max=100)`, phải khớp nhóm `mediaType` |
  | `caption` | String | Không | `@Size(max=1000)` |

```json
{
  "albumId": 1,
  "fileUrl": "https://cdn.vietlineage.com/media/photo1.jpg",
  "thumbnailUrl": "https://cdn.vietlineage.com/media/thumb1.jpg",
  "mediaType": "IMAGE",
  "fileSize": 1048576,
  "mimeType": "image/jpeg",
  "caption": "Chụp lưu niệm đoàn trưởng tế"
}
```
- **Response**: **HTTP 201**, `ApiResponse<MediaAssetResponse>`.

### 2.3. GET /api/v1/clans/{clanId}/media-assets/{assetId}: Chi tiết Media Asset
- **Xác thực/quyền**: JWT (Clan Owner hoặc Member `ACTIVE`).
- **Path params**: `clanId` (Long), `assetId` (Long).
- **Response**: **HTTP 200**, `ApiResponse<MediaAssetResponse>`.
- **Lỗi có thể gặp**: `404 NOT_FOUND` nếu asset không tồn tại hoặc không thuộc clan.

### 2.4. PATCH /api/v1/clans/{clanId}/media-assets/{assetId}: Cập nhật Media Asset
- **Xác thực/quyền**: JWT (Uploader sở hữu asset hoặc Clan Owner, đồng thời có quyền đọc tư liệu và membership hợp lệ).
- **Path params**: `clanId` (Long), `assetId` (Long).
- **Request body** (`UpdateMediaAssetRequest`):
  | Trường | Kiểu | Bắt buộc | Ràng buộc |
  |--------|------|----------|-----------|
  | `albumId` | Long | Không | Nếu chuyển sang album mới, album đó phải thuộc cùng clan |
  | `caption` | String | Không | `@Size(max=1000)` |
  | `thumbnailUrl` | String | Không | `@Size(max=500)`, format URL hợp lệ |

```json
{
  "caption": "Đoàn đại biểu dâng hương tại nhà thờ chi 2",
  "thumbnailUrl": "https://cdn.vietlineage.com/media/new-thumb.jpg"
}
```
- **Response**: **HTTP 200**, `ApiResponse<MediaAssetResponse>`.

### 2.5. DELETE /api/v1/clans/{clanId}/media-assets/{assetId}: Xóa Media Asset
- **Xác thực/quyền**: JWT (Uploader sở hữu asset hoặc Clan Owner, đồng thời có quyền đọc tư liệu và membership hợp lệ).
- **Path params**: `clanId` (Long), `assetId` (Long).
- **Response**: **HTTP 204 No Content**.
- **Lỗi có thể gặp**:
  - `409 CONFLICT`: `MEDIA_ASSET_IN_USE` nếu asset đang được gắn vào thành viên gia phả hoặc sự kiện.
  - `403 FORBIDDEN`: Không phải uploader và không có vai trò quản lý.

---

## 3. Thành viên gia phả Media Endpoints (`/api/v1/clans/{clanId}`)

### 3.1. GET /api/v1/clans/{clanId}/members/{memberId}/media: Danh sách Media gắn với Thành viên
- **Xác thực/quyền**: JWT (Clan Owner hoặc Member `ACTIVE`).
- **Path params**: `clanId` (Long), `memberId` (Long - ID thành viên cây gia phả).
- **Query params**: `page` (int, default 0), `size` (int, default 20).
- **Response**: **HTTP 200**, `ApiResponse<PageResponse<MediaAssetResponse>>`.

### 3.2. POST /api/v1/clans/{clanId}/media-assets/{assetId}/members/{memberId}: Gán Media Asset cho Thành viên
- **Xác thực/quyền**: JWT (Clan Owner hoặc `CLAN_MANAGER` ACTIVE).
- **Path params**: `clanId` (Long), `assetId` (Long), `memberId` (Long).
- **Hành vi**: Tạo bản ghi trong bảng `family_member_media`. Idempotent nếu đã tồn tại liên kết.
- **Response**: **HTTP 204 No Content**.

### 3.3. DELETE /api/v1/clans/{clanId}/media-assets/{assetId}/members/{memberId}: Gỡ Media Asset khỏi Thành viên
- **Xác thực/quyền**: JWT (Clan Owner hoặc `CLAN_MANAGER` ACTIVE).
- **Path params**: `clanId` (Long), `assetId` (Long), `memberId` (Long).
- **Hành vi**: Xóa bản ghi trong bảng `family_member_media`. Không xóa asset gốc.
- **Response**: **HTTP 204 No Content**.

---

## Mã lỗi Media đặc thù

| HTTP | errorCode | Mô tả |
|------|-----------|-------|
| 400 | `MEDIA_VALIDATION_ERROR` | Kích thước file vượt quá 20MB, MIME type không được hỗ trợ hoặc không khớp MediaType, URL không hợp lệ |
| 409 | `ALBUM_NOT_EMPTY` | Cố gắng xóa album khi còn chứa asset mà không truyền query param `cascade=true` |
| 400 | `DUPLICATE_ALBUM_NAME` | Trùng tên album trong cùng một clan |
| 403 | `FORBIDDEN` | Không phải thành viên active, hoặc không đủ thẩm quyền quản lý album / sửa asset của người khác |
| 404 | `MEDIA_ALBUM_NOT_FOUND` | Album không tồn tại hoặc không thuộc Clan được chỉ định |
| 404 | `MEDIA_ASSET_NOT_FOUND` | Asset không tồn tại hoặc không thuộc Clan |
| 409 | `MEDIA_ASSET_IN_USE` | Asset đang được liên kết trong sự kiện hoặc thành viên gia phả nên không thể xóa đơn lẻ |

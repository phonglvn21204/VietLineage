# Website Post Media & Content Blocks API Contract (Đợt 2)

> Tài liệu bổ sung cho [12-website.md](./12-website.md), phạm vi Đợt 2: ảnh bìa (`coverAssetId`), khối nội dung có thứ tự (`blocks`), upload media có thời hạn, xác minh/niêm phong tệp và phân quyền đọc/tải theo bài viết.

---

## 1. Upload & hoàn tất media cho bài viết (Owner only)

### 1.1 Xin URL upload có thời hạn
- `POST /api/v1/clans/{clanId}/website/media/uploads`
- Quyền: chủ dòng họ (`OWNER`), website của clan phải tồn tại.
- Request JSON (allowlist `fileName`, `contentType`, `fileSize`):
  ```json
  {
    "fileName": "nha-tho-ho.webp",
    "contentType": "image/webp",
    "fileSize": 409600
  }
  ```
- Định dạng & giới hạn đợt 2:
  - Ảnh (`IMAGE`): `image/jpeg`, `image/png`, `image/webp` — tối đa `10 MB` (`10485760` bytes)
  - PDF (`DOCUMENT`): `application/pdf` — tối đa `20 MB` (`20971520` bytes)
  - Video (`VIDEO`): `video/mp4`, `video/webm` — tối đa `100 MB` (`104857600` bytes)
- Response `201`:
  ```json
  {
    "uploadId": 101,
    "fileName": "nha-tho-ho.webp",
    "contentType": "image/webp",
    "fileSize": 409600,
    "mediaType": "IMAGE",
    "upload": {
      "url": "https://...",
      "httpMethod": "PUT",
      "expiresAt": "2026-12-01T10:05:00Z",
      "requiredHeaders": {
        "content-type": "image/webp"
      }
    }
  }
  ```
- Thời hạn `upload.url`: 5 phút; bucket riêng tư (`private-bucket`).

### 1.2 Tải trực tiếp lên storage
- FE gửi `PUT` lên `upload.url` với đúng `upload.requiredHeaders`, `credentials: 'omit'`, `referrerPolicy: 'no-referrer'`.

### 1.3 Xác minh tệp & hoàn tất upload
- `POST /api/v1/clans/{clanId}/website/media/uploads/{uploadId}/finalize`
- Không query param, không request body.
- BE kiểm tra `headObject`, kích thước thực khớp `fileSize`, magic-byte header đúng MIME (`JPEG/PNG/WebP/PDF/MP4/WebM`), niêm phong (`copyObject` sang `sealedKey`) rồi tạo `MediaAsset` (`album_id = null`) và chuyển trạng thái `VERIFIED`.
- Response `200`:
  ```json
  {
    "assetId": 201,
    "mediaType": "IMAGE",
    "mimeType": "image/webp",
    "fileSize": 409600,
    "fileName": "nha-tho-ho.webp"
  }
  ```

---

## 2. Mở rộng API bài viết (giữ tương thích bài văn bản cũ)

- Áp dụng trên:
  - `POST /api/v1/clans/{clanId}/website/posts` (`CreatePostRequest`)
  - `PATCH /api/v1/clans/{clanId}/website/posts/{postId}` (`UpdatePostRequest`)
  - `GET /api/v1/clans/{clanId}/website/posts/{postId}` (`PostManagementResponse`)
  - `GET /api/v1/clans/{clanId}/website/content/posts/{postSlug}` (`PostContentResponse`)
  - `GET /api/v1/public/clan-websites/{websiteSlug}/posts/{postSlug}` (`PostContentResponse`)
- Field mới (optional, ẩn khỏi JSON khi bài văn bản cũ không có):
  - `coverAssetId?: number | null` — chỉ nhận `MediaAsset` loại `IMAGE` thuộc upload website đã `VERIFIED` của website này hoặc album cùng clan. Khi `PATCH` truyền `coverAssetId: null` để gỡ ảnh bìa; bỏ qua key để giữ nguyên.
  - `blocks?: PostBlock[]` — tối đa `30` khối, trong đó tối đa `15` khối media (`IMAGE` / `VIDEO` / `FILE`):
    - `{ "type": "TEXT", "text": "..." }` (`1..10000` ký tự mỗi khối, tổng `<= 50000`)
    - `{ "type": "IMAGE", "assetId": 201, "caption": "..." }` (`caption <= 255` ký tự, không bắt buộc)
    - `{ "type": "VIDEO", "assetId": 202, "caption": "..." }`
    - `{ "type": "FILE", "assetId": 203, "caption": "..." }` (`DOCUMENT` / PDF)
- Tương thích ngược:
  - Bài cũ chỉ có `content` vẫn trả `content` như trước, không có `coverAssetId` và `blocks`.
  - Khi gửi `blocks`, BE đồng bộ bảng liên kết `website_post_assets` (`UNIQUE (post_id, asset_id)`) dưới lock bài viết và tạo `content` tóm tắt hợp lệ cho constraint DB (`ck_posts_reviewed_content`).
  - Vẫn giữ luồng ẩn bài (`POST /hide`) → sửa (`PATCH`) đưa về `DRAFT` → duyệt & đăng lại (`POST /publish`).

---

## 3. Phân quyền & link tải media theo bài viết (60 giây)

| Endpoint | Quyền | Ghi chú |
| --- | --- | --- |
| `GET /api/v1/clans/{clanId}/website/media/{assetId}/download?disposition=inline\|attachment` | Chủ dòng họ (`OWNER`) | Xem trước khi soạn thảo |
| `GET /api/v1/clans/{clanId}/website/posts/{postId}/media/{assetId}/download?disposition=inline\|attachment` | Chủ dòng họ (`OWNER`) | Kiểm tra asset phải thuộc bài viết |
| `GET /api/v1/clans/{clanId}/website/content/posts/{postSlug}/media/{assetId}/download?disposition=inline\|attachment` | Thành viên active / chủ dòng họ | Yêu cầu website và bài đang xuất bản và asset thuộc bài |
| `GET /api/v1/public/clan-websites/{websiteSlug}/posts/{postSlug}/media/{assetId}/download?disposition=inline\|attachment` | Khách (`PUBLIC` hoặc `PROTECTED` kèm `X-Website-Access-Token`) | Rate limit qua `WebsiteAccessLimiter`, `SecurityConfig` & `WebsiteGuestAuthenticationGuard` |

- Trả `PrivateMediaFileResponse` (`url`, `httpMethod: "GET"`, `expiresAt` 60s, `requiredHeaders`).
- Chèn 1 ảnh từ album gia tộc vào bài chỉ cấp quyền tải đúng `assetId` đó trong phạm vi bài viết đang hiển thị; không lộ `albumId` hay ảnh khác trong album.
- Khi ẩn bài, gỡ asset khỏi bài, tắt xuất bản website hoặc thu hồi mã truy cập/quyền thành viên, BE ngừng cấp link tải mới ngay lập tức (trả `404`).

---

## 4. Migration

- Canonical / local lineages: `V31__website_post_media.sql` (`db/migration`, `db/committee-local-migration`, `db/local-donation-migration`)
- Fresh upgrade lineages:
  - `db/fresh-upgrades/V27__website_post_media.sql` (target `27`)
  - `db/local-donation-fresh-upgrades/V28__website_post_media.sql` (target `28`)
- Thêm cột `posts.cover_asset_id`, `posts.content_blocks_json`, cho phép `media_assets.album_id` null đối với media bài viết website, tạo bảng `website_media_uploads` và `website_post_assets`.

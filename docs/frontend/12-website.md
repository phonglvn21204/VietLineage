> Cập nhật theme 26/11/2026: xem [API quản trị và chọn theme](17-website-theme-api.md) cho cấu hình, quyền, lỗi và quy tắc đổi theme khi đang xuất bản.
> Cập nhật 01/12/2026: xem [API chọn cây, sự kiện và album cho website](19-website-selection-api.md).

# 12 — Website: quản lý, bài viết, mã truy cập & khách công khai

> Nguồn: `WebsiteController`, `PostController`, `AccessCodeController`, `GuestWebsiteController`; `WebsiteServiceImpl`, `PostServiceImpl`, `WebsiteSharingServiceImpl`; DTO/enum/support/repository.
> Ngày: 2026-10-19.

## Tổng quan

**22 endpoint**:

| Nhóm | Số endpoint | Tiền tố | Xác thực |
|------|-------------|---------|----------|
| Quản lý website | 6 | `/api/v1/clans/{clanId}/website` | JWT + owner clan |
| Quản lý bài viết | 9 | `/api/v1/clans/{clanId}/website/posts`, `/content/posts` | JWT + owner clan |
| Mã truy cập | 3 | `/api/v1/clans/{clanId}/website/access-codes` | JWT + owner clan |
| Khách công khai | 4 | `/api/v1/public/clan-websites/{slug}` | **PermitAll** (khách) |

- Mỗi clan có **tối đa 1 website** (`clan_websites.clan_id` unique) và mỗi website chỉ có 1 slug.
- Website gồm 2 trạng thái logic: `isPublished` (đã xuất bản) và `visibility` (`PRIVATE`, `PUBLIC`, `PROTECTED`).
- Khi tăng "epoch" (audience/access) do đổi visibility/publish, toàn bộ bài `PUBLISHED` bị ẩn và mã/token cũ mất hiệu lực.

> **Cảnh báo hiện trạng mã nguồn**
> - Mặc định dùng `UnapprovedWebsiteSharingPolicy`, trả **503 `WEBSITE_SHARING_UNAVAILABLE`**. Từ 23/10 có `ConfiguredWebsiteSharingPolicy`: bật sharing bằng cấu hình và khóa hợp lệ cho PROTECTED; PUBLIC cần bật riêng. Xem [cấu hình sharing](../clan-website-sharing-configuration.md).
> - Khi giữ cấu hình mặc định: **cả 4 endpoint khách công khai**, tạo mã truy cập, đổi visibility sang `PUBLIC`/`PROTECTED`, publish website/bài khi website không `PRIVATE` đều 503. Chỉ website `PRIVATE` cho thành viên đăng nhập hoạt động.
> - Ngoài ra, `WebsiteAccessLimiter.consume()` gọi `requireApproved()` trước tiên, nên request khách hợp lệ bị từ chối 503 khi sharing tắt. Khi bật, limiter dùng khóa cấu hình; kiểm input/auth vẫn có thể trả 400/401 trước gate.

## Quy ước chung

### Xác thực và quyền

- Toàn bộ endpoint quản lý: JWT; **owner clan** (riêng `GET /content` và `GET /content/posts...` cho phép owner **hoặc member `ACTIVE`**).
- Endpoint khách: `permitAll`; không cần JWT. Nếu gửi `Authorization: Bearer ...` không hợp lệ, request bị trả **401** thay vì xử lý ẩn danh (guard riêng cho `public/clan-websites`).
- Sai quyền → **403 `ACCESS_DENIED`**; clan/website/bài không tồn tại hoặc không được thấy → **404 `RESOURCE_NOT_FOUND`**.

### JSON, body, query

- POST/PATCH bắt buộc `Content-Type: application/json` (charset vẫn được); sai → **415 `WEBSITE_INVALID_CONTENT_TYPE`** (Spring chặn trước có thể trả 415 không kèm errorCode).
- Body là JSON object **không rỗng**, tối đa **16.384 ký tự** (riêng tạo/sửa post: **310.000 ký tự**); không field lạ, không key trùng, không token thừa.
- Các endpoint GET không nhận body và không nhận query ngoài danh sách cho phép; query lặp key → 400.
- Slug website: regex `[a-z0-9]+(?:-[a-z0-9]+)*`, dài 3–63, không thuộc danh sách cấm `admin`, `api`, `access`, `content`, `me`, `posts`.
- Slug bài viết: cùng regex, dài 3–100.
- Thời gian dùng `Instant` ISO-8601 (ví dụ `2026-11-01T00:00:00Z`), không phải `LocalDateTime`.

### Lỗi chung của module

| HTTP | errorCode | Khi nào |
|------|-----------|---------|
| 400 | `WEBSITE_INVALID_REQUEST` | Body/query/header sai, field lạ, JSON rỗng, slug sai, không có gì thay đổi |
| 401 | `UNAUTHORIZED` | Thiếu/hết hạn JWT, user không `ACTIVE` khi ghi, Bearer sai ở endpoint khách |
| 403 | `ACCESS_DENIED` | Không phải owner clan |
| 404 | `RESOURCE_NOT_FOUND` | Website/bài/mã không tồn tại, không được thấy, hoặc điều kiện published không đạt |
| 409 | `WEBSITE_VERSION_CONFLICT` | `version` lệch |
| 409 | `WEBSITE_STATE_CONFLICT` | Thao tác không hợp lệ ở trạng thái hiện tại (publish khi đã publish, sửa nội dung website đã publish, sửa bài `PUBLISHED`...) |
| 409 | `WEBSITE_ALREADY_EXISTS` | Clan đã có website |
| 409 | `WEBSITE_SLUG_CONFLICT` | Slug website đã dùng |
| 409 | `POST_SLUG_CONFLICT` | Slug bài viết đã dùng trong website |
| 415 | `WEBSITE_INVALID_CONTENT_TYPE` | Content-Type không phải JSON |
| 429 | `WEBSITE_ACCESS_LIMIT` | Vượt rate limit endpoint khách |
| 503 | `WEBSITE_SHARING_UNAVAILABLE` | Chính sách chia sẻ chưa được duyệt (hiện luôn xảy ra cho luồng public/protected) |
| 500 | `WEBSITE_INTERNAL_ERROR` | Lỗi không xử lý |

### Enum

- `WebsiteVisibility`: `PRIVATE`, `PUBLIC`, `PROTECTED`
- `PostStatus`: `DRAFT`, `PUBLISHED`, `HIDDEN`, `DELETED`

Luồng trạng thái bài viết:

```
DRAFT --publish--> PUBLISHED --hide--> HIDDEN --update--> DRAFT --publish--> PUBLISHED
DRAFT/HIDDEN --delete--> DELETED (không xem/sửa được nữa)
```

---

## A. Quản lý website (6 endpoint)

### 1. POST `/api/v1/clans/{clanId}/website` — Tạo website

- Xác thực/quyền: JWT; **owner clan**.
- Path `clanId` > 0; query: không được gửi.
- Body cho phép 5 field, nhưng `slug`, `title`, `description` bắt buộc:

| Field | Kiểu | Bắt buộc | Ràng buộc |
|-------|------|----------|-----------|
| `slug` | string | Có | 3–63; regex slug; không reserved |
| `title` | string | Có | 1–255 sau trim |
| `description` | string | Có | 1–5000 sau trim |
| `theme` | string | Không | mã theme trong danh mục; xem [API theme](17-website-theme-api.md) |
| `visibility` | string | Không | nếu gửi phải đúng `"PRIVATE"` (tạo luôn PRIVATE) |

```json
{
  "slug": "dong-ho-nguyen-van",
  "title": "Dòng họ Nguyễn Văn",
  "description": "Website giới thiệu gia phả và hoạt động dòng họ"
}
```

- Response thành công: **HTTP 201**, body.status = 201, `ApiResponse<WebsiteManagementResponse>`:

```json
{
  "status": 201,
  "message": "Created",
  "data": {
    "id": 71,
    "clanId": 12,
    "slug": "dong-ho-nguyen-van",
    "title": "Dòng họ Nguyễn Văn",
    "description": "Website giới thiệu gia phả và hoạt động dòng họ",
    "theme": "DEFAULT",
    "visibility": "PRIVATE",
    "isPublished": false,
    "version": 0
  },
  "timestamp": "2026-10-19T10:00:00"
}
```

- Lỗi: 400; 401; 403; 404 (clan không tồn tại/không phải owner); 409 `WEBSITE_ALREADY_EXISTS`; 409 `WEBSITE_SLUG_CONFLICT`.
- Lưu ý: `theme` mặc định DEFAULT, hoặc nhận mã theme đang bật trong danh mục; `visibility` khi tạo vẫn PRIVATE, muốn đổi dùng PATCH (và cần policy được duyệt).

### 2. GET `/api/v1/clans/{clanId}/website` — Chi tiết website (quản lý)

- Xác thực/quyền: owner clan.
- Không body, không query.
- Response: **HTTP 200**, `ApiResponse<WebsiteManagementResponse>`.
- Lỗi: 400; 401; 403; 404 (clan chưa có website).

### 3. PATCH `/api/v1/clans/{clanId}/website` — Cập nhật website

- Xác thực/quyền: owner clan.
- Điều kiện: sửa nội dung/visibility yêu cầu website **chưa published**. Request chỉ có `version` và `theme` được phép khi đang published; xem [API theme](17-website-theme-api.md).
- Body cho phép 5 field; `version` bắt buộc; phải có ít nhất 1 field nội dung thay đổi:

| Field | Kiểu | Bắt buộc | Ràng buộc |
|-------|------|----------|-----------|
| `version` | number | Có | ≥0; khớp version hiện tại |
| `title` | string | Không | nếu gửi: 1–255 sau trim |
| `description` | string | Không | nếu gửi: 1–5000 sau trim |
| `theme` | string | Không | mã theme trong danh mục; xem [API theme](17-website-theme-api.md) |
| `visibility` | string | Không | `PRIVATE`/`PUBLIC`/`PROTECTED` |

```json
{ "version": 0, "title": "Dòng họ Nguyễn Văn (2026)", "visibility": "PRIVATE" }
```

- Nếu tất cả giá trị gửi lên trùng giá trị hiện tại → **400 `WEBSITE_INVALID_REQUEST`**.
- Đổi `visibility` khác giá trị cũ:
  - nếu đổi sang `PUBLIC`/`PROTECTED`: cần policy được duyệt (hiện **503**);
  - **ẩn toàn bộ bài `PUBLISHED`** (chuyển `HIDDEN`);
  - tăng `audienceEpoch` và `accessEpoch` → mã truy cập và token cũ hết hiệu lực.
- Response: **HTTP 200**, `WebsiteManagementResponse` (version tăng).
- Lỗi: 400; 401; 403; 404; 409 `WEBSITE_STATE_CONFLICT`/`WEBSITE_VERSION_CONFLICT`; 503 (đổi sang non-private khi policy chưa duyệt).

### 4. POST `/api/v1/clans/{clanId}/website/publish` — Xuất bản website

- Xác thực/quyền: owner clan.
- Body **chính xác 2 field**:

| Field | Kiểu | Bắt buộc | Ràng buộc |
|-------|------|----------|-----------|
| `version` | number | Có | ≥0 |
| `acknowledgeAudienceDisclosure` | boolean | Có | **phải là `true`** |

- Điều kiện:
  - website chưa published (nếu đã published → 409);
  - nếu `visibility != PRIVATE`: policy phải được duyệt (hiện 503);
  - slug/title/description phải hợp lệ lại; `theme` phải tồn tại trong danh mục.
- Sau khi publish: `isPublished=true`, ghi nhận owner/thời điểm/audienceEpoch.
- Response: **HTTP 200**, `WebsiteManagementResponse`.
- Lỗi: 400; 401; 403; 404; 409 `WEBSITE_STATE_CONFLICT`/`WEBSITE_VERSION_CONFLICT`; 503.
- Lưu ý: không endpoint "publish lại" nếu đã published; muốn sửa nội dung thì `unpublish` trước; đổi riêng theme không cần unpublish.

### 5. POST `/api/v1/clans/{clanId}/website/unpublish` — Gỡ xuất bản website

- Xác thực/quyền: owner clan.
- Body **chính xác 1 field**: `version` (≥0, khớp hiện tại).
- Điều kiện: website đang published; nếu không → 409.
- Hệ quả: `isPublished=false`; tăng `accessEpoch` → mọi access token cũ hết hiệu lực; bài `PUBLISHED` không còn hiển thị công khai.
- Response: **HTTP 200**, `WebsiteManagementResponse`.
- Lỗi: 400; 401; 403; 404; 409 `WEBSITE_STATE_CONFLICT`/`WEBSITE_VERSION_CONFLICT`.

### 6. GET `/api/v1/clans/{clanId}/website/content` — Nội dung website cho thành viên

- Xác thực/quyền: JWT; **owner hoặc member `ACTIVE`** của clan (user `ACTIVE`).
- Điều kiện: website đã published, còn hợp lệ (owner `ACTIVE`, `publishedOwnerId` khớp owner, theme tồn tại trong danh mục, epoch khớp).
- Không body, không query.
- Response: **HTTP 200**, `ApiResponse<WebsiteContentResponse>`:

```json
{
  "status": 200,
  "message": "Success",
  "data": {
    "slug": "dong-ho-nguyen-van",
    "title": "Dòng họ Nguyễn Văn",
    "description": "Website giới thiệu gia phả và hoạt động dòng họ",
    "theme": "DEFAULT"
  },
  "timestamp": "2026-10-19T10:00:00"
}
```

- Lỗi: 400; 401; 403; 404 (clan không tồn tại/website chưa publish/không đủ điều kiện).

---

## B. Quản lý bài viết (9 endpoint)

### 7. POST `/api/v1/clans/{clanId}/website/posts` — Tạo bài viết

- Xác thực/quyền: owner clan; clan phải đã có website.
- Query: không được gửi. Body tối đa 310.000 ký tự.
- Body **chính xác 4 field**:

| Field | Kiểu | Bắt buộc | Ràng buộc |
|-------|------|----------|-----------|
| `slug` | string | Có | 3–100; regex slug; không reserved |
| `title` | string | Có | 1–255 sau trim |
| `content` | string | Có | 1–50.000 sau trim |
| `excerpt` | string/null | Không | ≤255 sau trim; rỗng được phép |

```json
{
  "slug": "le-gio-to-2026",
  "title": "Lễ giỗ tổ 2026",
  "content": "Nội dung chi tiết...",
  "excerpt": "Tóm tắt lễ giỗ tổ"
}
```

- Response thành công: **HTTP 201**, body.status = 201, `ApiResponse<PostManagementResponse>`; bài tạo ở `DRAFT`, `version=0`.
- Lỗi: 400; 401; 403; 404 (chưa có website); 409 `POST_SLUG_CONFLICT`.

### 8. GET `/api/v1/clans/{clanId}/website/posts` — Danh sách bài (quản lý)

- Xác thực/quyền: owner clan.
- Query: `page`, `size`, `status` (tuỳ chọn; **không nhận `DELETED`** — gửi `DELETED` → 400).
- Sort: `id DESC`.
- Response: **HTTP 200**, `ApiResponse<PageResponse<PostManagementSummaryResponse>>` với `id`, `slug`, `title`, `status`, `version`, `publishedAt`.
- Lỗi: 400; 401; 403; 404.

### 9. GET `/api/v1/clans/{clanId}/website/posts/{postId}` — Chi tiết bài (quản lý)

- Xác thực/quyền: owner clan; bài `DELETED` coi như không tồn tại (404).
- Không body, không query.
- Response: **HTTP 200**, `ApiResponse<PostManagementResponse>` đầy đủ (`content`, `authorId`, `websiteId`...).
- Lỗi: 400; 401; 403; 404.

### 10. PATCH `/api/v1/clans/{clanId}/website/posts/{postId}` — Sửa bài viết

- Xác thực/quyền: owner clan.
- Chỉ sửa được bài `DRAFT`/`HIDDEN`; bài `PUBLISHED` → 409 `WEBSITE_STATE_CONFLICT`.
- Body cho phép 4 field; `version` bắt buộc; phải có ít nhất 1 field `title`/`content`/`excerpt`:

| Field | Kiểu | Bắt buộc | Ràng buộc |
|-------|------|----------|-----------|
| `version` | number | Có | ≥0 |
| `title` | string | Không | nếu gửi: 1–255 sau trim |
| `content` | string | Không | nếu gửi: 1–50.000 sau trim |
| `excerpt` | string/null | Không | nếu gửi `null` để xóa excerpt; tối đa 255 |

- Nếu nội dung sau merge không đổi → **400 `WEBSITE_INVALID_REQUEST`**.
- Hệ quả: bài **luôn quay về `DRAFT`** (kể cả đang `HIDDEN`).
- Response: **HTTP 200**, `PostManagementResponse`.
- Lỗi: 400; 401; 403; 404; 409 `WEBSITE_STATE_CONFLICT`/`WEBSITE_VERSION_CONFLICT`.

### 11. POST `/api/v1/clans/{clanId}/website/posts/{postId}/publish` — Xuất bản bài

- Xác thực/quyền: owner clan.
- Body **chính xác 2 field**: `version` (bắt buộc) + `acknowledgeAudienceDisclosure` **phải `true`**.
- Điều kiện: bài `DRAFT`/`HIDDEN`; nội dung hợp lệ; nếu website không `PRIVATE` thì policy phải được duyệt (hiện 503).
- Hệ quả: `status=PUBLISHED`, `publishedAt` được set, `publishedVersion` bằng version mới.
- Response: **HTTP 200**, `PostManagementResponse`.
- Lỗi: 400; 401; 403; 404; 409 `WEBSITE_STATE_CONFLICT`/`WEBSITE_VERSION_CONFLICT`; 503.

### 12. POST `/api/v1/clans/{clanId}/website/posts/{postId}/hide` — Ẩn bài

- Xác thực/quyền: owner clan.
- Body **chính xác 1 field**: `version`.
- Chỉ bài `PUBLISHED` mới hide được; nếu không → 409.
- Response: **HTTP 200**, `PostManagementResponse` với `status="HIDDEN"`.
- Lỗi: 400; 401; 403; 404; 409.

### 13. DELETE `/api/v1/clans/{clanId}/website/posts/{postId}` — Xóa mềm bài

- Xác thực/quyền: owner clan.
- Query: **chỉ** `version` (bắt buộc, chỉ chữ số).
- Body: không được gửi.
- Chỉ bài `DRAFT`/`HIDDEN`; bài `PUBLISHED` → 409; bài `DELETED` → 404.
- Response thành công: **HTTP 204 No Content**.
- Lỗi: 400 (thiếu/sai `version`, có body, query lạ); 401; 403; 404; 409.

### 14. GET `/api/v1/clans/{clanId}/website/content/posts` — Danh sách bài công khai cho thành viên

- Xác thực/quyền: JWT; owner hoặc member `ACTIVE`; website phải readable (đã publish hợp lệ).
- Query: `page`, `size`.
- Chỉ trả bài `PUBLISHED` còn khớp epoch/version publish; sort `publishedAt DESC`, `id DESC`.
- Response: **HTTP 200**, `ApiResponse<PageResponse<PostSummaryResponse>>` với `slug`, `title`, `excerpt`, `publishedAt`.
- Lỗi: 400; 401; 403; 404.

### 15. GET `/api/v1/clans/{clanId}/website/content/posts/{postSlug}` — Chi tiết bài công khai cho thành viên

- Xác thực/quyền: JWT; website readable; bài `PUBLISHED` khớp epoch.
- Path `postSlug` (string). Không body, không query.
- Response: **HTTP 200**, `ApiResponse<PostContentResponse>` với `slug`, `title`, `content`, `excerpt`, `publishedAt`.
- Lỗi: 400; 401; 403; 404.

---

## C. Mã truy cập (3 endpoint)

### 16. POST `/api/v1/clans/{clanId}/website/access-codes` — Tạo mã truy cập

- Xác thực/quyền: owner clan.
- **Chỉ dùng được khi website `visibility=PROTECTED`** và đang published hợp lệ; nếu không → 404.
- Policy phải được duyệt (hiện **503**).
- Body **chính xác 2 field**:

| Field | Kiểu | Bắt buộc | Ràng buộc |
|-------|------|----------|-----------|
| `expiresAt` | string | Không | Instant ISO-8601 (≤40 ký tự, nano chỉ tới micro); mặc định `now + 7 ngày` |
| `maxUses` | number | Có | integer 1–1000 |

- Ràng buộc hạn dùng: `expiresAt` phải sau `now` và không quá `now + 30 ngày`.
- Response thành công: **HTTP 201**, body.status = 201, `ApiResponse<AccessCodeCreatedResponse>`:

```json
{
  "status": 201,
  "message": "Created",
  "data": {
    "metadata": {
      "id": 91,
      "version": 0,
      "trustedIssuance": true,
      "isActive": true,
      "maxUses": 50,
      "usedCount": 0,
      "issuedAt": "2026-10-19T10:00:00Z",
      "expiresAt": "2026-11-19T10:00:00Z"
    },
    "code": "AbCd...43-ky-tu..."
  },
  "timestamp": "2026-10-19T10:00:00"
}
```

- **`code` chỉ trả duy nhất 1 lần**; FE phải lưu/copy ngay, không thể lấy lại (list chỉ trả metadata).
- Lỗi: 400; 401; 403; 404; 503.

### 17. GET `/api/v1/clans/{clanId}/website/access-codes` — Danh sách mã

- Xác thực/quyền: owner clan; clan phải có website.
- Query: `page`, `size`.
- Sort: `id DESC`.
- Response: **HTTP 200**, `ApiResponse<PageResponse<AccessCodeResponse>>`; **không bao giờ trả `code`**.
- Lỗi: 400; 401; 403; 404.

### 18. POST `/api/v1/clans/{clanId}/website/access-codes/{codeId}/revoke` — Thu hồi mã

- Xác thực/quyền: owner clan.
- Body **chính xác 1 field**: `version` (≥0, khớp version mã).
- Chỉ thu hồi được mã đang `isActive=true`; nếu không → 409.
- Response: **HTTP 200**, `AccessCodeResponse` (`isActive=false` sau thu hồi).
- Lỗi: 400; 401; 403; 404; 409 `WEBSITE_STATE_CONFLICT`/`WEBSITE_VERSION_CONFLICT`.

---

## D. Khách công khai (4 endpoint, không cần JWT)

Quy ước:

- `GET`/`POST` dưới `/api/v1/public/clan-websites/...` được `permitAll`; gửi kèm `Authorization` hợp lệ vẫn OK, nhưng Bearer sai → 401.
- Token khách (nếu website `PROTECTED`) gửi qua header **`X-Website-Access-Token`**, tối đa 1 header (gửi nhiều → 400).
- Rate limit mỗi IP: **30 request/phút**; toàn hệ thống: **500 request/phút** → vượt trả **429 `WEBSITE_ACCESS_LIMIT`**.
- **Hiện tất cả 4 endpoint trả 503** do policy chưa được duyệt (limiter gọi `requireApproved()` trước).
- Nội dung chỉ trả khi website published hợp lệ và:
  - `PUBLIC`: ai cũng xem;
  - `PROTECTED`: cần token hợp lệ từ `POST .../access`;
  - `PRIVATE`: không bao giờ hiển thị công khai (404).

### 19. GET `/api/v1/public/clan-websites/{websiteSlug}` — Trang website

- Không body, không query.
- Header `X-Website-Access-Token` (tuỳ chọn, cho website `PROTECTED`).
- Response: **HTTP 200**, `ApiResponse<WebsiteContentResponse>`.
- Lỗi: 400 (query/body/header sai); 404; 429; 503 (policy hiện tại).

### 20. GET `/api/v1/public/clan-websites/{websiteSlug}/posts` — Danh sách bài công khai

- Query: `page`, `size` (mặc định 0/20; size 1–100).
- Sort: `publishedAt DESC`, `id DESC`.
- Response: **HTTP 200**, `ApiResponse<PageResponse<PostSummaryResponse>>`.
- Lỗi: 400; 404; 429; 503.

### 21. GET `/api/v1/public/clan-websites/{websiteSlug}/posts/{postSlug}` — Chi tiết bài công khai

- Không body, không query.
- Response: **HTTP 200**, `ApiResponse<PostContentResponse>` đầy đủ `content`.
- Lỗi: 400; 404; 429; 503.

### 22. POST `/api/v1/public/clan-websites/{websiteSlug}/access` — Đổi mã lấy token truy cập

- Body **chính xác 1 field** `code`; body tối đa 1.024 ký tự:

```json
{ "code": "AbCd...43-ky-tu..." }
```

- `code` phải có định dạng secret 43 ký tự base64url; sai định dạng → 400 ngay ở controller.
- Kết quả: tạo grant mới và tăng `usedCount` của mã; token sống tối đa **15 phút** và không quá hạn của mã.
- Response: **HTTP 200**, `ApiResponse<WebsiteGrantResponse>`:

```json
{
  "status": 200,
  "message": "Success",
  "data": {
    "accessToken": "XyZ...43-ky-tu...",
    "expiresAt": "2026-10-19T10:15:00Z"
  },
  "timestamp": "2026-10-19T10:00:00"
}
```

- Lỗi: 400 (body/định dạng mã sai/query lạ); 404 (mã sai, hết hạn, hết lượt, bị thu hồi, website không `PROTECTED`/không hợp lệ); 429; 503.
- Lưu ý: token gửi kèm bằng header `X-Website-Access-Token` ở endpoint 19–21; token hết hiệu lực khi website đổi visibility/unpublish (epoch thay đổi).

---

## Điểm cần xác nhận

- `[CẦN XÁC NHẬN]` **Sharing mặc định đóng**: implementation cấu hình đã có; cần xác nhận môi trường bật PROTECTED/PUBLIC và cấp khóa theo [hướng dẫn](../clan-website-sharing-configuration.md). Không suy trạng thái triển khai từ code.
- `[CẦN XÁC NHẬN]` Rate limit khách là **30 request/phút theo IP shard + 500 request/phút toàn hệ thống**, vượt → 429; limiter cần `limiterSecret` từ policy nên cũng phụ thuộc bean production.
- `[CẦN XÁC NHẬN]` `POST /access` chỉ hoạt động khi website `PROTECTED` đang published hợp lệ; website `PUBLIC` không có mã truy cập. Cần xác nhận luồng sản phẩm.
- `[CẦN XÁC NHẬN]` Mã truy cập (secret) chỉ trả **một lần** khi tạo; sau đó không thể xem lại, chỉ revoke. Cần xác nhận UX/flow lưu mã.
- `[CẦN XÁC NHẬN]` Đổi `visibility` website **ẩn toàn bộ bài `PUBLISHED`** và tăng epoch (vô hiệu token/mã cũ). Cần xác nhận đây là hành vi mong muốn.
- `[CẦN XÁC NHẬN]` Sửa bài viết (kể cả bài `HIDDEN`) luôn đưa bài về `DRAFT`; bài `PUBLISHED` không sửa được. Cần xác nhận.
- `[CẦN XÁC NHẬN]` `publish` website và `publish` bài đều bắt buộc `acknowledgeAudienceDisclosure=true` — FE cần có checkbox xác nhận công khai nội dung.
- `[CẦN XÁC NHẬN]` `GET .../website/content` và `.../content/posts` cho member `ACTIVE` xem khi website đã publish; nhưng page quản lý `.../website/posts` chỉ owner. Cần xác nhận phân quyền.
- Theme đã hỗ trợ danh mục do PLATFORM_ADMIN quản lý; xem [contract theme](17-website-theme-api.md). Response website bổ sung `themeConfiguration`; chỉ đổi theme được phép khi đang xuất bản.
- `[CẦN XÁC NHẬN]` `description` website là trường bắt buộc khi tạo (1–5000), dù UI có thể muốn để trống.

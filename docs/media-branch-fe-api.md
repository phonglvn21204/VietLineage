# Album theo chi và quyền đọc tư liệu — hợp đồng FE

Cập nhật: 11/12/2026. Base `/api/v1`; JWT bắt buộc cho API dòng họ.

## 1. Phạm vi và mô hình

- `MediaAlbum` vẫn thuộc một `clanId`, thêm liên kết `branchId` nullable tới chi trong cây của chính dòng họ đó. Một chi có nhiều album; mỗi album tối đa một chi. `treeId` trong response được suy từ chi, không nhận từ client.
- Album cũ giữ nguyên, `branchId`/`treeId` null hoặc không xuất hiện tùy cấu hình JSON: hiển thị **Chưa phân chi**. Không di chuyển file, không sao chép tư liệu, không tự gán theo những người đang xuất hiện trên UI cây.
- Đây là phân loại, không phải album riêng tư theo chi. Thành viên ACTIVE vẫn đọc thư viện của dòng họ, sau khi lọc quyền của từng tư liệu. Không tự cấp quyền media cho trưởng chi hoặc cấp quyền website.
- Chi lưu trữ vẫn giữ liên kết album để tra cứu; không được gán mới vào chi lưu trữ. Gỡ phân loại album không xóa chi, người, liên kết ảnh–người hay file.
- Bộ lọc chi lấy đúng chi được chọn, không tự gồm chi con. Không dùng tên chi làm khóa; FE lấy danh sách qua API chi hiện hành.

## 2. Quyền

| Thao tác | Quyền BE |
|---|---|
| Đọc album và danh sách tư liệu | Owner hoặc membership ACTIVE, kèm bộ lọc tư liệu bên dưới |
| Tạo/sửa/xóa album, gán/gỡ chi | Owner hoặc CLAN_MANAGER đang ACTIVE |
| Thêm tư liệu | Owner hoặc membership ACTIVE theo luồng hiện có |
| Sửa/xóa một tư liệu | Người tải lên hoặc owner, đồng thời phải có quyền đọc tư liệu |
| Gắn/gỡ tư liệu với hồ sơ | Owner hoặc CLAN_MANAGER ACTIVE, phải được đọc hồ sơ và tư liệu |
| Trưởng chi có managementEnabled | Không được cấp thêm quyền album/media từ grant này |

FE không suy quyền owner từ tên role. Giới hạn tab owner-only đã triển khai ở FE là quyết định giao diện; bảng trên mô tả quyền API media hiện hành.

## 3. Tạo album có chi

`POST /clans/{clanId}/media-albums` — HTTP 201, `data` là album.

```json
{
  "name": "Tư liệu chi cả",
  "description": "Ảnh và tư liệu gia đình",
  "branchId": 14,
  "coverUrl": null
}
```

- `branchId` tùy chọn, null/không gửi = chưa phân chi; nếu có phải là số nguyên dương.
- Chi phải cùng dòng họ, đang ACTIVE. Người gán phải được đọc người gốc nếu chi có gốc. Không yêu cầu chi có trưởng chi hoặc managementEnabled.
- Giữ validation tên/mô tả cũ, tên album duy nhất trong **toàn dòng họ**, không chỉ riêng chi.

Ví dụ các trường chính trong response:

```json
{
  "id": 25,
  "clanId": 3,
  "branchId": 14,
  "treeId": 7,
  "name": "Tư liệu chi cả",
  "description": "Ảnh và tư liệu gia đình",
  "assetCount": 0
}
```

Các trường `createdAt`, `updatedAt`, `coverUrl`, `coverViewUrl` giữ contract cũ, nhưng ảnh bìa chỉ được trả nếu khớp một asset còn đọc được trong album. URL bìa ngoài album không được phản chiếu ra response.

## 4. Gán, đổi hoặc gỡ chi của album hiện có

`PUT /clans/{clanId}/media-albums/{albumId}/branch` — HTTP 200, trả album mới nhất.

Gán/đổi chi:

```json
{ "branchId": 14 }
```

Gỡ phân loại:

```json
{ "branchId": null }
```

Property `branchId` bắt buộc; `{}` không phải lệnh gỡ. Gửi lại cùng lựa chọn không tạo album/file mới. Lệnh chạy dưới khóa dòng họ và transaction; chưa có optimistic version/`expectedVersion` cho album, hai yêu cầu hợp lệ liên tiếp áp dụng theo thứ tự khóa.

**Tương thích FE cũ:** `PUT /media-albums/{albumId}` tiếp tục sửa tên/mô tả/bìa, giữ nguyên chi. Dùng endpoint `/branch` để đổi chi; không thêm `branchId` vào payload cập nhật metadata cũ.

## 5. Danh sách và chi tiết

`GET /clans/{clanId}/media-albums`

| Query | Ý nghĩa |
|---|---|
| Không gửi `branchId`, `unassigned=false` hoặc bỏ qua | Toàn bộ album trong dòng họ |
| `branchId=14` | Album thuộc đúng chi 14, kể cả chi đã lưu trữ |
| `unassigned=true` | Chỉ album chưa phân chi |
| `keyword` | Tìm tên album, tối đa 255 ký tự, kết hợp được với bộ lọc chi |
| `page` | 0..10000, mặc định 0 |
| `size` | 1..100, mặc định 20 |

Không gửi đồng thời `branchId` và `unassigned=true`. Chi ở dòng họ khác hoặc không tồn tại trả 404. Lọc trước phân trang, sắp xếp `id DESC`. Response `PageResponse`: `content`, `pageNumber`, `pageSize`, `totalElements`, `totalPages`, `last`.

`GET /clans/{clanId}/media-albums/{albumId}` thêm `branchId`, `treeId`; `assets` vẫn là trang tư liệu. `assetCount` và `assets.totalElements` chỉ đếm tư liệu người gọi được đọc. Giới hạn page/size trên cũng áp dụng danh sách media và media theo hồ sơ.

## 6. Quyền hồ sơ áp dụng cho tư liệu

- Thành viên thường, manager và trưởng chi không đọc tư liệu gắn với hồ sơ `archived=true` hoặc `visibility != MEMBERS_ONLY`. Người tải ảnh không có ngoại lệ vượt quyền hồ sơ.
- Owner đọc được tư liệu của hồ sơ lưu trữ/hạn chế. Hồ sơ đang erasurePending, đã directIdentifiersRemoved hoặc mergedInto không cho đọc tư liệu qua các đường này, kể cả owner.
- Một ảnh gắn nhiều người: chỉ đọc khi **tất cả hồ sơ liên quan** cho phép. Gắn với một người công khai không mở lại ảnh đang gắn với người bị hạn chế.
- `GET /clans/{clanId}/members/{memberId}/media`: kiểm tra hồ sơ cùng dòng họ và quyền đọc trước; không đủ quyền trả 404, không trả trang rỗng để xác nhận hồ sơ tồn tại.
- Các danh sách `/media-assets`, trang album, tổng số tư liệu và ảnh bìa dùng cùng điều kiện quyền. Tư liệu bị chặn được lọc **trước LIMIT/OFFSET và COUNT**, không để trang thiếu do FE tự lọc.
- Đọc trực tiếp `/media-assets/{assetId}` và `/media-assets/{assetId}/download-url` trả 404 nếu không đọc được. Request sửa cũng không trả ngược metadata của tư liệu bị chặn.
- Website chia sẻ album lọc theo quyền đối tượng xem thông thường; việc owner từng chọn xuất bản album/bài viết không bỏ qua trạng thái lưu trữ/hạn chế hiện tại. Block ảnh bị chặn không có trong nội dung đọc của bài viết; đường tải cũng bị chặn. Media sự kiện kiểm tra cùng điều kiện trước phân trang và cấp URL.
- API media trả `Cache-Control: no-store`. FE xóa dữ liệu cũ khi đổi dòng họ, mất phiên/quyền hoặc nhận 404. Không tự fallback sang `fileUrl` đã lưu khi BE từ chối cấp URL.

Giới hạn: không thu hồi được bản người dùng đã tải, URL public lịch sử hoặc signed URL còn thời hạn đã cấp trước khi quyền thay đổi. Thay đổi này kiểm soát phản hồi API/lần cấp URL tiếp theo, không phải xóa vật lý dữ liệu hay cơ chế thu hồi CDN.

## 7. Lỗi và cách xử lý FE

| HTTP | Trường hợp | FE |
|---|---|---|
| 400 | branchId không dương, thiếu property khi đổi chi, chi gán mới đang lưu trữ, bộ lọc mâu thuẫn, page/size sai | Giữ form và hiển thị lỗi |
| 401 | Phiên đăng nhập không hợp lệ | Luồng đăng nhập lại hiện có |
| 403 | Không có quyền quản lý album | Ẩn/khóa thao tác ghi và làm mới quyền |
| 404 | Clan/chi/album/tư liệu không thuộc phạm vi hoặc hồ sơ không được đọc | Bỏ dữ liệu cũ, không tự tải bằng URL dự phòng |
| 409 | Tên album trùng, album chưa rỗng khi xóa, asset còn được tham chiếu | Giữ dữ liệu và hướng dẫn xử lý phụ thuộc |

Gắn/gỡ phân loại thành công: cập nhật album detail, invalidate danh sách album ở bộ lọc cũ và mới. Bộ chọn chi nên nạp theo cây và phân trang API chi; không dùng các node đang hiện trên canvas làm danh sách đầy đủ.

## 8. Migration và triển khai

- Canonical/committee/local-donation: V49; fresh-upgrades: V45; local-donation-fresh-upgrades: V46, cùng payload `branch_media_albums`.
- Thêm nullable FK `media_albums.branch_id`, index `(clan_id, branch_id, id)` và `(media_asset_id, family_member_id)` cho kiểm tra quyền. Trigger PostgreSQL từ chối album–chi khác dòng họ; FK không cascade xóa album/file khi xóa chi.
- Không backfill album theo tên hoặc gán người tự động. Album hiện hữu giữ nguyên dữ liệu và chưa phân chi.
- Chọn đúng lịch sử Flyway, áp migration trước runtime mới. Không sửa/xóa script đã apply, không dùng Hibernate update cho DB vận hành.

Nhánh album này dựa trên main có migration sự kiện định kỳ/Excel V48 (fresh V44, local-fresh V45). Phần cấp quyền quản lý riêng cho trưởng chi đang ở thay đổi khác, không nằm trong bản phát hành album này.

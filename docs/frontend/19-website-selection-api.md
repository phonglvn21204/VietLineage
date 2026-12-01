# Chọn nội dung cho website dòng họ (01/12/2026)

Chủ dòng họ chọn tối đa 30 cây, 30 sự kiện đã xuất bản và 30 album thuộc cùng clan. Thứ tự ID là thứ tự hiển thị. Việc bỏ chọn chỉ gỡ khỏi website, không xóa dữ liệu nguồn. Các API này yêu cầu JWT; không có route khách cho cây, sự kiện hoặc album.

| Method | Route dưới `/api/v1/clans/{clanId}/website` | Quyền |
|---|---|---|
| GET | `/selection` | Chủ dòng họ |
| PUT | `/selection` | Chủ dòng họ |
| GET | `/content/selection` | Chủ hoặc thành viên ACTIVE, website đã xuất bản hợp lệ |

PUT nhận JSON chính xác bốn trường:

```json
{"version": 3, "treeIds": [7], "eventIds": [12, 11], "albumIds": [5]}
```

Mọi mảng đều bắt buộc, có thể rỗng; ID dương, không trùng. `version` là version của website trả về từ GET `/selection`. Version cũ trả 409 `WEBSITE_VERSION_CONFLICT`; ID sai clan, không tồn tại hoặc sự kiện chưa xuất bản trả 400. Response của cả ba route có dạng `{configured, version, treeIds, eventIds, albumIds}` trong envelope `ApiResponse`. GET `/content/selection` lọc lại dữ liệu đã bị xóa và sự kiện đã hủy/không còn xuất bản. Website cũ có `configured=false`, FE giữ cách hiển thị cũ tới lần chủ dòng họ lưu lựa chọn đầu tiên.

Trang thành viên dùng danh sách ID này để gọi API riêng của cây, sự kiện và album; API nguồn vẫn kiểm quyền hiện hành. FE hiện liệt kê tối đa 100 sự kiện đã xuất bản và 100 album đầu để chủ dòng họ chọn. Tab website đọc từng sự kiện đã chọn theo ID, kể cả sự kiện ngoài khoảng 400 ngày của danh sách sắp tới. Cần phân trang/tìm kiếm ở màn chọn nếu clan có nhiều dữ liệu hơn. Không có endpoint riêng để cấp quyền guest tới các nguồn đó.

Migration mới: canonical/local-donation/committee-local V30; fresh V26; local-donation-fresh V27. Chỉ áp vào DB sau khi xác định đúng lineage, backup và kiểm lịch sử Flyway; không sửa V29/V25/V26 cũ.

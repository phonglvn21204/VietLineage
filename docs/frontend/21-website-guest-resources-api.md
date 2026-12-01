# Sự kiện và album trên trang khách

Owner dùng PUT `/api/v1/clans/{clanId}/website/selection` với `guestEventIds` và `guestAlbumIds` (mảng số, tối đa 30, phải thuộc `eventIds`/`albumIds`). Hai mảng vắng mặt trong payload cũ được hiểu là rỗng. GET `/selection` và `/content/selection` trả thêm hai mảng này; trang thành viên vẫn dùng các mảng cũ.

Khách dùng GET `/api/v1/public/clan-websites/{slug}/events`, `/albums`, `/albums/{albumId}?page=0`. Quyền truy cập giống GET website: PUBLIC không cần mã, PROTECTED cần `X-Website-Access-Token`, PRIVATE hoặc chưa xuất bản trả 404. Endpoint album trả 24 ảnh mỗi trang; mỗi ảnh chỉ có ID, chú thích và URL đọc có thời hạn nếu ảnh thuộc kho media được quản lý. Ảnh URL ngoài trả `url=null` và FE không hiển thị. Sự kiện bị hủy hoặc xóa và album bị xóa tự biến mất khỏi trang khách.

Không có route khách cho cây gia phả. Các response sự kiện/album không trả người tham dự, thông tin liên hệ, tài chính, uploader hoặc quan hệ gia phả. Bỏ chọn không thu hồi URL ảnh đã ký trước khi URL hết hạn; ảnh đã tải xuống không thể thu hồi.

Không cần migration DB: lựa chọn được lưu trong `clan_websites.selection_json`. Cần triển khai BE và FE cùng nhau, khởi động lại BE, rồi owner bật “Cho khách xem” cho từng mục.

# Đề xuất giá gói và luồng bán Subscription

Ngày đối chiếu: 11/11/2026. Phạm vi: gói theo **clan**, giá VND cho **30 ngày**, quota cây, hồ sơ gia phả và lượt phục chế ảnh. Đây là bảng giá đề xuất để duyệt sản phẩm; chưa cập nhật catalog hay mở thanh toán thật.

## 1. Căn cứ chi phí Gemini

- [Giá Gemini Developer API của Google](https://ai.google.dev/gemini-api/docs/pricing): `gemini-3.1-flash-image` Standard có giá ảnh đầu ra 0,067 USD/1K hoặc 0,101 USD/2K; đầu vào text/image 0,50 USD/triệu token. `gemini-3.1-flash-lite-image` 1K là 0,0336 USD/ảnh; đầu vào 0,25 USD/triệu token.
- [Tài liệu tạo ảnh của Google](https://ai.google.dev/gemini-api/docs/image-generation): Flash Lite chỉ có 1K; Flash Image hỗ trợ 2K. API mặc định 1K nếu không chỉ định `imageSize`.
- [Tỷ giá bán USD của Vietcombank](https://www.vietcombank.com.vn/vi-VN/KHCN/Cong-cu-tien-ich/Ty-gia) lúc 09:13 ngày 11/11/2026: 25.820 VND/USD. Dùng tỷ giá này để tính ví dụ, không gắn tỷ giá động vào giá bán.

Giả định giá: mỗi lượt thành công gọi **một lần** Flash Image 2K, không grounding. Chi phí ảnh đầu ra là `0,101 × 25.820 ≈ 2.608 VND/lượt`. Dự phòng 25% cho đầu vào, thử lại và biến động tỷ giá cho ra **3.260 VND/lượt** để lập ngân sách. Đây không phải chi phí thực đo: phải ghi nhận usage/token, số lần gọi, lỗi chưa rõ kết quả và chi phí lưu trữ trước khi chốt biên lợi nhuận. Phí VNPay, thuế, vận hành, lưu trữ và chăm sóc khách hàng chưa nằm trong số này.

Backend hiện nhận model từ `GEMINI_RESTORATION_MODEL`, mặc định trống; request chỉ đặt `responseModalities=[IMAGE]`, chưa cố định `imageSize`. Vì vậy trước khi bán phải chọn model thật, cố định 2K và xác nhận chất lượng trên ảnh cũ, ảnh đen trắng, ảnh chân dung. Không suy chất lượng phục chế từ đơn giá Google.

## 2. Bảng giá đề xuất

| Gói | Giá/30 ngày | Cây tối đa/clan | Hồ sơ gia phả tối đa/clan | Lượt phục chế/kỳ | Ngân sách ảnh tối đa theo giả định |
|---|---:|---:|---:|---:|---:|
| Miễn phí | 0 VND | 2 | 500 | 0 | 0 VND |
| Gia đình | 49.000 VND | 5 | 2.000 | 5 | 16.300 VND |
| Dòng họ | 149.000 VND | 20 | 10.000 | 20 | 65.200 VND |
| Di sản | 399.000 VND | 50 | 50.000 | 60 | 195.600 VND |

Mỗi `RESTORE` và `RESTORE_AND_COLORIZE` dùng **1 lượt** vì backend hiện gọi một ảnh đầu ra cho cả hai mode. Nếu số liệu thực cho thấy mode tô màu phải gọi lại nhiều hơn, điều chỉnh giá/quota của gói kỳ sau; không âm thầm trừ thêm lượt của đơn đã mua.

Các gói trên là mức giá có thể đưa vào catalog sandbox và dùng để khảo sát người dùng, chưa là giá production đã nghiệm thu. Giá 49.000/149.000/399.000 VND để lại lần lượt 32.700/83.800/203.400 VND sau **ngân sách ảnh tối đa**; đây chưa phải lợi nhuận. Nếu chi phí ảnh thực hoặc phí thanh toán vượt ngân sách, phải sửa bảng giá trước khi bán thật.

## 3. Quy tắc sản phẩm cần giữ rõ trên màn hình

- Cây và hồ sơ là giới hạn **đồng thời** của clan, được đếm cả bản ghi còn lưu sau archive/merge theo logic hiện có. Hết kỳ thì mức FREE áp dụng, dữ liệu cũ vẫn đọc được; thao tác tăng số lượng bị chặn khi vượt hạn mức.
- Phục chế là quota **theo kỳ trả phí**. Gửi yêu cầu giữ 1 lượt; hoàn tất tiêu 1 lượt; hủy trước dispatch hoặc thất bại giải phóng lượt. Hết kỳ không cộng dồn lượt chưa dùng.
- Đơn đã mua giữ nguyên giá và quota snapshot; sửa catalog chỉ tác động đơn mới. Chỉ IPN có chữ ký hợp lệ cấp kỳ, không dùng trang quay về từ VNPay để xác nhận.
- Hiện backend chỉ hỗ trợ gia hạn cùng gói khi còn kỳ chưa hết; đổi gói giữa kỳ cần hợp đồng upgrade riêng. Màn hình phải hiển thị rõ thời điểm gói khác có thể mua, tránh hứa nâng cấp tức thì.
- FREE hiện được seed ở 100 cây/100.000 hồ sơ. Hạ xuống 2/500 sẽ tác động clan đang dùng; trước khi cập nhật settings phải xem preview ảnh hưởng, thông báo chính sách chuyển tiếp và bảo toàn quyền đọc dữ liệu. Không sửa DB đang dùng chỉ để xem thử bảng giá.

## 4. Luồng bán hàng cần hoàn thiện

| Bước | Backend hiện có | Việc cần làm |
|---|---|---|
| Chọn gói | `GET /api/v1/subscriptions`, `GET /api/v1/subscriptions/{code}` | FE hiển thị giá/30 ngày, ba quota, so sánh usage hiện tại; phân biệt FREE với catalog trả phí. |
| Xem mức sử dụng | `GET /api/v1/clans/{clanId}/subscription` và `/usage`, `GET /restoration-usage` | FE hiện cây, hồ sơ, lượt đã dùng/đang giữ/còn lại và ngày hết hạn. Owner thấy nút mua; member chỉ thấy quyền lợi. |
| Tạo đơn | `POST /api/v1/clans/{clanId}/subscription-orders` | FE gửi `planCode`, `planVersion`, `Idempotency-Key`; giữ key qua retry; hiển thị giá từ response server, không tự tính tiền. |
| Thanh toán | VNPay sandbox checkout + IPN | Điều hướng `paymentUrl`; ReturnUrl đưa về trang trạng thái đơn; poll `GET /api/v1/me/subscription-orders/{id}` đến PAID/terminal, có trạng thái đang đối soát. Mở merchant production sau E2E callback thật và quy trình review/refund. |
| Lịch sử | `GET /api/v1/me/subscription-orders`, `GET /api/v1/clans/{clanId}/subscription-orders` | FE có lịch sử cá nhân và lịch sử clan theo quyền hiện hành, phân trang, trạng thái và kỳ được cấp. |
| Nhắc quota | Chưa có notification Subscription | Thêm IN_APP owner-only: cây/hồ sơ đạt 80% và 100%, phục chế còn 2 và 0 lượt, kỳ còn 7 ngày. Ghi một lần cho mỗi ngưỡng trong mỗi kỳ/phiên bản quota; không phát lại do polling hoặc retry. Quyền đọc kiểm tra owner hiện hành. |

Repo hiện chỉ chứa backend và tài liệu FE, chưa có ứng dụng FE để triển khai màn hình. Notification Event hiện giới hạn cho reminder sự kiện; thông báo gói cần nguồn và ACL riêng, có thể tái sử dụng bảng/đường delivery sau khi xác nhận schema.

## 5. Trình tự thực hiện

1. Xác nhận bảng giá, mức FREE, thời hạn 30 ngày và quy tắc đổi gói; kiểm chi phí thực của 20–30 ảnh đại diện trên model/độ phân giải định bán.
2. Thiết lập catalog qua admin API trên môi trường sandbox, dùng preview trước khi hạ FREE. Chụp lại giá/quota/version và đối chiếu response public.
3. Bổ sung hợp đồng FE và màn hình gói, usage, checkout, trạng thái đơn, lịch sử khi có repo FE. Gắn hướng dẫn lỗi 409 quota/version và trạng thái PAYMENT_REVIEW.
4. Thiết kế và triển khai thông báo Subscription IN_APP theo owner hiện hành; chống trùng, kiểm quyền và lịch phát phù hợp. Migration mới cho dữ liệu bền nếu cần; giữ migration đã apply bất biến.
5. Kiểm tra cùng lúc hai yêu cầu cuối quota, retry tạo đơn/callback, chuyển owner, hết kỳ, khôi phục DB test, và kiểm chứng PostgreSQL 16 cả hai lineage. Sau phần code chạy `mvn clean install` và báo số test thực tế theo AGENTS.md.

**Chưa thực hiện trong lượt lập kế hoạch này:** thay catalog/DB, gửi thông báo, bật merchant, viết FE hoặc gọi Gemini bằng ảnh thật.

## SQL chuẩn bị catalog (13/11/2026)

Đã chuẩn bị `docker/subscription-catalog-proposed.sql` theo đúng ba gói đề xuất và các khóa catalog hiện được backend đọc (`MAX_TREES`, `MAX_MEMBERS`, `MAX_RETRO_RESTORATIONS`). Có thể chạy lại: chỉ tăng `subscriptions.version` khi thông tin gói thật sự đổi; thuộc tính quota được upsert theo `subscription_id/property_key`. Đơn/kỳ đã ghi không bị sửa vì quyền lợi được snapshot vào đơn.

Đây là SQL đề xuất, chưa áp vào DB nào. Không sửa `docker/seed.sql` nên gói `SANDBOX_30D` và dữ liệu demo vẫn như cũ. Gói miễn phí không phải row `subscriptions`: giới hạn nằm trong `subscription_settings`; script chỉ đọc chúng để đối chiếu và không tự hạ FREE từ 100/100.000 xuống 2/500. Các mức và tên gói vẫn cần chủ sản phẩm duyệt trước khi coi là giá niêm yết hoặc chạy lên môi trường thật.

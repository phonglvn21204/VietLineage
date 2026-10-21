# Subscription backend — VNPay sandbox

Backend hiện hỗ trợ chủ dòng họ ACTIVE mua gói cho đúng dòng họ mình sở hữu. Đơn, điều khoản tại lúc mua, receipt IPN và kỳ sử dụng được lưu riêng. Callback VNPay có chữ ký hợp lệ mới cấp quyền; frontend ReturnUrl chỉ dùng để chuyển người dùng về trang kiểm tra trạng thái đơn.

## Cấu hình thử nghiệm

Ứng dụng mặc định tắt checkout. Đặt các biến môi trường sau cho **sandbox** trước khi tạo đơn:

| Biến | Ý nghĩa |
|---|---|
| `APP_SUBSCRIPTION_VNPAY_SANDBOX_ENABLED=true` | Bật adapter sandbox |
| `APP_SUBSCRIPTION_VNPAY_TMN_CODE` | Merchant code sandbox 8 ký tự |
| `APP_SUBSCRIPTION_VNPAY_HASH_SECRET` | Secret sandbox, không ghi vào source hoặc log |
| `APP_SUBSCRIPTION_VNPAY_RETURN_URL` | URL HTTPS quay về frontend sau thanh toán |
| `APP_SUBSCRIPTION_FREE_MAX_TREES` | Hạn mức FREE; mặc định thử nghiệm `100` |
| `APP_SUBSCRIPTION_FREE_MAX_MEMBERS` | Hạn mức FREE; mặc định thử nghiệm `100000` |

Đăng ký IPN public HTTPS của backend với VNPay: `GET https://<host>/api/v1/subscriptions/payments/ipn`. Route này nhận query của VNPay, xác thực HMAC-SHA512 và mã merchant theo [VNPay Pay API 2.1.0](https://sandbox.vnpayment.vn/apis/docs/thanh-toan-pay/pay.html). Phản hồi JSON `{ "RspCode": "00", "Message": "Recorded" }` khi đã ghi nhận; callback trùng trả `02`; lỗi lưu tạm thời trả `99` để VNPay thử lại. Đừng dùng redirect từ ReturnUrl để đánh dấu đơn đã thanh toán.

`docker/seed.sql` thêm gói local `SANDBOX_30D`: 12.000 VND, 30 ngày, tối đa 200 cây và 200.000 hồ sơ. Đây chỉ là giá trị kiểm thử, không phải giá thương mại. Các môi trường khác phải tạo catalog với `sale_enabled=true` và hai property duy nhất `MAX_TREES`, `MAX_MEMBERS` trước khi mở checkout. Nếu chỉnh property trực tiếp trong DB, phải tăng `subscriptions.version` trong cùng transaction để client nhận xung đột catalog cũ. Không có API sửa bảng giá cho người dùng.

## API

Mọi route trừ IPN yêu cầu access token của user ACTIVE. Request tạo/hủy là JSON; server từ chối field lạ, nên client không thể gửi giá, thời hạn hay quyền lợi.

| Method | Route | Quyền / kết quả |
|---|---|---|
| GET | `/api/v1/subscriptions` | Danh sách gói đang bán, kèm `version`, giá và quyền lợi |
| GET | `/api/v1/subscriptions/{code}` | Chi tiết gói đang bán |
| POST | `/api/v1/clans/{clanId}/subscription-orders` | Owner; header `Idempotency-Key` dài 8–64 ký tự `[A-Za-z0-9_-]`, body `{ "planCode": "SANDBOX_30D", "planVersion": 0 }`; trả `orderCode`, `paymentUrl`, version và hạn checkout |
| GET | `/api/v1/me/subscription-orders?page=0&size=20` | Buyer xem lịch sử, tối đa 100/ trang |
| GET | `/api/v1/me/subscription-orders/{orderId}` | Buyer xem trạng thái và lấy lại checkout URL khi đơn còn PENDING |
| POST | `/api/v1/me/subscription-orders/{orderId}/cancel` | Buyer còn là owner; body `{ "version": 0 }`; chỉ hủy PENDING |
| GET | `/api/v1/clans/{clanId}/subscription` | Owner hoặc member ACTIVE xem gói hiệu lực |
| GET | `/api/v1/clans/{clanId}/subscription/usage` | Owner xem số cây, hồ sơ và hạn mức |
| GET | `/api/v1/subscriptions/payments/ipn` | Callback VNPay; không nhận JWT người mua làm bằng chứng |

Retry cùng Idempotency-Key và cùng nội dung trả lại cùng đơn; dùng lại key cho nội dung khác trả 409. Mỗi dòng họ có tối đa một đơn PENDING; đơn hết hạn checkout sau 15 phút. Gia hạn cùng gói bắt đầu khi kỳ cuối kết thúc; đổi gói trong kỳ hiện hành bị chặn. Đơn cũ chưa có `clan_id` được giữ nguyên nhưng không tự cấp quyền.

Kỳ dùng khoảng `[startsAt, endsAt)`. Khi không có kỳ trả phí hiệu lực, clan dùng hạn mức FREE. Quota được kiểm dưới khóa clan trong transaction tạo cây/hồ sơ. Cây/hồ sơ đang lưu đều được đếm, kể cả bản ghi đã archive/merge; vượt hạn mức chỉ chặn lần tạo mới, không xóa dữ liệu cũ. VNPay cho phép `vnp_PayDate` vắng mặt; khi đó callback thành công chỉ được cấp quyền nếu đến trước hạn checkout, còn callback đến muộn chuyển sang review. Callback có chữ ký nhưng lệch tiền, đến sau hủy hoặc bất thường được ghi `PAYMENT_REVIEW` và không cấp quyền tự động. Cần quy trình đối soát thủ công trước khi xử lý tiền thật.

## Migration và kiểm chứng

Legacy dùng `V12__subscription_foundation.sql`; fresh dùng `V9__subscription_foundation.sql` với cùng nội dung. Migration giữ nguyên đơn legacy và thêm unique/check/FK cho luồng mới. Trước rollout lên DB đã có dữ liệu, kiểm tra property trùng `(subscription_id, property_key)` và backup/khả năng restore. Không chỉnh sửa migration đã chạy.

Các bài test tự động dùng chữ ký VNPay sandbox giả lập để kiểm luồng. Cần thêm kiểm tra trên PostgreSQL 16 cho cả legacy/fresh, đua đồng thời nhiều connection, và giao dịch thật trong môi trường sandbox với TMN code/secret do chủ dự án cung cấp. Chưa mở thanh toán production hoặc refund tự động.

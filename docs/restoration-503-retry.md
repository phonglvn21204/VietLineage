# Phục hồi ảnh: thử lại khi dịch vụ AI trả HTTP 503

- Áp dụng cho lỗi `PROVIDER_HTTP_503` do adapter nhận được phản hồi HTTP 503.
- Sau lần gửi đầu, tối đa 3 lần thử lại. Lịch chờ tối thiểu 2, 5, 10 giây, cộng 0–1 giây ngẫu nhiên. Worker lấy việc theo chu kỳ nên thời điểm chạy thực tế có thể muộn hơn.
- Thử lại trên cùng yêu cầu và cùng cấu hình provider/model đã lưu. Trạng thái trở về `PENDING`, quota vẫn là `RESERVED`; không tạo yêu cầu hoặc giữ thêm lượt.
- Lịch chờ nằm trong `nextAttemptAt`. Số lần thử lại lấy từ transition `PROVIDER_503_RETRY` bất biến, đọc/ghi dưới khóa dòng họ và yêu cầu. Khởi động lại BE không làm mới ngân sách thử lại.
- `attemptCount` tiếp tục là ngân sách chuẩn bị ảnh 0–3 của mỗi lượt gửi. Sau phản hồi 503 rõ ràng, ngân sách chuẩn bị được đặt lại; ngân sách thử lại provider được giới hạn riêng bằng lịch sử transition. Không cần migration.
- Hết 3 lần thử lại mà vẫn nhận 503: `FAILED / RELEASED`, mã `PROVIDER_503_RETRIES_EXHAUSTED`. API thử lại thủ công hiện có có thể tạo yêu cầu mới từ ảnh gốc đã xác minh.
- Người dùng có thể hủy lúc đang chờ thử lại, hoàn lượt qua luồng hủy hiện có. Worker kiểm lại quyền và trạng thái trước mỗi lần gửi.
- Yêu cầu cũ `UNKNOWN / RESERVED` với mã chính xác `PROVIDER_HTTP_503`, chưa có checksum/kết quả, được worker đưa lại vào hàng chờ theo cùng ngân sách. Chờ ít nhất 180 giây từ lần gửi cũ và lịch đối chiếu hiện có. Không dựa riêng vào tuổi yêu cầu để hoàn lượt.
- Timeout, mất kết nối, 500/504 và lỗi lưu ảnh không được tự động coi là 503. Giữ cơ chế đối chiếu kết quả hiện có để tránh gửi lại một tác vụ chưa rõ kết quả.

## Vận hành

Deploy BE với `RESTORATION_WORKER_ENABLED=true`; không cần đổi model hoặc API key cho bản sửa này. Sau deploy, theo dõi log `Restoration 503 retry queued` và `Restoration failed and quota released`. Không log khóa, ảnh hoặc nội dung phản hồi provider.

Giới hạn hiện có vẫn là tối đa 2 tác vụ trong một process và 1 tác vụ đang xử lý cho mỗi dòng họ. Bản sửa này không thêm circuit breaker hoặc giới hạn chung giữa tất cả instance. Retry giúp xử lý lỗi tạm thời, không bảo đảm nhà cung cấp AI không trả 503.

Quota VietLineage được hoàn là lượt nội bộ, không phải hoàn tiền thanh toán của Google. Chưa xác minh xử lý yêu cầu production cụ thể nếu chưa deploy và đọc trạng thái sau deploy.

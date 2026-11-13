# Hủy gói và chuyển chủ dòng họ — 12/11/2026

## Nghiệp vụ đã triển khai

- Quyền hủy thuộc **chủ dòng họ hiện tại**, không phụ thuộc người tạo đơn. Chủ cũ không còn quyền hủy sau chuyển giao, dù vẫn là thành viên hoặc mang role CLAN_ADMINISTRATOR.
- Đơn PENDING còn hạn được hủy ngay, kiểm tra version. Đơn PAID giữ nguyên trạng thái thanh toán.
- Hủy gói trả phí ghi nhận `cancellationRequestedAt` trên kỳ trả phí cuối cùng; không sửa ngày bắt đầu, ngày kết thúc hoặc snapshot quota của bất kỳ kỳ đã mua nào.
- Nếu có nhiều kỳ đã trả trước, giữ toàn bộ thời gian đến `paidThrough` (ngày kết thúc kỳ cuối). Quota từng kỳ vẫn dùng theo snapshot của chính kỳ đó, kể cả quota phục chế ảnh.
- Đơn gia hạn chưa trả tiền đang chờ được hủy trong cùng transaction. IPN thành công đến sau hủy vẫn đi vào quy trình PAYMENT REVIEW hiện có, không tự cộng kỳ.
- Hết thời hạn đã trả tiền, cơ chế entitlement hiện tại tự trả FREE khi đọc; không xóa cây, hồ sơ hoặc lịch sử giao dịch. Không cần job cắt quyền riêng.
- Hệ thống hiện thanh toán từng lần, **không tự động thu tiền gia hạn**. Hủy không hoàn tiền. Nếu chủ hiện tại chủ động mua thêm và thanh toán thành công, kỳ mới nối tiếp kỳ cuối; trạng thái hẹn hủy của lần trước không áp lên kỳ mua mới.
- Gửi lại cùng yêu cầu không tạo thêm audit hủy. Nếu một kỳ mới đã được thanh toán sau lúc mở hộp xác nhận, yêu cầu cũ nhận 409 để người dùng xem lại thời hạn.
- Chuyển chủ và ghi subscription đều khóa hàng clan; quyền chủ được kiểm tra sau khi đọc lại dữ liệu dưới khóa.

## API

| API | Quyền / payload |
| --- | --- |
| `POST /api/v1/clans/{clanId}/subscription/cancel` | Chủ hiện tại; `{"periodId": lastPeriodId}` |
| `POST /api/v1/clans/{clanId}/subscription-orders/{orderId}/cancel` | Chủ hiện tại; `{"version": order.version}` |
| `GET /api/v1/clans/{clanId}/subscription-orders/{orderId}` | Chủ hiện tại hoặc thành viên ACTIVE; đơn phải thuộc clan |
| `POST /api/v1/me/subscription-orders/{orderId}/cancel` | Đường dẫn cũ giữ tương thích, cũng kiểm chủ hiện tại thay vì buyer |

Response subscription thêm `lastPeriodId`, `paidThrough`, `cancellationRequestedAt`. FREE trả null cho ba trường này. `startsAt`/`endsAt` tiếp tục là kỳ đang dùng, không phải tổng các kỳ trả trước.

Audit: `SUBSCRIPTION_CANCEL_AT_PERIOD_END`, entity `CLAN_SUBSCRIPTION_PERIOD`, actor là chủ thao tác; metadata chỉ gồm clanId và effectiveAtEpochMilli. Lỗi ghi audit rollback toàn bộ giao dịch.

## Giao diện

- Nút “Hủy gói khi hết hạn”, hộp xác nhận nêu ngày còn sử dụng, các kỳ trả trước, đơn chờ bị hủy và không hoàn tiền.
- Giữ gói/quota đang dùng sau hủy, hiện “Đã hẹn hủy khi hết hạn”.
- Lịch sử hiển thị 20 đơn gần nhất của dòng họ, gồm đơn của chủ cũ. Tiếp tục thanh toán/hủy đơn dùng API theo clan.
- Kết quả quay về từ VNPay tìm cả lịch sử clan và lịch sử cá nhân, để chủ mới xem được kết quả đơn của chủ trước.

## Schema và kiểm tra

- Thêm migration mới legacy `V20__subscription_period_cancellation.sql`, fresh-upgrade `V15__subscription_period_cancellation.sql`, cùng nội dung; guard fresh target 15. Không sửa migration đã có.
- Backend: `mvn clean install` JDK21, UTC, halt-on-DDL-error, loại nhóm `postgres-concurrency`: **2468/2468 PASS**, 0 failure/error/skip. Gồm 5 ca subscription mới và 2 case guard fresh bổ sung.
- Ca subscription bao phủ chuyển chủ trước/sau hủy, bảo toàn kỳ/quota phục chế, nhiều kỳ trả trước, hủy đơn gia hạn chờ, trả FREE sau hết hạn, ACL, stale period/version, sai clan, input sai, rollback audit và retry không nhân đôi.
- Chưa áp migration lên DB đang dùng; chưa chạy native PostgreSQL concurrency hoặc VNPay thật. Các callback trong test được ký bằng khóa giả chỉ dành cho fixture.

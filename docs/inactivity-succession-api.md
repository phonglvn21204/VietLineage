# Kế nhiệm khi chủ dòng họ không hoạt động

Owner chọn một `transferDays` tại **Kế nhiệm dòng họ → Chuyển quyền khi chủ dòng họ không hoạt động**. Giá trị là số ngày nguyên từ 8 đến 36.500, một ngày đủ 24 giờ. BE lưu nội bộ `inactiveDays = transferDays - 7` và `graceDays = 7`. Cơ chế chỉ bật sau khi người nhận chấp thuận.

## Quy trình

1. Owner gửi `candidateUserId`, `transferDays` và `expectedVersion` trong một PUT. BE lưu bản chỉ định toàn dòng họ cùng thời hạn trong một transaction, trạng thái `PENDING`.
2. Người nhận mở hộp thư, đọc người gửi và thời hạn chuyển quyền.
3. Người nhận đồng ý một lần qua `/consent`; BE đồng thời xác nhận chỉ định và cấu hình tự động. Trạng thái thành `ACTIVE`, bắt đầu tính từ thời điểm đồng ý.
4. Trước mốc chuyển quyền 7 ngày, worker ghi cảnh báo cho hai bên vào hộp thư, xếp email cho chủ họ sau commit và chuyển sang `WAITING`. Thời gian chờ được tính từ khi cảnh báo được ghi nhận.
5. Đủ thời gian chờ, nếu owner chưa trở lại và mọi điều kiện vẫn hợp lệ, worker chuyển quyền qua `ClanOwnershipWriter`, tăng phiên bản sở hữu, thu hồi chỉ định cũ và ghi audit. Trạng thái thành `COMPLETED`.

Ví dụ chọn 30 ngày: sau ít nhất 23 ngày không hoạt động, hệ thống cảnh báo qua ứng dụng và email; sau ít nhất 7 ngày kể từ cảnh báo mới có thể chuyển quyền. Worker kiểm tra định kỳ nên thời điểm thực tế có thể muộn hơn mốc đủ hạn. Sau thời gian hệ thống ngừng chạy, không bỏ qua giai đoạn cảnh báo/chờ.

Owner trở lại trước khi giao dịch chuyển quyền thực hiện sẽ đặt lại mốc hoạt động và hủy thời gian chờ. Owner cũng có nút **Tôi vẫn đang quản lý** và **Tắt chuyển giao tự động**. Người nhận có thể từ chối/rút đồng ý. Đổi người nhận hoặc thời hạn phải xin đồng ý lại; không tự tái sử dụng sự đồng ý cũ.

Luồng hồ sơ kế nhiệm dự phòng do hội đồng xét và thời hạn phản đối 14 ngày hiện có vẫn giữ nguyên. Tính năng này chỉ áp dụng quyền chủ toàn dòng họ, không tự giao chức danh trưởng chi.

## Hoạt động được ghi nhận

- Đăng nhập thành công bằng mật khẩu, Google hoặc xác nhận liên kết Google.
- FE gửi `POST /api/v1/users/me/activity` khi có tương tác bàn phím/con trỏ thật trên trang đang hiển thị, tối đa một lần thành công mỗi 30 giây. Khi lỗi, thử lại bằng tương tác tiếp theo sau ít nhất 5 giây và hiển thị lỗi ghi nhận.
- Nút check-in của owner.

BE tự lấy người dùng từ phiên xác thực và thời gian máy chủ; không nhận user ID hay timestamp do FE khai. Hoạt động thuộc **tài khoản**, nên thao tác trong dòng họ khác cũng duy trì hoạt động. Refresh token, polling, focus đơn thuần, tải lại dữ liệu nền và để tab mở không cập nhật mốc. Ghi nhận hoạt động không chứng minh sự hiện diện liên tục; các client khác muốn có cùng hành vi cần dùng endpoint tương tác này.

User row được khóa khi ghi nhận; worker khóa clan rồi các user theo ID và membership của người nhận. Mỗi clan được đánh giá trong một transaction. Nhiều worker cùng chạy không chuyển quyền hai lần. Nếu hoạt động và chuyển quyền xảy ra đồng thời, thứ tự lấy khóa quyết định giao dịch nào được xử lý trước.

Chỉ định bị thay đổi/thu hồi hoặc ownership version thay đổi làm cấu hình `INVALIDATED`. Tài khoản không ACTIVE, người nhận chưa xác minh email hoặc không còn là thành viên ACTIVE làm cấu hình `BLOCKED`. Các trạng thái này không tự bật lại khi điều kiện khôi phục; owner phải cấu hình và xin đồng ý lại.

## API

Tiền tố `/api/v1/clans/{clanId}/inactivity-succession`.

| Method | Đường dẫn | Payload / quyền |
| --- | --- | --- |
| GET | tiền tố | Owner hoặc người tham gia còn quyền xem |
| PUT | tiền tố | Owner; `{ "expectedVersion": 0, "candidateUserId": 22, "transferDays": 30 }` |
| POST | `/consent` | Người nhận; `{ "expectedVersion": 2, "accept": true }`; false để rút/từ chối |
| POST | `/check-in` | Owner; không cần body |
| DELETE | `?expectedVersion=3` | Owner; tắt cấu hình |

Response trong envelope `data`: `clanId`, `version`, `ownerId`, `candidateId`, `canManage`, `inactiveDays`, `graceDays`, `status`, `lastActivityAt`, `warningAt`, `transferAfter`, `acceptedAt`. FE cộng `inactiveDays + graceDays` để hiển thị mốc tổng. Payload cũ chỉ có `inactiveDays` và `graceDays` vẫn được chấp nhận để không làm hỏng client cũ; hai kiểu payload không được trộn. Cấu hình cũ giữ thời hạn đã đồng ý cho đến khi owner gửi đề nghị mới. Timestamp ISO UTC. `NONE` và version 0 khi chưa cấu hình.

Validation input trả 400; quyền truy cập trả 403. Conflict 409 gồm `VERSION_CONFLICT`, `INACTIVITY_ACCEPTED_PLAN_REQUIRED`, `INACTIVITY_CANDIDATE_UNAVAILABLE`, `INACTIVITY_PLAN_CHANGED`, `INACTIVITY_NOT_ENABLED`, `INACTIVITY_ALREADY_ACCEPTED`. FE diễn giải nguyên nhân, tải trạng thái mới và không tự gửi lại lệnh chuyển trạng thái.

## Worker và migration

Worker là Spring `@Scheduled` trong tiến trình BE, không cần cron của hệ điều hành:

| Cấu hình | Mặc định |
| --- | --- |
| `app.inactivity-succession.enabled` | `true` |
| `app.inactivity-succession.delay-ms` | `3600000` — nghỉ một giờ sau mỗi lượt |
| `app.inactivity-succession.initial-delay-ms` | `30000` |

Worker quét keyset từng 100 clan đang PENDING/ACTIVE/WAITING, xử lý riêng từng clan; một lỗi không chặn các clan tiếp theo. Email cảnh báo dùng Resend qua hàng đợi sau commit đang ở bộ nhớ tiến trình. Nếu tiến trình dừng đột ngột hoặc nhà cung cấp từ chối sau commit, email có thể không đến; thông báo trong ứng dụng vẫn được lưu. BE phải chạy thì worker mới xử lý.

Migration thêm `users.last_interactive_at` và `clan_inactivity_succession`. Canonical/committee/local thêm V52; fresh-upgrades V48; local-donation-fresh-upgrades V49. Đã tăng target tương ứng. Không sửa migration đã áp dụng. Triển khai migration và BE trước FE. Chưa triển khai lên website vận hành.

## Kiểm chứng

`InactivitySuccessionIntegrationTest` kiểm tra ngưỡng thời gian, consent, hủy chờ khi hoạt động, thay đổi chỉ định, thành viên mất điều kiện, downtime và hai worker cạnh tranh. `InactivitySuccessionHttpTest` kiểm tra HTTP trên H2 riêng và đăng nhập so với refresh; bật `-Dinactivity.browser=true -Dinactivity.fe-root=<frontend>` để chạy Chrome thật với script `tests/support/inactivity-live.mjs`.

`InactivitySuccessionPostgresTest` là kiểm tra opt-in (`-Dinactivity.postgres=true`) trên DB thử nghiệm loopback riêng đã áp SQL, Hibernate validate. Đã chạy 10/10 trên PostgreSQL 17 và áp SQL thành công cả năm lineage trên các DB riêng, trước bản bổ sung quyền đọc trạng thái NONE cho người vừa được chỉ định. Bản bổ sung này đã được kiểm tra trong lượt H2 cuối 203/203, gồm Chrome thật. Đây không phải xác nhận PostgreSQL 16 hay diễn tập lịch sử/checksum Flyway của DB đang vận hành. Kết quả các gate cuối phiên được ghi trong `memory.md` và FE `AI_HANDOFF.md`.

## Cập nhật 20/12/2026

PUT có `candidateUserId` thay thế chỉ định toàn dòng họ (một người nhận, bỏ backup cũ), tăng revision và vô hiệu hóa hồ sơ khôi phục quyền chủ đang mở. Sai người nhận, sai version hoặc mất điều kiện rollback toàn giao dịch. Client cũ thiếu candidateUserId vẫn dùng chỉ định chính đã chấp nhận như trước. Không có migration mới. Triển khai BE trước FE; FE mới luôn gửi người nhận.

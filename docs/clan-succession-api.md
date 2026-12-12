# BE chuyển giao quyền dự phòng

Ngày: 2026-12-09. Chỉ BE; không thay đổi UI. Base: `/api/v1/clans/{clanId}/succession`.

## Chính sách

- Hai người xác nhận độc lập và thời hạn phản đối **14 × 24 giờ**, tính bằng UTC từ lúc đủ hai xác nhận hợp lệ và ứng viên đã tiếp nhận hồ sơ. Áp dụng cả hồ sơ có chỉ định và khôi phục không có chỉ định.
- Hội đồng là các tài khoản của bổ nhiệm đang hiệu lực trong nhiệm kỳ `CURRENT` của dòng họ, tính ngày theo `Asia/Ho_Chi_Minh`. Tài khoản phải ACTIVE, email đã xác minh, membership ACTIVE và có liên kết tài khoản CONFIRMED tới hồ sơ gia phả còn hiệu lực, chưa ghi mất. Chức danh trong hội đồng không tự cấp quyền hệ thống.
- Người đề nghị, ứng viên và người đang giữ quyền/chức danh không được xác nhận hoặc giải quyết tranh chấp trên chính hồ sơ đó, dù thuộc hội đồng. Mỗi tài khoản chỉ được tính một phiếu mới nhất cho một revision. `PLATFORM_ADMIN` không có đường xét duyệt đặc biệt.
- Chưa có đủ hội đồng vẫn tiếp nhận hồ sơ, nhưng không mở thời gian phản đối và không chuyển giao. Cần hoàn thiện hội đồng bằng quy trình quản trị đã có; BE không tự tạo người xét duyệt.
- `DEATH`, `INCAPACITY`, `UNREACHABLE`, `OTHER` là lý do khai báo. Ghi ngày mất hoặc không đăng nhập không tự tạo phiếu, tự kích hoạt hay tự chuyển quyền.
- Ứng viên phải là tài khoản ACTIVE, email đã xác minh và thành viên ACTIVE của cùng dòng họ. Chỉ ứng viên thực hiện bước cuối sau khi hết thời gian phản đối; không có job chuyển tự động.
- Với người dự phòng, hai người xét duyệt phải xác minh thêm lý do kích hoạt dự phòng (`backupVerified=true`). BE ghi nhận xác minh của con người, không suy đoán khả năng tiếp nhận của người kế nhiệm chính.

## Phạm vi

Không có `branchId`: chuyển chủ hệ thống. `owner_id` và role được cập nhật cùng giao dịch; chủ mới là tài khoản duy nhất giữ `CLAN_ADMINISTRATOR`, chủ cũ về `CLAN_MEMBER`. Role manager khác được giữ. Mọi hồ sơ đang mở của dòng họ bị vô hiệu khi chủ thay đổi, trừ hồ sơ đang hoàn tất. Chỉ định chủ cũ bị thu hồi.

Có `branchId`: chuyển `headUserId` của chi ACTIVE thuộc dòng họ. Chỉ chuyển chức danh, tăng `leadershipVersion`, giữ owner, role và membership. Chuyển chức danh tắt `managementEnabled`. Chủ dòng họ có thể cấp lại quyền quản lý cho người mới theo [API trưởng chi](family-branches-fe-api.md). Chủ dòng họ thiết lập chức danh ban đầu qua API bổ nhiệm bên dưới. Sau đó chủ dòng họ hoặc người đang giữ chức danh có thể cấu hình người kế nhiệm cho chi.

Chỉ định và hồ sơ gắn với phiên bản quyền hiện hành. Epoch tăng khi owner/head thay đổi, kể cả đổi sang người khác rồi đổi về. Tất cả thao tác ghi được tuần tự hóa bằng khóa dòng họ; bước cuối khóa và đọc lại tài khoản, membership và liên kết xác nhận của hội đồng. Thay đổi hội đồng hoặc quyền làm phiếu cũ không còn được tính. Cần xác nhận lại và bắt đầu đủ 14 ngày mới.

## Luồng

**Có chỉ định:** chủ/người giữ chức danh cấu hình → người chính/dự phòng tự chấp nhận chỉ định → thành viên mở hồ sơ dẫn chiếu `planId` → nộp minh chứng → ứng viên tiếp nhận revision hồ sơ → hai người hội đồng xác minh → thông báo tới thành viên và chờ 14 ngày → ứng viên thực hiện → kiểm tra lại toàn bộ quyền/phiếu/phiên bản rồi chuyển.

**Chưa có chỉ định được tiếp nhận và còn hiệu lực:** thành viên mở hồ sơ khôi phục, nêu ứng viên và lý do → cùng các bước minh chứng, tiếp nhận, xác nhận, phản đối, thực hiện trên. Không được bỏ qua chỉ định hợp lệ bằng cách bỏ `planId`.

Trạng thái: `UNDER_REVIEW`, `OBJECTION_WINDOW`, `DISPUTED`, `REJECTED`, `COMPLETED`, `CANCELLED`, `INVALIDATED`. Mỗi dòng họ/phạm vi chỉ có một hồ sơ trong ba trạng thái đang mở đầu tiên.

- Một phiếu REJECT đưa hồ sơ vào DISPUTED; hai phiếu REJECT độc lập kết thúc ở REJECTED.
- Thành viên ACTIVE và email đã xác minh có thể phản đối trước khi hết hạn. Phản đối dừng chuyển giao ngay.
- Một người hội đồng độc lập giải quyết tranh chấp bằng lý do có nhật ký. Hồ sơ trở về UNDER_REVIEW với revision mới, cần ứng viên tiếp nhận, hai phiếu mới và đủ 14 ngày mới.
- Đổi nội dung/minh chứng tăng revision, xóa tiếp nhận và mốc chờ, làm phiếu revision cũ không còn được tính. Nếu đang tranh chấp thì vẫn giữ DISPUTED.
- Đổi chỉ định hoặc phản hồi chỉ định làm các hồ sơ cùng phạm vi đang mở thành INVALIDATED. Không tự gắn lại xác nhận vào kế hoạch mới.
- Người đề nghị, ứng viên, người giữ chức danh hoặc chủ dòng họ hiện tại có thể hủy hồ sơ chưa hoàn tất. Các quyết định có audit theo ID/phiên bản, không ghi lý do riêng tư hay đường dẫn file vào audit.

## Hợp đồng API

Mọi API cần Bearer JWT và quyền dòng họ được đọc lại ở BE. JSON dùng `ApiResponse`, danh sách dùng `PageResponse`. Input từ chối field ngoài allowlist, ID dạng chuỗi và boolean bị ép kiểu. Các lệnh trên tài nguyên đã có cần `expectedVersion` lấy từ response mới nhất; xung đột trả 409. Bản ghi designation mới bắt đầu với `expectedVersion: 0`.

| Method/path | Body / tác dụng |
| --- | --- |
| GET `/designation?branchId=...` | Chủ, người giữ chức danh, người được chỉ định và hội đồng được đọc |
| PUT `/designation` | `{expectedVersion, branchId?, primaryUserId, backupUserId?}`; cấu hình/thay chỉ định, reset tiếp nhận |
| POST `/designation/accept` | `{expectedVersion, branchId?, choice:"PRIMARY"\|"BACKUP", accept:true\|false}`; chỉ đúng người được chỉ định tự phản hồi |
| POST `/requests` | `{branchId?, candidateUserId, planId?, triggerType, description}`; 201 |
| GET `/requests?page=0&size=20` | `size` từ 1 đến 100; thành viên đọc thông tin tiến độ đã che nội dung riêng tư |
| GET `/requests/{id}` | Tiến độ, revision, version, số phiếu hiện hợp lệ, hạn phản đối |
| PATCH `/requests/{id}` | `{expectedVersion, triggerType, description}`; người đề nghị hoặc ứng viên sửa |
| POST `/requests/{id}/accept` | `{expectedVersion}`; ứng viên tiếp nhận revision hiện tại |
| POST `/requests/{id}/confirm` | `{expectedVersion, decision:"CONFIRM"\|"REJECT", evidenceVerified?, backupVerified?, reason?}`; CONFIRM cần xác minh minh chứng, REJECT cần lý do |
| POST `/requests/{id}/object` | `{expectedVersion, reason}`; phản đối |
| POST `/requests/{id}/resolve` | `{expectedVersion, reason}`; hội đồng độc lập giải quyết, bắt đầu review lại |
| POST `/requests/{id}/cancel` | `{expectedVersion, reason}` |
| POST `/requests/{id}/execute` | `{expectedVersion}`; đúng ứng viên, đã hết hạn và vẫn đủ điều kiện. Gửi lại khi đã COMPLETED trả biên nhận cũ, không chuyển lần hai |
| PUT `/branch-heads/{branchId}` | `{expectedVersion, candidateUserId}`; chỉ chủ dòng họ bổ nhiệm. `expectedVersion` ở đây là **leadershipVersion** của chi |
| GET `/notifications?page=0&size=20` | Inbox kế nhiệm của chính người gọi |
| POST `/notifications/{noticeId}/read` | 204; chỉ người nhận được đánh dấu đã đọc |

Các số cố định `requiredConfirmations=2`, `objectionDays=14` có trong response. `authorityCurrent=false` báo owner/chức danh/chỉ định nguồn đã thay đổi; không phải quyền tiếp tục thực hiện. Khi COMPLETED, luôn dùng trạng thái/biên nhận làm kết quả, vì quyền nguồn đã kết thúc.

### Minh chứng riêng tư

Người tham gia hồ sơ và hội đồng được tải lên minh chứng JPEG, PNG hoặc PDF, 1 byte–10 MiB. Thành viên khác có thể gửi phản đối bằng lý do; nội dung riêng tư và file không xuất hiện trong bản tiến độ của họ. Người tải lên, các bên tham gia và hội đồng hiện tại được tải file theo quyền đang có. Người ngoài dòng họ không có quyền truy cập.

| Method/path dưới `/requests/{id}` | Body / response |
| --- | --- |
| POST `/evidence/uploads` | `{expectedVersion, contentType, sizeBytes}` → 201 `{evidenceId, file:{url,httpMethod,expiresAt,requiredHeaders}}` |
| PUT lên `file.url` | Dùng đủ `requiredHeaders`; URL 5 phút, upload vào pending của riêng hồ sơ |
| POST `/evidence/{evidenceId}/finalize` | `{expectedVersion}`; chỉ người tải lên, ticket chưa quá 10 phút và revision không đổi; trả hồ sơ mới |
| GET `/evidence/{evidenceId}/download` | URL GET 60 giây, attachment; không trả khóa object trong DTO |

Tối đa 10 minh chứng READY/ticket đang hiệu lực trong một hồ sơ. Ticket hết hạn hoặc thuộc revision cũ không chiếm suất pending mới. Finalize cần đọc metadata đúng size/MIME rồi copy với điều kiện ETag sang khóa sealed mới. URL upload cũ không ghi đè được file đã ghi nhận. Storage I/O chạy ngoài transaction; sau I/O phải khóa lại và kiểm tra quyền, trạng thái, version, revision. Finalize đã READY được gửi lại an toàn.

Dùng cấu hình kho riêng tư hiện có: `app.storage.s3.private-bucket`, `private-bucket-confirmed`, credential hiện có; bucket phải khác bucket public. Thiếu cấu hình trả 503, không dùng bucket public thay thế. Cần lifecycle của kho cho pending và object không được gắn vào hồ sơ sau giao dịch thất bại. URL đã cấp tồn tại tối đa thời hạn ký; quyền API được kiểm tra lại cho mỗi lần xin URL. Kiểm tra size/MIME không thay thế quét nội dung file.

Thông báo hiện tại là **in-app**, ghi cùng transaction qua Notification/Delivery và inbox kế nhiệm. Khi mở thời gian phản đối hoặc có tranh chấp/hoàn tất, thông báo tới thành viên ACTIVE; các bước khác thông báo cho bên tham gia/hội đồng. Không gửi email/SMS và không chờ từng thành viên đọc thông báo mới tính hạn. Response kế nhiệm và URL có `Cache-Control: no-store`, `Referrer-Policy: no-referrer`.

## Migration và triển khai

| Lịch sử DB | Migration kế nhiệm | Đích mới |
| --- | --- | --- |
| canonical, committee-local, local-donation | `V45__clan_succession.sql` | 45 |
| fresh-upgrades | `V41__clan_succession.sql` | 41 |
| local-donation-fresh-upgrades | `V42__clan_succession.sql` | 42 |

Năm file có cùng payload. Không thay migration đã áp, không dùng repair/baseline để đổi lịch sử. Migration bổ sung bảng kế nhiệm, owner/head epochs và head của chi; chủ hiện tại, gói dịch vụ, thu chi và chứng từ được giữ. Chỉ định và hồ sơ bắt đầu rỗng. Database chưa có owner không tự được nhận chủ qua luồng này; cần quy trình khôi phục dữ liệu lịch sử riêng.

Chưa áp migration lên DB đang dùng. Khi triển khai cần chọn đúng lịch sử và kiểm tra `SPRING_FLYWAY_TARGET` đang ghim, backup theo quy trình vận hành, chạy migration trước bản BE mới. Không sửa `.env` hay dữ liệu thật trong lượt này.

## Xác minh

- Maven `clean install` JDK21, H2: **269/269 PASS**, gồm 23 ca kế nhiệm, hồi quy hội đồng, liên kết tài khoản, quyền dòng họ, Heritage/Branch, lưu trữ riêng tư và cấu hình lịch sử migration.
- Maven `clean install` PostgreSQL16.15 tạm: **57/57 PASS**, gồm 23 ca kế nhiệm, 4 ca chuyển chủ, 20 API Heritage/Branch và 10 ca migration native. Hibernate `validate`; cả 5 lịch sử được nâng cấp, giữ nguyên dòng Flyway đã áp; guard fresh đọc lịch sử thật cho cả hai nhánh fresh.
- Hai yêu cầu thực hiện đồng thời chỉ chuyển một lần; bản gửi lặp trả cùng biên nhận. Có kiểm tra mốc đúng 14 ngày, hồ sơ bị sửa khi đang copy minh chứng, phản đối và khởi động lại xác nhận, thay quyền/hội đồng, người kế nhiệm chính/dự phòng và chuyển chức danh chi không đổi role.
- Năm migration kế nhiệm cùng SHA256; không thay SQL đã tracked. `git diff --check` đạt. Container PostgreSQL tạm đã dừng và tự xóa; không áp DB đang dùng.

Logs: `target/succession-final-h2.log`, `target/succession-pg16.log`. Chưa chạy toàn bộ Maven suite hoặc storage S3 thật; unit storage ký offline và mock thao tác S3. Ca đọc đơn gói dịch vụ cũ trong `ClanOwnershipTransferIntegrationTest` được chạy trên H2; khi thử native, fixture thiếu snapshot bắt buộc của `ck_subscription_orders_modern`, nên bộ native chuyển chủ chỉ chọn bốn ca `transferOwnership*`. Không sửa fixture/logic gói dịch vụ ngoài phạm vi và không tuyên bố ca đó đạt trên PostgreSQL.

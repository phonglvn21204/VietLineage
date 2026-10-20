# DONATION-01A - Nghiệp vụ và hợp đồng API đóng góp

Ngày: 11/10/2026. Source đối chiếu: `dc59abeea929bc4a958d7f6337552a738d505c6c`.

**01A chỉ là contract cho implementation.** Các route, field, model và constraint Donation mới bên dưới chưa được triển khai hoặc kiểm thử. Không thay Java, ERD, V1, configuration, database hoặc quyền hiện tại. Ma trận nghiệm thu: [acceptance cases](donation-01a-acceptance-tests.md). Kết quả baseline và giới hạn: [báo cáo 01A](donation-01a-implementation-report.md).

## 1. Bằng chứng source và quyết định đã chốt

| Nguồn đã đọc | Hiện trạng | Hệ quả |
|---|---|---|
| `module/donation/entity/Donation.java` | donor/clan bắt buộc, Event tùy chọn, amount/currency/message/status/donatedAt; chưa có version hay service/API | Tái sử dụng Donation, không coi entity hiện tại là hệ thống thanh toán |
| `module/donation/enums/DonationStatus.java` | PENDING, SUCCESS, FAILED, REFUNDED | Không đổi enum trong 01A; hoàn một phần cần read model và lịch sử riêng |
| `V1__baseline.sql`, bảng donations | numeric(38,2), enum CHECK và FK; thiếu kiểm số tiền dương, audit đối soát/idempotency | Java precheck không thay constraint DB; phải thiết kế schema ở 01B |
| `module/clan/service/ClanAuthorization.java` | Nguồn quyền là persisted clan.owner_id | Không cấp quyền từ role label hoặc người đứng tên tài khoản nhận |
| `module/event/service/impl/EventServiceImpl.java` | Chặn xóa Event có Donation, kể cả FAILED | Giữ ledger/reference, không cascade xóa tiền/chứng từ |
| `module/storage/service/StorageService.java` | Có private PUT/seal/GET primitives | Tái sử dụng hạ tầng, không dùng public uploader hoặc Event media endpoints cho chứng từ |
| `module/notification/service/impl/EventNotificationServiceImpl.java` | Inbox hiện lấy từ Event reminder jobs | Insert một Notification chung không làm Donation xuất hiện trong inbox hiện tại |
| `module/familytree/service/impl/ChangeProposalServiceImpl.java` | Member ACTIVE gửi proposal; persisted owner review | Quyền gia phả độc lập Donation; không mua quyền bằng đóng góp |

Người dùng đã chốt trực tiếp ngày 11/10:

- Tiền chuyển trực tiếp vào tài khoản nhận được dòng họ chỉ định; VietLineage không giữ/chuyển tiền.
- Owner quản lý và đối soát trong MVP; người nhận tiền có thể khác owner nhưng không tự được cấp quyền hệ thống.
- Hỗ trợ ghi nhận **hoàn toàn bộ và hoàn một phần**, lưu từng giao dịch hoàn.
- Chiến dịch hủy: dừng nhận mới, đề nghị hoàn; chỉ chuyển mục đích khi người đóng góp đồng ý rõ ràng.
- Owner được tự đối soát khoản của mình; server ghi `selfReviewed=true`, không gọi là kiểm chứng độc lập.

Các giới hạn kỹ thuật API dưới đây là contract MVP, không phải hạn mức ngân hàng hoặc quy tắc chung của mọi dòng họ. Chính sách vận hành/retention phải có người phụ trách nghiệm thu trước nhận tiền thật.

## 2. Phạm vi và dòng tiền

```text
Người đóng góp -> ứng dụng/ngân hàng của người gửi -> tài khoản nhận chỉ định
                                                       |
                                             Người phụ trách quỹ quản lý

VietLineage: hướng dẫn -> ghi nhận khai báo -> đối soát thủ công -> lịch sử
```

- Chỉ VND và chuyển khoản ngân hàng trong MVP. Không tiền mặt, ngoại tệ, custody, ví, payment gateway, phí nền tảng, lệnh rút tiền hoặc tự hoàn tiền.
- User có tài khoản ACTIVE và owner hoặc membership ACTIVE mới tạo đóng góp. Không guest/anonymous payer; ẩn danh với thành viên khác không có nghĩa mất danh tính trong ledger.
- Người nhận tiền là chủ tài khoản thực tế; nếu đứng tên cá nhân phải hiển thị rõ, không tự mô tả là tài khoản pháp nhân của dòng họ. Chủ tài khoản nhận không nhất thiết là User trong hệ thống.
- Cấu hình tài khoản là khai báo do owner chịu trách nhiệm kiểm tra, không phải xác minh ngân hàng. Không nhận mật khẩu/OTP ngân hàng hoặc quyền truy cập tài khoản ngân hàng.
- Tạo Donation, cấp hướng dẫn/QR hoặc gửi chứng từ không thực hiện chuyển tiền. Ngân hàng quyết định thời điểm xử lý/ghi có; VietLineage không cam kết thời gian tiền đến.
- Người gửi phải kiểm tra tên người nhận trong ứng dụng ngân hàng. Tên không khớp thì dừng chuyển và báo owner; không âm thầm thay tên/số tài khoản cho khớp.
- QR, nếu triển khai sau, chỉ mã hóa hướng dẫn của snapshot đã được authorize; không phải bằng chứng chuyển thành công. Không nhận payment URL/QR tùy ý của client.
- Đích tiền của Donation đã tạo được giữ bằng snapshot/version tài khoản; đổi cấu hình không retarget khoản cũ. Tắt tài khoản/campaign chỉ chặn hành động mới của hệ thống, không ngăn ngân hàng nhận tiền theo thông tin đã lưu bên ngoài.
- Tổng đóng góp không phải số dư quỹ: chưa có sổ chi, đối chiếu toàn bộ tài khoản, giao dịch ngoài hệ thống hoặc bảo đảm đủ tiền hoàn.

## 3. Trách nhiệm và hạn chế cam kết

| Bên | Trách nhiệm nghiệp vụ |
|---|---|
| Người gửi | Kiểm tra đích tiền, khai báo đúng, giữ chứng từ, báo sai/yêu cầu tra soát và phản hồi phương án xử lý |
| Chủ tài khoản/người phụ trách quỹ | Kiểm tra tiền thực nhận, bảo quản/sử dụng theo mục đích công bố, chuyển khoản hoàn ngoài hệ thống, cung cấp căn cứ đối soát |
| Owner | Cấu hình tài khoản/chiến dịch, kiểm tra căn cứ, xử lý phản ánh và giải trình quyết định; không gọi tự đối soát là kiểm chứng độc lập |
| VietLineage | Chống sửa đích tiền trái phép, giữ snapshot/audit, kiểm ACL, bảo vệ chứng từ, chống ghi nhận một giao dịch nhiều lần, không làm mất ledger khi notification/storage lỗi |
| Ngân hàng | Xử lý chuyển khoản/tra soát/thu hồi theo quy trình ngân hàng; hệ thống không thay thế ngân hàng |

Không giữ tiền không đồng nghĩa miễn trách nhiệm về hiển thị sai hoặc truy cập trái phép. Đây là phân công sản phẩm, không phải kết luận pháp lý/thuế hoặc cam kết thu hồi tiền. Quy chế nhận tiền, người chịu trách nhiệm, thời hạn phản hồi và liên hệ hỗ trợ phải công bố trước OPEN trên môi trường thật. Không hardcode SLA tra soát ngân hàng thành timer tự thành công.

Tham khảo chính thức: [Vietcombank - thời gian xử lý yêu cầu tra soát](https://digibankm5.vietcombank.com.vn/get_file/ibomni/html/thoi-gian-tra-soat.html), truy cập 11/10/2026. Tài liệu phân biệt tiếp nhận/chuyển yêu cầu với kết quả thu hồi, phụ thuộc ngân hàng hưởng/người hưởng; không suy quy trình của một ngân hàng áp dụng cho mọi ngân hàng.

## 4. Quyền và privacy

| Hành động | Owner ACTIVE | Người đóng góp ACTIVE | Member khác ACTIVE | Outsider/role label/người nhận không phải owner |
|---|---|---|---|---|
| Cấu hình tài khoản, quản lý campaign | Theo lifecycle/version | Không | Không | Không |
| Xem campaign OPEN/CLOSED/CANCELLED và tổng được chia sẻ | Được theo Event/privacy scope | Khi còn quyền clan | Khi còn quyền clan | Không |
| Tạo Donation | Được nếu campaign/reference hợp lệ | Được nếu membership ACTIVE | Được cho chính mình | Không |
| Xem khoản của mình, lịch sử, gửi phản ánh/yêu cầu hoàn | Được với khoản mình | Được dù membership đã bị gỡ | Không xem khoản người khác | Chỉ được nếu là donor của chính khoản đó |
| Xem ledger cả clan, đối soát, duyệt hoàn | Được | Không | Không | Không |
| Upload/download chứng từ người gửi | Được xem; không giả mạo upload thay donor | Chỉ khoản mình | Không | Không |
| Upload căn cứ đối soát/hoàn | Được, actor=owner | Không | Không | Không |

- Mọi request kiểm JWT principal và User ACTIVE. User INACTIVE/không JWT/sai token trả 401; không tạo đường public bypass login để xử lý tranh chấp.
- Owner không cần membership ACTIVE để có quyền owner. Clan null-owner fail closed; không backfill owner từ LEADER/CO_LEADER, organizer hoặc treasurer text.
- Gỡ membership không làm mất quyền tài chính của donor đối với khoản mình, nhưng không mở lại campaign, hướng dẫn chuyển mới hoặc quyền gia phả. User bị khóa cần kênh hỗ trợ vận hành xác minh riêng, không tự mở quyền trong 01A.
- Member chỉ thấy tổng hợp, không danh sách donor/message/chứng từ/tài khoản gửi/mã giao dịch. Owner và donor dùng DTO riêng; không serialize entity hoặc UserResponse.
- Donor upload chỉ chứng từ của mình; owner không được thay chứng từ người gửi. Căn cứ owner và donor tách actor/provenance, lưu nối tiếp không sửa đè bằng file mới.
- Quyền ghi sai trả 403 trước lookup resource nhạy cảm. Resource khác clan/không được đọc trả 404 chung; content/count/sum dùng cùng ACL trước paging/aggregate.
- Tất cả response tài chính/chứng từ `Cache-Control: no-store`; log/error/notification không chứa PII, ngân hàng, nội dung file, SQL thô, JWT hoặc signed URL.
- Self review được tính bằng donorId == reviewer principal; client không đặt `selfReviewed`. Không được đọc cờ đó thành xác minh độc lập hoặc ngân hàng đã xác minh.

## 5. Campaign và tích hợp Event

- Một campaign thuộc một clan, có Event tùy chọn cùng clan. Donation luôn thuộc một campaign; không tạo khoản chung thiếu mục đích trong MVP.
- Campaign lifecycle: `DRAFT -> OPEN -> CLOSED` hoặc `DRAFT/OPEN/CLOSED -> CANCELLED`. Không tự reopen/copy Donation hoặc xóa campaign có ledger. CLOSE không phải CANCEL và không mặc nhiên phải hoàn các khoản đúng mục đích.
- DRAFT chỉ owner thấy; OPEN/CLOSED/CANCELLED member còn quyền thấy khi Event/reference được chia sẻ. Tài khoản nhận, currency và mục đích được freeze khi OPEN; thay đổi mục đích tiền đã nhận phải có consent riêng, không PATCH mô tả để lách consent.
- targetAmount là mục tiêu tham khảo, không cam kết kết quả, không hard cap nhận tiền và không tự OPEN/CLOSE. Thời gian nhận mới là `[opensAt, closesAt)` theo Asia/Ho_Chi_Minh; boundary/null được định nghĩa rõ trong DTO ở 01B.
- OPEN cần tài khoản enabled/version đã chọn, mục đích, quy chế hủy/hoàn và liên hệ hỗ trợ. CLOSED/CANCELLED/tài khoản disabled không tạo claim/hướng dẫn chuyển mới.
- Nếu có Event: lúc OPEN/tạo khoản/hướng dẫn chuyển phải PUBLISHED và caller đọc được Event theo ACL thực tế. Event DRAFT/CANCELLED/hold/erased hoặc reference không chia sẻ chặn nhận mới.
- Event cancel không xóa/quyết định thay ledger; campaign đi vào đường dừng nhận/hủy khi người có quyền xử lý. Dù campaign chưa đổi status, kiểm Event tươi phải chặn nhận mới ngay.
- Event bị ẩn không che khuất lịch sử tài chính riêng của donor/owner: trả DTO tài chính tối thiểu, bỏ Event ID/title/description/member/location và dữ liệu dẫn xuất bị cấm. Không dùng ledger làm đường vòng đọc gia phả.
- Merge/erasure giữ Donation/refund/audit; không copy Event/member PII vào snapshot tài chính hoặc notification. Campaign text liên quan subject cần privacy handling riêng trước vận hành; không cam kết đã erasure toàn bộ tài chính.
- Campaign cancel chỉ chặn nhận mới; pending trước cutoff hoặc tiền tới muộn vẫn phải được đối soát theo đích cũ. Tiền thực nhận sau cancel được ghi là khoản phải xử lý hoàn/consent, không tự coi là dùng cho campaign mới.

## 6. Khai báo, xác nhận và số tiền

- Tiền API là JSON integer VND, từ 1 đến 999999999999 (12 chữ số, giới hạn kỹ thuật MVP). Reject string, fractional/exponent coercion, âm/0/quá giới hạn; dùng BigDecimal/integer exact, không double hoặc tự làm tròn. Tổng có thể vượt giới hạn từng khoản và phải cộng chính xác.
- `amount` là số tiền khai báo, không tự gọi là số tiền đã nhận. Tách `confirmedAmount`, `refundedAmount`, `reservedRefundAmount`, `remainingReceivedAmount`; `donatedAt` lịch sử nullable không tự biến thành thời điểm đối soát.
- Tạo claim = `PENDING`; gửi ảnh vẫn `PENDING`. `SUCCESS` = owner xác nhận bằng căn cứ giao dịch thực nhận, không phải phản hồi ngân hàng tự động. `FAILED` = claim bị từ chối, không chứng minh ngân hàng đã hoàn/chưa trừ tiền.
- Xác nhận cần snapshot đích, số tiền thực nhận, ngày giờ nguồn, mã tham chiếu giao dịch có thể đối chiếu và căn cứ owner. Dữ liệu không đủ để phân biệt giao dịch thì giữ pending/issue, không tạo reference giả để qua unique.
- Nếu số tiền thực nhận khác khai báo: mở phản ánh, người gửi xác nhận phương án cập nhật số tiền ghi nhận hoặc yêu cầu hoàn; không silently dùng amount khai báo làm amount nhận. Nếu đồng ý ghi nhận tiền thực nhận, giữ amount khai báo bất biến và căn cứ/consent riêng.
- Một mã giao dịch thực nhận tại cùng bank/account identity chỉ được ghi nhận một lần, kể cả khác donor/campaign hoặc tài khoản được cấu hình lại version. Hai chuyển khoản thật có reference khác là hai giao dịch, không gộp chỉ vì cùng số tiền/ảnh.
- 01B phải định nghĩa transaction identity có thể kiểm chứng theo nguồn ngân hàng; reference không unique toàn thời gian cần tổ hợp phân biệt phù hợp, không tự đoán bank normalization hoặc thêm UUID giả để tránh trùng. Account identity giữ leading zero và không đổi chỉ vì config version mới.
- Review cho PENDING có chứng từ/căn cứ, expectedVersion và idempotency. Rejection bắt buộc lý do; không xóa chứng từ hoặc làm như đã trả tiền.
- Không sửa trực tiếp amount/status/bank reference của khoản đã xác nhận. Điều chỉnh là record nối tiếp liên kết record gốc, có actor/reason/version/căn cứ; không đếm lại cùng giao dịch thành khoản nhận mới.
- Điều chỉnh không được giảm số tiền ghi nhận xuống dưới tổng đã hoàn và đã duyệt giữ chỗ hoàn. Trường hợp tiền thực tế vượt invariant phải mở incident/manual review, không xóa bằng chứng hoặc báo ngân hàng đã rollback.

## 7. Hoàn tiền từng phần/toàn bộ

Tách **yêu cầu hoàn**, **phê duyệt/giữ chỗ**, **chuyển khoản ngoài hệ thống**, **ghi nhận hoàn thực tế**:

1. Donor gửi request số tiền/lý do cho khoản đã xác nhận; yêu cầu chưa làm giảm tổng tiền và không phải lệnh ngân hàng.
2. Owner approve dưới lock/version, giữ chỗ số tiền; tổng completed + approved outstanding không vượt số tiền nhận đã được ghi nhận. Request trùng/đồng thời không tạo hai chỉ dẫn vượt khả năng còn lại.
3. Chủ tài khoản nhận tự chuyển hoàn qua ngân hàng, kiểm tra giao dịch gốc và người gửi thực tế. Không tự hoàn vào tài khoản lạ chỉ dựa vào nội dung yêu cầu; đích bất thường phải tra soát/xác minh vận hành.
4. Owner ghi từng giao dịch hoàn: reference ngân hàng, amount, thời điểm, căn cứ private, refund request gốc. Mỗi giao dịch hoàn chỉ tính một lần; một request có thể được thực hiện thành nhiều lần.
5. Hệ thống tính tổng hoàn từ các record đã xác nhận. Partial vẫn `DonationStatus.SUCCESS`, response `refundState=PARTIAL`; full `REFUNDED`/`refundState=FULL`; chưa hoàn `NONE`. Không thêm PARTIALLY_REFUNDED vào enum hiện tại trong 01A.
6. Notification lỗi không rollback số hoàn đã ghi; chưa có chứng từ/đối soát thì không đánh dấu hoàn thành. Không tự tạo giao dịch hoàn khi campaign cancel hoặc hết timeout.

Refund request dự kiến `REQUESTED -> APPROVED -> PARTIALLY_COMPLETED -> COMPLETED`; `REQUESTED -> REJECTED/WITHDRAWN`. Donor chỉ rút REQUESTED, không tự hủy APPROVED khi ngân hàng có thể đã chuyển. Owner chỉ giải phóng phần APPROVED chưa thực hiện sau kiểm tra/ghi lý do; không xóa completed transfers. Không duyệt đồng thời hai request vượt remaining amount.

Nếu người nhận tự chuyển quá số duyệt/ngoài luồng, constraint DB không thể ngăn tiền thật đi. Lưu phản ánh/căn cứ và chuyển manual review; không tuyên bố idempotency của VietLineage bảo đảm ngân hàng không chuyển trùng. Owner phải dùng số dư giữ chỗ hiện tại trước khi ra chỉ dẫn hoàn.

## 8. Hủy, đổi mục đích và giao dịch sai

- Cancel ghi cutoff, reason/actor và dừng nhận mới. Khoản chưa có tiền không được tạo nghĩa vụ hoàn giả. Khoản đã nhận có disposition mặc định `REFUND_DUE`, không tự giảm tổng hoặc tạo bank transfer.
- Donor chọn yêu cầu hoàn hoặc đồng ý một phương án đổi mục đích cụ thể. Consent gắn amount còn lại, version mục đích cũ/mới và campaign đích cùng clan; không checkbox mặc định, không suy consent từ im lặng hoặc status notification READ.
- Chuyển mục đích là allocation/audit có căn cứ donor, không chuyển tiền qua VietLineage và không tạo Donation nhận tiền thứ hai. Request consent stale hoặc amount đã hoàn/được giữ chỗ khác phải conflict; chỉ amount chưa hoàn/chưa giữ chỗ được allocation.
- Trong MVP, campaign đích phải OPEN, donor đọc được và dùng cùng bank/account identity gốc (config version có thể khác). Đích tài khoản khác cần quy trình chuyển quỹ/đối soát ngoài phạm vi, không giả tiền đã sang tài khoản mới chỉ bằng allocation.
- Owner không chuyển mục đích bằng PATCH title/description/eventId/account. Consent không cấp quyền gia phả hoặc quyền xem hồ sơ Event kín.

| Sự cố | Xử lý |
|---|---|
| Chưa thấy tiền, chỉ có ảnh/người gửi báo đã trừ | PENDING + issue; liên hệ ngân hàng, không cộng tổng nhận |
| Sai nội dung/mã campaign | Đối chiếu giao dịch thực nhận và consent đúng mục đích; không tự từ chối do thiếu nội dung |
| Thiếu/thừa tiền | Giữ khai báo và thực nhận riêng, xử lý consent/hoàn một phần theo lịch sử |
| Hai giao dịch chuyển thật | Ghi hai giao dịch riêng khi có đủ căn cứ; donor có thể xin hoàn một khoản |
| Cùng giao dịch nộp hai chứng từ/campaign | Không double count; conflict đúng unique và mở phản ánh nếu cần |
| Chuyển nhầm đích | Không coi clan đã nhận; donor/receiver thực tế làm việc với ngân hàng, giữ lịch sử thông tin đã cấp |
| Đích tiền hiển thị bị sửa trái phép | Dừng nhận mới, bảo toàn snapshot/audit, mở incident; không quy mặc định lỗi người gửi |
| Xác nhận nhầm/hoàn nhầm | Record điều chỉnh/incident, không delete/overwrite lịch sử hoặc tự bank rollback |
| Tiền tới sau đóng/hủy | Ghi nhận theo snapshot/căn cứ gốc rồi giải quyết mục đích/hoàn, không bỏ giao dịch |

Issue workflow riêng `OPEN -> UNDER_REVIEW -> RESOLVED` có reason/evidence/actor; đóng issue không tự sửa tiền, chứng minh đã trả tiền hoặc miễn trách nhiệm. Không công khai nội dung tranh chấp hay tài khoản ngân hàng.

## 9. API dự kiến, chưa implement

Prefix `/api/v1`; JWT access, DTO allowlist, 201 create/200 read-command/204 chỉ khi không có body. Status envelope khớp HTTP; không hard-delete financial records.

| Route dự kiến | Quyền/mục đích |
|---|---|
| GET/POST `/clans/{clanId}/fund-accounts`, PATCH `.../fund-accounts/{id}` | Owner quản lý version tài khoản; enable/disable không sửa snapshot cũ |
| POST/GET `/clans/{clanId}/donation-campaigns`, GET/PATCH `.../{campaignId}` | Owner tạo/sửa DRAFT; read member theo scope/lifecycle |
| POST `.../donation-campaigns/{id}/open`, `/close`, `/cancel` | Owner + expectedVersion; cancel reason bắt buộc |
| POST `.../donation-campaigns/{id}/donations` | Owner/ACTIVE member, donor từ principal; Idempotency-Key |
| GET `/donations/me`, GET `/donations/{id}` | Lịch sử riêng, kể cả mất membership; owner được theo clan scope |
| GET `/clans/{clanId}/donations` | Ledger owner-only; filters/page/count scoped |
| GET `/donations/{id}/transfer-instructions` | Donor của PENDING còn quyền nhận mới; đích snapshot, không bank initiation |
| POST `/donations/{id}/receipt-uploads`, POST `.../receipt-uploads/{ticketId}/finalize`, GET `.../receipts/{receiptId}/download` | Private donor receipt, version/claim; owner đọc, không member khác |
| POST `/donations/{id}/reviews` | Owner CONFIRM_RECEIPT/REJECT_CLAIM + expectedVersion; căn cứ review private theo namespace riêng |
| POST `/donations/{id}/issues`, GET `.../issues`, POST `.../issues/{issueId}/review` | Donor gửi/owner xử lý; không tự chỉnh ledger |
| POST `/donations/{id}/adjustments` | Owner, reason/version/căn cứ; correction nối tiếp không trực tiếp PATCH tiền |
| POST/GET `/donations/{id}/refund-requests`, POST `.../refund-requests/{requestId}/withdraw` | Donor; withdraw chỉ REQUESTED |
| POST `.../refund-requests/{requestId}/review`, POST `.../refund-requests/{requestId}/transfers` | Owner duyệt/giữ chỗ và ghi hoàn thực tế riêng |
| POST `/donations/{id}/disposition-consents` | Donor chọn REFUND/CHANGE_PURPOSE theo phương án cụ thể; không tự tạo tiền nhận |
| GET `/clans/{clanId}/donation-campaigns/{id}/summary` | Tổng được phép xem, không danh sách donor hoặc số dư ngân hàng |

Căn cứ review/refund/correction dùng private upload tương tự receipt nhưng ticket purpose/actor binding khác. 01B phải chốt DTO/route ticket cụ thể, không nhận URL/key có sẵn hoặc dùng public asset thay proof.

- Create Donation body chỉ amount/currency=VND/message và expectedCampaignVersion/expectedFundAccountVersion; campaign/clan từ path. Server tạo reference/donor/status/account snapshot. Không nhận confirmedAmount/refundedAmount/receiverId/reviewerId/bank credentials.
- Mỗi mutation có expectedVersion integer không âm; idempotency key bắt buộc cho tạo khoản, review, refund approval/transfer, correction và disposition. Cùng key khác canonical request trả 409; retry cùng request trả kết quả hiện còn được đọc, không replay PII sau quyền đổi.
- Dates dùng ISO local civil time Asia/Ho_Chi_Minh, không đọc timestamp máy client làm chứng minh giờ ngân hàng. Actor/recordedAt server-set; bankOccurredAt và nguồn phải tách khỏi recordedAt.
- List page >=0, size 1..100; allowlist filter/sort, stable id tie-break; unknown/duplicate query hoặc coercion 400. Owner sort `createdAt DESC, id DESC`; public member chỉ summary, không ledger paging.
- Error dự kiến: 400 INVALID_DONATION_REQUEST/REFERENCE; 401 theo security; 403 owner-only; 404 hidden/missing; 409 VERSION/STATE/TRANSACTION_ALREADY_RECORDED/REFUND_LIMIT/CONSENT_CONFLICT; 503 PRIVATE_STORAGE_UNAVAILABLE. Không echo PII/rejected value/constraint SQL.

## 10. Chứng từ private và notification

- Reuse private StorageService primitives, shared SDK/presigner, nhưng ticket/namespace purpose/provenance thuộc Donation. Không dùng Event asset/receipt cross-clan hoặc public uploader; không fallback public khi thiếu private config.
- MVP chứng từ ảnh JPEG/PNG/WebP, 1 byte..5 MiB, một image/ticket; không SVG/GIF/PDF trong contract này. HEAD MIME/size không chứng minh ảnh thật, chữ trong ảnh hoặc tiền đã chuyển; scan/EXIF và kiểm nội dung phải nghiệm thu trước vận hành thật.
- Ticket PUT 5 phút, claim 90 giây: reserve/commit -> storage I/O ngoài TX -> fresh ACL/version/claim recheck -> sealed copy và record. Copy If-Match ETag, key sealed chưa từng ký PUT; stale response không finalize/mở quyền cho claim mới.
- GET attachment 60 giây, ACL/provenance kiểm lại trước/sau ký. URL đã cấp có thể sống hết TTL; không tuyên bố thu hồi tức thì hoặc thu hồi bản đã tải.
- Giữ chứng từ nối tiếp và audit, không DELETE evidence để xóa dấu vết. Retention/purge/backup-access/quota cần policy riêng có người phụ trách, không giữ PII vô thời hạn như một quyết định mặc định. Hold/erasure không tự xóa ledger tài chính hoặc tuyên bố xóa binary hoàn tất.
- Phản hồi/read status Donation là kênh bắt buộc. IN_APP Donation là follow-up phải có durable dedup và inbox scope riêng; inbox Event hiện tại không tự hỗ trợ. Không nhét Donation vào EventReminderJob, không giả định generic Notification row sẽ hiện.
- Notification generic không tên donor/số tài khoản/chứng từ; dispatch sau ledger commit, retry không ghi lại receipt/refund. EMAIL/SMS/PUSH/provider thật và scheduler production ngoài 01A.

## 11. Model, invariant và transaction cho 01B-E

Đề xuất logical model, chưa sửa ERD hoặc tạo bảng: FundAccount/version, DonationCampaign, Donation mở rộng, DonationReview/Receipt, DonationRefundRequest/Transfer, DonationIssue, DonationAdjustment và DispositionConsent. 01B chọn physical model tối thiểu, chỉ thêm abstraction khi cần đúng invariant, không tạo payment gateway/subscription order giả.

- Named DB unique cho idempotency operation/principal/key, bank/account identity + receipt transaction reference, refund transaction reference trong đúng phạm vi. Identity tài khoản không bị đổi do config version mới; không unique một screenshot như chứng minh giao dịch.
- FK/composite scope chặn campaign/fund account/Event khác clan, receipts/refunds khác Donation. FK RESTRICT giữ ledger; không cascade xóa từ User/Clan/Event/campaign; chỉ bookkeeping chưa có căn cứ được xét riêng.
- Named CHECK: VND, amount dương/integer/bound, version >=0, refunded/reserved không âm và không vượt confirmed; row CHECK không thay transaction lock/aggregate cho nhiều refund records.
- Review/refund/correction lưu actor/server time/reason/expected version/provenance; confirmed/transfer record không sửa đè. Request status không giả làm bank transfer status.
- Tổng grossReceived/completedRefund/netRecordedReceived tính từ record được xác nhận, cùng scope. Allocation không tăng gross; pending/rejected/approved-not-transferred không làm giảm net. Label rõ đây là số liệu hệ thống đã đối soát, không số dư ngân hàng.
- Gross giữ cả khoản đã hoàn toàn bộ; không SUM chỉ status SUCCESS rồi làm biến mất receipt của REFUNDED. Summary campaign tách originalReceived, completedRefund, allocationIn/allocationOut và refundReserved; allocation đổi mục đích không ghi tiền ngân hàng đến lần hai hoặc làm tăng tổng cả clan.
- Ví dụ giả: khai báo 1000000, thực nhận 1200000 và donor đồng ý ghi nhận; hoàn thực tế 200000 thì gross=1200000/refunded=200000/netRecordedReceived=1000000/PARTIAL. Duyệt giữ chỗ hoàn thêm 300000 chưa chuyển không làm net giảm, chỉ reserved=300000. Hoàn hết 1200000 thì gross vẫn 1200000/refunded=1200000/net=0/FULL; không chứng minh bank balance=0.
- Legacy SUCCESS/REFUNDED thiếu căn cứ không tự backfill thành đã xác minh. Inventory và treatment riêng, giữ dữ liệu gốc; không dùng fixture lịch sử làm tiền thật hoặc tự gán ngân hàng/consent.
- Thứ tự khóa khi chạm genealogy/reference: tree IDs tăng dần -> Event -> Location nếu cần -> fund account/campaign IDs tăng dần -> Donation -> refund request. Khi không cần reference không lấy khóa dư. Flow chuyển mục đích khóa campaign nguồn/đích theo ID, không ngược thứ tự.
- Row scalar lock trước hydration/re-read; không quyết định từ persistence context cũ. Phải audit Clan/membership/config concurrency và mọi writer liên quan trước mở quyền, không chỉ dùng JVM synchronized.
- Một TX review/record transfer/correction phải atomic record + aggregate/version + idempotency. Approved refund reservation commit trước chỉ dẫn thao tác ngân hàng; rollback DB không thể rollback chuyển khoản thật.
- Chỉ named constraint + SQLSTATE đã chứng minh mới map 409 (unique 23505/FK 23503/check 23514 theo loại lỗi). Lỗi DB không liên quan sanitize 500, không conflict giả; transaction đã abort không query tiếp để cứu trong cùng TX.

## 12. Thành viên đóng góp thông tin gia phả

**Đã có trong code, không sửa ở 01A:**

- ACTIVE member đọc được hồ sơ/cây gửi `PATCH_MEMBER`, `CREATE_RELATIONSHIP`, `PATCH_RELATIONSHIP` qua `/family-trees/{treeId}/proposals`; title/description giải thích, payload allowlist/version. Không áp lên gia phả ngay hoặc tự ACCEPTED.
- Owner của clan chứa cây review APPROVED/REJECTED/REQUEST_CHANGES; approve revalidate quyền/version/cycle/cardinality và apply atomic. Stale/invalid rollback review và mutation; REQUEST_CHANGES -> DRAFT, người gửi tạo đề xuất sửa mới.
- Owner/proposer chỉ đọc proposal khi còn đúng scope/endpoints. Người không đóng góp tiền vẫn có quyền member như cũ; người đóng góp nhiều/treasurer/receiver không tự có quyền duyệt gia phả.

**Chưa có, follow-up tách biệt Donation:** báo sai độc lập khi chưa biết giá trị sửa (`module/moderation/Report` mới là entity), proposal CREATE_MEMBER, member-upload nguồn bằng quyền riêng, delegation reviewer/cấm tự duyệt gia phả và channel thông báo proposal. Không ghi các chức năng này là đã có chỉ vì có entity hoặc đóng góp tiền.

Nguồn: [gia phả contract](genealogy-search-api-contract.md), phần proposal; source FamilyTreeAuthorization/ChangeProposalServiceImpl. Quyền tài chính riêng của donor sau mất membership không mở lại quyền proposal/gia phả.

## 13. Schema, kiểm thử và bàn giao

- DB test hiện tại đã baseline 1; V1/checksum/script bảo trì lịch sử giữ nguyên. 01B phải inventory/diff/đề xuất đường migration được duyệt, không tự thêm V2/V3, repair/baseline lại hoặc bật ddl-auto=update lên DB đang dùng.
- Build/test trên source copy và DB test mới, không đụng target IntelliJ/DB người dùng; không restart/kill backend. H2 fast loại postgres-concurrency công khai; PostgreSQL 16 thật bắt buộc cho locking/FK/aggregate/idempotency/refund races.
- HTTP MockMvc không thay curl standalone. Accounts giả qua register/email verification/mock mail/login; JWT/password/PII không in; mock provider, không chuyển khoản/hoàn tiền/SMS/email/cloud thật.
- Các acceptance cases hiện đều PLANNED; không lấy baseline regression hoặc Event/Media PASS làm Donation PASS. Báo riêng số test/count/BUILD/H2/PG/curl và NOT TESTED.
- Thứ tự: 01B model/schema gate -> 01C fund/campaign -> 01D donation/proof/review/refund/issue/consent -> 01E security/integration/race -> 01F PG16/HTTP. Clan onboarding standalone permission gap cần gate trước mở Donation writes, không làm lại Event/Media tests như feature mới.
- FE, auto bank webhook/reconciliation, custody, sổ thu-chi đầy đủ, guest donor, reviewer delegation và pháp lý/retention vận hành là task riêng; không tự gọi là đã nghiệm thu production.

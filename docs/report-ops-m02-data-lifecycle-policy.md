# REPORT-OPS-M02 - Chính sách vòng đời dữ liệu Report

Ngày 15/10/2026. Branch `feat/clan-member-onboarding`, HEAD `7043e8c`.

**BẢN ĐỀ XUẤT ĐỂ NHÓM DUYỆT; CHƯA LÀ CHÍNH SÁCH VẬN HÀNH ĐƯỢC PHÊ DUYỆT.**

Người dùng đồng ý lập chính sách lưu giữ, xóa/ẩn danh, quản lý khóa và backup.
Không suy ra đã duyệt thời hạn, người truy cập, nhà cung cấp, migration, job xóa,
khóa thật hoặc mở Report. Quyết định M01 vẫn giữ: chưa có người/nhóm độc lập và
kênh tiếp nhận; intake thật đóng. Không tự áp thời hạn 7 ngày của Sharing.

## 1. Phạm vi và cách đọc

M02 chỉ tạo tài liệu. Không sửa Java/test/config/schema/ERD, kết nối DB hiện tại,
restart IntelliJ, gửi provider thật, chạy purge hoặc commit/push. Không thêm
endpoint scrub/withdraw/appeal, quyền operator/admin/reviewer hoặc attachment.

Phân biệt ba nhãn:
- **HIỆN CÓ:** hành vi nhìn thấy trong source và bằng chứng kiểm thử đã ghi.
- **ĐỀ XUẤT:** contract cần duyệt, chưa phải implementation hoặc quyền được cấp.
- **CHỜ DUYỆT:** thiếu quyết định/bằng chứng, không cho dùng dữ liệu thật để thử.

Đây không phải kết luận pháp lý hay thời hạn lưu bắt buộc theo luật. Nhóm phải
xác định mục đích, nghĩa vụ áp dụng và người có thẩm quyền trước khi chốt hạn.
Tài liệu kỹ thuật bên dưới không thay việc đó.

## 2. Bằng chứng hiện có

| Căn cứ | Quan sát từ code | Giới hạn |
|---|---|---|
| [Report](../src/main/java/com/company/project/module/moderation/entity/Report.java) | Description là TEXT; có request fingerprint/key ID, canonical/live IDs, reviewer, version, descriptionScrubbedAt | Không có field-level encryption hoặc retention worker trong entity |
| [ReportHistory](../src/main/java/com/company/project/module/moderation/entity/ReportHistory.java), [context actors](../src/main/java/com/company/project/module/moderation/entity/ReportContextActor.java) | Note là TEXT; giữ actor/owner/remedial actor, source/action IDs, phiên bản, context seal | IDs và quan hệ vẫn có thể nhận diện; không gọi là dữ liệu vô danh |
| [Fingerprint](../src/main/java/com/company/project/module/moderation/support/ReportFingerprint.java), [create input](../src/main/java/com/company/project/module/moderation/dto/request/CreateReportRequest.java) | HmacSHA256, version 1, key tối thiểu 32 byte; bind principal/clan/semantic payload gồm description | HMAC không mã hóa description/note; không là bộ phát hiện trùng hồ sơ hoặc kiểm chứng nội dung đúng |
| [Service](../src/main/java/com/company/project/module/moderation/service/impl/ReportServiceImpl.java) | Replay dùng key ID đã lưu, so digest; append chỉ các sự kiện submit/start/conclude; Report audit details chỉ chứa version | Không có command scrub/rotation/retention; không khẳng định mọi logger/proxy khác cũng không thu body |
| [Mapper](../src/main/java/com/company/project/module/moderation/mapper/ReportMapper.java) | Receipt tối thiểu; history có actorId; detail chỉ có nội dung khi guard cho phép | Redaction response không xóa DB; không hứa anonymous |
| [Privacy service](../src/main/java/com/company/project/module/familytree/service/impl/MemberPrivacyServiceImpl.java) | Scrub profile/references hiện có, chưa có hook Report | Privacy COMPLETED không chứng minh Report description/note/backup đã xóa |
| [Legacy V8](../src/main/resources/db/migration/V8__report_foundation.sql), [fresh V5](../src/main/resources/db/fresh-upgrades/V5__report_foundation.sql) | Có scrub markers và CONTENT_SCRUBBED; identity/fingerprint/context/history/audit bị bảo vệ bằng trigger và deferred checks | Schema hỗ trợ một số chuyển đổi không có nghĩa đã có workflow được cấp quyền; không tắt trigger để xóa |
| [Default policy](../src/main/java/com/company/project/module/moderation/support/UnapprovedReportPolicy.java) | Intake/key trả 503, assessment UNKNOWN, action unsupported | Không có key thật hoặc công tắc positive policy được duyệt |

[Report 01C](report-01c-api-verification.md) và [01D](report-01d-http-verification.md)
đã chứng minh bằng dữ liệu giả: privacy hold/completion che nội dung nhưng
description vẫn lưu. Native SQL/restore giữ được cấu trúc và rows; không chứng
minh xóa backup, quản lý khóa thật hay quyền vận hành. [M01](report-ops-m01-case-routing.md)
không tự cấp quyền cho người được phân công trên giấy.

## 3. Kiểm kê dữ liệu và mục đích tối thiểu

| ID | Nhóm | Mục đích cần nhóm xác nhận | Điểm phải kiểm kê |
|---|---|---|---|
| M02-I01 | reports.description, report_histories.note | Mô tả vấn đề/lý do kết luận trong thời gian cần thiết | Có thể chứa PII của reporter, subject hoặc người thứ ba, kể cả ngoài target |
| M02-I02 | Receipt/status/outcome/timestamps/version | Theo dõi case và tính toàn vẹn | Mã case/thời gian/nhóm nhỏ vẫn có thể liên kết danh tính |
| M02-I03 | reporter/reviewer/context actor/source/action IDs, canonical/live references | Chống self-review, liên kết bằng chứng và audit | FK tới User và context bất biến; bỏ tên/email không thành ẩn danh |
| M02-I04 | requestId/fingerprint/version/key ID | Phân biệt replay với request khác, giữ uniqueness | Digest là dữ liệu dẫn xuất nhạy cảm; key ID không là secret nhưng cần hạn chế phổ biến |
| M02-I05 | AuditLog của Report | Chứng minh command/version/actor đã commit | Details của writer Report chỉ version; actor/entity IDs vẫn cần bảo vệ |
| M02-I06 | App/proxy/APM/error/debug log, crash/heap dump | Chẩn đoán và phát hiện sự cố cần thiết | Chưa có inventory vận hành; không giả là body/token không thể lọt vào bất kỳ lớp nào |
| M02-I07 | Dump/base backup/WAL/archive/replica/snapshot/export/download | Khôi phục được duyệt | Bao gồm bản sao cũ, phiên bản object, bản trên máy operator, nơi khác do restore sinh ra |
| M02-I08 | Khóa HMAC và bản sao/escrow/runtime memory | Tạo/kiểm fingerprint theo phạm vi đã duyệt | Không nằm trong DB dump, Git, báo cáo hoặc biến dùng chung JWT/OTP/Sharing |

Reason code của MVP có allowlist trong DTO, nhưng không suy `reason`/các trường
legacy hoặc [AuditLog.details](../src/main/java/com/company/project/module/audit/entity/AuditLog.java)
cũ đều không chứa PII. Cần inventory riêng cho LEGACY_UNTRUSTED và audit ngoài
writer MVP hiện tại; chỉ kiểm description/note chưa đủ để hứa xóa mọi dữ liệu cũ.

Không tạo sổ chứa nội dung tố cáo thật trong repository, chat nhóm hoặc thư mục
dùng chung để thay API đang đóng. Inventory thật cũng cần quyền và nơi lưu được
duyệt; Git chỉ giữ mã vai trò, mẫu giả và trạng thái quyết định.

## 4. Ma trận thời hạn cần duyệt

**Tất cả biến thời hạn dưới đây chưa có giá trị số, chưa được backend cưỡng chế.**
Không ngầm dùng 0 ngày, vô hạn hoặc thời hạn của module khác. Thiếu một hạn,
người chịu trách nhiệm hay bằng chứng thực thi là NO-GO với dữ liệu Report thật.

| ID | Đối tượng / biến cần chốt | Mốc tính đề xuất | Hành động đề xuất khi đến hạn |
|---|---|---|---|
| M02-R01 | Free text case còn PENDING/REVIEWING: T_OPEN_TEXT_MAX | submitted_at của MVP, không reset bởi read/retry/đổi owner | Escalate case quá tuổi theo M01; nếu cần scrub khi chưa kết luận phải duyệt cách tiếp tục xử lý. Không tự REJECTED/RESOLVED hoặc giữ mãi vì thiếu reviewer |
| M02-R02 | Free text case terminal: T_TERMINAL_TEXT | occurred_at của CONCLUDED, không dùng changed_at sau scrub để kéo dài hạn | Scrub description và toàn bộ note thuộc phạm vi đã duyệt; không xóa kết luận/context để che lịch sử |
| M02-R03 | Receipt/identity/context/audit: T_CASE_METADATA | Mốc được duyệt rõ cho từng nhóm; terminal event nếu áp chính sách terminal | Đánh giá riêng nhu cầu giữ lâu hơn free text. Full purge/anonymization vướng immutable/FK hiện có, cần thiết kế và approval riêng |
| M02-R04 | Request binding và khả năng replay: T_REPLAY | submitted_at hoặc mốc khác được nhóm chọn một lần | Chốt sự tương thích giữa replay window, khóa cũ, metadata và uniqueness; không tự bỏ binding rồi coi cùng requestId là mới |
| M02-R05 | Log chẩn đoán/bản xuất: T_LOG | Thời điểm sự kiện/bản xuất, không gia hạn bằng copy | Hủy bản sao theo inventory, giữ bằng chứng tổng hợp tối thiểu nếu được duyệt |
| M02-R06 | Backup/WAL/snapshot: T_BACKUP và D_BACKUP_ERASURE | Tuổi bản backup và độ trễ tối đa sau yêu cầu xóa được duyệt | Chọn expiry cho toàn bộ chain/bản sao; quarantine và reconcile mọi restore trước cấp quyền đọc |
| M02-R07 | Khóa cũ/bản sao khóa: T_KEY_DEPENDENCY | Sổ dependency dữ liệu/replay/restore, không chỉ ngày tạo khóa | Hết nhu cầu hợp lệ mới retire/destroy mọi bản sao theo quy trình được duyệt; thiếu key hiện trả 503, không bypass |
| M02-R08 | Ngoại lệ giữ dữ liệu và lịch review: T_EXCEPTION_MAX, T_REVIEW | Quyết định cụ thể có scope, reason code, approver, expiresAt | Review/release hữu hạn; không dùng trạng thái Report hoặc privacy hold như một ngoại lệ giữ dữ liệu tự động |

Đề xuất dùng UTC/Instant cho policy runtime tương lai, deadline có một nguồn thời
gian tin cậy và được đóng băng trong test. Không suy UTC cho timestamp legacy
thiếu múi giờ; cần kế hoạch riêng cho LEGACY_UNTRUSTED, không tự backfill provenance
hoặc gán metadata giả. Thời hạn không thể bị reset bằng retry, copy hoặc restore.

Khi duyệt T_BACKUP/D_BACKUP_ERASURE phải chứng minh chain khôi phục vẫn hợp lệ.
Không xóa tùy ý WAL hoặc snapshot đang cần để đạt chỉ tiêu tuổi dữ liệu. Nếu
không đạt yêu cầu lưu/xóa đồng thời, ghi gap và giữ intake đóng, không hứa xóa.
PostgreSQL mô tả base backup + WAL như cơ chế khôi phục về thời điểm quá khứ;
đây là lý do phải kiểm cả chain, không chỉ dump mới nhất.
Nguồn: [PostgreSQL 16 PITR](https://www.postgresql.org/docs/16/continuous-archiving.html).

## 5. Bốn kết quả không được đánh đồng

| Kết quả | Ý nghĩa | Không chứng minh |
|---|---|---|
| Redaction/hold | Không trả nội dung qua một đường đọc hiện tại | DB/log/backup đã xóa |
| Logical free-text scrub | Description/note được null hóa có marker và bằng chứng transaction đúng | Actor IDs vô danh hoặc bytes đã biến mất khỏi thiết bị |
| Anonymization | Không còn nhận diện trong phạm vi/mô hình rủi ro đã đánh giá và duyệt | Chỉ xóa tên/email hoặc hủy HMAC key là đủ |
| Disposal toàn bộ bản sao | Có inventory và bằng chứng xử lý tất cả storage/copy thuộc scope | Chỉ SQL UPDATE/DELETE, VACUUM, ACL hoặc dừng process là secure erasure |

PostgreSQL nêu UPDATE/DELETE để lại dead tuples cho đến khi VACUUM xử lý; từ đó
không thể suy commit SQL đã xóa an toàn mọi bytes/bản sao. M02 không chạy VACUUM,
VACUUM FULL, sửa WAL hoặc thao tác sanitization thiết bị.
Nguồn: [PostgreSQL 16 VACUUM](https://www.postgresql.org/docs/16/sql-vacuum.html).

## 6. Contract scrub đề xuất, chưa có implementation

1. **Xác nhận thẩm quyền/phạm vi trước.** Không chỉ dựa username, họ tên hoặc
   target có cùng họ. Subject request phải qua xác thực/ACL hợp lệ; Report MVP
   không có API withdraw và không tiếp nhận outsider. M01 chưa có người/quyền
   độc lập nên chưa thể coi một yêu cầu gửi chat là lệnh scrub đã được duyệt.
2. **Lập phạm vi tối thiểu.** Description và tất cả conclusion notes, kể cả case
   về người khác có nhắc chủ thể trong free text. Chỉ match targetId không bao
   phủ mọi nội dung; không hứa regex tên/AI hoặc tìm tất cả Report là giải pháp
   nhận diện đầy đủ. Chốt cách tìm/duyệt phạm vi và năng lực trước live.
3. **Tách việc che và việc xóa.** Hold nội dung theo flow hợp lệ để giảm lộ;
   không đổi nghĩa PrivacyRequest.COMPLETED hiện tại thành đã xóa Report. Hook
   privacy/report và kết quả từng storage cần contract tích hợp riêng. Nếu link
   chủ thể bị thu hồi khi privacy chạy, cần xác định scope an toàn trước đó;
   không dựng lại danh tính từ legacy user_id hay restore dữ liệu đã scrub.
4. **Transaction đúng invariant.** Với một Report cần mutation, khóa/đọc fresh,
   null description và notes cần xóa với marker phù hợp; tăng report version
   đúng một bước, changed_at, thêm CONTENT_SCRUBBED/sealed history và audit
   tối thiểu trong cùng transaction. Giữ status, reviewer, outcome, canonical
   request và actor context. Không ghi lại nội dung cũ vào audit để chứng minh xóa.
5. **Tôn trọng giới hạn schema.** Marker null/scrub và deferred consistency hiện
   có không tự cấp quyền chạy. History note scrub đang ràng buộc timestamp với
   description_scrubbed_at; fingerprint/identity và context actors bất biến;
   report/history/audit deletion bị guard. Một đợt scrub lặp hoặc chỉ-note phải
   thiết kế/test đúng toàn chuỗi, không giả cứ cập nhật timestamp là idempotent.
   Không sửa migration cũ, disable trigger, xóa User/FK hoặc sửa DB trực tiếp.
6. **Retry/crash/race có bằng chứng.** Nếu không có dữ liệu cần mutation, không
   tạo version/audit giả chỉ vì retry. Partial failure phải rollback hoặc có
   công việc bền vững/guard đọc được duyệt; không báo hoàn tất sớm. Lock ordering
   và integration với hold/review/replay/merge phải có repro/native tests riêng,
   không định nghĩa một lock order mới chỉ trong tài liệu.
7. **Kết quả nhiều phạm vi.** Tách live DB scrub, logs/exports, backups, keys và
   giới hạn còn lại. Không cần người dùng gửi lại nguyên tố cáo để xác nhận xóa.
   Không tự chuyển Report terminal hoặc xóa conflict để cho owner review.

Chính sách ưu tiên minimization nhưng không tự cho phép phá invariant. Nếu
nhóm chọn full purge/anonymization context hoặc retirement fingerprint, cần
change request/model/schema/authority/verification riêng trước triển khai.

## 7. Khóa fingerprint, không phải khóa mã hóa nội dung

Đề xuất có inventory key ID/version/scope/custodian/trạng thái và dependency;
giá trị key chỉ ở nơi quản lý secret được duyệt. Tách key Report khỏi JWT_SECRET,
OTP_PEPPER và Sharing; không chọn KMS/provider hay thêm biến bật thật trong M02.
OWASP đề nghị quản lý trọn vòng đời khóa và kiểm soát nơi giữ khóa.
Nguồn: [OWASP Key Management](https://cheatsheetseries.owasp.org/cheatsheets/Key_Management_Cheat_Sheet.html).

| Tình huống | Contract đề xuất / giới hạn hiện tại |
|---|---|
| Tạo key | CSPRNG, riêng mục đích/phạm vi; helper hiện yêu cầu tối thiểu 32 byte. Custodian/nguồn secret/cryptoperiod chưa chốt |
| Rotation | Request mới dùng key active sau khi adapter được duyệt; replay tra đúng key ID cũ. Không viết lại fingerprint/key ID bất biến, không thử key mới để bỏ mismatch |
| Historical key mất/không khả dụng | Hiện replay trả 503; không tạo case thay, suy payload từ dữ liệu đã scrub hay dùng unkeyed hash |
| Key nghi lộ | Dừng dùng cho dữ liệu mới và cô lập/quyết định replay theo incident policy; future compromised-key adapter phải fail-closed. Chưa có điều khiển vận hành hoặc authority để xử lý thật |
| Key retire/destroy | Kiểm dependency replay/backup và mọi bản sao; không tự hủy một key đang cần, cũng không giữ vô hạn chỉ vì chưa chốt policy |
| Hủy key HMAC | Không xóa description/note đang plaintext, không xóa identity/history, không chứng minh cryptographic erasure |

Trong managed JVM không hứa key/token chỉ từng có đúng một bản RAM hoặc được
zeroize tuyệt đối; cấm ghi secret ra log/dump/báo cáo, scope memory và chẩn đoán
cần review. OWASP cũng nêu giới hạn zeroization trong managed runtime và yêu cầu
xử lý cả các bản sao khi hủy khóa.
Nguồn: [OWASP Key Management, destruction](https://cheatsheetseries.owasp.org/cheatsheets/Key_Management_Cheat_Sheet.html#zeroization-and-destruction).

## 8. Backup và restore không làm sống lại nội dung đã xóa

**Đề xuất cho task implementation riêng, hiện chưa có deletion ledger/restore
admission control của Report được duyệt hoặc triển khai:**
- Inventory DB/dump/WAL/replicas/export/key copies và người được truy cập; nơi
  lưu, encryption, quyền restore và bằng chứng hủy còn CHỜ DUYỆT. Không suy từ
  đường dẫn TEMP riêng hoặc custom pg_dump rằng đã mã hóa/tuân thủ retention.
- Theo dõi yêu cầu scrub/disposal tối thiểu bằng cơ chế bền vững đáng tin cậy,
  có kiểm soát truy cập, chống sửa và không mất cùng backup cũ. Không lưu free
  text cũ hoặc tạo thêm kho PII chỉ để chứng minh xóa; thiết kế ledger/authority,
  horizon giữ và chống mất journal phải được duyệt riêng.
- Restore vào môi trường cô lập, intake/read/worker/provider vẫn đóng bằng
  controls được kiểm chứng trước truy cập. Default intake503 hiện tại **không**
  chặn mọi own-content read nếu ACL còn cho phép, nên không đủ làm restore gate.
- Đối chiếu bản restore với trạng thái scrub/disposal mới hơn và dependency key;
  không chỉ so fingerprint với backup rồi kết luận không hồi sinh dữ liệu.
  Thiếu journal, key-policy, actor hoặc bằng chứng scope thì NO-GO, không mở đọc.
- Áp lại quyết định xóa bằng workflow hợp lệ đã được duyệt, assert trực tiếp DB
  và API, thử crash/restart/race/retry, rồi người có thẩm quyền mới xét release.
  Không sửa SQL/credential/owner, force-enable policy hoặc mở provider để diễn tập.
- Xử lý tuổi mọi bản backup, WAL và object versions theo R06; immutable backup
  không sửa được phải hạn chế truy cập và expiry theo policy đã duyệt. Chưa có
  khả năng đáp ứng hạn xóa thì phải ghi rõ trước intake, không hứa xóa ngay.

## 9. Log, bản xuất và bằng chứng xóa

Đề xuất allowlist log chỉ mã sự kiện, outcome/error, version, timestamp, mã job
giả khi diễn tập; identifier thật chỉ nếu mục đích/phạm vi được duyệt. Không raw
description/note, payload, JWT, password, key, connection string, heap dump hoặc
ảnh tố cáo. Mask response không thay kiểm app/proxy/APM/CI và bản xuất trên máy
operator. OWASP khuyến nghị hạn chế dữ liệu nhạy cảm trong log, kiểm truy cập và
áp retention cho cả log/copies/backup.
Nguồn: [OWASP Logging](https://cheatsheetseries.owasp.org/cheatsheets/Logging_Cheat_Sheet.html).

Bằng chứng đề xuất: policy revision, mã phạm vi giả hoặc ID đã được cấp quyền,
thời điểm UTC, số đối tượng thành công/thất bại/còn lại, version/state invariants,
người duyệt/runner và hạn cần xử lý tiếp. Không đính nội dung trước xóa, digest
thật, secret hoặc dump DB vào Git. Chỉ ghi ALL COPIES DISPOSED khi inventory có
bằng chứng tương ứng; stopped/restricted/logical scrub không đủ.

## 10. Sổ quyết định cần review

| ID | Quyết định | Trạng thái |
|---|---|---|
| M02-D01 | Mục đích/phạm vi dữ liệu Report thật và người chịu trách nhiệm | CHỜ DUYỆT; M01 chưa có người/kênh |
| M02-D02 | Giá trị và anchor R01–R08, timezone legacy, không reset tuổi bằng copy | CHƯA CHỌN THỜI HẠN |
| M02-D03 | Scrub free text khi case còn mở và tác động lên review/replay/receipt | ĐỀ XUẤT; CHƯA CÓ WORKFLOW |
| M02-D04 | Xác minh chủ thể và phát hiện scope free text ngoài target | CHỜ THIẾT KẾ/DUYỆT |
| M02-D05 | Giữ metadata tối thiểu hay full purge/anonymization; tương thích FK/trigger | CHƯA DUYỆT THAY ĐỔI MODEL/SCHEMA |
| M02-D06 | Authority cho scrub/log/backup/key và kiểm độc lập | CHỜ PHÂN CÔNG/THIẾT KẾ QUYỀN; không role mới |
| M02-D07 | Ngoại lệ giữ dữ liệu, review/release, thời hạn và xử lý quá tuổi | CHƯA DUYỆT; không retention hold tự động |
| M02-D08 | Nơi giữ khóa/custodian/key recovery/scope/cryptoperiod | CHƯA CHỌN; không cài khóa thật |
| M02-D09 | Rotation/compromise/retire và replay khi key mất | CHƯA DUYỆT; giữ fail-closed hiện tại |
| M02-D10 | Backup/WAL/restore gate, journal độc lập, expiry và disposal proof | CHƯA IMPLEMENT/NGHIỆM THU |
| M02-D11 | Log/export inventory, quyền truy cập và thông báo giới hạn xóa | CHƯA DUYỆT VẬN HÀNH |
| M02-D12 | Diễn tập, schema/implementation riêng và sign-off cùng M01/M03–M05 | CHƯA DUYỆT; intake tiếp tục đóng |

Không biến một câu đồng ý lập chính sách thành approval cho các ô trên. Không
điền tên thật, địa chỉ kênh, secret hoặc ngày ký thay nhóm.

## 11. Kiểm chứng của phiên lập tài liệu

[Checklist M02](report-ops-m02-acceptance-checklist.md) phân biệt bằng chứng cũ,
regression mới và test policy chưa làm. H2 fast `mvn clean install` trên bản sao
TEMP/provider mock, JVM UTC/halt-on-DDL-error: **1782/1782 PASS, 129 suites,
0 failure/error/skipped, BUILD SUCCESS**, 10:09, runner exit 0. XML/log/summary
khớp; hash 799 đầu vào trước/snapshot/sau giữ nguyên, không lỗi DDL. Có loại trừ
rõ 20 file suite tag `postgres-concurrency`; không coi là H2 không lọc hoặc native
PostgreSQL acceptance. Source hiện tại cũng khớp bản M01, gồm 17 file SQL.

Không có test M02 runtime mới hoặc lượt PostgreSQL/curl mới. 10 gate và 24 ca
policy chưa nghiệm thu; retention/disposal/key/restore gate M02 chưa triển khai,
không được gắn nhãn PASS từ test nền. Hai docs mới + memory, không source/config/
schema/ERD/DB mới, không mở Report thật hoặc commit/push.

Bằng chứng riêng tại `%TEMP%\vietlineage-report-m02-1792056652386\summary.json`
và `h2-fast.log`. Root test được hạn chế ACL và vẫn lưu; không physical purge,
không áp/gia hạn deadline Sharing cho bộ này hoặc tự tạo cleanup/reminder job.

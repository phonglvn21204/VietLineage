# REPORT-OPS-M03 - Transport test-only

Ngày 15/10/2026. Tiếp tục admission adapter theo thông số M03-TEST-01 đã duyệt.
Chỉ backend loopback riêng, dữ liệu giả và PostgreSQL 16 TEMP mới. Đây không
phải approval vận hành, không mở intake thật và không thay API/DTO/ACL/schema.

## Phạm vi triển khai

Bốn lớp mới đều ở `src/test/java/.../module/moderation`, không có bean hoặc
positive transport policy trong application artifact:

- `ReportTestProtocol`: dùng nguyên HTTP/1.1 parser Tomcat 10.1.20 đang có;
  processor extension cung cấp socket hiện tại, utility scheduler và callback
  ngừng drain body. Không reflection, parser HTTP tự viết hoặc dependency mới.
- `ReportTestTransport`: envelope trước security, body reader sau security;
  chỉ được đăng ký tường minh bởi launcher test. Không env switch bật guard
  trong ứng dụng thật. Runtime không chứng minh được socket/peer loopback
  trả503; launcher kiểm owned TEMP/source/JDBC/data_directory/PG16 trước test.
- `ReportTestTransportTest`: unit boundaries, cancellation fence, response
  overflow/reset/writer/sendError và unread-body rejection.
- `ReportTransportHttpVerification`: register/mock OTP/verify/login qua curl,
  bốn principal giả khác nhau; active quota scope chỉ trên DB mới của runner.
  Fault injection chọn từ RAM phía server, không bằng header do client gửi.

`scripts/Verify-Donation01F.ps1 -VerifyReportTransport` tạo DB/backend mới,
không8080/15433/5432. Có thể kết hợp full regression hoặc diagnostic-only.
Runner không dùng credential/provider thật; JWT qua RAM/stdin, request UTF-8
không BOM, response đọc/parse sau khi đo status rồi mới xóa private curl files.

## Hành vi được kiểm tra

- Body create/start/conclusion32/4/16KiB, inclusive boundary và actual byte
  counter khi chunked/không có Content-Length. GET/HEAD không nhận body.
  UTF-8 decoder strict; reject charset khác UTF-8 và body nén với415.
- Giữ raw String8192 UTF-16 units và validation DTO hiện có. JSON padding đúng
  32KiB(create)/16KiB(conclusion) qua transport nhưng bị domain400
  `REPORT_INVALID_INPUT`, không charge/transition. Không nới raw cap để tạo201.
  Start đúng4KiB và create/conclusion hợp lệ nhỏ hơn vẫn thành công.
- URI4KiB/query2KiB đo representation từ Servlet, header field chuẩn hóa8KiB,
  tối đa64 field kể cả lặp. Connector thực tế được attest: loopback,
  raw request-line+headers chung16KiB,64field; không nhân trần theo tầng.
- Body idle2s và absolute5s độc lập. Timer đóng socket, không ngắt/giết thread,
  không hoàn attempt hoặc release permit. Timer đã cancel được fence để không
  đóng nhầm request keep-alive tiếp theo. Lỗi đọc body đóng kết nối ngay.
- Request bị từ chối khi còn body chưa đọc: response lỗi có giới hạn được
  flush trước, Connection close và callback disable body swallowing; không đợi
  client gửi hết body hoặc coi phần còn lại là request keep-alive mới.
- Capture response tối đa1MiB. Overflow sticky cả khi writer nuốt IOException,
  reset/flush hoặc lỗi serialization: không trả partial200/201. Body thành
  công chỉ copy sau khi chain hoàn tất; execution timer còn hiệu lực qua copy/
  flush. Reset/sendError không lộ phần output cũ; privacy headers giữ no-store.
- Execution10s tính từ lúc vào envelope sau khi parser nhận headers, không
  phải connect/header deadline. Đóng client không có nghĩa domain rollback.
  Native test giữ worker sau domain commit bằng latch: socket đóng, charge
  còn và permit còn; chỉ release sau khi chain thực sự trở về. Retry cùng
  request trả đúng case cũ, không thêm case charge.

## Bằng chứng focused cuối

Root `%TEMP%\vietlineage-donation01f-transport-focus6`, restricted ACL, retained.

- Unit21/21 mỗi lượt H2/PostgreSQL settings,0failure/error/skipped,
  BUILD SUCCESS. Đây là unit tests, không gọi21ca này là native DB tests.
- Standalone native PostgreSQL16.15: **30/30ca PASS**,40curl requests và9raw
  socket requests; không cộng49request hoặc30case vào số Maven JUnit.
- Chunked over-cap được quan sát thật: Content-Length=-1, TE=chunked.
  Sau cả đợt:3case/3charge,0permit. Provider ngoài không được gọi, trừ mock
  mailbox phục vụ xác minh các tài khoản giả mới.
- Measured execution10060ms, idle2014ms, body absolute5015ms ở focused cuối.
  Đây là samples loopback, không p95/SLA hoặc load test. `HTTP=0` trong artifact
  nghĩa không có HTTP response/client connection closed, không status HTTP0.
- Một normalized header đúng8KiB/64header qua parser rồi401 vì không JWT;
  field vượt1byte431. Header65 và combined raw budget quá lớn trả400 từ
  Tomcat, không giả thành Spring JSON431. URI/query vượt trần414.
- Oversized Content-Length chỉ gửi headers và chunk lớn chưa gửi hết đều413
  rồi đóng kết nối, không drain tiếp. Body timeout đóng kết nối không payload.
- Bounded-error500 sau domain commit vẫn giữ charge; replay200 đúng case.
  Không partial success; strict parser kiểm không có JSON/data nối đuôi.
- Log standalone cuối0ERROR. Old817POM/src inputs và19SQL nguyên byte,
  bốn test files mới; total821inputs khớp snapshot/workspace.

## Full Maven release

Root `%TEMP%\vietlineage-donation01f-transport-release`, source snapshot821inputs.
`mvn clean install`, JVM UTC, halt-on-DDL-error và provider mock:

| Lượt | Tests/suites | Kết quả | Thời gian |
|---|---|---|---|
| H2 fast | 1849/135 | 0failure/error/skipped, BUILD SUCCESS | 03:18 |
| PostgreSQL16.15 legacy V1-V9 | 2071/156 | 0failure/error/skipped, BUILD SUCCESS | 08:45 |
| PostgreSQL16.15 fresh V1-V6 | 2071/156 | 0failure/error/skipped, BUILD SUCCESS | 08:47 |

Hai PostgreSQL test-case sets bằng nhau; PG-only222/H2-only0. H2 loại rõ
`postgres-concurrency`, không thay native race proof. Full profile PostgreSQL
vẫn gồm unit tests; không gọi tất cả2071case là trực tiếp truy vấn PostgreSQL.
Không cộng focused/HTTP hoặc hai lần chạy cùng case set thành unique tests.

Native fresh standalone transport cuối **30/30PASS**,40curl+9raw socket
requests,0failure;3case/3charge/0permit,0ERROR ở server. Measured execution
10060ms, idle2020ms, absolute5022ms. Không cộng kết quả này với focused30 thành
60case khác nhau. Report regression143HTTP+21restore+7default=171case/
217request,8routes và6constraint probes PASS; archive403528bytes đọc/restore
được,72tables/63sequences/13reports/18sealed histories/40actors, full row/
sequence/schema fingerprints bằng nhau. Đây không phải stale-restore recovery.

Baseline11, Donation132HTTP/168request+16restore/10SQL, Website124HTTP/
133request+14restore/5default/4SQL đều PASS. Các provider chỉ mock, không real
bank/proof/Goong/Twilio/storage. Full135/156/156suite XML đều xác nhận JVM UTC
và halt-on-DDL-error=true, log/XML/summary counts khớp.

Runner release exit0,821inputs khớp snapshot/workspace; đối chiếu trước full
run với old817inputs gồm19SQL PASS,4testfiles mới/0old-source-change/0delete.
Chỉ runner/report/memory
ngoài các file test được sửa trong lượt này; không config/POM/ERD. JAR Maven
đã cài có application/admission classes,0test-transport và0synthetic-policy
entries. Artifact scan938log/XML/txt của release:0JWT lexical matches,
0ERROR standalone transport; helper0/postmaster absent/15442free. Focus6 scan
18files cũng0JWT matches/0ERROR. Không coi lexical scan là formal secret audit.

Git cuối: `feat/clan-member-onboarding`, HEAD
`7043e8c96d20b78eb1de05a8ed9ef2f3b0104a72`,12tracked modified/45untracked
entries gồm work có sẵn,0staged; `research/` untracked/không bị sửa/commit.
Các root focus6/release retained với restricted ACL; cleanup ở đây chỉ dừng
process của test, không xóa artifacts hoặc tự áp retention48h/Sharing cutoff.

Giới hạn final artifact audit: POM trong snapshot admission/focus6 TEMP cũ
không còn đọc được ở lần kiểm cuối, nguyên nhân UNKNOWN. Không khôi phục/xóa
hay tự dựng lại bằng chứng cũ. Old816src còn đọc được và19SQL vẫn bằng byte;
POM workspace bằng snapshot release hiện tại. Kết quả đối chiếu817trước full
run và821release/workspace cuối là hai lần kiểm khác nhau, không khẳng định
đã tái đọc được old POM ở final. TEMP không thay kho lưu evidence bền vững;
chưa phê duyệt retention/disposal hoặc xác minh đầy đủ mọi artifact cũ.

## Diagnostic không tính vào kết quả cuối

Các root transport-focus1..5 giữ nguyên, không chỉnh log hoặc cộng rerun vào
unique test count. Những giả định runner đã sửa:

- Envelope status Clan khác HTTP201; chỉ áp assertion status=envelope cho
  Report, không đổi API Clan.
- Padding32/16KiB không tự là business-valid vì raw String cap8192 vẫn giữ.
- Idle timeout ban đầu vẫn bị connector drain body sau filter return; native
  raw socket tái hiện client timeout. Sửa abort socket và stop swallowing.
- Coyote DISABLE_SWALLOW_INPUT action còn đánh dấu error state, gây error
  dispatch phụ/status401 hoặc ERROR logs. Bản cuối gọi protected swallowing
  callback của processor, giữ Connection close/response commit và không đổi
  error state. Native cuối phải sạch ERROR và response parser phải hết input.

Không sửa production Report/source hoặc hạ assertion timeout để che lỗi.

## Giới hạn và NO-GO

- Không phải đủ P12-P19 hoặc toàn32M03/18native acceptance. Header8KiB hiện
  đo field chuẩn hóa; Servlet không giữ đầy đủ raw OWS. Chưa chứng minh trần
  riêng cho mọi raw field/padding/folding. Raw total16KiB là budget chung cả
  request line; không hứa nhận đủ16KiBheaders cộng4KiBURI và2KiBquery.
- Chưa duyệt/enforce header/connect/pool acquisition deadlines, connection/
  thread/queue counts, proxy/TLS/topology hoặc end-to-end wire write SLA.
  Reuse scheduler Tomcat không chứng minh queue/capacity đã đủ. Envelope bị
  từ chối trước security không vào quota; parser/header/TCP work không được
  certified bởi admitted-permit count.
- Permit completion là completion của security/domain/serialization chain,
  không chứng minh mọi connector/socket work đã dừng. Outer response copy/
  flush và connector teardown không là proof trần mọi TCP request đồng thời.
  Latch test chỉ chứng minh không reclaim khi inner worker còn bị giữ.
- Response byte cap không bound history/context/query materialization cost,
  count scan hoặc tổng memory/CPU. Chưa load/SLA, exhaustive framing/OWS/
  slow-reader/error-dispatch acceptance hoặc native Asia/Ho_Chi_Minh mới.
- Chưa hai JVM/crash/orphan recovery/stale-restore reconciliation/cleanup48h/
  boundary100000committed charges/Retry-After toàn runtime. Không timer trả
  permit, reset quota, tự xóa evidence hoặc đổi retention của Report/Sharing.
- M01 người/kênh/quyền, M02 retention/key/backup, M04 provenance/action và M05
  rollout vẫn chưa duyệt. Intake Report thật503/UNKNOWN/no real action giữ;
  default này không được mô tả thành gate503 cho mọi own-content read.
  Sharing thật đóng, Donation bank/proof mock. Không DB đang dùng, IntelliJ,
  real provider, FE, ERD, research change, commit hoặc push.

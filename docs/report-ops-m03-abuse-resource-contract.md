# REPORT-OPS-M03 - Contract chống lạm dụng và giới hạn tài nguyên

Ngày 15/10/2026. Branch `feat/clan-member-onboarding`, HEAD `7043e8c`.

**CONTRACT LỊCH SỬ; ADMISSION TEST-ONLY ĐÃ CÓ, TRANSPORT/VẬN HÀNH CHƯA NGHIỆM THU.**

Bảng HIỆN CÓ bên dưới là snapshot khi lập contract. Sau approval
thông số/schema, foundation và admission adapter test-only đã được triển khai;
trạng thái/kết quả mới nhất ở [báo cáo admission](report-ops-m03-admission-verification.md).
Không suy từ đó rằng transport/recovery hoặc vận hành Report thật đã được duyệt.

Khi lập contract, người dùng mới duyệt việc thiết kế, chưa chọn thông số.
Cập nhật15/10: [M03-TEST-01](report-ops-m03-test-01-parameters.md) đã được duyệt
bộ thông số test, gồm token bucket/cửa sổ trượt và PostgreSQL16 TEMP; chưa duyệt
[schema](report-ops-m03-quota-schema-plan.md) ban đầu chưa duyệt. Approval tiếp theo
đã cho phép foundation4bảng/V9-freshV6/guard6 và accounting cùng Report TX, chỉ
PG16 TEMP mới; [kết quả thực thi](report-ops-m03-quota-foundation-verification.md)
tách riêng với contract này. Limiter/transport activation vẫn chưa được thực thi.
M01 chưa có người/kênh xử lý độc lập; M02 chưa chốt retention/key/backup thật.
Giữ intake thật đóng. Các kết quả M03 runtime trong tài liệu vẫn chưa nghiệm thu.

## 1. Phạm vi và trạng thái

Phạm vi lúc lập contract chỉ docs và memory; không Java/test/config/POM/schema/ERD mới, DB hiện tại,
restart IntelliJ, provider thật, dữ liệu thật, commit/push hoặc benchmark tải.
Giữ nguyên tám route, bốn target, DTO, lifecycle, owner/member ACL, HMAC/replay,
history/context và named constraints. Không thêm dashboard, admin, exemption,
endpoint quota hoặc quyền xem ai đã Report. Không lấy quota làm căn cứ review.

Các quy tắc dưới đây có nhãn **ĐỀ XUẤT**, chưa cưỡng chế runtime. Chỉ hàng ghi
HIỆN CÓ mới mô tả code hiện tại; test nền PASS không là nghiệm thu M03.

| Căn cứ | HIỆN CÓ | Không chứng minh |
|---|---|---|
| [Controller](../src/main/java/com/company/project/module/moderation/controller/ReportController.java) | 3 POST submit/start/conclusion; 5 GET own-list/detail, queue/detail/history | Có ingress byte/slow-body/rate limiter cho tám route |
| [ReportInput](../src/main/java/com/company/project/module/moderation/support/ReportInput.java) | Raw String.length tối đa 8192 đơn vị UTF-16, strict duplicate/unknown/trailing JSON; field text tính code point; JSON MIME, GET không body, query allowlist | Đã chặn bytes trước khi body được nạp vào String hoặc có absolute timeout |
| [ReportPages](../src/main/java/com/company/project/module/moderation/support/ReportPages.java) | size 1..100, offset tối đa 100000, sort submittedAt DESC/id DESC, context cap 256 | Page nhỏ đồng nghĩa query/count/row-lock/serialization luôn rẻ |
| [Service](../src/main/java/com/company/project/module/moderation/service/impl/ReportServiceImpl.java) | Own replay trước intake mới; create TX và projection TX tách nhau; metadata read 40001 retry tối đa một lần sau TX kết thúc | HTTP lỗi luôn có nghĩa case chưa commit, hoặc đã có durable quota accounting |
| [Policy](../src/main/java/com/company/project/module/moderation/support/ReportPolicy.java), [default policy](../src/main/java/com/company/project/module/moderation/support/UnapprovedReportPolicy.java) | requireIntake hiện trả 503; không adapter quota/key/action thật | Interface void hiện tại tự cung cấp reservation/commit outcome hoặc multi-key atomicity |
| [DB error classifier](../src/main/java/com/company/project/module/moderation/support/ReportConstraintViolation.java), [handler](../src/main/java/com/company/project/module/moderation/exception/ReportExceptionHandler.java) | Unique/FK cần đúng named constraint và SQLSTATE; unknown error không giả conflict; chưa có factory 429/413/431 cho M03 | Được catch mọi DB exception thành 429/409/503 |
| [SecurityConfig](../src/main/java/com/company/project/common/config/SecurityConfig.java), [privacy headers](../src/main/java/com/company/project/module/moderation/controller/ReportPrivacyHeaders.java) | Report cần authentication; app filter no-store/no-referrer | Response do connector/proxy sinh trước filter cũng có JSON/privacy headers |
| [LocalSharingTransport](../src/main/java/com/company/project/module/website/support/LocalSharingTransport.java), [runtime](../src/main/java/com/company/project/module/website/support/LocalSharingRuntime.java) | Guard local explicit-registration, path Website/Sharing và số đo riêng | Report được bảo vệ theo các cap đó hoặc được phép bật lại Sharing |

[Contract 01A](report-01a-business-api-contract.md) đã dự kiến 429 quota/503 store
unavailable, nhưng M03 vẫn chưa triển khai. [01C](report-01c-api-verification.md)
và [01D](report-01d-http-verification.md) không là production transport/load proof.
Không import limiter Website hoặc chia sẻ counters/keys giữa domain để mở Report.

## 2. Mô hình quota và phạm vi thông số đã duyệt

Các giá trị có trong [P01..P24](report-ops-m03-test-01-parameters.md) đã được duyệt
chỉ cho test, không tự điền mọi biến còn lại bên dưới. Không lấy 0, vô hạn,
default framework, số OTP/Donation/Sharing hoặc fixture làm approval cho mục
còn thiếu. Schema/guard/clock/cleanup/runtime proof vẫn chờ duyệt và kiểm thử.

| ID | Nhóm ngân sách cần duyệt | Scope và tác dụng đề xuất |
|---|---|---|
| M03-Q01 | Pre-auth peer/global admission: N_PEER/W_PEER, C_PEER, N_GLOBAL | Bảo vệ trước auth/body allocation; peer chỉ từ topology tin cậy, bounded cardinality. Không nhận userId hoặc IP do client tự khai làm identity |
| M03-Q02 | Authenticated attempt: N_ATTEMPT/W_ATTEMPT/B_ATTEMPT theo nhóm route | Principal đã xác minh; tách read/write và bảo vệ HMAC replay. Không cho replay vô hạn chỉ vì không tạo case mới |
| M03-Q03 | Case mới commit: N_CASE_USER_CLAN/W_CASE | Theo actor + clan đã xác thực scope, chỉ winner thật được tính một lần; không đếm theo HTTP 201 hoặc raw requestId tùy ý |
| M03-Q04 | Clan/global intake budget: N_CASE_CLAN, C_OPEN/C_TOTAL | Quyết định fairness/storage khi nhiều thành viên gửi; tránh một actor làm cả clan mất quyền báo. Không lộ số người/case hoặc tự chặn receipt/read vì write budget hết |
| M03-Q05 | In-flight/work/pool budget: C_INFLIGHT/T_WORK/T_DB/T_LOCK | Giới hạn concurrency, chờ connection/lock, work và retry; không chỉ requests/phút; không biến timeout thành command retry không giới hạn |
| M03-Q06 | Dung lượng limiter store: C_KEYS/C_ROWS/TTL_COUNTER/C_CLEANUP | Counter store phải hữu hạn, expiry/cleanup có chi phí hữu hạn, không evict live budget để cho phép lại hoặc tạo key theo mọi path/UUID/header |
| M03-Q07 | Chi phí read/history/context/response: C_READ/B_RESPONSE | Count, ACL refresh, contexts, histories và serialization cũng có ngân sách; không truncate context hoặc nội dung để biến UNKNOWN thành SUFFICIENT |
| M03-Q08 | Window/revision/restart/recovery controls | Trusted time, clock skew, sửa policy/cap, restart/two-JVM/restore; không reset usage do deploy, đổi key ID, case terminal hoặc reset password |

Ngưỡng clan/global có rủi ro gây từ chối tập thể; không tuyên bố chống DoS hay
công bằng chỉ từ per-user counter. M03-Q04 cần tiêu chí và cơ chế vận hành riêng,
không tự thêm privileged bypass cho owner hoặc người được gọi là admin.

OWASP API4 phân biệt giới hạn tốc độ với giới hạn payload, thời gian, memory,
concurrency và số bản ghi trả về. M03 dùng các chiều đó làm khung kiểm kê, không
coi chúng là con số mặc định cho VietLineage.
Nguồn: [OWASP API4:2023](https://api-security.owasp.org/editions/2023/en/0xa4-unrestricted-resource-consumption/).

## 3. Accounting, duplicate và transaction

Đề xuất tách hai lớp có semantics khác nhau:
- **Attempt admission:** một request được lớp tương ứng nhận sẽ tiêu thụ budget
  chống spam theo policy. Retry HTTP là attempt mới; internal retry của cùng
  request không tự charge thêm. Domain rollback không hoàn lại attempt đã nhận.
  Lỗi syntax/auth bị lớp nào chặn phải có bảng charge rõ; không ghi counter clan
  theo ID chưa kiểm quyền hoặc tạo key từ claims của JWT chưa xác minh.
- **Committed-case usage:** chỉ tăng cùng commit tạo case mới. Replay, request
  mismatch, duplicate-open, failed audit hoặc rollback không tạo usage mới.
  Có thể dùng reservation tương lai, nhưng mọi finalize/release/crash recovery
  phải chứng minh đúng; không có reservation table/API được duyệt trong M03.

| Kết quả domain trong một attempt đã được nhận | Usage case mới đề xuất | Điều phải giữ |
|---|---|---|
| Tạo Report/history/context/audit commit | +1 đúng scope/window | Một commit, kể cả response mất hoặc projection sau commit gặp lỗi |
| Replay đúng key/payload | +0 | Current ACL/receipt, không phục hồi content; vẫn bị attempt/work limit |
| RequestId reused khác payload hoặc open duplicate | +0 | Existing 409/binding/context giữ, không overwrite hoặc query lộ target |
| Audit/DB lỗi trước commit | +0 | Atomic rollback case/history/audit và case usage; attempt admission không bị domain rollback xóa |
| Hai request cùng binding, một winner và một replay | Tổng +1 | Không charge hai lần khi loser mở TX mới để replay sau constraint failure |
| Hai target khác nhau tranh slot cuối | Tối đa một commit nếu cap chỉ còn một | Atomic multi-key budget, không count-then-insert TOCTOU |
| Start/conclusion thành công hoặc stale/conflict | +0 case mới | Ngân sách command attempt riêng, không đổi quyền/version để retry cho qua |
| Case terminal rồi gửi case mới | Case mới vẫn chịu window hiện hành | Terminal không reset usage của case đã tạo, không xóa history để giải phóng quota |

Đặc biệt, source submit hiện commit create trước transaction dựng receipt cuối.
Vì vậy không suy usage từ status HTTP: lỗi sau commit không làm case biến mất.
Client retry cùng requestId/payload qua replay; không khuyên đổi requestId để
né lỗi truyền tải. POST start/conclusion hiện dùng version, không có requestId
riêng; timeout sau commit phải kiểm trạng thái hiện tại, không blind repeat.

**Đề xuất durable/atomic:** budget cần dùng chung giữa instance, đổi policy và
restart phải có semantics; memory map mỗi JVM không đủ. Multi-key reservation
all-or-none, khóa theo thứ tự đã thiết kế thống nhất với domain, đọc fresh sau
khóa; không giữ quota locks qua I/O mạng/storage/provider. Các khóa và DB work
liên quan target phải khớp domain order, không định nghĩa lock order mới chồng
vào tree/Report/context chỉ trên giấy. Quota query, expiry,
cleanup, overflow và slot allocation phải có bound và native race tests.

Nếu store đầy/lỗi/không có policy cần thiết: fail-closed với operation bị ảnh
hưởng, không cấp allow bằng fallback local hoặc xóa counter chưa hết hạn. Chỉ
những lỗi store đã phân loại được mới map unavailable; bug/DB lỗi không liên
quan vẫn giữ xử lý thật, không catch-all 429/409. Không mở real policy để thử.

## 4. Thứ tự kiểm tra và không tạo kênh lộ dữ liệu

Pipeline đề xuất cho task implementation riêng:
1. Ingress/connector kiểm framing/header/URI/body/time/concurrency đã duyệt;
   bảo vệ trước cấp phát body không giới hạn, không dựa Content-Length một mình.
2. Auth và coarse admission theo trusted peer/global; sau đó dùng verified
   principal cho authenticated attempt budget trước HMAC/DB work đắt tiền.
   Chốt thứ tự cụ thể theo topology, không đổi permitAll/SecurityConfig ở M03.
3. Parse/validate theo DTO/query hiện có, không làm rộng lý do/target/status.
4. Own replay đã có phải vẫn được nhận diện trước new-intake gate/domain target
   lookup khi phù hợp; replay không cần target còn sống nhưng cần historical key.
   Thiếu key giữ 503, không coi payload là request mới; cap replay không được
   biến thành oracle về report/target/clan của người khác.
5. Chỉ request mới đủ ACL/target/policy mới xét budget clan/business/capacity và
   commit nguyên tử; không tạo counter theo foreign clanId chỉ để trả 403/404.
6. Projection/response vẫn recheck current ACL/hold. Error không chứa raw body,
   người gửi, target facts, counter nội bộ hoặc tên constraint/SQL.

Khi request nằm trong các bound được duyệt, giữ regression 401/403/404 và current
error ordering. Early transport/coarse rejection có thể xảy ra trước auth nhưng
không được tiết lộ existence; test đầy đủ phân biệt hai lớp, không hứa mọi request
malformed/oversized đều đi tới controller hoặc trả JSON.

## 5. Transport contract cần duyệt riêng

| ID | Control đề xuất | Mục cần chốt / bằng chứng |
|---|---|---|
| M03-B01 | Byte bound trước materialization cho từng POST | B_CREATE/B_START/B_CONCLUSION, inclusive boundary, UTF-8/charset policy. String.length/code point hiện có vẫn là validation riêng, không thay ingress byte bound |
| M03-B02 | Header/URI/query bounds tại connector/proxy | B_HEADERS/B_ONE_HEADER/C_HEADERS/B_URI/B_QUERY; kiểm cả Authorization, không echo giá trị; không tự áp 8 KiB từ Sharing |
| M03-B03 | Actual bytes, framing và encoding | Chunked/no Content-Length vẫn bounded; conflict Content-Length/Transfer-Encoding bị trusted connector từ chối, không tự parser HTTP. Đề xuất reject compressed Content-Encoding thay vì nạp trước rồi kiểm; charset/MIME cuối cần duyệt |
| M03-B04 | Header/read idle và absolute body deadline | T_CONNECT/T_HEADER/T_IDLE/T_BODY; slow drip dưới idle vẫn phải đạt absolute bound. Không gọi connector idle 5 giây của Sharing là Report wall-clock timeout |
| M03-B05 | Execution/DB wait/connection/memory bounds | Q05/Q07 và pool/wait/response budget; dừng chờ không đồng nghĩa DB đã rollback hoặc client timeout hủy TX. Kiểm trạng thái sau commit/crash |
| M03-B06 | Read/response/history tối đa và scope filter | Giữ DTO/no paging endpoint mới, không cắt list/note/context im lặng; nếu không đảm bảo bound cần reject trước khi trả partial hoặc change request riêng. History repository hiện trả List không page, không hứa response luôn nhỏ |

Tất cả control phải được attestation trên runtime/topology đúng, không chỉ set
property hoặc MockMvc request mock. Hợp đồng giữ eight routes; nếu tương lai cần
thay DTO/schema/endpoint để đạt bound, dừng và xin scope approval riêng.

Không tải lại/thu body vào log hoặc successful-response cache để phục vụ quota.
Giới hạn response không làm rollback command đã commit; phải kiểm outcome qua
state/replay/version, không tự trả success cho body bị cắt.

## 6. HTTP lỗi và Retry-After

Đây là mapping **đề xuất M03**, không phải error factory đã có trong Report.
Mã symbolic mới cần review khi triển khai, không thêm vào source trong phiên này.

| Điều kiện | HTTP đề xuất | Quy tắc |
|---|---|---|
| Quota/rate cap đã biết bị hết | 429 | Dùng mã rate-limit allowlist sau approval, no-store; không lộ remaining/quota clan/case hoặc actor khác |
| Policy/store/capacity admission cần thiết không khả dụng | 503 | Không giả quota exhausted hoặc allow; không giả thời điểm hồi phục nếu không biết |
| Body vượt byte cap | 413 | Không đọc/nạp toàn body rồi mới reject, không echo payload |
| Header/URI quá lớn | 431 / 414 | Tùy lớp connector/proxy đã chốt; không hứa Spring JSON/filter headers đã chạy |
| Receive deadline hết | 408 hoặc đóng kết nối theo profile được duyệt | Phân biệt network receive timeout với execution timeout/commit outcome; không buộc mọi disconnect có JSON |
| MIME/compression bị policy không hỗ trợ | 415 | Chỉ policy đã duyệt; không làm rộng current JSON media validation |
| Invalid input/query/GET body | 400 | Giữ current semantics nếu đến application và trong ingress bound |
| Auth/ACL/version/request binding/DB integrity | Current 401/403/404/409 hoặc lỗi thật | Không remap lỗi không liên quan thành quota/unavailable để che failure |

RFC 6585 định nghĩa 429 và 431, cho phép Retry-After trên 429 và cấm cache
response 429. RFC 9110 định nghĩa 408/413/414/503 và Retry-After. Các RFC không
chọn quota, identity hoặc thuật toán cửa sổ cho VietLineage.
Nguồn: [RFC 6585 §4–5](https://www.rfc-editor.org/rfc/rfc6585.html#section-4),
[RFC 9110 §15](https://www.rfc-editor.org/rfc/rfc9110.html#section-15),
[Retry-After §10.2.3](https://www.rfc-editor.org/rfc/rfc9110.html#section-10.2.3).

Đề xuất Retry-After chỉ từ deadline/reset tin cậy có scope được phép công bố;
ưu tiên delay-seconds theo profile cần duyệt, làm tròn không âm/không overflow.
Không phát số countdown bịa khi store/time không biết. API app errors giữ
ApiResponse.status khớp HTTP/no-store/no-referrer; ingress errors cần contract
và test riêng, không trả stack trace/URL nội bộ/SQL/raw JWT/header.

## 7. Proxy, cardinality và lưu trữ

- Peer identity phụ thuộc topology M05. Không tin X-Forwarded-For/Forwarded hoặc
  arbitrary userId/header; không tự thêm ForwardedHeaderFilter/trusted proxies.
  NAT/loopback có thể chung budget, không coi một IP là một con người.
- Counter key dùng route group hữu hạn + principal/scope đã xác thực + policy
  window/revision đã thiết kế. Không raw path, query, requestId/payload digest,
  email/phone hoặc token làm label/key gây cardinality vô hạn.
- Hash/HMAC của IP hay actor không tự thành anonymous. Peer/counter/audit/log
  retention và key cần M02; không reuse fingerprint key của Report hoặc key JWT.
- Global capacity, cleanup và full-store behavior phải có số và test rõ. Restart,
  restore counter cũ, tăng/giảm cap và nhiều revision/JVM không được mở budget
  trái policy. Khi không reconcile được phải NO-GO; default intake503 không là
  admission gate chặn mọi read hoặc giải pháp restore của M02.
- Không chọn Redis/table mới/cache eviction library ở task docs. Nếu cần schema,
  config hoặc hạ tầng, xin approval và test DB TEMP riêng; không sửa migration cũ.

## 8. Log, metrics và vận hành

Đề xuất metrics chỉ route group/error group/decision/policy revision hữu hạn,
count và latency tổng hợp; không labels theo user/clan/report/IP/JWT/payload.
Log failure dùng mã/loại lỗi an toàn, không exception message chứa SQL hoặc body.
Tuy vậy metrics tổng hợp nhóm nhỏ vẫn cần review disclosure/retention; không
hứa anonymous. Không thu thêm case text để chống spam hoặc tạo security ledger
ngoài scope. Đối chiếu [M02](report-ops-m02-data-lifecycle-policy.md) trước live.

Owner vượt quota không được đổi role/reset case/delete history để nhận slot mới.
Đầu mối M01 còn thiếu, chưa có incident response/SLA hay break-glass. Positive
policy giả dùng để test không được trở thành environment flag bật thật; bằng
chứng H2 không thay PostgreSQL two-JVM/transport HTTP/load/operational sign-off.

## 9. Sổ quyết định cần nhóm duyệt

| ID | Nội dung | Trạng thái |
|---|---|---|
| M03-D01 | N/W/B cho Q01–Q04 và burst/fairness theo read/write/replay | P02–P10 ĐÃ DUYỆT TEST; không là mọi storage/fairness cap |
| M03-D02 | Attempt vs committed-case accounting, charge khi reject/rollback/response lỗi | P22 ĐÃ DUYỆT SEMANTICS TEST; transaction thiết kế/kiểm thử riêng |
| M03-D03 | Fixed/sliding window/token policy, trusted clock, revision/overflow semantics | TOKEN BUCKET/ROLLING ĐÃ DUYỆT TEST; clock/fixed-point/revision còn thiết kế |
| M03-D04 | Atomic durable store, multi-key/crash/restart/two-JVM và schema/hạ tầng cần thiết | PG16TEMP ĐÃ CHỌN; SCHEMA/IMPLEMENT CHƯA DUYỆT |
| M03-D05 | Cardinality/TTL/cleanup/full-store capacity và privacy counter keys | P20/P21 ĐÃ DUYỆT CHO COUNTER GIẢ; cleanup/privacy thật chưa duyệt |
| M03-D06 | Byte/header/URI/query/MIME/charset/compression B01–B03 | P12–P14/P19 ĐÃ DUYỆT TEST; chưa runtime attestation |
| M03-D07 | Idle/absolute/execution/DB wait/in-flight bounds B04–B05 | P11/P15–P17 ĐÃ DUYỆT TEST; header/connect/pool còn thiếu |
| M03-D08 | Response/history/count/context cost và hành vi khi bound không đạt | RESPONSE1MiB ĐÃ DUYỆT TEST; history/count/context và behavior còn chốt |
| M03-D09 | Topology peer/proxy/IP/NAT và scope/ordering filter | LOOPBACK TEST RIÊNG ĐÃ DUYỆT; filter ordering/production M05 chưa chốt |
| M03-D10 | Error codes/Retry-After/headers và ingress exception profile | 429/413/503 ĐÃ DUYỆT TEST; Retry-After/ingress profile vẫn chờ kiểm chứng |
| M03-D11 | Metrics/log retention, incident owner/monitoring/recovery | CHỜ M01/M02, không hứa SLA |
| M03-D12 | Test approval/schema/limits, finite load plan và sign-off M01–M05 | CHỈ BỘ THÔNG SỐ TEST ĐÃ DUYỆT; schema/load/activation chưa duyệt |

Không biến câu đồng ý lập contract thành approval cho các giá trị/nguồn store.
Không ghi secret, PII, người ký, địa chỉ kênh hoặc ngày ký giả vào repository.
Approval P01..P24 là câu đồng ý riêng sau bảng thông số, không suy ngược rằng
mọi Q/B/D đã hoàn tất. S01..S08 trong schema plan cần duyệt riêng.

## 10. Bàn giao và kiểm chứng

[Checklist M03](report-ops-m03-acceptance-checklist.md) tách test nền và các ca
policy chưa làm. H2 fast `mvn clean install` trên bản sao TEMP/provider mock,
JVM UTC/halt-on-DDL-error: **1782/1782 PASS, 129 suites, 0 failure/error/skipped,
BUILD SUCCESS**, 10:02, runner exit 0. XML/log/summary khớp, không lỗi DDL;
799 đầu vào trước/snapshot/sau giữ nguyên, so với M02 cũng không đổi, gồm 17
file SQL. Loại trừ rõ 20 file suite tag `postgres-concurrency`, không coi H2
là native PostgreSQL/concurrency acceptance.

Không thêm runtime test M03 hoặc chạy mới PostgreSQL/curl. 12 gate và 32 ca
M03 chưa nghiệm thu; chưa implement quota/capacity/transport/metrics policy.
Chỉ hai docs + memory trong repo, không sửa source/config/schema/ERD, không
tác động DB hiện tại/IntelliJ/provider thật hoặc commit/push. Real Report đóng.

Bằng chứng riêng tại `%TEMP%\vietlineage-report-m03-1792057546696\summary.json`
và `h2-fast.log`. Root vẫn lưu với ACL hạn chế; không physical purge, không tự
áp/gia hạn Sharing deadline cho bộ này hoặc tạo cleanup/reminder job.

Lượt ghi nhận approval M03-TEST-01/schema plan tiếp theo cùng ngày: H2fast1782/
129suites/0failure-error-skipped/BUILD SUCCESS/08:59,runnerexit0,799inputs và17SQL
unchanged,20native-taggedfiles excluded. Không test quota/schema/PG/curl mới,
không mở Report. Chi tiết receipt ở [schema plan](report-ops-m03-quota-schema-plan.md);
không cộng rerun này vào1782 hoặc coi12gate/32case M03 đã PASS.

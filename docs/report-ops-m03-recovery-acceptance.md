# REPORT-OPS-M03 - Checklist recovery/reconcile để duyệt

Ngày16/10/2026. **DRAFT; KHÔNG LÀ SIGN-OFF VẬN HÀNH.**

**Scope tiếp nối:** đã duyệt riêng prototype Recovery-01A test-only,
negative-only. Kết quả/coverage được tách tại
[báo cáo 01A](report-ops-m03-recovery-01a-verification.md); không tự đổi các
gate vận hành hoặc toàn bộ28R-T thành PASS. Không có release/reclaim thật.

**Quyết định MVP tiếp nối16/10:** người dùng đồng ý phục hồi thủ công có kiểm
soát và review; chưa duyệt automatic recovery/reclaim/release hoặc mở Report.
Đọc mục1 của [contract](report-ops-m03-recovery-contract.md), không lập lại
contract. Chưa có operator/reviewer, nguồn trạng thái/freshness hoặc cơ chế
old-work fencing cụ thể được chốt. Ba đầu vào này cần trước implementation
dương, không thay các gate còn lại. Không có recovery service, production
restore read gate, trusted journal/coordinator, quyền hoặc schema mới được
duyệt/triển khai từ quyết định chọn hướng manual.

## 1. Gate trước implementation và release

| ID | Cần có | Trạng thái |
|---|---|---|
| R-G01 | R-D01..R-D12 có quyết định và authority phù hợp | Đã chọn hướng manual MVP; phân công/authority/protocol cụ thể CHỜ DUYỆT |
| R-G02 | Quarantine cô lập read/write/worker trước restore/startup, không dùng Optional.empty làm kill switch | 01A prototype âm test-only; chưa gate/worker integration production |
| R-G03 | Old-work fence và commit outcome proof tách biệt | CHƯA IMPLEMENT/TEST |
| R-G04 | Nguồn freshness ngoài rollback, cut/lineage/coverage và gap detection | CHƯA THIẾT KẾ CỤ THỂ/DUYỆT |
| R-G05 | Toàn bộ attempts/cases/binding/privacy/key state đã reconcile | CHƯA IMPLEMENT/TEST |
| R-G06 | Durable recovery decision, idempotency, concurrency, stale-owner fencing | CHƯA IMPLEMENT/TEST |
| R-G07 | Schema/lock-order/invariants và unknown-error classification được giữ | CHƯA TEST RECOVERY; old migration giữ bất biến |
| R-G08 | RPO/RTO/batch/wait/cost/cardinality và điều kiện stop được duyệt | CHƯA CHỌN, không lấy execution10s làm RTO |
| R-G09 | Evidence/journal minimization, retention, access và disposal M02 | CHƯA DUYỆT VẬN HÀNH |
| R-G10 | PG16/HTTP diễn tập thật và review độc lập cùng M01-M05 | 01A negative drill PG16/curl PASS; full recovery/sign-off vẫn NO-GO |

Một gate thiếu thì không release thật. Người thực thi SQL hoặc clan owner
không tự thành recovery approver; roster trên giấy không tự tạo API permission.

## 2. Test matrix đề xuất

**Chưa nghiệm thu đầy đủ bất kỳ ca nào trong28ca R-T01..R-T28.** Prototype01A
kiểm một phần assertion âm như bảng coverage riêng, không phải28ca đã PASS
và không tự nghiệm thu32M03/18native. Bảng dưới giữ acceptance đầy đủ cần có.

| ID | Tình huống | Assertion cần có |
|---|---|---|
| R-T01 | Real default policy và đủ fake prerequisites | Không tự recovery/activate khi đủ auth hoặc DBmode; intake/key503, UNKNOWN/actionunsupported giữ |
| R-T02 | Quota scope bị bỏ hoặc đổi env/profile | Không coi adapter inactive là quarantine; restore gate độc lập vẫn chặn affected access |
| R-T03 | Restore backend startup/đọc/ghi/replay/worker trước reconcile | Không route/method hợp lệ nào trong scope vượt gate; gate áp trước exposure, không chỉ POST create |
| R-T04 | Đóng ingress khi request/TX đang chạy | Không coi stop nhận mới là old work dừng; chưa release cho tới khi fence/outcome proof đủ |
| R-T05 | PID tái sử dụng/sai handle/session lifetime/instance manifest | Từ chối trước mutation, không dựa PID/heartbeat hoặc UUID do client khai |
| R-T06 | Node cũ pause/partition rồi resume sau recovery | Old work không thể commit/complete trái phép hoặc tạo overshoot; chưa fence được thì NO-GO |
| R-T07 | JVM đã exit nhưng DB transaction có thể còn commit | Chưa free slot theo process exit; phân biệt DB outcome bằng nguồn tin cậy, giữ UNKNOWN nếu thiếu |
| R-T08 | Normal completion lỗi store hoặc async dispatch | Không TTL/manual reset; attempt/charge giữ, chưa có recovery proof thì permit giữ |
| R-T09 | Crash trước domain commit | Report/history/audit/charge rollback, attempt độc lập còn; chỉ xét exact permit sau đủ proof, không refund attempt |
| R-T10 | Crash/response mất sau domain commit | Đúng một case/charge/history/audit, same-key retry đúng receipt/ACL/+0charge sau reconcile |
| R-T11 | Không chứng minh được command commit hay rollback | UNKNOWN giữ quarantine, không kết luận từ HTTP500/missing row hoặc tự retry UUID mới |
| R-T12 | Normal complete với recovery tranh exact permit, cả hai thứ tự | Không free hai lần/xóa permit mới/đổi usage; stale complete vẫn theo semantics được quy định, không fake200 |
| R-T13 | Hai recovery coordinators cùng claim/retry decision | Một mutation hợp lệ, decision idempotent và không split-brain; mất authority giữ closed |
| R-T14 | Recovery crash trước/sau effect commit nhưng trước ack | Resume từ durable decision/cut, không best-effort log-as-proof hoặc apply hai lần |
| R-T15 | Candidate sai instance/scope hoặc còn old work khác | Không partial release khi chưa whole-scope fence; rows ngoài tập duyệt không bị xóa |
| R-T16 | Restore stale mất cả Report và charge mới | External freshness phát hiện dù missing-charge guard hiện tại có thể không phát hiện; không tạo201 mới từ UUID cũ |
| R-T17 | Restore stale chỉ mất debit của anonymous/user failed attempts | Không suy state từ case count, không cấp burst đầy; đủ nguồn reconcile hoặc vẫn đóng |
| R-T18 | Backup epoch/profile/timestamp vẫn khớp nhưng checkpoint cũ | Không pass bằng DB self-attestation/minimumObservedAt cũ; chặn hạ watermark hoặc reset scope |
| R-T19 | Journal/checkpoint thiếu, duplicate/reorder/gap hoặc sai provenance | Chỉ áp protocol thứ tự/idempotency đã duyệt; gap không được skip/đổi cut để xanh |
| R-T20 | Logical dump được gán nhầm WAL chain, physical chain gap/sai timeline | Không claim rollforward/thành công; kiểm loại/lineage trước apply, không chỉnh SQL/checksum/history để khớp |
| R-T21 | Quota reconcile đủ nhưng restore hồi sinh hold/scrub/quyền cũ | Read/replay vẫn đóng tới khi M02/security-state đủ; không dùng quota PASS thay privacy proof |
| R-T22 | Historical fingerprint key mất/retired hoặc binding mismatch | Giữ semantics503/409 hiện hành theo nguồn lỗi; không unkeyed hash, rewrite key ID hoặc dựng Report giả |
| R-T23 | DB clock lùi/nhảy, cutoff boundary và timezone khác | Không reset/refill âm/backdate charge; UTC/Asia selected assertions theo Instant, clock jump thiếu proof giữ closed |
| R-T24 | Sau recovery tạo mới/replay/review/terminal và limits16/4/rolling/open3 | Budget không reset theo instance/generation; retry+0case, attempts đúng, open cap từ Report, không xóa usage còn hiệu lực |
| R-T25 | Guard URL/role/data_directory/port/root sai hoặc DB thật | Từ chối trước connect/mutation; không15433/5432/8080, không provider thật/credential hoặc SQL bypass auth |
| R-T26 | Store timeout/invariant/unknown SQL error hoặc mất proof giữa check/apply | Không catch-all fake429/409/503; stop đúng lớp, không mở dù proof đổi; không bịa Retry-After |
| R-T27 | Log/evidence/quá hạn/response lỗi ngoài kỳ vọng | Không JWT/password/PII/rawSQL; giữ actual status và parse/sanitize trước cleanup, bounded metadata, không dump thành journal; retention chưa duyệt thì không xóa thật |
| R-T28 | Đạt mọi test giả nhưng thiếu M01/M02/M04/M05 sign-off | Real Report/Sharing/provider vẫn đóng, không thêm reviewer/admin/cleanup/migration hoặc đổi dữ liệu thật |

R-T27 là yêu cầu cho harness recovery tương lai. Helper hai-node hiện có đã
ghi rõ hạn chế unexpected-status-before-body-parse trong báo cáo của nó;
task tài liệu này không âm thầm sửa helper hoặc tuyên bố hạn chế đã được fix.

## 3. Cách diễn tập sau approval riêng

1. Tạo root/DB mới, attest canonical source root, role, PG major16 và actual
   data_directory trước kết nối; không reuse DB/evidence cũ hoặc port8080.
2. Dùng mock Mail/Twilio/storage/Goong/bank/proof, dữ liệu giả; nếu test HTTP
   auth thì register/mockmailverify/login thật, JWT RAM/stdin, không SQL sửa user.
3. Chỉ process do harness tạo và có ownership proof mới được điều phối/stop.
   Tối đa hai backend đồng thời; restart tuần tự không bị gọi là crash recovery.
4. Race dùng connection/TX độc lập và gate/latch/barrier có timeout; quan sát
   blocking/commit outcome thật khi cần, chạy hai thứ tự, không sleep hoặc
   transaction bao test để giả serialization. Không đổi clock hệ thống.
5. Positive proof fixture phải có nguồn riêng ngoài snapshot cố ý stale và
   protocol được duyệt. File JSON do test tự viết không chứng minh production
   coordinator/durable journal/authority đã có; mô tả fault model cụ thể.
6. Đo status bằng curl thật, parse body và assert ACL/no-store/redaction;
   disconnect không có HTTP code phải ghi đúng. Không in response chứa token,
   proof key hoặc PII; giữ sanitized diagnostics trước cleanup.
7. Assert DB sau commit gồm state từng scope, amounts/credits/timestamps,
   case/binding/history/audit/charge và permit ownership; count riêng lẻ không
   đủ. Sequence gaps không là rollback failure hoặc bằng chứng không mất data.
8. Snapshot/hash POM/src/SQL trước-sau; test both immutable migration lineages,
   UTC/Asia selected và restart/crash/restore đúng scope. Runtime proof/seed
   không được mutate real DB để làm test xanh hoặc disable trigger.
9. Chỉ đánh PASS ca có assertion thật; báo current coverage theo từng gate.
   Missing external authority/privacy/retention luôn giữ NO-GO dù regression xanh.

Không tự chọn số batch/SLA/journal expiry hay provider từ danh sách này.
Cleanup48h/boundary100000charges/header-connect-pool/history-cost vẫn là task
riêng, không được gom vào recovery acceptance hoặc gắn nhãn đã hoàn tất.

## 4. Bằng chứng nền, không phải recovery PASS

| Nguồn đã có | Đã chứng minh | Chưa chứng minh |
|---|---|---|
| Admission/foundation tests | TX/shape/ownership/rolling accounting và known errors | Recovery coordinator/restore read gate/external freshness |
| Hai-JVM component6ca | Shared slot, restart, kill trước/sau commit giữ attempt/permit | Safe reclaim, all-copy/durable decision hoặc stale restore |
| Hai-node HTTP12nhóm mỗi lineage | Real JWT/curl/shared quota, cleanrestart, replay/rollback/ACL | HTTP crash reclaim/journal replay/freshness đủ |
| Report HTTP/restore/default tổng171case lịch sử | Restore snapshot giữ rows/sequences/schema, default policy | Latest-state reconciliation hoặc rollback-resistant proof |

Các số H2fast1853 và PG2081 mỗi lineage trong báo cáo HTTP là **lịch sử phiên
trước**. Không biến chúng thành test R-T hoặc một lượt PG/curl mới của phiên này.

## 5. Kết quả thực chạy phiên lập tài liệu

`mvn clean install` trên snapshot riêng, JVM UTC/halt-on-DDL-error và mock
providers: **1853/1853 PASS,136suites,0failure/error/skipped, BUILD SUCCESS**,
thời gian Maven22:35, runner exit0. XML/log/summary khớp;136XML suite đều có
UTC/halt-on-DDL-error=true, không DDL error marker. Thời gian này không phải
benchmark hoặc SLA; không phân tích/tối ưu module khác trong task tài liệu.

Loại trừ rõ22file suite tag `postgres-concurrency`; không gọi đây là full
H2 không lọc, native PG proof hoặc test R-T. Không có lượt PostgreSQL/curl,
crash/restore/reclaim mới hoặc provider thật. Các28R-T/10R-G vẫn chưa nghiệm thu.

826POM/src inputs byte-identical trước/snapshot/sau, không thêm/xóa/sửa source,
config/POM/cả19SQL; source inventory và branch/HEAD giữ nguyên. Hai docs mới
và memory là thay đổi riêng phiên này, không sửa runner hay backend hiện tại.

Evidence thực: `E:\SEP_490\target\report-recovery-contract-d8303b5bb58e`,
`source-before.json`, `summary.json`, `h2-fast.log` và
`source/target/surefire-reports`. Root mới ignored/ACL hạn chế, child-process
TEMP/TMP riêng; không đổi user/system TEMP. Không clean workspace target,
đụng artifact cũ hoặc tạo cleanupjob. Root này không là durable evidence và
có thể mất nếu workspaceclean; chưa export/retention/disposal policy.

Quét275file log/XML/txt:0JWT lexical matches, không phải formal secret audit.
Owned Java processes0 sau runner; không khởi tạo PG hoặc backend HTTP standalone.
Git `feat/clan-member-onboarding`, HEAD `7043e8c96d20b78eb1de05a8ed9ef2f3b0104a72`,
12tracked modified/49untracked entries gồm thay đổi có sẵn,0staged và research
tracked0. Không stage/commit/push hoặc thay DB15433/5432/IntelliJ8080.

## 6. Điều kiện bàn giao bước thiết kế

- Hai docs và memory phản ánh source/giới hạn thực, không tự gán R-D approval.
- R-G01..R-G10 chưa nghiệm thu; R-T01..R-T28 PLANNED/NOT TESTED.
- Không source/config/POM/SQL/ERD/DB/provider thật mới; không stage/commit/push.
- Tiếp theo review R-D01..R-D12 và chọn scope implementation riêng; không
  bật cron reclaim, đổi epoch hoặc reset budgets từ câu đồng ý lập tài liệu.

## 7. Ghi nhận hướng manual MVP ngày16/10

Đã cập nhật trực tiếp contract/checklist và memory sau khi người dùng đồng ý
hướng manual có kiểm soát/review. Không lập contract mới, không sửa source,
runner, config/POM/cả19SQL, không thêm test hoặc recovery implementation.
Operator/reviewer, nguồn trạng thái/freshness/coverage và old-work fencing
vẫn CHỜ NHÓM CHỐT. Không chạy procedure/manual SQL, release, reclaim, reset
hoặc mở Report; không coi manual approval là approve-all12R-D/M01-M05.

Theo quy ước build repo, đã chạy `mvn clean install` UTC/halt-on-DDL-error
trên snapshot mới: **1878/1878 PASS,137suites,0failure/error/skipped,
BUILD SUCCESS,03:32, exit0**.137XML có UTC/haltDDL=true, XML/log/summary khớp,
0DDL error marker; loại rõ22file `postgres-concurrency`. Đây là hồi quy H2
hiện có, không test recovery mới, không full H2 không lọc/native race PASS.
Không chạy PostgreSQL/curl/restore mới;39curlPG16.15của01A vẫn là lịch sử.

829POM/src inputs byte-identical trước/snapshot/sau, runner cũng giữ byte;
830inputs gồm cả runner không thêm/xóa/sửa. JAR0test helpers.17local links
trong2docs hợp lệ; quét277log/XML/txt:0JWT lexical match, không phải formal
secret audit. OwnedJava0 sau build; không tạo PG cluster/server riêng mới.

Evidence `E:\SEP_490\target\report-manual-mvp-20261016`: `summary.json`,
`source-before.json`, `h2-fast.log`, `source/target/surefire-reports`.
Root mới ignored/private ACL/childTEMP-TMP riêng, không workspaceclean/
oldartifactchange/auto-purge/export/retention claim; TEMP/target không durable.
Git feat/clan-member-onboarding, HEAD7043e8c giữ,12tracked modified/50untracked
entries gồm thay đổi có sẵn,0staged/research tracked0. Chỉ2docs+memory trong
scope phiên này; không DB15433/5432/IntelliJ8080/provider thật/ERD/research,
stage/commit/push. Mọi gate operational vẫn chưa được nghiệm thu đầy đủ.

# REPORT-01D - Standalone HTTP và retained-row restore

Ngày 15/10/2026. Baseline branch `feat/clan-member-onboarding`, HEAD
`7043e8c96d20b78eb1de05a8ed9ef2f3b0104a72`.

**ĐÃ VERIFIED trên PostgreSQL16 TEMP và backend riêng. Intake thật vẫn503.**

## Phạm vi

Tám route Report hiện có, không sửa API/DTO/ACL/lifecycle/schema hoặc Java main.
Thêm bốn file test-only trong moderation và opt-in `-VerifyReport` trong runner
hiện có. Không đổi POM/config/migration, áp DB đang dùng, restart IntelliJ,
gọi provider thật, commit/push hoặc tác động `research/`.

Harness chạy Spring/Tomcat thật và `curl.exe -sS -o ... -w "%{http_code}"`.
JSON request UTF-8 không BOM, `--data-binary @file`; Authorization qua stdin,
không nằm trong process arguments hoặc báo cáo. Status được ghi sanitized trước
parse và ghi thêm error code allowlist sau parse; không in body login, JWT,
password, OTP, email, phone hoặc target body. Các response/request tạm được đọc,
assert rồi xóa; log kết quả chỉ có nhãn case/status/data/header PASS hoặc FAIL.
Thư mục evidence mới kế thừa ACL giới hạn cho người chạy.

Report dùng DB mới riêng với hậu tố `_report_http`/`_report_restore`, trong cluster
PostgreSQL16 TEMP do runner tạo, không dùng DB của Donation/Website HTTP.
Pre-connection guard kiểm opt-in/URL-role/owned TEMP/source cwd trước JDBC;
trước Spring và sau startup kiểm PostgreSQL16, effective JDBC, data_directory,
role và port. Bind127.0.0.1, Tomcat ephemeral khác8080; Flyway bật/Hibernate
validate. Không kết nối15433/5432 hoặc backend IntelliJ8080.

## Giới hạn policy

- Positive policy chỉ import `SyntheticReportPolicyConfiguration` từ test source.
  SUFFICIENT và source actor là khai báo fixture, không phải provenance thật.
- Case RESOLVED dùng action `SYNTHETIC_TEST_ACTION` và actor/reference chain
  do policy giả khai báo trên target revision thật0->1.
  Việc PATCH target thực tế do owner thực hiện không được biến thành chứng minh
  một actor khắc phục độc lập. Case này chỉ thử kiểm tra cấu trúc/lifecycle.
- Không SQL sửa passwordHash/emailVerified/owner để tạo login hoặc độc lập giả.
  Ba tài khoản giả register -> login403 trước verify -> mock mailbox OTP ->
  verify-email -> login200 -> /me đúng ID và ba ID khác nhau.
- Context thứ ba không import positive Report policy; dùng bean mặc định thật.
  Intake/replay cần key503, owner detail/queue bị che, history404, review403;
  own submitted content còn được đọc nếu current target ACL cho phép.
- Sharing vẫn dùng UnapprovedWebsiteSharingPolicy. Bank/proof/Twilio/Goong/
  storage/evidence đều mock, không có provider interaction trong Report.
- Privacy hold/completion là domain flow thật trên fixture không có file;
  response Report bị che nhưng description vẫn lưu. Đây là residual risk,
  không phải scrub/retention/backup erasure đã hoàn thành.

## Ma trận kiểm thử

| Nhóm | Assertions |
|---|---|
| Tám route | Status thật, JSON envelope/data, no-store/no-referrer; thiếu JWT/sai JWT/REFRESH bị401 trên mỗi route |
| Quyền | Own receipt/content; cross-reporter404; member/outsider owner queue403; cross-clan404; không lộ target body/credential/PII |
| Input | Duplicate/unknown/trailing JSON, unsupported target, GET body, query lạ/lặp/offset, MIME415; không ghi Report |
| Replay | 201 mới/200 cùng key/current receipt; mismatch409/open duplicate409; không tạo thêm history |
| Review | Synthetic start/version/stale409, REJECTED và private note/history, terminal không restart; synthetic RESOLVED; target đổi sau start409 |
| Conflict | Published Website/Post owner, concernsOwner, self-report và stored UNKNOWN không tự nâng trust; owner redaction/history hidden |
| References | Post hide/Website unpublish, member archive/merge/privacy hold/completion qua API thật; replay không phục hồi nội dung hoặc redirect source ID |
| Paging | So ordered census SQL riêng với các trang tĩnh, không thiếu/lặp; filter/count và owner queue redaction; không gọi là paging concurrency test mới |
| Restore | Full rows/sequences/canonical schema trước/sau startup/reads/probes; exact saved Report projections và replay; thiếu historical key503 |
| Native SQL | Named request/open UNIQUE23505; Report/history/actor/audit immutable23514; tất cả probe rollback, fingerprint không đổi |
| Default policy | Không synthetic bean; real intake/key503, queue/detail redact, history404, review403, own receipt vẫn theo ACL |

Không đánh dấu toàn bộ RP01..60 PASS từ số case HTTP hoặc regression.
Native race11/foundation45 và H2 Asia144 của01C là evidence lịch sử riêng;
01D không tự chứng nhận multiprocess, native Asia, mọi race order hoặc live policy.

## Diagnostic

Lượt đầu focused H2 và nativePG16.15 mỗi106/106,6 suites,0F/E/S,
BUILD SUCCESS01:22/01:24. HTTP Report143 case và restore21 case PASS trước khi
native probe dừng; chưa chạy context default hoặc full release trong lượt này.

Probe clone Report đồng thời trùng requestId và open target; DB restore trả
23505 `uk_report_open`, trong khi fixture đòi `uk_report_request`. Đây là lỗi
thiết kế probe, không PostgreSQL business compatibility bug. Sửa test-only:
request probe dùng một target khác cùng tree chưa có Report để chỉ trùng
request key; open probe giữ target và đổi requestId. Giữ yêu cầu exact named
constraint/SQLSTATE, không chấp nhận tùy ý một trong hai constraint và không
sửa DDL/service. Bốn immutable probes trước đó đã PASS; không đếm là đủ sáu.

Runner diagnostic đầu exit1, cluster đã dừng. Failed evidence được giữ, không
đổi nhãn thành full PASS hoặc cộng rerun vào test count cuối.

Diagnostic2: guard unit11/11 trên mỗi cấu hình H2/PG, BUILD SUCCESS32.415s/
31.621s; Report HTTP143/restore21 tiếp tục PASS trước SQL probe. Request probe
đã đổi target nhưng còn giữ open_target_id cũ, bị đúng CHECK23514
`ck_report_open_key` chặn. Sửa tiếp fixture để open_target_id cùng canonical
target mới; không gỡ CHECK hoặc nới assertion. Runner exit1/cluster stopped,
default policy và full regression chưa chạy trong lượt này.

Diagnostic3 đã PASS: Report143 case/189 requests/tám route; restore21 case/
21 requests; default policy7 case/7 requests; sáu named native probes. Guard
unit11/11 mỗi cấu hình H2/PG (cùng unit, không gọi là11 SQL probes), BUILD
SUCCESS31.321s/31.030s. Toàn bộ799 pom/src/resource inputs before/snapshot/after
byte-identical; runner exit0, owned cluster stopped. Full regression chưa chạy
trong lượt diagnostic này; gate release riêng đang thực hiện.

## Kết quả Cuối

Gate release riêng đã hoàn tất, không cộng diagnostic/rerun:

| Gate | Kết quả đã chạy |
|---|---|
| H2 fast clean install UTC/halt-DDL | 1782/1782,129 suites,0F/E/S,BUILD SUCCESS03:24 |
| PostgreSQL16.15 legacy V1..V8 clean install UTC/halt-DDL | 1978/1978,149 suites,0F/E/S,BUILD SUCCESS07:49 |
| PostgreSQL16.15 fresh V1..V5 clean install UTC/halt-DDL | 1978/1978,149 suites,0F/E/S,BUILD SUCCESS07:48 |
| Report HTTP release | 143/143,189 curl requests,tám route,0FAIL/BLOCKED |
| Report restore HTTP | 21/21,21 curl requests,exact saved projections/replay |
| Report default policy HTTP | 7/7,7 curl requests,intake/key503 và redaction giữ |
| Report restored native SQL | 6/6,exact23505/23514 và constraint names,rollback không đổi fingerprint |

H2 loại `postgres-concurrency` công khai, không là full unfiltered H2 hoặc sửa
engine FK anomaly. Không cộng focused/diagnostic/rerun vào số JUnit release.

Tổng Report HTTP171 case/217 requests qua ba phase; SQL6 riêng, không cộng vào
JUnit. Moderation có128 tests trong H2 và184 trong mỗi PG, gồm45 native
foundation và11 native API/concurrency của01C được chạy lại. Hai PG case sets
bằng nhau; PostgreSQL-only196/H2-only0. XML/log/summary khớp, không unexpected
Hibernate DDL failure. H2 Asia không chạy lại ở01D; native Asia NOT TESTED.

Backup Report379171 bytes, custom archive đọc được, restore vào DB mới:
68 public tables/63 sequences,13 Report/18 sealed history/40 context actor.
Toàn bộ rows/sequences/canonical schema khớp trước/sau startup, HTTP reads,
replay và probes; không chỉ fingerprint ba bảng Report. Không tạo dữ liệu mới
khi replay, không đổi lifecycle/amount/target qua negative probes.

Hồi quy riêng: historical baseline11/11; Donationcurl132/168requests,
restore16/nativeSQL10; Websitecurl124/133requests/22route,restore14/default5/
nativeSQL4 PASS. Financial+Website archive riêng384843 bytes; không dùng
archive rỗng Report của hồi quy đó để chứng nhận retained Report restore.
Không chạy lại LOAD hoặc Sharing recovery/multiprocess trong01D.

## Evidence và Bàn Giao

Raw log/dump/fixture chỉ ở owned TEMP có ACL hạn chế, không đưa vào Git.
Stop cluster hoặc ACL không phải physical purge; không tạo cleanup job/reminder,
áp hoặc gia hạn Sharing retention/deadline cho Report artifacts.

- Release: `%TEMP%\vietlineage-donation01f-report01d-release-1792052567507`.
- Green diagnostic: `%TEMP%\vietlineage-donation01f-report01d-diagnostic3-1792052350027`.
- Red diagnostic1: `%TEMP%\vietlineage-donation01f-report01d-diagnostic-1792051762412`.
- Red diagnostic2: `%TEMP%\vietlineage-donation01f-report01d-diagnostic2-1792052128359`.
- PostgreSQL16.15 binary: cached runtime
  `%TEMP%\vietlineage-report01c-pg16-runtime-1792045789820\pgsql\bin`;
  cluster mới do `initdb`/`pg_ctl`, trust-auth role test, chỉ127.0.0.1:15442.

Lệnh gate thực tế dùng `scripts/Verify-Donation01F.ps1` với explicit
`-RunSyntheticDonationTests -VerifyFreshBaseline -VerifyWebsite -VerifyReport`,
Java17/Maven3.9.9 và owned output mới. Runner exit0; kiểm riêng cả bốn root
không postmaster.pid, owned helper0, port15442 bind lại được. Không xóa whole
evidence hoặc báo physical purge PASS.893 release log/XML/txt files ngoài
source được scan high-confidence JWT lexeme,0matches; không in match values.

795 inputs cũ giữ raw byte; thêm đúng bốn test-only files: ReportHttpRuntime,
ReportHttpRuntimeTest, ReportHttpE2EVerification và ReportHttpDatabaseVerification.
799 pom/src/resource inputs before/snapshot/after byte-identical; cả17 SQL trong
src giữ nguyên, gồm13 schema resources và4 fixture snapshots. Không Java main,
POM/config/schema/ERD/domain-writer edits. Task chỉ thêm bốn test files, sửa
opt-in runner, tạo report này và cập nhật memory: bảy files.

Git cuối: branch `feat/clan-member-onboarding`, HEAD7043e8c,0staged;
11tracked modified và30untracked status entries gồm các phần01A–01C có sẵn.
`research/` vẫn untracked/tracked0. Không add/fetch/commit/push, rollout DB hoặc
restart/kill IntelliJ8080; không connect15433/5432 hay gọi provider thật.

M01..M05 (independent reviewer/intake, retention/key/scrub/backup, quota/transport,
verified provenance/action/legacy recovery, staging/live rollout/FE) vẫn chưa duyệt.
Không mở intake thật từ test PASS, không rollout migration lên DB đang dùng.
HTTP expired/deleted-user matrix, mọi race order, Report multiprocess/load,
hard-delete/tombstone HTTP projection và live action verification chưa được
chứng nhận; native foundation restore/constraints không thay các gate đó.

# Recovery-01A - Prototype cách ly bản restore (Test Only)

Ngày 16/10/2026. **Không phải recovery production hoặc sign-off mở Report.**

## Phạm vi

Người dùng đồng ý triển khai bước prototype đã giải thích: chỉ test source,
fake data, mock provider, PostgreSQL16 TEMP mới và backend loopback riêng.
Không duyệt cả12quyết định trong [contract](report-ops-m03-recovery-contract.md).
Không thêm API/schema/quyền/config production, journal, coordinator, fencing
phân tán, reconcile, thu hồi permit hoặc reset budget. Report/Sharing thật
vẫn đóng. Không restart/kill IntelliJ8080, dùng DB15433/5432 hoặc commit/push.

## Thiết kế thực tế

- `ReportRecoveryQuarantine`: class test-source không có mutator/release.
  Các Hint là metadata giả không được xác thực, **không phải proof**. Có thể
  phân loại missing/scope mismatch/stale/incomplete; kể cả đủ mọi nhãn giả,
  luôn còn `RELEASE_NOT_IMPLEMENTED`. Không dùng timestamp, TTL, clock, PID,
  env flag, DB epoch hay quota adapter inactive để cho phép truy cập.
- Filter test-only đăng ký `/*`, mọi dispatcher type, thứ tự sớm nhất trước
  security/quota/body/controller. Trả503JSON cố định không chứa projection,
  `Cache-Control: no-store`, `Referrer-Policy: no-referrer`. Đây là whole-store
  quarantine trong **backend restore test**, không đổi ordering401/403 của
  backend chính. Không có route exemption hay endpoint release/health200.
- `runWorker` chặn callback trước invocation. Diễn tập bằng callback giả trên
  executor thật, kiểm invocation0/mock provider0. Scheduler Event thật được
  tắt từ trước startup. **Không tuyên bố đã tự bọc/chặn mọi worker production**,
  application startup hook, DB client trực tiếp hoặc backend cũ ở máy khác.
- Helper HTTP mới đo actual status bằng `curl.exe -w`, đọc/parse JSON và ghi
  status/envelope/parse-result đã sanitize **trước** assertion status/cleanup.
  Không log response/token/credential. Không âm thầm sửa helper hai-node cũ.

Curl dùng request/response JSON tạm trong root ACL riêng; success response
có token vẫn được ghi tạm bởi `-o` rồi parse/xóa, không tuyên bố token chưa
từng chạm disk. JWT dùng cho request kế tiếp chỉ giữ RAM/truyền stdin, không
đưa vào command line hoặc báo cáo. Dump giữ hash/identity giả, không phải
artifact công khai hay durable journal. Chưa duyệt retention/disposal mới;
không tự purge hoặc áp48h counter/Sharing deadline cho các root này.

Mọi class mới nằm trong `src/test`; không phải component của JAR production.
Không tạo authority từ Hint. Bước tiếp theo không được mở runtime thật chỉ
vì prototype âm PASS; cần các R-D/proof/fencing/privacy decisions riêng.

## Diễn tập PostgreSQL/HTTP

Runner `Verify-Donation01F.ps1 -VerifyReportRecovery` là opt-in mới, tái dùng
guard URL/role/root/data_directory/PGmajor16 và private ACL hiện có. Không
widen URL guard. Nguồn chỉ POM/src vào snapshot mới, không `.env`/research.

Flow đã thực chạy trên legacy V1-V9:

1. Tạo3user giả qua HTTP register → unverified403 → mockmailOTP verify →
   login200; token đúng3ID khác nhau, không SQL bypass credential/gate.
2. Trên DB mới, mở synthetic quota TEST_ONLY theo fixture hiện có. Tạo1case
   và charge; own detail200 là positive control, đợi permit0 thật.
3. Capture fingerprint **mọi row/sequence/schema** rồi pg_dump/pg_restore sang
   DB mới chưa expose. Sau backup, tạo case/charge thứ2 đã commit trên nguồn.
4. Đóng app nguồn trước khi mở listener restore. Restore có1case/1charge,
   trong khi nguồn đã có2/2: bản restore **thực sự stale**. Fingerprint bằng
   snapshot chỉ chứng minh sao chép đúng, không chứng minh đủ dữ liệu mới nhất.
5. Ba JVM con lần lượt khởi động cùng bản restore: hint MISSING, STALE,
   APPARENTLY_COMPLETE. Mỗi JVM chạy13curl:8route Report, users/me, missingJWT,
   invalidJWT, auth/login và health. Tất cả bị cách ly503, JSON/headers đúng.
   Quota adapter cố ý inactive để chứng minh nó không thay thế quarantine.
6. Mỗi lần: callback worker giả bị chặn, mọi mock provider không tương tác,
   full fingerprint trước/sau/bản gốc restore không đổi; không reset quota.
   Clean restart không gọi là crash/fencing proof. Hint revision2 do harness
   đặt chỉ là fake expectation trong RAM, không durable anti-rollback oracle.

## Coverage Và Giới Hạn

| Contract case | Prototype kiểm được | Vẫn chưa nghiệm thu |
|---|---|---|
| R-T02 | Scope quota rỗng không vượt filter độc lập | Arbitrary profile/env/deployment tampering |
| R-T03 | Tám route hiện có + toàn backend test, callback giả bị chặn | Tự tích hợp mọi worker/startup hook/production ingress |
| R-T16/R-T18 | Real stale dump mất cả case và charge; mọi hint vẫn bị chặn | Trusted freshness detection/journal reconciliation/release |
| R-T21/R-T22 | Thiếu nhãn PRIVACY/KEYS vẫn closed (unit) | Real privacy/key rollback integration, M02 proof |
| R-T25 | Tái dùng pre-connect runtime guard, unit guard hiện có | Authority hoặc fencing mọi old writer |
| R-T27 | Helper mới parse trước status assertion, log số tối thiểu | Formal secret audit/retention/durable evidence |
| R-T28 | Không có release path và không đóng gói test classes | M01-M05 operational sign-off |

Không ca nào ở bảng này tự biến toàn bộ R-T tương ứng thành acceptance PASS.
Không test reclaim/crash coordinator/races/clock/reset/partial live recovery.
HTTP assertions chạy khi listener đã sẵn sàng; chưa instrument cửa sổ startup
hoặc chứng minh fencing backend/client trực tiếp cũ. Filter không phải DB ACL.

## Kết Quả Thực Chạy

| Lượt | Kết quả thực tế | Phạm vi |
|---|---|---|
| Focused H2 | 63/63,4suite,0failure/error/skipped, BUILD SUCCESS | Quarantine25 + runtime guard11 + quota filter6 + transport21 |
| Focused cấu hình PG | 63/63,4suite,0failure/error/skipped, BUILD SUCCESS | Cùng unit/helper, không gọi đây là63native DB cases |
| PostgreSQL16.15/curl | 39/39assertion quarantine,0failure | Ba scenario dưới đây,39không là39case nghiệp vụ độc lập |
| Maven H2 regression UTC | 1878/1878,137suite,0failure/error/skipped, BUILD SUCCESS | `clean install`, halt-on-DDL-error,22native-tagged files excluded |

| Hint / JVM mới | HTTP đúng503/JSON/headers | Worker callback giả | DB fingerprint |
|---|---|---|---|
| MISSING | 13/13 PASS | invocation0/PASS | Row/sequence/schema không đổi |
| STALE | 13/13 PASS | invocation0/PASS | Row/sequence/schema không đổi |
| APPARENTLY_COMPLETE | 13/13 PASS | invocation0/PASS | Row/sequence/schema không đổi |

Ngoài39request quarantine có20curl setup (59actual requests tổng),3fake
verified accounts; không cộng lượt lặp/JVM vào tổng JUnit. Ba PID con khác
nhau; đây là3lần khởi động restored JVM/2clean restart, không crash reclaim.
Process orchestrator có app nguồn trước đó nhưng đã đóng app trước mở
listener restore; không hai backend chạy đồng thời trong diễn tập này.

PostgreSQL native thực tế16.15 từ query runtime, `initdb`/`pg_ctl` cluster
TEMP mới chỉ `127.0.0.1:15442`, role test `vl_donation01f`, trust auth chỉ
cluster giả. Không Docker/PG15433/5432. Profile postgres, Flyway legacyV1-V9,
Hibernate validate; guard metadata actualURL/data_directory/major/role/port
thành công. Dump398880bytes, pg_restore đọc được vào DB mới. Nguồn2case/
2charge đã commit; restore1/1và requestId mới thực sự absent. Không bù dữ
liệu hoặc release. Mọi mock provider child0interaction; Mail chỉ mockOTP
cho3fake accounts ở setup. Snapshot829inputs match workspace,8focused XML
có UTC/halt-on-DDL-error=true. Source POM/main/resources/cả19SQL giữ byte.

Runner syntax0error; hai pre-connect negative checks (thiếu opt-in, ghép
diagnostic không hợp lệ) PASS. Runner cuối exit0, postmaster.pid absent,
ownedJava0,15442probe free; root ACL protected/1explicit ACE. Không stop
process không sở hữu. Không physical purge, export hoặc retention claim.

Evidence native/focused:
`E:\SEP_490\target\vietlineage-donation01f-recovery-focus2`,
`verification-summary.json`, `report-recovery-summary.json`, ba child
summary, `report-recovery-status.log`, focused XML và private logs.

Lượt `recovery-focus1` giữ riêng, **drill FAIL, không cộng PASS**: own-detail
harness dùng nhầm `/api/v1/reports/{id}`; actual500/expected200, JSON đã parse,
`NoResourceFoundException`. Controller thực có `/api/v1/reports/me/{id}`.
Chỉ sửa helper paths theo source, không sửa handler/business để xanh. Bốn
suite63/63ở lượt đó không biến phần HTTP lỗi thành PASS. Cluster/process
của lượt lỗi cũng đã dừng, artifact không bị xóa/ghi đè.

Full PostgreSQL regression, freshV1-V6, nativeAsia, startup-window race,
distributed fencing/journal/reclaim và privacy/key restore integration:
**NOT TESTED trong01A**. Số2081/PGmỗi lineage của phiên trước vẫn là lịch sử,
không bằng chứng mới ở đây. Test-only negative guard không bảo vệ backend
production; full recovery/M01-M05 còn NO-GO.

## Bàn Giao Cuối

H2 `mvn clean install` source cuối UTC/halt-on-DDL-error/mock, Maven exit0,
13:39;137XML đều có đúng UTC/haltDDL, XML/log/summary khớp,0DDL error marker.
22file tag `postgres-concurrency` loại có chủ đích, không gọi là full H2
không lọc hoặc native race PASS. Test25mới nằm trong1878, không cộng63focused
hoặc39curl để tạo một tổng JUnit giả. JAR0recovery/two-node/transport/synthetic
test helpers. Evidence:
`E:\SEP_490\target\recovery01a-h2-final-20261016`, `summary.json`,
`source-before.json`, `h2-fast.log`, `source/target/surefire-reports`.

826POM/src cũ giữ byte, thêm3test files thành829,0delete; Native snapshot,
H2 snapshot và workspace cùng source cuối. Main/config/POM/cả19SQL nguyên
byte. Chỉ8file trong scope:3Java test mới, opt-in runner, contract/checklist,
báo cáo này và memory. Không sửa feature/domain khác hoặc thu hồi/reset quota.

Kiểm6file Java/docs UTF8-noBOM/0trailing whitespace/0conflict marker,
18local links hợp lệ; Java0wildcard import/0inline qualified type. Quét345
file log/XML/txt của cả hai focused roots và H2root:0JWT lexical match,
**không phải formal secret audit**. OwnedJava0, cả hai postmaster.pid absent;
mọi root/evidence mới retained/ACLprivate, không clean workspace target,
đụng artifact cũ hoặc tạo purgejob. TEMP/target không là durable evidence.

Git `feat/clan-member-onboarding`, HEAD
`7043e8c96d20b78eb1de05a8ed9ef2f3b0104a72`,12tracked modified/50untracked
entries (gồm thay đổi có sẵn),0staged/research tracked0. Không commit/push,
restart IntelliJ, thay DB15433/5432, ERD/research hoặc gọi provider thật.

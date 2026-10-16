# REPORT-OPS-M03 - Admission adapter test-only

Ngày 15/10/2026. Phạm vi được người dùng đồng ý: tiếp tục từ quota foundation,
thực thi attempt/rolling/open-cap/active-permit trên dữ liệu giả. Không mở
Report thật, không dùng DB hiện tại, không thêm migration, không commit/push.

## Thiết kế đã triển khai

- Default `UnapprovedReportQuotaPolicy` không cung cấp scope. Không có env flag
  để bật positive policy. Bean cung cấp scope nằm trong test source; nó không
  thay quyền truy cập Report, provenance hoặc action policy.
- Filter trước JWT lấy attempt GLOBAL600/phút-burst60 và LOOPBACK_PEER300/phút-
  burst30, cấp permit global tối đa16 trong transaction riêng. Peer chỉ nhận
  loopback thực tế, không dùng XFF/Forwarded hay lưu địa chỉ IP.
- Filter sau JWT chỉ bind principal Long đã được xác thực. READ60/phút-burst10,
  WRITE20/phút-burst5 dùng bucket user riêng; các write route/replay dùng chung
  WRITE. Bind một lần và tối đa4 permit/user, không nhận actor từ request body.
- Transaction admission cấm chạy khi còn domain transaction trên thread. Attempt
  commit trước domain work; rollback nghiệp vụ không hoàn attempt. Bucket đa
  scope tính all-or-none khi token không đủ; từ chối do active-slot vẫn tính
  attempt đã được tiếp nhận. Store đầy trả503, không xóa live budget để cấp chỗ.
- Case mới kiểm rolling actor+clan5/h,10/24h; actor20/24h; clan100/24h; global
  1000/24h. Cửa sổ `(t-W,t]`, query dừng ở cap, clock do ledger lấy sau singleton
  lock. Kiểm open cap3 từ Report MVP PENDING/REVIEWING, không từ charge còn giữ.
- Domain locks vẫn trước quota singleton. Case/history/audit/context/charge cùng
  transaction; replay bỏ qua case admission nhưng vẫn chịu HTTP attempt limit.
  Receipt/projection lỗi sau commit không xóa charge đã commit.
- Completion chỉ release sau synchronous filter chain thực sự trả về/unwind,
  kiểm epoch/profile/instance/permit ownership. Không TTL, timer, PID guess hoặc
  client disconnect tự hoàn slot. Async không được hỗ trợ: giữ permit và NO-GO,
  không coi initial dispatch return là completion của async work.
- Bind/release/attempt kiểm mode TEST_ONLY, epoch, profile fingerprint, coverage
  và external minimum-observed watermark. Thiếu charge của MVP giữ NO-GO; chưa
  có cleanup nên guard bảo thủ không tự hợp thức hóa missing coverage.
- Fixed-point helper được dùng thật cho bucket. Native store lấy DB clock sau
  lock và từ chối clock lùi; state/child guards V9/freshV6 vẫn bất biến.
- SQLSTATE55P03/57014 và connection class08 trong adapter được phân loại503;
  known Spring connection/lock/query-timeout cũng503. SQL grammar/integrity lỗi
  không liên quan không bị catch-all thành429/409/503. Lỗi quota đã biết429.

## Phạm vi bằng chứng

Kết quả đã hoàn thành trên bản source cuối (không cộng các lượt rerun):

| Lượt | Tests/suites | Kết quả |
|---|---|---|
| Focused H2 UTC | 44/6 | 0 failure/error/skipped, BUILD SUCCESS |
| Focused PostgreSQL16.15 fresh | 50/7 | 0 failure/error/skipped, BUILD SUCCESS |
| Full H2 fast UTC | 1828/134 | 0 failure/error/skipped, BUILD SUCCESS,03:13 |
| Full profile PostgreSQL16.15 legacy V1-V9 | 2050/155 | 0 failure/error/skipped, BUILD SUCCESS,08:16 |
| Full profile PostgreSQL16.15 fresh V1-V6 | 2050/155 | 0 failure/error/skipped, BUILD SUCCESS,08:41 |
| H2 focused Asia/Ho_Chi_Minh | 40/4 | 0 failure/error/skipped, BUILD SUCCESS; XML timezone kiểm thật |

Không lấy baseline1799/2015 làm số PASS của source mới. H2 loại21file native
tag rõ, không là bằng chứng PostgreSQL
concurrency. Hai full PostgreSQL case sets bằng nhau; PG-only222/H2-only0.
Các full profile vẫn gồm unit tests; không nói mọi case đều truy vấn PostgreSQL.
Không cộng focused/timezone/HTTP vào số full; native Asia NOT TESTED.

- H2 decision tests dùng schema tối thiểu và clock cố định chỉ trong fixture.
  Chúng kiểm đủ năm rolling scopes, exact lower-bound/microsecond, old-charge
  open cap, token/permit accounting, capacity và mismatch guards. Không phải
  PostgreSQL trigger/clock/durability proof.
- JWT MockMvc test đi qua hai filter, service/transaction/mapper thật. Các
  provider ngoài đều mock; lỗi sau charge và sau commit là fault injection.
  Fixture trực tiếp không được gọi là register/login standalone HTTP.
- Native test dùng database mới/migration thật, connection/PID độc lập và
  barrier có timeout. Có race global permit cuối, user permit cuối và case
  hourly cuối; case fixture dùng sealed history/charge thật, không fake receipt
  hoặc reset counter để qua test. Không outer transaction bao toàn test/sleep.
  Test tái tạo adapter/instance ID trong cùng JVM không chứng minh restart JVM.
- Filter completion tests dùng latch: giữ worker đang chạy thì không release;
  failure unwind/release failure/async có assertion riêng, không suy worker đã
  dừng từ một HTTP status hoặc execution timeout.

### HTTP và DB regression

- Report standalone:143case/189request + restore21 + default-policy7 = tổng
  171case/217request PASS; tám route, sáu named SQLSTATE/constraint probes PASS.
  Đây là regression policy synthetic/default, không positive quota HTTP proof.
- Archive Report403547bytes mở được, restore vào DB mới;72public tables,
  63sequences,13reports/18sealed histories/40actors; full row/sequence/schema
  fingerprints bằng nhau sau restore. Real intake false trong summary.
- Baseline11, Donation132HTTP/168request + restore16/SQL10, Website124HTTP/
  133request + restore14/default5/SQL4 đều PASS. Mail/bank/proof mock, shared
  storage/Twilio/Goong/evidence không gọi provider thật.

## Source và bằng chứng cuối

817POM/src inputs khớp byte giữa workspace, full-release snapshot và Asia
snapshot. So với đầu admission:4file cũ đổi,10file mới,0file xóa;803old inputs
giữ nguyên. Cả19SQL hiện có, POM/resources/config profiles/guard/migrations và
business source ngoài SecurityConfig/Report giữ nguyên.

- Main đổi: `SecurityConfig`, `ReportServiceImpl`, `ReportException`.
- Main mới: `ReportQuotaAdmission`, `ReportQuotaPolicy`,
  `UnapprovedReportQuotaPolicy`, `ReportQuotaRequestFilter`,
  `ReportQuotaPrincipalFilter`, đều dưới moderation/support trừ security wiring.
- Test mới: `ReportQuotaAdmissionTest`, `ReportQuotaFiltersTest`,
  `ReportQuotaHttpIntegrationTest`, `ReportQuotaPostgresAdmissionTest`,
  `SyntheticReportQuotaConfiguration`.
- Test cũ: bốn helper của `ReportPostgresFoundationTest` đổi package visibility
  để reuse fixture sealed history/charge; không đổi các assertion cũ.
- Docs: báo cáo này, contract/parameters/schema-plan thêm liên kết trạng thái
  mới và memory.md. Không ERD, frontend hoặc dữ liệu đang dùng.

Evidence dưới %TEMP%, restricted ACL/retained, không physical purge/job hoặc
tự áp48h counter/Sharing cutoff cho artifacts:

| Root | Bằng chứng |
|---|---|
| vietlineage-donation01f-admission-release-1792076583573 | Final focused/full H2/PG hai lineage, baseline/Donation/Website/Report HTTP/restore, verification-summary.json và admission-final-audit.json |
| vietlineage-report-admission-asia-1792078235210 | Asia40/4, actual XML timezone, summary.json |
| vietlineage-donation01f-admission-focus2-1792076295238 | Focused43/49 trước bổ sung case callback-ledger timeout cuối |

Final runners exit0;964green log/XML/txt files JWT lexical matches0. Owned
helpers0, postmaster absent,15442free. Không15433/5432/8080, restart IntelliJ,
provider thật, stage/commit/push. Git cuối: feat/clan-member-onboarding,
HEAD7043e8c96d20b78eb1de05a8ed9ef2f3b0104a72,12trackedmodified/44untracked entries
(gồm công việc có sẵn),staged0/researchtracked0.

### Diagnostic không tính là PASS

Lượt đầu focus37H2 PASS nhưng PG42 có1failure: actual SQLSTATE55P03 được Spring
bọc `UncategorizedSQLException`, không phải `CannotAcquireLockException` như
giả định. Sửa `ReportQuotaAdmission.translateStoreFailure` nhận exact SQLSTATE,
giữ unrelated grammar/integrity errors không fake429/409/503; bổ sung callback
ledger coverage. Focused cuối44/50 và ba full builds trên đều PASS. Không sửa
logs cũ hoặc tính diagnostic/rerun như unique full cases.

## Chưa hoàn thành và NO-GO

Đây không phải toàn bộ M03 hoặc duyệt vận hành. Chưa có positive standalone
quota HTTP runner, hai JVM quota, crash/orphan recovery hoặc reconcile stale
restore. Epoch/fingerprint/minimum watermark mismatch có guard; restore một
snapshot cũ vẫn khớp watermark không được chứng nhận an toàn bởi bảng đơn lẻ.
Không tự xóa permit bị giữ; việc orphan làm giảm capacity là fail-closed.

Chưa cleanup scheduler/batch, physical expiry48h, boundary100000 committed
charges, deployment load/SLA. Trần48h counter không là retention của Report,
description/history/backup/log hoặc deadline xóa artifacts trong phiên này.

Chưa enforce/accept đủ byte/header/URI/slow-body/response/execution/connect/
pool/thread/queue bounds; không suy các timeout local SQL thành P12-P19 đầy đủ
hoặc deadline toàn request. Retry-After toàn runtime và history/context query
cost cũng chưa nghiệm thu. Các32M03/18native acceptance không blanket PASS.

M01 nhân sự/kênh/quyền, M02 retention/key/backup, M04 provenance/action và M05
rollout vẫn chưa đạt. Real Report intake503/UNKNOWN/actions unsupported,
Sharing503 và Donation bank/proof mock giữ nguyên. Không frontend/DB rollout,
provider thật, IntelliJ restart hoặc thay đổi quyền.

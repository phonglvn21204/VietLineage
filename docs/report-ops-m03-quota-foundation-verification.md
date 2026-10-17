# REPORT-OPS-M03 - Quota foundation

Ngày 15/10/2026. Người dùng đã duyệt bốn bảng, legacy V9/fresh V6 và guard
target6; chỉ triển khai và kiểm thử trên PostgreSQL16 TEMP mới. Không áp lên
DB đang dùng, không sửa migration cũ, không commit/push.

## Phạm vi thực hiện

- `report_quota_states`: singleton, scope epoch bất biến, clock không lùi,
  profile shape; seed `CLOSED`, coverage chưa khởi tạo. Row/profile không cấp
  quyền bật intake hay chứng nhận attestation.
- `report_quota_buckets`: key cố định theo kind/subject, fixed-point credit,
  expiry index, trần20000; không xóa bucket còn sống để cấp dung lượng.
- `report_quota_charges`: một charge/case, canonical actor/clan snapshots,
  FK Report không cascade, deferred scope/required guards, bốn rolling indexes,
  trần100000; không update hoặc xóa charge trong48giờ đang hiệu lực.
- `report_quota_permits`: UUID server/instance, pre-auth chưa bind; bind một
  lần, tối đa16global/4bound-user, không tự hết hạn theo tuổi.
- Partial index open MVP Report theo reporter/clan. Đây là nền truy vấn, chưa
  phải adapter cưỡng chế open cap3 hoặc rolling quotas.
- Statement trigger lấy singleton trước child row locks; inventory dùng
  LIMIT(cap+1). Bucket/charge capacity kiểm một lần sau mỗi statement thay vì
  scan inventory sau từng row trong bulk insert.
- `ReportQuotaLedger` bắt buộc caller transaction; domain locks trước singleton,
  đọc state fresh, lấy PostgreSQL clock_timestamp sau khóa. Report/history/audit/
  context/charge cùng transaction. Replay không thêm charge. Không có
  REQUIRES_NEW accounting bên trong domain transaction.
- JPA chỉ map state/charge đang được dùng. Bucket/permit hiện là SQL foundation;
  chưa thêm repository/HTTP adapter/scheduler chỉ để lấp đủ các lớp.
- H2 dùng test-only seed và clock tương thích để chạy regression; không phải
  bằng chứng PostgreSQL DB clock, native triggers hoặc concurrency.
- Fixed-point helper dùng60000000unit/token, tính trung gian không overflow,
  clamp theo burst, reject backward clock; chưa nối helper này vào HTTP limiter.

## Giới hạn không được hiểu là đã hoàn thành

Chưa bật pre-auth admission, token consumption, rolling limits, open cap3,
permit completion/ownership adapter, cleanup scheduler, two-JVM transport hoặc
crash recovery. DML của role sở hữu DB không phải API phân quyền release.
Không dùng tuổi permit/PID/timeout để chứng minh worker đã ngừng.

Migration giữ mọi Report cũ, không fake backfill charges. DB có MVP cũ chưa
coverage vẫn NO-GO cho positive quota activation. Row `CLOSED` không tự chặn
mọi own-content read; không thay default intake503 bằng policy dương.

Header/connect/pool deadlines, thread/queue/connection bounds, history/context
cost, cleanup batch/cost và authority/retention/key/restore vẫn cần hoàn tất
theo M01..M05. Không tuyên bố foundation đáp ứng toàn bộ32M03/18native cases,
throughput600request/phút, SLA hoặc production readiness.

Riêng trần100000charges có SQL guard với LIMIT100001, nhưng chưa stress/commit
100000case hợp lệ để nghiệm thu sát trần; không suy proof đó từ boundary20000
bucket. Chưa chứng minh expiry48giờ + open cap, quota restore/reconciliation,
permit recovery/ownership hoặc hai JVM bằng các ca physical-connection đơn lẻ.

## Kết quả cuối

| Lượt chạy | Tests/suites | Kết quả |
|---|---|---|
| H2 full cuối, JVM UTC | 1799/131 | 0 failure/error/skipped, BUILD SUCCESS,04:05 |
| PostgreSQL16.15 legacy V1-V9 full | 2015/151 | 0 failure/error/skipped, BUILD SUCCESS,09:24 |
| PostgreSQL16.15 fresh V1-V6 full | 2015/151 | 0 failure/error/skipped, BUILD SUCCESS,09:17 |
| H2 focused Asia/Ho_Chi_Minh | 86/5 | 0 failure/error/skipped, BUILD SUCCESS,01:14 |
| Foundation focused H2 / fresh PG | 86/5 và188/9 | PASS,01:12/05:22 |
| Sau sửa summary: H2 / fresh PG focused | 58/5 mỗi lượt | PASS,01:15/01:22 |

Ba full builds dùng clean install, JVM UTC, halt-on-DDL-error, provider mock.
H2 loại trừ rõ20file có tag postgres-concurrency, không báo native PASS từ H2.
Hai full PG case sets bằng nhau; PG-only216/H2-only0. Không cộng focused,
timezone rerun, SQL probes hoặc HTTP vào số full. Native Asia NOT TESTED.

Trong65native Report foundation cases có20ca quota mới;45ca cũ vẫn cố ý pin
V8/freshV5 để kiểm migration lịch sử.11native API concurrency có assertion
same-key chỉ một charge. Quota races dùng hai physical connection/PID và
pg_blocking_pids, cả hai thứ tự bind/insert, không sleep/outer test transaction.
Lock timeout10s và coordination8..20s là giới hạn harness, không chứng minh
runtime đã enforce P17 lock1s/work10s hoặc có hai JVM.

### HTTP, SQL và restore

- Report:143HTTPcases/189requests, restore21 và default-policy7, tổng171cases/
  217requests PASS,8routes;6named SQL probes PASS. Lượt summaryfix chạy lại cùng
  bộ, không tính342unique cases. Intake thật false, provenance/action synthetic.
- Ba SQL probes bổ sung ở DB synthetic riêng của release2: control canonical
  hợp lệ, sai clan, admission timestamp tương lai. Đo RETURNED_SQLSTATE23514 và
  CONSTRAINT_NAME ct_report_quota_charge_scope thật. Mọi probe rollback; state/
  charge fingerprints giữ nguyên. Không fake backfill sau commit hoặc đổi clock.
  Script attest PG16/role/exact owned data_directory trước đọc fixture, chỉ15442.
- Current schema census:72public tables gồm history,63sequences. Catalog
  xác nhận bốn bảng quota,8named PK/FK,7indexes,2deferred charge guards,
  validated constraints, no cascade và default CLOSED/coverage NULL.
  Direct SQL negative tests không thay Java pre-check để nhận PASS.
- Report dump cuối402845bytes, readable;13reports/18sealed histories/40actors.
  Full row/sequence/schema fingerprints bằng nhau sau restore vào DB TEMP mới.
  JSON summary cuối lấy actual catalog counts72/63, không ghi cứng số cũ.
- Regression bổ trợ: baseline11, Donation132HTTP/168requests+restore16 và10SQL,
  Website124HTTP/133requests+restore14/default5 và4SQL PASS. Các fake accounts
  register/mockmail-verify/login HTTP, không SQL đổi password/emailVerified.
  Mail/bank/proof mock; shared storage/Twilio/Goong/evidence real calls0.
- Không chạy load, slow-body/byte-cap M03, hai JVM quota, proxy/TLS hoặc real
  bank/storage/SMS/email. Những kết quả trên không phải M03 transport acceptance.

## Source, phạm vi và bằng chứng

807POM/src inputs. So với đầu phiên:12file cũ đổi có chủ đích,8file mới,
không xóa file;787old inputs giữ nguyên. Cả17SQL cũ (13schema resources và4test
fixtures) giữ raw bytes; hai SQL mới V9/freshV6 byte-identical. Không sửa POM,
V1-V8/freshV1-V5, User privacy, Storage/Event/merge/privacy business writers.

- Main: ReportServiceImpl thêm ledger cùng caller TX; mới ReportQuotaState,
  ReportQuotaCharge, ReportQuotaLedger, ReportQuotaTokens. Common fresh guard/
  application-postgres-fresh-upgrade.yml nâng exact target/prefix6.
- Schema: V9__report_quota_foundation.sql và fresh V6 cùng payload.
- Test mới: ReportQuotaAccountingIntegrationTest, ReportQuotaTokensTest.
- Test điều chỉnh: FreshPostgresUpgradeStrategyTest, ReportPostgresFoundationTest,
  ReportPostgresApiConcurrencyTest, ReportRollbackIntegrationTest,
  SyntheticReportPolicyConfiguration, ReportHttpDatabaseVerification,
  DonationBackupVerification, DonationFinancialSchemaIntegrationTest,
  WebsiteMigrationIntegrationTest.
- Docs: schema plan, parameters, contract/checklist M03, db-baseline README,
  báo cáo này và memory.md. Các thay đổi có sẵn của Report01A-01D/research giữ.

Full release2 đã kiểm807inputs before/snapshot/after. Sau full có đúng một
delta ở test-only ReportHttpDatabaseVerification: JSON tablesFingerprinted
còn hardcode68 dù catalog assertion đã kiểm đúng72. Sửa output lấy counts thật;
không đổi assertions, main/POM/resources/SQL hoặc JUnit cases. Main/POM/resources
của full PG vẫn byte-identical bản cuối; không rerun full PG chỉ vì metadata
output. Bản cuối đã clean install H2full1799, focused H2/PG58 và Reportcurl/
restore/default171+6SQL, source807hashmatch. Asia86 chạy trước metadata fix,
cùng main/SQL/domain tests; không coi nó là native Asia proof.

Binaries16.15 trích bin/lib/share từ ZIP cache vào cache công cụ riêng, không
tải mới hoặc đổi bảo vệ máy. Mỗi runner initdb cluster/role/DB TEMP mới,
listen127.0.0.1:15442, trust-auth chỉ local test. Không15433/5432/8080/currentDB.

Evidence dưới %TEMP%, retained/restricted, không physical purge/job hoặc áp
counter48h/Sharing deadlines cho artifacts:

| Root | Bằng chứng |
|---|---|
| vietlineage-donation01f-reportquota-release2-1792061779241 | Full H2/legacy/fresh, baseline/Donation/Website/Report HTTP,3quota SQL probes |
| vietlineage-report-quota-finalh2-1792063571563 | Final H2 clean install1799 và input guard |
| vietlineage-donation01f-reportquota-summaryfix-1792063604040 | Final focused58/58, Report171/217, corrected72/63 backup summary |
| vietlineage-report-quota-asia-1792063433671 | H2 Asia86, timezone XML verified |
| vietlineage-donation01f-reportquota-focused2-1792061070080 | Foundation focused86/188 |

Mỗi final runner exit0. Owned postmasters absent/helpers0,15442free.
Không restart/kill IntelliJ, provider thật, thay DB hiện tại, stage/commit/push.

## Diagnostic đã sửa, không tính là PASS

- Diagnostic1 dừng testCompile: generic assertion ambiguous và thiếu throws
  SQLException ở fingerprint test. Chỉ sửa test.
- Diagnostic2:86tests với1failure/1error ở hai hook rollback mới. Stub qua proxy
  MANDATORY bị chặn ngoài TX; dùng AopTestUtils target, không bỏ MANDATORY.
  Cả hai ca PASS trên H2/PG sau sửa.
- Release1 HTTP dừng tại helper lineage count5/8 cũ. Sửa count6/9 kèm exact
  migration script; không sửa Donation business logic. Release2 full PASS.
- Release2 Report JSON còn label68 dù census/fingerprint đúng72. Giữ nguyên
  artifact lịch sử, sửa summary lấy catalog count và chạy lại như trên;
  không sửa log cũ để tạo PASS.

## Bàn giao

Foundation đã kiểm chứng, không phải toàn bộ M03 đã nghiệm thu. Bước tiếp theo
là admission/attempt/rolling/open-cap/permit adapter test-only và hoàn tất
transport bounds còn thiếu; giữ real intake503/UNKNOWN/actions unsupported.
M01/M02/M04/M05 và quota recovery/cleanup/capacity100000/transport/two-JVM còn
NO-GO/NOT TESTED như giới hạn phía trên. Không xin lại schema đã duyệt và
không tự thêm authorization hoặc bật positive policy.

Git cuối: feat/clan-member-onboarding, HEAD7043e8c96d20b78eb1de05a8ed9ef2f3b0104a72;
11trackedmodified/43untracked entries gồm thay đổi có sẵn, staged0,
research tracked0. Không commit/push.

# REPORT-OPS-M03 - Thiết kế quota store để duyệt riêng

Ngày 15/10/2026. Branch `feat/clan-member-onboarding`, HEAD `7043e8c`.

**ĐÃ DUYỆT FOUNDATION15/10: bốn bảng/V9-freshV6/guard6, chỉ PG16 TEMP mới.**

Người dùng trả lời "duyệt" cho schema và implementation foundation. Đã thêm
migration/guard/accounting trong caller transaction; xem [báo cáo thực thi](report-ops-m03-quota-foundation-verification.md).
Không duyệt rollout DB hiện tại, limiter/transport activation hoặc intake thật.
Các mục "đề xuất/chưa duyệt" bên dưới lưu bối cảnh thiết kế tại thời điểm lập;
approval mới chỉ thay thế phần schema/foundation S01..S08, không thay những
gate vận hành hoặc test/runtime proof vẫn còn thiếu.

Cập nhật sau foundation: staged admission, rolling/open-cap và synchronous
permit completion test-only đã có source; [báo cáo admission](report-ops-m03-admission-verification.md)
là trạng thái mới hơn các nhãn adapter-chưa-có trong bảng lịch sử bên dưới.
Không thêm migration hoặc mở intake/cleanup/recovery/operational activation.

[M03-TEST-01](report-ops-m03-test-01-parameters.md) đã được duyệt thông số, không
đồng nghĩa duyệt các thiết kế S01..S08 bên dưới. Scope tương lai vẫn chỉ fake
data/backend/PG16 TEMP mới, tối đa hai JVM; real Report503/UNKNOWN giữ nguyên.

## 1. Căn cứ và lựa chọn tối thiểu

Source hiện có: [Report service](../src/main/java/com/company/project/module/moderation/service/impl/ReportServiceImpl.java)
commit create trước projection; [TargetAccess](../src/main/java/com/company/project/module/moderation/support/ReportTargetAccess.java)
khóa caller→clan→membership→tree hoặc website/post trước Report. [ReportRepository](../src/main/java/com/company/project/module/moderation/repository/ReportRepository.java)
có scalar lock/hydrate-fresh. [Website limiter](../src/main/java/com/company/project/module/website/support/WebsiteAccessLimiter.java)
là pattern tham khảo về TX riêng/khóa/refresh, không reuse table/secret/budget,
ngưỡng fixed-window hoặc catch-all của domain khác cho Report.

Đề xuất **4 bảng hạ tầng**, không thêm business entity/endpoint hoặc command
ledger thứ hai của Report. Mỗi bảng giải quyết một trạng thái khác nhau:

| Bảng đề xuất | Vai trò | Vì sao không gộp/xóa |
|---|---|---|
| report_quota_states | Singleton guard, binding profile/scope, mốc thời gian và trạng thái đóng | Một điểm khóa chung giữa JVM, giữ invariant dung lượng và clock; không là quyền bật policy |
| report_quota_buckets | Token balance cho GLOBAL, LOOPBACK_PEER, USER_READ, USER_WRITE | Attempt sống qua domain rollback/restart, khác case đã commit |
| report_quota_charges | Một admission event cho mỗi case mới commit | Cửa sổ trượt từ clock quota, không suy HTTP201 hoặc timestamp JVM; replay không tạo event |
| report_quota_permits | Request đang thực sự chiếm slot, kể cả pre-auth chưa có user | Global16/user4 giữa JVM; không dùng TTL để tự cấp lại slot khi worker cũ có thể còn chạy |

Không chọn Redis, generic moderation framework hoặc bảng theo từng user/clan.
Chưa cần row lưu mỗi retry HTTP: attempt nằm ở bucket; charges chỉ cho case
thành công; permits chỉ chứa active work và xóa sau release hợp lệ.

## 2. Shape dữ liệu đề xuất

### State

- id smallint PK, CHECK id=1; state mặc định CLOSED, scope_epoch UUID.
- profile_id/profile_fingerprint nullable khi CLOSED, có shape hợp lệ khi test
  runtime đã được attestation. Policy fingerprint không chứa secret.
- last_observed_at timestamptz và marker lần khởi tạo scope. Restart không tạo
  scope mới để xóa usage; row/migration/profile flag không tự cấp authorization.
- Không cần cache row counts làm nguồn sự thật: inventory được đếm bằng query
  có LIMIT(cap+1) dưới singleton lock. Giá phải trả là throughput cần đo; chưa
  được coi là thiết kế production hoặc đạt600request/phút trên phần cứng thật.

### Token buckets

- PK(kind,subject_id); kind allowlist bốn nhóm phía trên. subject_id=0 cho
  GLOBAL/LOOPBACK_PEER, >0 cho verified user; không raw IP/token/path/requestId.
- store_id FK singleton, credit_units bigint, refilled_at/last_attempt_at
  timestamptz. Revision không nằm trong key để deploy không tạo bucket rỗng mới.
- credit_units dùng fixed-point, không float: một token=60000000unit; sau dt
  microsecond, thêm rate_per_minute*dt unit, cap tại burst*60000000. Tính trung
  gian/clamp elapsed an toàn trước cast để không overflow; thời gian lùi fail-closed.
- kind quyết định đúng rate/burst của profile được duyệt, không cho client chọn.
  Bounds credit, subject shape và timestamp có CHECK tên ổn định. Index expiry
  theo last_attempt_at + PK; bucket count không vượt20000.

### Committed-case charges

- report_id bigint PK/FK tới reports.id: một Report tối đa một charge, không
  lưu thêm requestId/body/fingerprint hoặc successful response cache.
- actor_id/clan_id positive scalar snapshots, store_id FK, admitted_at
  timestamptz từ quota clock; actor/clan phải khớp canonical MVP Report.
- Không thêm FK tới target, User hoặc Clan chỉ để cleanup counters lại chặn
  lifecycle domain. Scope integrity kiểm qua Report khi insert và canonical
  identity hiện đã bất biến; Report FK không cascade-delete.
- Chỉ INSERT/expiry DELETE theo protocol được duyệt; không UPDATE actor/clan/time
  để giảm usage. Named deferred scope guard kiểm parent MVP/actor/clan.
- Proposed indexes: (actor_id,clan_id,admitted_at,report_id),
  (actor_id,admitted_at,report_id), (clan_id,admitted_at,report_id),
  (admitted_at,report_id). Mỗi query quota dừng sau cap+1, không scan toàn lịch sử.
- Maximum100000 events, expiry48giờ chỉ khi mọi cửa sổ24giờ và dependency đã
  hết. Việc xóa charge đã hết cửa sổ không giải phóng open-case cap: P10 vẫn
  truy vấn Report PENDING/REVIEWING, không suy từ charges còn giữ.

### Active permits

- permit_id UUID do server sinh, instance_id UUID do owned runtime xác thực,
  store_id FK, admitted_at timestamptz, route_group READ/WRITE.
- actor_id nullable ở pre-auth, chỉ bind một lần tới principal đã verify; không
  dùng UUID requestId từ body làm permit identity. Index actor_id + permit_id.
- Không row per actor vô hạn: active permits tối đa16, mỗi actor bound tối đa4.
  Pre-auth nằm trong global16; bind actor khi cap đã đủ thì reject/release đúng.
- Không FK tới User/Clan, không payload, không token đăng nhập, không IP thật.
  Binding/release cần instance ownership và lifecycle callback đúng, không chỉ
  biết permit_id; đây không phải API hoặc permission mới cho người dùng.

Đặt tên rõ PK/FK/CHECK/trigger trong DDL tương lai, ví dụ
pk_report_quota_bucket, ck_report_quota_bucket_credit,
fk_report_quota_charge_report, ct_report_quota_charge_scope,
ct_report_quota_charge_required, ct_report_quota_capacity. Đây chưa là constraint
đã tồn tại. FK không tự tạo đủ index bên referencing; phải kiểm actual catalog.
Nguồn: [PostgreSQL16 constraints](https://www.postgresql.org/docs/16/ddl-constraints.html).

## 3. Transaction và thứ tự khóa

**Thiết kế đề xuất, không thay current service trong phiên này:**

1. Pre-auth admission TX riêng: khóa singleton→bucket keys theo thứ tự cố định,
   lấy clock sau khóa, kiểm capacity/tokens, tạo global permit. Commit trước
   auth/body/domain work; không giữ quota DB lock trong lúc đọc socket.
2. Sau verified principal: TX admission riêng khóa singleton→buckets/permit,
   bind actor nếu còn slot, consume đúng READ/WRITE attempt. Release global
   permit nếu không thể bind/admit. Caller không được chọn actor/clan key.
3. New-case domain TX: giữ caller/clan/membership/tree-or-website/post order
   hiện có, đọc fresh và recheck replay/open key/policy. Sau các domain locks
   cần thiết mới lấy singleton để kiểm rolling windows/open cap, tạo Report,
   history/audit/context và charge cùng TX. Không REQUIRES_NEW charge riêng
   bên trong transaction tạo Report; failure rollback cả hai.
4. Review command giữ domain→Report order hiện có, không tính case usage mới.
   Attempt/permit đã commit riêng không bị domain rollback xóa. Release permit
   sau khi mọi DB work/serialization liên quan đã thực sự kết thúc.
5. Cleanup/release chỉ singleton→quota children, không khóa User/Clan/tree/Report
   ngược chiều. DB guard của charge chỉ đọc canonical parent của case vừa tạo
   trong cùng TX, không hydrate/lock target từ trong quota cleanup.

Không gọi REQUIRES_NEW admission/release trong khi thread còn giữ domain TX
đang chờ quota; tách boundary sau TX kết thúc để tránh self-block/cross-JVM cycle.
Không dựa entity cache cũ; SQL/JPA refresh sau scalar lock theo pattern hiện có.

Constraint trigger bổ sung đề xuất: mọi **MVP Report mới sau migration** phải
có đúng một charge scope-matched khi commit. Không sửa guard/history V8/freshV5
hay backfill event giả cho Report cũ. Trước first test activation phải là DB
mới/scope sạch; DB chứa MVP cũ chưa có coverage được giữ nguyên nhưng NO-GO với
positive quota policy, chờ reconciliation/upgrade contract riêng.

PK/FK/deferred checks và capacity guard không thay authorization của adapter.
Mọi insert/delete/bind phải đi qua singleton protocol, kể cả guard DB/cleanup;
guard inventory cũng cần đảm bảo không đưa child→singleton inversion vào đường
write. Direct-DML negative tests phải phân biệt structural invariant với rate
decisions. Không tuyên bố PK/CHECK đơn lẻ tự cưỡng chế cả rolling quota.

Giữ quota known-exhausted429, technical store/capacity unavailable503. Vi phạm
invariant/SQL lỗi không liên quan không được catch-all thành429/409/503; giữ
Report constraint classifier hiện có và test exact SQLSTATE/constraint name.

## 4. Clock, cutoff và commit outcome

Đề xuất admission time t lấy từ DB sau singleton lock; count trong (t-W,t],
W=1giờ hoặc24giờ. Charge chỉ tồn tại nếu domain TX commit. Đây là **mốc admission
trong TX đã commit**, không phải physical commit timestamp; cần duyệt S02.
Không bật track_commit_timestamp hoặc gọi timestamp JVM là DB commit time.

PostgreSQL now()/transaction_timestamp() là thời điểm bắt đầu TX,
clock_timestamp() là thời gian hiện tại lúc gọi. Vì có thể chờ lock, cần chọn
đúng nguồn và không dùng thời gian client làm quota clock.
Nguồn: [PostgreSQL16 datetime](https://www.postgresql.org/docs/16/functions-datetime.html#FUNCTIONS-DATETIME-CURRENT).

Nếu clock lùi so với state đã quan sát: fail-closed, không refill âm hoặc reset
scope. Clock nhảy tới/restore lệch cần quarantine/reconcile theo test contract;
không claim đồng hồ production đã được chứng nhận. Clock boundary giả chỉ ở
fixture được duyệt, không sửa clock hệ thống/PG server hoặc SQL giảm usage để PASS.

Audit failure trước commit: Report+charge rollback; attempt còn bị tính.
Projection/response failure sau commit: Report+charge vẫn còn một lần; same-key
retry trả current receipt theo ACL và không thêm charge. Terminal/owner change/
privacy hold/merge không giảm historical rolling usage.

## 5. Permit crash/restart, không tự hết hạn slot

Execution10giây hoặc client disconnect không chứng minh worker đã ngừng. Không
TTL-delete permit rồi cho request khác vào khi work cũ còn chạy. Normal release
chỉ sau completion đã biết; failure release để slot bị chiếm và fail-closed.

Recovery được đề xuất cho owned fake-test harness: attest đúng root/DB/role/
scope_epoch và instance manifest; chứng minh child process cùng mọi DB work cũ
đã dừng, mới reconcile/release permit bằng store protocol. Không chỉ tin cột
heartbeat hoặc PID tái sử dụng, không SQL reset counters/owner/password để PASS.
Chưa thiết kế cơ chế recover process/partition thật hay authority vận hành;
không thêm endpoint admin/break-glass. Scope manifest không cấp quyền review.

Restore quota DB cũ phải đóng cả admission/read cần bảo vệ cho tới reconcile
với trusted state mới hơn. Default intake503 không tự chặn mọi own-content read.
Không có fresh manifest/coverage/recovery proof thì NO-GO; việc này không giải
quyết thay restore deletion/key/backup policy thật của M02.

## 6. Cleanup, privacy và phần chưa chốt

- Bucket hết48giờ inactivity chỉ xóa nếu có thể tái tạo balance tương đương đã
  refill đầy và không dependency active; không evict live budget khi store đầy.
- Charge expiry theo DB time và48giờ sau admitted_at, không reset tuổi bởi copy,
  deploy hoặc read. Counter events không là lịch sử tố cáo; receipt/history/
  request fingerprint vẫn thuộc M02, không purge vì TTL counter.
- Permit không được coi hết hiệu lực chỉ vì tuổi48giờ; nếu không thể reconcile
  an toàn phải báo NO-GO/risk, không tuyên bố đã giữ/xóa đúng hạn mọi dữ liệu.
- Batch/interval và cost cleanup, DB borrow/header/connect bounds, history/context
  materialization cap còn cần duyệt. Không dựng số mới hoặc scheduler trong task này.
- Response1MiB cần bounded serialization/byte accounting và fail behavior không
  truncate; schema quota không tự chứng minh absolute5giây/work10giây đã enforce.

## 7. Migration foundation đã duyệt

Sau approval đã thêm legacy
V9__report_quota_foundation.sql và fresh-upgrades V6__report_quota_foundation.sql,
nâng guarded fresh-upgrade lên target6/exact ordered prefix1..6. Giữ nguyên
V1–V8/freshV1–V5, không sửa baseline/checksum hoặc schema hiện tại để hợp thức hóa.

Phạm vi DDL đề xuất: bốn bảng/index/guards mới; một partial index Report MVP
theo reporter_id/clan_id với status PENDING/REVIEWING để kiểm open cap3. Không
đổi Report columns/DTO, existing privacy/merge/storage writers hoặc DB permission.
State seed CLOSED, không generate keys/counters cho actor/case cũ; migration
không được tự mở profile dù parameter test đã được duyệt.

[FreshPostgresUpgradeStrategy](../src/main/java/com/company/project/common/config/FreshPostgresUpgradeStrategy.java)
hiện target6. Chỉ tạo/test trên PG16 TEMP mới, không15433/5432/8080.
Không bật limiter HTTP hoặc source policy dương; triển khai staged admission,
recovery/cleanup và nghiệm thu vận hành vẫn cần công việc riêng.

## 8. Quyết định đã duyệt cho foundation, không cấp phép vận hành

| ID | Đề xuất | Trạng thái |
|---|---|---|
| M03-S01 | Bốn bảng state/buckets/charges/permits và index, không đổi domain DTO | ĐÃ DUYỆT FOUNDATION |
| M03-S02 | Một charge/case cùng TX; admission-time cutoff (t-W,t], new-MVP deferred guard, không fake backfill | ĐÃ DUYỆT; LEDGER IMPLEMENT, ROLLING ADAPTER CHƯA CÓ |
| M03-S03 | Staged admission TX; domain→singleton, cleanup quota-only, inventory/capacity guards | ĐÃ DUYỆT THIẾT KẾ; FOUNDATION LOCK GUARD, ADMISSION/CLEANUP CHƯA CÓ |
| M03-S04 | Fixed-point60000000unit/token, bounded arithmetic/clock monotonic checks | ĐÃ DUYỆT FOUNDATION HELPER, CHƯA NỐI HTTP |
| M03-S05 | Durable active permits không autoexpire, completion/recovery bằng owned harness proof | ĐÃ DUYỆT SHAPE; COMPLETION/RECOVERY ADAPTER CHƯA CÓ |
| M03-S06 | Counter fake48giờ theo P21, không giữ/xóa Report theo đó; cleanup batch/cost còn chốt | ĐÃ DUYỆT TEST; GUARD KHÔNG XÓA LIVE, CHƯA SCHEDULER/BATCH POLICY |
| M03-S07 | LegacyV9/freshV6/guardtarget6, old migrations immutable, chỉ PG16TEMP mới | ĐÃ DUYỆT, KHÔNG ROLLOUT DB HIỆN TẠI |
| M03-S08 | Positive adapter chỉ test-source/owned runtime, defaultreal503, controls còn thiếu giữ NO-GO | FOUNDATION ĐÃ DUYỆT; RUNTIME ACTIVATION VẪN ĐÓNG |

## 9. Kế hoạch native/schema tests và phạm vi proof

Danh sách M03-N là kế hoạch gốc; phần foundation đã chạy được đối chiếu tại
[verification](report-ops-m03-quota-foundation-verification.md). Không đánh dấu
cả18N/32M03 PASS từ aggregate build hoặc một phần assertion. Provider mock,
owned TEMP, physical connections/PIDs,
latch/barrier có timeout, both orders, assert sau commit, không outertestTX/sleep.

| ID | Cần chứng minh |
|---|---|
| M03-N01 | Hai lineage upgrade/fresh boot Hibernate validate, old13schemaSQL bytes và existing rows không đổi |
| M03-N02 | Actual named PK/FK/CHECK/index/trigger/stateCLOSED; direct SQL không bypass shape/scope/one-charge invariant |
| M03-N03 | New MVP thiếu charge hoặc charge sai actor/clan rollback cả Report/history/audit; legacy/preexisting rows không fake backfill |
| M03-N04 | Cùng binding race: một Report/charge, đúng replay/409, không double usage |
| M03-N05 | Khác target tranh slot rolling cuối trên actor/clan/global, multi-scope all-or-none |
| M03-N06 | Hai JVM chung refill/burst/usage, restart không tạo scope/key rỗng để thêm quota |
| M03-N07 | Exact token arithmetic, overflow/clamp, clock lùi và boundary (t-W,t] qua fixture được duyệt |
| M03-N08 | Audit failure rollback case charge, attempt vẫn giữ; response lỗi sau commit không hoàn charge |
| M03-N09 | Open cap3 từ Report vẫn giữ sau charge hết48giờ; terminal/merge/hold không reset rolling usage |
| M03-N10 | Keys20000/events100000 đạt trần và trần+1; không live eviction hoặc scan không bound |
| M03-N11 | Global16/user4 permit, preauth-bind/reject/release giữa hai JVM không cấp trùng |
| M03-N12 | Disconnect/deadline/release failure/crash: không auto reclaim khi worker/DB work còn có thể chạy |
| M03-N13 | Owned recovery đủ proof mới release; PID tái sử dụng/sai scope/missing manifest phải fail-closed |
| M03-N14 | Cleanup vs admit/charge/release both orders không deadlock/FK orphan/giảm usage còn hiệu lực |
| M03-N15 | Restore quota stale/missing coverage/revision giữ NO-GO, không default503-as-read-gate claim |
| M03-N16 | Migration failure atomic rollback, immutable old lineage/checksum, fresh guard không broadens/repair |
| M03-N17 | Exact SQLSTATE/named quota invariant vs unrelated DB error, không catch-all fake429/409/503 |
| M03-N18 | Full regression/UTC+Asia selected tests/real HTTP byte-slowbody-twoJVM trên runtime đúng; không production load/SLA claim |

## 10. Bằng chứng lịch sử của phiên chỉ thiết kế, trước approval

Chỉ hai docs mới, cập nhật contract/checklist và memory. Source/config/POM/
17SQL/guardtarget5 giữ nguyên. H2 fast `mvn clean install` UTC/halt-DDL/provider
mock trên bản sao TEMP: **1782/1782 PASS,129suites,0failure/error/skipped,
BUILD SUCCESS**,08:59,runner exit0. XML/log/summary khớp,799inputs trước/snapshot/
sau byte-identical và khớp baselineM03, không DDL error.20file suite mang tag
postgres-concurrency bị loại trừ công khai, không coi H2 là quota native acceptance.

Không schema/quota test mới, PostgreSQL/curl hoặc real provider. P01..P24 chỉ
duyệt thông số test; S01..S08 cơ chế/schema vẫn chờ như bảng trên,18native cases
và32M03cases chưa chạy/nghiệm thu. Chưa tạo V9/freshV6 hoặc sửa guardtarget5.
Evidence tại `%TEMP%\vietlineage-report-m03schema-1792058920825\summary.json`
và `h2-fast.log`, root retained/restricted, không physical purge/job hoặc tự áp
hạn48giờ counter/Sharing cho artifacts. Không commit/push/DB hiện tại/IntelliJ.

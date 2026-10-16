# REPORT-OPS-M03 - Contract recovery và reconcile

Ngày 16/10/2026. **DRAFT ĐỂ DUYỆT; CHƯA IMPLEMENT RECOVERY.**

**Bổ sung scope được duyệt sau contract:** Recovery-01A chỉ thêm prototype
quarantine âm trong `src/test` và opt-in runner riêng. Xem
[báo cáo 01A](report-ops-m03-recovery-01a-verification.md). Không có đường
release, coordinator/journal, reconcile/reclaim hoặc quyền/schema mới.
Không suy câu đồng ý prototype thành duyệt toàn bộ R-D01..R-D12 bên dưới.
Các câu "chưa implement" trong contract này nói về recovery vận hành;
prototype test không thay thế controls của backend được đóng gói.

**Quyết định MVP tiếp nối ngày16/10:** người dùng đồng ý hướng **phục hồi
thủ công có kiểm soát và review**, chưa làm recovery tự động. Đây là duyệt
hướng vận hành, không phải xác nhận đủ bằng chứng hoặc cho phép mở Report.
Không duyệt thêm service/job/API/quyền/schema hay thao tác trên DB đang dùng.

Người dùng đồng ý bước lập contract, bảng quyết định và test cases sau
[HTTP hai backend](report-ops-m03-two-node-http-verification.md). Không đồng
nghĩa duyệt các quyết định R-D bên dưới, schema, quyền hoặc mở Report thật.
Đọc cùng [M03 parameters](report-ops-m03-test-01-parameters.md),
[M02](report-ops-m02-data-lifecycle-policy.md) và
[checklist recovery](report-ops-m03-recovery-acceptance.md).

## 1. Phạm vi và điều không làm

Thiết kế xử lý ba việc khác nhau: phân loại commit outcome sau crash,
permit bị bỏ lại, và restore dữ liệu/quota về thời điểm cũ. Chưa tạo service,
job, API, SQL thao tác, policy dương, journal hoặc migration. Không sửa tám
API/DTO/ACL/lifecycle Report, V1-V9/fresh V1-V6, profile/ERD hay DB đang dùng.

Không chạy recovery/restore mới, kill backend, reset quota hoặc gọi provider.
Diễn tập implementation tương lai chỉ fake data, mock providers, backend
loopback riêng khác8080, PG16 TEMP mới, tối đa hai JVM backend/admission
đồng thời và restart tuần tự. Phải
duyệt riêng cơ chế proof/authority và mọi thay đổi schema trước triển khai.

### Phạm vi manual MVP đã thống nhất

- Operator đề xuất một lần phục hồi cụ thể; reviewer có thẩm quyền độc lập
  kiểm tra bằng chứng. **Chưa phân công hai vai trò này**, không tự gán clan
  owner hoặc người chạy SQL thành operator/reviewer có quyền release.
- Dùng khung Q0-Q4 ở mục7 để review, không lập thêm một contract khác. Các
  nhãn/bước vẫn là checklist thiết kế, không phải lệnh hoặc runtime đã có.
- Trước mở lại phải có nguồn trạng thái hợp lệ, bao phủ committed data,
  attempts/quota, binding, privacy/quyền/key tới cut được duyệt. **Chưa chọn
  nguồn cụ thể hoặc protocol**; backup tự khớp không chứng minh đủ mới.
- Phải chứng minh work cũ không thể tiếp tục gây hiệu ứng và phân biệt commit
  outcome với process exit. **Chưa duyệt/kiểm chứng cơ chế fencing production**;
  không thay bằng PID, timeout hoặc một người tick checkbox "đã dừng".
- Manual không có nghĩa được DELETE permit/charge, UPDATE epoch/coverage,
  refill/reset budget hoặc sửa Report để qua kiểm tra. Chưa có công cụ hay
  protocol reconcile/reclaim/release được duyệt; không cung cấp SQL shortcut.
- Không thêm cron/TTL tự thu hồi permit, tự reconcile hoặc tự mở sau restart.
  Không thay đổi normal admission/completion hiện có hoặc lịch nghiệp vụ khác.
- Thiếu bằng chứng hoặc còn UNKNOWN thì không release. Intake/key thật giữ
  fail-closed; muốn cô lập toàn bộ reads/writes/workers trong production vẫn
  cần control được duyệt và triển khai riêng, prototype01A không bảo vệ JAR.

Ba đầu vào phải có trước scope implementation dương: (1) phân công và authority
của operator/reviewer; (2) nguồn trạng thái/freshness và coverage được duyệt;
(3) inventory/fencing của old work. Đây là các đầu vào đầu tiên, **không thay
toàn bộ R-D01..R-D12, M02 hay sign-off M01-M05**. Chưa có chúng thì dừng ở
thiết kế/kiểm chứng âm, không tiếp tục code mở quyền hoặc thực thi recovery.

## 2. Điều source hiện tại thực sự có

| Source/symbol | Hiện trạng đã đối chiếu | Không được suy ra |
|---|---|---|
| [Admission](../src/main/java/com/company/project/module/moderation/support/ReportQuotaAdmission.java) `active`, `begin`, `bindCurrent` | Scope có mặt mới bật quota; attempt/permit TX riêng, principal bind sau JWT | `Optional.empty()` không phải kill switch: filters bỏ qua, case path bỏ kiểm quota |
| Admission `complete`, `permit` | Completion kiểm ticket/scope/instance; transaction riêng, delete đúng một permit | Instance mới không được giả instance cũ để gọi complete; repeat complete không mặc nhiên idempotent200 |
| Admission `attest` | TEST_ONLY/epoch/fingerprint/coverage/minimumObservedAt; phát hiện MVP thiếu charge | Không phát hiện mọi rollback restore nếu cả Report và charge mới cùng biến mất; không có oracle anti-rollback |
| [Ledger](../src/main/java/com/company/project/module/moderation/support/ReportQuotaLedger.java) `lockAdmission`, `append` | Clock DB sau khóa; Report/history/audit/charge cùng domain TX | Không có log bền vững riêng cho từng attempt hoặc recovery decision |
| [Service](../src/main/java/com/company/project/module/moderation/service/impl/ReportServiceImpl.java) `submit`, `create` | Create commit trước transaction dựng receipt; binding replay bất biến | HTTP500, disconnect hoặc mất response không chứng minh rollback |
| [Filter](../src/main/java/com/company/project/module/moderation/support/ReportQuotaRequestFilter.java) `finally` | Chỉ completion synchronous thật; async/release error giữ permit | Không có TTL reclaim; inner-chain completion không bao trọn mọi TCP/outer transport work |
| [Scope](../src/main/java/com/company/project/module/moderation/support/ReportQuotaPolicy.java) | Epoch, instance, fingerprint và hai mốc Instant | Không có recovery authority, durable coordinator, manifest hoặc monotonic journal revision |
| [V9](../src/main/resources/db/migration/V9__report_quota_foundation.sql), fresh V6 | DB mode chỉ CLOSED/TEST_ONLY; epoch/initialized_at bất biến, coverage đã đặt không reset | Không UPDATE scope_epoch, disable trigger hoặc chèn mode RECOVERING vào schema hiện có |
| V9 `report_quota_permits` | permit_id, instance_id, store_id, actor_id, admitted_at, route_group | Không có per-permit epoch, process handle/backend_start hoặc FK permit→Report; không đoán liên kết từ thời gian |
| [Default quota](../src/main/java/com/company/project/module/moderation/support/UnapprovedReportQuotaPolicy.java), [Report policy](../src/main/java/com/company/project/module/moderation/support/UnapprovedReportPolicy.java) | Quota scope rỗng; real intake/key503, assessmentUNKNOWN/actionunsupported | Intake503 không chặn mọi own-content read hoặc toàn backend sau restore |

[Component hai JVM](report-ops-m03-multiprocess-verification.md) giữ attempt
và permit sau kill, chỉ case đã commit sống sót. HTTP hai node chứng minh
clean restart khi0permit, không phải crash reclaim hay stale-restore proof.
Các lỗi/bằng chứng của các phiên đó không đổi thành PASS của contract này.

## 3. Các khái niệm phải tách

- **Outcome nghiệp vụ:** COMMITTED, ROLLED_BACK hoặc UNKNOWN theo bằng chứng
  transaction/receipt/history/charge, không theo HTTP status. Đây là nhãn
  phân tích, không thêm trạng thái Report hoặc cam kết exactly-once mạng.
- **Work termination:** worker, DB transaction và các hiệu ứng thuộc scope
  không còn có thể tiếp tục. Process exit, heartbeat hoặc disconnect riêng
  lẻ không đủ; kết quả commit vẫn có thể là COMMITTED hoặc UNKNOWN.
- **Fencing:** ngăn actor/runtime/DB generation cũ tiếp tục gây hiệu ứng,
  kể cả thức dậy sau pause/partition. Không chỉ đóng listener của node mới.
- **Freshness/coverage:** chứng minh không mất thay đổi liên quan kể từ mốc
  tin cậy đến điểm quiescence đã chốt; thời gian mới hoặc checksum đúng chưa đủ.
- **Generation/checkpoint recovery:** khái niệm proof ngoài DB restore,
  KHÔNG phải yêu cầu sửa `scope_epoch` hoặc đặt lại coverage hiện có.

Recovery quota không cấp quyền review/scrub, không xóa Report/history hoặc
hoàn lại attempt đã commit. Không dùng `case count` thay token state, hay
charge hết cửa sổ thay open-case cap3 từ PENDING/REVIEWING.
Không chờ hết1giờ/24giờ/48giờ rồi tự reset: binding, case còn mở, quyền và
privacy/key state không hết hạn đồng thời với quota. Chưa duyệt chính sách
thay proof bằng giữ đầy slot hoặc seed credit bảo thủ rồi mở theo thời gian.

## 4. Bất biến đề xuất cho bước implementation

1. Restore chạy trong backend cô lập; chặn đọc/ghi/worker trên toàn phạm vi
   dữ liệu bị ảnh hưởng trước khi người dùng có thể truy cập. Không chỉ gate POST.
2. Quota scope rỗng, đổi profile, DB mode hoặc default intake503 không tự
   thay thế ingress/read gate. Chưa có restore gate được nghiệm thu trong source.
3. Không release khi work cũ còn có thể chạy. Không timeout/PID/heartbeat
   guessing, reset instance hoặc mượn ticket cũ làm recovery authority.
4. Không tạo slot bằng xóa live budget; attempt sống qua rollback domain.
   Case/charge đã commit giữ đúng một lần kể cả response lỗi.
5. UNKNOWN, thiếu proof, sai lineage hoặc mất coordinator đều giữ quarantine;
   không suy absence của row trong backup thành transaction chưa từng commit.
6. Bằng chứng freshness phải sống ngoài miền rollback đang được kiểm chứng.
   Hai bản copy cùng stale, epoch giống nhau hoặc timestamp tăng không đủ.
7. Nếu nguồn proof là journal, phải có atomicity/durability protocol được duyệt
   với DB commit, thứ tự, checkpoint và xử lý gap/duplicate; không dual-write
   SQL rồi ghi file best-effort hoặc lấy client request làm journal.
8. Không sửa canonical request/fingerprint/key ID, seed completed case giả,
   backdate charge, refill đầy bucket hoặc quay lùi clock để hợp thức hóa restore.
9. Ràng buộc singleton/ownership/lock order hiện có phải giữ. Recovery quota-only
   không khóa User/tree/Report sau quota; nếu cần domain mutation phải có phase
   domain-first được thiết kế/test riêng, không giữ DB lock trong I/O điều phối.
10. Decision/claim/checkpoint của recovery cần bền vững và chống replay; lặp job
    không xóa nhầm permit mới hoặc giả thành công khi decision trước UNKNOWN.
    Cơ chế lưu/authority chưa có; đây không phải phê duyệt thêm bảng.
11. Quota reconcile không thay M02: privacy hold/scrub/disposal, quyền, binding
    và key state mới hơn phải được đối chiếu trước mở đọc/replay.
12. Recovery thành công chỉ đủ làm release candidate cho test đã duyệt;
    không mở Report/Sharing/provider thật hoặc thay human sign-off M01-M05.

## 5. Ma trận quyết định

| Tình huống | Điều được kết luận | Hành động đề xuất / điều cấm |
|---|---|---|
| TX create đã rollback được chứng minh | Không có case/charge mới từ TX đó; attempt riêng có thể đã commit | Giữ attempt; chỉ xét đúng orphan permit sau termination/freshness proof, không retry UUID mới để né |
| Case/history/audit/charge đã commit, response mất | Command đã commit, client chưa biết outcome | Giữ rows/binding/usage; replay cùng binding theo ACL/key sau reconcile, không tạo duplicate |
| HTTP500/disconnect mà chưa rõ commit | UNKNOWN | Quarantine phần ảnh hưởng; không hoàn charge hoặc tự xác nhận rollback |
| JVM exit nhưng DB work chưa rõ | Termination proof chưa đủ | Giữ slot, quan sát transaction theo danh tính session được attest; không chỉ PID hoặc một lần query rỗng |
| Node pause/partition còn có thể quay lại | Work có thể còn gây hiệu ứng | Chưa release; phải fence tất cả old writers/queued work trước reuse capacity |
| `complete` lỗi store sau chain completion | Có thể là orphan nhưng delete outcome chưa chắc | Giữ NO-GO; recovery có decision idempotent riêng cần thiết kế, không đổi semantics complete hiện tại |
| Backup khớp fingerprint chính backup đó | Restore tái tạo bản snapshot | Không chứng minh freshness; chưa mở đọc/write/replay |
| Restore mất cả Report và charge mới | Guard missing-charge hiện tại có thể không phát hiện | External coverage phải phát hiện; không coi missing receipt là quyền tạo mới |
| Restore mất attempt debit nhưng case rows không đổi | Case fingerprint không chứng minh token state | Không cấp burst mới hoặc suy attempts từ charges; cần nguồn đủ hoặc giữ đóng |
| Full state tại cut tin cậy, old work fenced, không gap | Có cơ sở reconcile theo protocol đã duyệt | Kiểm tất cả budget/binding/privacy/key và durable recovery decision trước release candidate |
| Journal/checkpoint thiếu, stale, sai scope hoặc có gap | Coverage UNKNOWN | Không mở, không đặt minimumObservedAt về mốc cũ cho khớp |
| Quota đủ proof nhưng M02/key/authority chưa đạt | Chưa đủ an toàn để đọc/replay/vận hành | Giữ closed; báo gap riêng, không hạ UNKNOWN hoặc bypass key |

Không viết SQL reclaim/kill/reset hoặc hướng dẫn thực hiện trên DB hiện tại
trong contract này. HTTP429 chỉ khi quota thực sự hết; store/coverage không
khả dụng theo contract503. Lỗi không liên quan không được catch-all thành
429/409/503. Chưa chốt RTO/RPO/Retry-After hoặc giao thức phục hồi thật.

## 6. Proof package tối thiểu cần thiết kế và duyệt

| Nhóm | Nội dung cần chứng minh | Không đủ để thay thế |
|---|---|---|
| R-P01 scope | Owned test root/DB/role/PG16, schema lineage/raw manifest, backup kind, phạm vi dữ liệu | Container UP, health200, tên DB hoặc profile riêng lẻ |
| R-P02 authority | Nguồn điều phối được xác thực, quyền đề xuất/thực thi/review, generation ngoài rollback | Clan owner, JWT thông thường, env flag, biết UUID hoặc chạy được SQL |
| R-P03 old-work inventory | Runtime instance/owned process identity, session identity gồm lifetime, pending TX/queues/side effects và fence proof | PID tái sử dụng, heartbeat hết hạn hoặc lệnh terminate đã gửi |
| R-P04 committed state | Report/binding/history/context/audit/charge, review lifecycle và các trạng thái domain mới hơn | HTTP response, MAX(id), COUNT(*) hoặc sequence gaps |
| R-P05 attempts | Cả GLOBAL/PEER/USER_READ/USER_WRITE, debit/refill/mốc clock/profile/cut thống nhất | Chỉ đếm case thành công, chỉ lấy bucket user hoặc dump DB cũ |
| R-P06 recovery decision | ID/checkpoint chống replay, expected scope/candidate set, outcome và cơ chế crash-resume atomic | Marker trong chính backup stale hoặc ghi file sau commit không ràng buộc |
| R-P07 privacy/key | Trạng thái hold/scrub/permission/key mới hơn, all-copy inventory và quyền truy cập | Quota đúng, key HMAC còn dùng được, so dump fingerprint bằng nhau |
| R-P08 evidence | Proof tối thiểu, quyền truy cập, horizon, dependency và nơi giữ bền vững | Log PII, JWT/raw payload, metrics label IDs hoặc thư mục TEMP/target |

Các ID/metadata cũng có thể nhạy cảm; M02 phải duyệt minimization/retention,
không chỉ bỏ text rồi gọi là vô danh. Không chọn KMS/Redis/etcd/provider,
số replica, kiểu ký manifest hay nơi lưu journal trong bước tài liệu này.
Nếu dùng physical WAL, phải gắn vị trí với đúng cluster/lineage/timeline và
cut đã attest; không so LSN rời rạc giữa bản restore khác nhánh hoặc xem nó
là số thứ tự commit toàn hệ thống. Đây là yêu cầu thiết kế, chưa có checker.
Metadata journal không tự là dữ liệu redo đầy đủ: không phục hồi description/
binding/lifecycle từ digest, và không dựng Report/tombstone giả để bù phần mất.
Thiếu nguồn trạng thái hợp lệ hoặc privacy override cần thiết thì vẫn NO-GO,
kể cả journal chứng minh được đã có một transaction sau backup.

## 7. Protocol đề xuất, chưa có runtime

Các nhãn Q bên dưới là **mốc checklist**, không là DB enum/mode mới:

1. **Q0 QUARANTINED:** dựng môi trường restore cô lập; ingress/read/worker/provider
   đóng bằng controls cần kiểm chứng trước startup/exposure. Giữ intake thật đóng.
2. Kiểm R-P01/R-P02; sai scope/thiếu quyền thì dừng trước mutation. Lập tập
   old generations, writers và permit candidates, không hydrate nội dung riêng tư.
3. **Q1 OLD_WORK_FENCED:** chặn nguồn work cũ, drain hoặc chứng minh đã dừng
   toàn bộ work liên quan. Process exit và DB outcomes được xác minh riêng;
   không giữ singleton lock trong lúc đợi I/O/process/approval.
4. Chốt cut/coverage tin cậy sau fence. Không có cut bao phủ mọi commit liên
   quan, attempts và privacy updates thì giữ Q0; không tự hết chờ thành thành công.
5. **Q2 DATA_RECONCILED:** dùng một nguồn được duyệt: full authoritative state
   đến cut không gap, hoặc journal/checkpoint có protocol đầy đủ. Logical dump
   không tự có WAL replay; source không có cơ chế journal này. Ràng buộc việc
   phục hồi canonical data với accounting, không chỉ sửa quota totals.
6. Xác minh scope/cut/fence chưa đổi trước mutation. Claim/decision/retry cần
   serialization/fencing được duyệt; hai coordinator không được cùng cấp quyền.
7. **Q3 PERMITS_RECONCILED:** mutation quota-only qua protocol tương lai đã duyệt,
   lấy singleton trước quota children; recheck exact candidates/ownership và proof.
   Không giả old instance để gọi complete; không xóa rows ngoài tập được duyệt,
   không đổi Report/charge/bucket để bù slot. Crash giữa intent/effect/ack phải
   có kết luận bền vững; chưa định nghĩa schema hoặc chấp nhận best-effort log.
8. Kiểm invariants sau commit: không overshoot16global/4user, không double case/
   attempt debit/receipt, không resurrect privacy/key/permission cũ. Read/replay
   vẫn theo ACL và hiện trạng đã đối soát; M02 approval là điều kiện độc lập.
9. **Q4 RELEASE_CANDIDATE:** reviewer có thẩm quyền độc lập xem proof và gate
   còn thiếu. Việc đạt Q4 không tự đổi policy, cấp quyền hay bật live intake.
   Chỉ mở phạm vi test được duyệt riêng; mất proof hoặc cut đổi thì đóng lại.

Whole-store stop-first là **đề xuất ban đầu để review**, không live/rolling
recovery: chưa chứng minh an toàn partial recovery khi runtime khác còn chạy.
Nếu không thể fence toàn bộ old work thuộc scope, không giải phóng slot để tăng
availability. Không chốt tự động chuyển quyền/coordinator theo một heartbeat.

## 8. Sổ quyết định cần duyệt

Hướng manual có review cho MVP đã được duyệt như mục1. Các lựa chọn kỹ thuật,
phân công và authority cụ thể của R-D01..R-D12 vẫn **CHỜ DUYỆT**, không tự điền
người/kênh/secret hoặc coi đây là approve-all:

| ID | Cần chốt | Gap hiện tại |
|---|---|---|
| R-D01 | Phạm vi restore gate: backend/reads/writes/workers/side effects | Chưa có restore admission control; intake503 chưa đủ |
| R-D02 | Authority operator và reviewer độc lập; nguồn xác thực | M01 chưa phân công/quyền; không tự platform-admin |
| R-D03 | Inventory/fencing và proof mọi old work không thể tiếp tục | PID/UUID/liveness riêng lẻ chưa đủ |
| R-D04 | Freshness source ngoài rollback, lineage/generation/checkpoint | DB state hiện tại không là anti-rollback oracle |
| R-D05 | Chọn full-state cut hay complete journal; atomicity/gap protocol | Manual MVP đã thống nhất; chưa chọn nguồn/protocol, không triển khai automatic journal recovery |
| R-D06 | Durable recovery decision/claim/idempotency và split-brain control | Chưa có coordinator hoặc schema approval mới |
| R-D07 | Chuyển các bước thành code/schema/guard cụ thể | Chưa duyệt API/job/migration; giữ old SQL bất biến |
| R-D08 | Key/provenance/privacy/security-state reconciliation | M02/M04 chưa đạt; không phục hồi dữ liệu đã làm sạch |
| R-D09 | Clock/refill/window và checkpoint consistency sau restore | Không đặt clock/watermark lại cho khớp |
| R-D10 | RPO/RTO, bounded waits/batches/cost và điều kiện dừng | Chưa chọn số; P16 execution10s không là recovery SLA |
| R-D11 | Evidence/journal retention, access, disposal và dependency | TEMP không bền vững;48h counter không là hạn Report/evidence |
| R-D12 | Diễn tập PG16/HTTP, rollout và sign-off M01-M05 | Checklist đề xuất chưa chạy, real Report giữ đóng |

## 9. Cơ sở kỹ thuật, không phải quyết định triển khai

- `pg_dump` tạo backup nhất quán ngay cả khi có truy cập đồng thời. **Suy luận
  cho VietLineage:** nhất quán tại snapshot không tự chứng minh đã có mọi thay
  đổi sau snapshot. [PostgreSQL16 pg_dump](https://www.postgresql.org/docs/16/app-pgdump.html).
- PITR dùng physical base backup và WAL liên tục; logical pg_dump không phải
  base backup để WAL replay. **Suy luận thiết kế:** phải phân loại backup và
  chứng minh chain/cut trước reconcile. Không chạy cấu hình WAL/restore trong
  task này. [PostgreSQL16 PITR](https://www.postgresql.org/docs/16/continuous-archiving.html).
- Streaming replication mặc định asynchronous có thể mất transaction đã commit
  khi failover. Không suy replicated/copy thành zero-loss. Nhóm chưa chọn HA/
  synchronous_commit/RPO. [PostgreSQL16 standby](https://www.postgresql.org/docs/16/warm-standby.html).
- PostgreSQL yêu cầu ngăn old primary hoạt động như primary sau failover và
  không cung cấp sẵn toàn bộ failure-detection/failover software. **Áp dụng đề
  xuất cho app:** cần fencing authority, không dùng PID guess làm bằng chứng;
  không claim PostgreSQL đã triển khai app recovery cho nhóm.
  [PostgreSQL16 failover](https://www.postgresql.org/docs/16/warm-standby-failover.html).

## 10. Kiểm chứng của phiên lập contract

Xem phần kết quả thực chạy ở [checklist](report-ops-m03-recovery-acceptance.md).
Các ca R-T và gate recovery vẫn PLANNED/NOT TESTED dù regression cũ xanh.

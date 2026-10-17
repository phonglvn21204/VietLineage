# DUP-01B: backend review hồ sơ trùng

Ngày kiểm chứng: 16/10/2026. **IMPLEMENTED; hồi quy toàn bộ PASS.**
Người dùng đã duyệt reuse `duplicate_suggestions` + `ModificationHistory`,
legacy V10/fresh V7/guard target7, chỉ triển khai và kiểm thử trên PostgreSQL16
TEMP mới. Approval này không cho phép migrate DB đang dùng hoặc commit/push.
[Contract và lịch sử bước thiết kế](duplicate-member-01b-business-api-contract.md).

## 1. Phạm vi thực hiện

- Giữ endpoint candidates, matcher EXACT_NORMALIZED_NAME_CONTEXT_V1, scoring và
  cap của DUP-01A. Tách reader snapshot dùng chung, không thêm fuzzy/cross-tree/job.
- Owner ACTIVE theo `clans.owner_id` được preview, DISMISS, CONFIRM, REOPEN và đọc
  lịch sử trạng thái hiện tại. Membership không tự cấp quyền owner.
- DISMISS -> REJECTED; CONFIRM -> CONFIRMED; REOPEN -> PENDING. Không gán MERGED,
  không tự merge, không tạo quan hệ hay coi quyết định là kiểm chứng độc lập.
- Một current row/canonical pair min/max; audit append cùng transaction. GET
  không tạo review/audit, không tăng tree/member version.
- REJECTED chỉ suppression khi context/method/current reviewer còn đúng. Áp
  trước total/rank/top-N/hasMore, đối xứng hai chiều. CONFIRMED không suppression.
- Không sửa matcher, merge/privacy business flow, Report/sharing/bank/proof gate,
  provider adapter, ERD, POM hoặc migration đã có.

## 2. API và contract

Prefix: `/api/v1/family-trees/{treeId}/duplicate-reviews`.

| Method/path | Chức năng |
|---|---|
| GET `/preview?memberAId=&memberBId=` | Snapshot/version, metadata review, match signals/warnings và action khả dụng |
| POST collection | Một lệnh DISMISS/CONFIRM/REOPEN; create201/update200 |
| GET collection `?status=&page=0&size=20` | SQL scope chung content/count, id ASC, size1..50 |

POST đúng9 field: memberAId, memberBId, action, expectedTreeVersion,
expectedAVersion, expectedBVersion, expectedReviewVersion, detectionMethod,
snapshotKey. `expectedReviewVersion=-1` chỉ dùng khi chưa có row. Strict JSON
reject unknown/duplicate/missing/null/coercion/trailing/overflow; tối đa4096 ký tự.
Query không hỗ trợ hoặc lặp bị reject. MERGED không là filter/action MVP.

401 cho no/invalid JWT hoặc inactive; member403, outsider/resource không thuộc
scope404 theo genealogy ACL hiện hành. Body/version/context/state không hợp lệ
400/409; no-store giữ nguyên. Response review chỉ metadata, không note/profile/
email/phone. Candidates DTO cũ vẫn owner-only và có tên hồ sơ như contract01A.

## 3. Snapshot, transaction và dữ liệu cũ

Context key là SHA256 của vector có thứ tự: domain/method, tree ID/version,
persisted owner ID, eligible member IDs/version, alias IDs/member IDs, accepted
edge IDs/version/endpoints/type/kind/role, canonical pair. Không hash tên, DOB,
note hoặc URL. Array digest được clone; input đảo thứ tự không đổi key.

Đây là invalidation bảo thủ toàn bounded snapshot. Thay profile/alias/date/gender,
accepted edges, third endpoint eligibility, archive/restore, merge, privacy hoặc
proposal apply có thể làm quyết định stale/hidden. Owner mới không inherit
suppression từ reviewer cũ. Phụ thuộc supported writers tăng version hoặc thay
tập metadata; không là tamper-proof với privileged SQL sửa nội dung bỏ version.

Reads REPEATABLE_READ; writes READ_COMMITTED với khóa scalar caller shared ->
clan shared -> tree write -> review write, refresh entity sau khóa. Recheck
ACTIVE/owner, eligibility, tree/member/context và review CAS trước ghi. Không
giữ khóa qua provider I/O. Review và audit rollback nguyên tử.

Legacy rows giữ nguyên source/duplicate IDs/status/note/confidence; origin
LEGACY_UNRECONCILED, tree/snapshot metadata NULL, version0. Không backfill/canonicalize
hoặc dùng legacy row để suppression. Merge thật giữ historical review IDs, không
retarget; delete member có review bị conflict, không cascade xóa lịch sử.

## 4. Schema và phân loại lỗi

- Thêm `V10__duplicate_review_workflow.sql` và fresh `V7__duplicate_review_workflow.sql`
  byte-identical, guarded fresh-upgrade target7. Không bảng mới.
- Named UNIQUE `uk_duplicate_review_pair`; CHECK origin/version/MVP binding;
  tree FK và composite same-tree FKs về `uk_member_tree_id`; không ON DELETE CASCADE.
- Index tree/status/id và candidate-side cho collection/incident review.
- Chỉ constraint name đã nhận diện + SQLSTATE23505/23503/23514 được map409.
  Message chứa từ khóa hoặc lỗi DB khác không bị đổi thành conflict giả.
- Hai lineage migration tests giữ4 legacy rows, replay không đổi fingerprint;
  lỗi DDL chủ động chứng minh rollback metadata/constraints nguyên tử.
- 19 SQL có trước task giữ raw SHA256; immutable fresh V1/generator/archive giữ.
  Test helper backup/schema/guard chỉ cập nhật assertion current lineage10/7,
  không sửa nghiệp vụ Donation/Website/Report.

Source mới yêu cầu schema10/7. Startup `postgres` kế tiếp có thể tự chạy V10 do
Flyway hiện hành; task này không chặn bằng runtime flag mới và không cấp quyền
rollout. Không restart/deploy vào DB đang dùng trước inventory, backup/restore
review và approval riêng. IntelliJ đang chạy không bị restart hoặc migrate.

## 5. Kết quả đã chạy

Java17, Maven3.9.9, UTC, halt-on-DDL-error, provider mock. Builds dùng snapshot
POM/src private/ignored; không `clean` workspace target chứa bằng chứng cũ.

| Lượt | Tests/suites | Fail/Error/Skip | BUILD |
|---|---|---|---|
| Focused H2 | 167/12 | 0/0/0 | SUCCESS, 04:16 |
| Focused PostgreSQL16.15 legacy | 203/16 | 0/0/0 | SUCCESS, 05:15 |
| Full H2 clean install | 1982/145 | 0/0/0 | SUCCESS, 10:33 |
| Full PG16.15 legacy clean install | 2247/172 | 0/0/0 | SUCCESS, 18:34 |
| Full PG16.15 fresh clean install | 2247/172 | 0/0/0 | SUCCESS, 18:47 |

H2 fast loại tường minh27 file native-tagged `postgres-concurrency`;145 XML có
UTC/halt-DDL đúng, không suite native lọt vào H2. Không gọi lượt này là H2
unfiltered hoặc PostgreSQL/concurrency proof.
PG legacy chạy đủ27 native suites/265 JUnit cases; diff case inventory PG-only265,
H2-only0. Không gọi265 ca này là265 races: còn constraint, migration và HTTP.
Đối chiếu XML với regression1933 trước task: raw6 display IDs đổi do method
`onlyExactOrderedFreshPrefixesThroughSixAreAccepted` đổi tên sang ThroughSeven;
sáu prefix cũ vẫn chạy. Sau đối chiếu rename tường minh,0 ca cũ bị mất,49 ca mới
(47 portable review +2 tham số guard), tổng1982. Không che test removal bằng count.

PG-only focused36 JUnit cases:18 concurrency,12 native constraint,4 migration,
2 HTTP test methods. Không cộng HTTP request count vào JUnit total. Native cluster
do runner tạo bằng initdb/pg_ctl tại loopback15442, role trust chỉ test/ACL private;
runtime major16 và data_directory được guard, không15433/5432/IntelliJ8080.

Concurrency:2 same-version create/update races;12 review/profile/alias/edge/merge/
privacy/delete theo cả2 thứ tự;4 authority deactivation/owner-transfer theo cả2
thứ tự. Independent transactions/connections, barrier/latch timeout, không sleep
hoặc outer test transaction. Assert response lẫn committed rows/version/audit.
Authority writer mô phỏng bằng SQL trên user/clan giả trong DB runner sở hữu để
kiểm tra row-lock/authority ordering; không coi là E2E API chuyển owner mới.

Raw SQL bypass pre-check chứng minh exact named UNIQUE23505, CHECK23514,
cross-tree FK23503 và restrict delete/no orphan. Đây là PG16 thật, không H2 mode.

Real curl focused:46 requests,0 failure; fake users register -> unverified403 ->
mock-mail OTP verify -> login200, `/me` xác nhận2 ID khác nhau. Test đóng/tạo lại
Spring Boot/Tomcat context và login lại, review vẫn suppression; không restart
IntelliJ và không claim separate-JVM crash recovery. Status riêng `curl.exe -w`,
parse JSON rồi mới xóa file request/response/header tạm. Token chỉ dùng nội bộ,
không in success response; báo cáo HTTP chỉ expected/actual status/error code.

Đo SQL portable/native:10 prepared statements với2 profiles/0 review, vẫn10 với
100 profiles/10 dismissals;89 candidates còn lại, top50/hasMore đúng. Không là
benchmark10k member/40k edge, capacity review/audit hay latency SLA.

Corpus8 ví dụ giả được gán nhãn test: TP3/FP1/FN1/TN3, có cùng tên khác người,
anh em/shared parent, alias và thiếu/xung đột ngày. Không corpus thực/đánh giá
khoa học độc lập; score không probability, không tuyên bố đã hiệu chuẩn độ chính xác.

Lượt đỏ giữ bằng chứng: compile-only ban đầu lỗi Iterator API; focused attempt1
lỗi compile checked exception ở2 migration-test methods. Đã sửa helper/parser;
không coi lượt compile-fail là test PASS. Focused đầu119 PASS là checkpoint cũ,
không cộng vào167/203 hoặc dùng làm full regression của source cuối.

## 6. Đối chiếu acceptance B01-B36

| Nhóm | Bằng chứng focused đã PASS | Giới hạn |
|---|---|---|
| B01-B11,B17-B18,B20 | DuplicateReviewIntegrationTest43, curl46 requests | Mỗi ID là nhóm assertion, không bằng số JUnit cases |
| B12-B15 | Real profile/alias/edge/status/third-archive/third-privacy/restore/proposal writers; owner-change; context unit2 | Invalidation toàn snapshot; không chống privileged SQL bỏ version |
| B16 | Metadata DB/audit/DTO assertions, context raw-content independence | Không audit PII/backup/legacy note toàn hệ thống |
| B19 | Bốn cap/unit tests cũ và bounded reader chung | Không load/capacity benchmark mới |
| B21-B24,B30,B36 | PG18 concurrency cases, real merge/privacy/delete | Không multi-process/crash hoặc read linearizability |
| B22,B27-B29 | PG12 raw constraints,4 migrations, exact-name/state unit, audit rollback integration | Legacy note retention/scrub cần policy riêng |
| B25-B26 | Real failed/successful merge và historical IDs giữ nguyên | Không review prerequisite mới hoặc auto MERGED |
| B31 | Focused native migrations cả2lineages/guard31 | Full regression fresh/legacy PASS |
| B32 | Constant10 SQL tại2vs100profiles/10reviews | Boundary cap cũ có test; chưa benchmark maximum/long history |
| B33-B34 | Corpus8cases, aggregate TP/FP/FN/TN báo riêng | Không empirical precision/recall trên dữ liệu thật |
| B35 | 46 real curl requests, register/mockverify/login/context restart | Fake-only; chưa deployment/staging/IntelliJ/live providers |

## 7. Bằng chứng và phần còn lại

Focused final: `target/vietlineage-donation01f-dupreview-focus2-20261016`.
Full final: `target/vietlineage-donation01f-dupreview-full-20261016`.
Manifest trước task: `target/duplicate01b-implementation-9e3729f7d65541d08a85fc715f6c8d21`.
Evidence ignored/private local, không là kho durable hoặc phê duyệt retention;
không purge/export/đổi artifact cũ. Các root compile/focus1 đỏ vẫn giữ.

Chưa rollout DB hiện tại, chưa FE, real corpus/fuzzy/cross-tree/production load,
retention/capacity review-audit và legacy note inventory chưa duyệt. Read đã bắt
đầu trước privacy commit có thể giữ RR snapshot cũ; không hứa thu hồi response
đang truyền. Report failure lịch sử root UNKNOWN không được chữa bằng task này.
Sharing/Report/bank/proof operational gates giữ nguyên. Không commit/push,
không thay đổi research/ hoặc tài khoản thật, không gọi provider thật.

## 8. Phạm vi file của lượt implementation

- 19 Java main mới trong module familytree: controller/service/impl/repository/
  mapper,5DTO,3enum, snapshot model và5 support helpers.
- 5 Java main cũ: DuplicateSuggestion, GenealogyExceptionHandler, GenealogyAudit,
  MemberDuplicateServiceImpl và FreshPostgresUpgradeStrategy. Detector chỉ dùng
  reader chung/suppression; không đổi matcher01A.
- 2 SQL mới + target7 trong application-postgres-fresh-upgrade.yml; không sửa SQL cũ.
- 10 test/helper mới DuplicateReview*,6 test/helper hiện hữu đổi constructor hoặc
  assertion/schema history current release. Các test business cũ không bị xóa.
- 3 docs (contract/report này và db-baseline README) + memory.md cuối lượt.
  43 source/resource files được thêm/sửa so với manifest đầu task; các thay đổi
  dirty có trước ở SecurityConfig/Report/privacy/repositories/runner/research giữ nguyên.

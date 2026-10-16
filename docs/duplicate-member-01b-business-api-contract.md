# DUP-01B: contract xử lý gợi ý hồ sơ trùng

Ngày: 16/10/2026. **CONTRACT ĐÃ DUYỆT, BACKEND ĐÃ IMPLEMENT.**
Sau bước contract, người dùng đã duyệt reuse scaffold/audit, legacy V10/fresh V7/
guard target7 và chỉ triển khai/kiểm thử trên PostgreSQL16 TEMP mới. Focused H2
167/167, PG16.15 203/203 PASS; full H2 1982/1982 và PostgreSQL16.15 legacy/fresh
2247/2247 PASS. Không duyệt DB rollout,
commit/push hoặc mở gate thật. Xem [báo cáo implementation](duplicate-member-01b-implementation-report.md)
để biết kết quả/giới hạn hiện tại. Các mô tả hiện trạng cũ và mục9 bên dưới là
lịch sử của bước thiết kế, không thay kết quả implementation bằng hồi quy cũ.

## 1. Mục tiêu và giới hạn

Owner xem gợi ý, ghi nhận bỏ qua/xác nhận hoặc mở lại quyết định. Lưu được quyết
định qua refresh/restart, nhưng không dùng quyết định cũ để che dữ kiện mới.
"Xác nhận" là nhận định của owner, **không phải xác thực danh tính độc lập**,
không tạo quan hệ huyết thống và không tự gộp hai hồ sơ.

Giữ matcher EXACT_NORMALIZED_NAME_CONTEXT_V1, trọng số, giới hạn quét và quyền
của DUP-01A; không fuzzy, dò khác cây, job nền, thông báo/provider hay FE.
Không biến review thành điều kiện bắt buộc mới của merge hiện hữu.
Không triển khai thêm Report/recovery/sharing hoặc mở các gate đang đóng.

## 2. Đối chiếu source trước implementation (lịch sử audit)

| Thành phần | Đã có thật | Thiếu cho workflow mới |
|---|---|---|
| [DuplicateSuggestion](../src/main/java/com/company/project/module/familytree/entity/DuplicateSuggestion.java) | Hai FK member, reviewer, status, confidenceScore, note, BaseEntity timestamps | Không tree scope, origin, version, canonical unique hoặc snapshot binding |
| [DuplicateStatus](../src/main/java/com/company/project/module/familytree/enums/DuplicateStatus.java) | PENDING/CONFIRMED/REJECTED/MERGED | Enum không đồng nghĩa đã có service hoặc trạng thái đã được kiểm chứng |
| [Detector 01A](../src/main/java/com/company/project/module/familytree/service/impl/MemberDuplicateServiceImpl.java) | Owner-only, read-only, bounded snapshot; không ghi suggestion | Chưa đọc/lưu review, chưa loại cặp đã bỏ qua |
| [Matcher](../src/main/java/com/company/project/module/familytree/support/MemberDuplicateMatcher.java) | Exact tên/alias và corroboration, signals/warnings, không tự merge | Chưa có snapshot key hoặc cơ chế quyết định |
| [MemberLifecycleServiceImpl](../src/main/java/com/company/project/module/familytree/service/impl/MemberLifecycleServiceImpl.java) | Preview + merge explicit/version/graph validation; giữ ID nguồn lịch sử | Không cập nhật suggestion thành MERGED; không tự chuyển review sang đích |
| [MemberPrivacyServiceImpl](../src/main/java/com/company/project/module/familytree/service/impl/MemberPrivacyServiceImpl.java) | Durable hold trước scrub; loại profile khỏi detector hiện hữu | Không có reader review mới; không được thêm note/snapshot PII vào workflow |
| [GenealogyAudit](../src/main/java/com/company/project/module/familytree/support/GenealogyAudit.java) | ModificationHistory metadata + actor, cùng transaction gọi | Cần action review và payload metadata có kiểu, không snapshot profile |
| [FamilyMemberServiceImpl](../src/main/java/com/company/project/module/familytree/service/impl/FamilyMemberServiceImpl.java) | Delete chặn sourceSuggestions/duplicateSuggestions; alias update buộc tăng member version | Không được cascade xóa review hoặc làm mất lịch sử để cho delete PASS |
| SQL hai lineage | V1 legacy và fresh có scaffold, uk_member_tree_id(family_tree_id,id) | Chưa có migration review |

Phát hiện quan trọng: merge preview hiện chỉ **đếm** suggestion references; merge
giữ nguyên ID trong suggestion. Vì vậy không được quảng bá rằng workflow review
đã tích hợp merge, hoặc tự retarget nguồn đã merged.

Source tại thời điểm audit contract có legacy V1–V9, fresh V1–V6, guarded fresh-upgrade target 6.
Báo cáo codebase 16/09 chỉ là lịch sử; các kết luận trên lấy từ Java/SQL hiện tại.

## 3. Quyền và phạm vi

- Caller từ JWT hợp lệ và User ACTIVE; chỉ persisted clan.owner_id hiện tại.
- Tree tồn tại trong clan đang được phép; không tin role/reviewerId từ client.
- Hai member khác ID, cùng tree, không archived/merged/erasurePending/
  directIdentifiersRemoved/unknownName. RESTRICTED chỉ owner đọc như 01A.
- Collection/content/count dùng cùng SQL scope trước paging, bao gồm cả hai đầu
  mút; không tính review có một đầu mút bị hold hoặc khác cây rồi chỉ giấu content.
- Không JWT/invalid JWT/INACTIVE: 401; ACTIVE member không phải owner: 403;
  outsider/tree không được thấy, member không hợp lệ hoặc khác scope: 404 theo
  cơ chế che tài nguyên hiện hành. Không kèm email/phone/tên ở lỗi.
- Owner mới có thể đọc metadata lịch sử còn hợp lệ trong cây, nhưng không tự
  thừa hưởng hiệu lực bỏ qua/xác nhận của owner cũ. Khác reviewer hiện tại làm
  quyết định STALE_REVIEWER; quyết định lại phải explicit và có version mới.
- Mọi response mới dùng genealogy no-store. Không export/public/share review.

## 4. Danh tính cặp và hiệu lực quyết định

### 4.1. Canonical pair

Cặp được server chuẩn hóa thành:
`source_member_id=min(A,B), duplicate_member_id=max(A,B)`.
A→B và B→A là cùng một review row. Đây chỉ là thứ tự khóa/key;
**không xác định hồ sơ sẽ bị gộp hoặc hồ sơ được giữ**.

Chỉ persist sau lệnh explicit của owner, không ghi DB khi GET candidates/preview.
Một current row cho một cặp trong tree; các thay đổi quyết định append audit.
Không tự sinh hàng triệu suggestion cho mọi cặp trong cây.

### 4.2. Snapshot binding

Không chỉ so hai member version: shared-parent/partner hoặc trạng thái đầu mút
trung gian có thể đổi khi hai member chính không đổi.

Đề xuất key có version `DUP_REVIEW_CONTEXT_V1`, SHA-256 của vector metadata có
thứ tự cố định, tính lại từ **cùng bounded snapshot mà matcher sử dụng**:

- tree ID/version, current persisted owner ID, canonical pair, detection method;
- toàn bộ eligible member IDs/version được detector đọc, theo ID;
- alias IDs/member IDs theo ID; alias-only write phải tăng member version như
  flow hiện tại (không dựa riêng updatedAt có thể trùng độ chính xác timestamp);
- toàn bộ eligible ACCEPTED relationship IDs/version/endpoints và enum kind/role/
  type liên quan đầu vào detector, theo ID. Thay đổi tập cạnh cũng đổi key.

Key không chứa hoặc hash từ tên, ngày sinh, ghi chú, địa chỉ hay URL chứng từ.
Không lưu vector dài vào DB/audit; chỉ key và version metadata tối thiểu.
IDs/digest vẫn là dữ liệu nội bộ, không coi là ẩn danh hoặc token cấp quyền.
Client không được cung cấp digest thay cho kiểm tra quyền hoặc phiên bản DB.

Đây là invalidation **bảo thủ toàn snapshot**: thay đổi hồ sơ/cạnh khác trong
cùng cây cũng có thể làm quyết định cũ hết hiệu lực. Ưu tiên không bỏ sót do
quyết định cũ; chấp nhận owner có thể phải review lại. Chưa tối ưu invalidation
riêng từng cặp hoặc khẳng định key này có thể dùng qua phiên bản thuật toán khác.

Trước implementation phải có test writer coverage cho mọi đầu vào matcher:
profile/alias, relationship create/update/status, archive/restore, merge, hold/
erasure và proposal apply. Nếu có writer đổi đầu vào mà không đổi vector trên,
đây là blocker; không vá bằng cách tin timestamp hoặc giữ key cũ.

Review command **không** tự đổi tree/member version hoặc tree.updatedAt;
nếu không, quyết định vừa ghi sẽ tự invalid. Chỉ review row version/audit thay
đổi. GenealogyAudit hiện không tự touch tree; phải regression test điểm này.

### 4.3. Bảng trạng thái

| Lệnh owner | Điều kiện | Status lưu | Hành vi |
|---|---|---|---|
| DISMISS | Current matcher còn gợi ý; snapshot/version tươi | REJECTED | Bỏ qua đúng cặp và snapshot, không khẳng định hai người chắc chắn khác nhau |
| CONFIRM | Current matcher còn gợi ý; snapshot/version tươi | CONFIRMED | Đánh dấu đã review, tiếp tục merge-preview explicit nếu muốn |
| REOPEN | Row đã tồn tại; hai profile còn eligible; snapshot/version tươi | PENDING | Bỏ hiệu lực quyết định trước; không tạo gợi ý nếu matcher không còn match |
| Cùng status + cùng binding hiện tại | Không có thay đổi | Không đổi | 409 STATE_UNCHANGED, không tăng version/audit |
| Data/method/reviewer đã đổi | Khi đọc/tính matcher mới | Giữ status lịch sử | currentness=STALE_CONTEXT hoặc STALE_REVIEWER; không suppression |
| Một member hold/erased/archived/merged | Reader/command | Giữ row lịch sử | Ẩn khỏi review content/count, không retarget ID hoặc tạo lại định danh |

STALE không cần status mới hoặc job cập nhật hàng loạt; là hiệu lực suy ra lúc
đọc. MERGED hiện hữu chỉ giữ cho legacy; 01B **không** tự set MERGED khi confirm
hoặc chỉ nhìn thấy source mergedInto. Muốn liên kết review với mergeRecord trong
cùng transaction là scope tiếp theo, không giả lập bằng callback/best effort.

## 5. API contract đã triển khai

Ba route mới, tất cả dưới `/api/v1/family-trees/{treeId}/duplicate-reviews`:

| Method/path | Mục đích | Thành công |
|---|---|---|
| GET /preview?memberAId=&memberBId= | Tính matcher và binding current cho một cặp, đọc review nếu có | 200, không ghi DB |
| POST / | DISMISS/CONFIRM/REOPEN có expected versions và snapshot key | 201 tạo row, 200 cập nhật |
| GET /?status=&page=0&size=20 | Metadata review MVP, phân trang id ASC | 200, content/count cùng ACL |

Preview trả tree/pair versions, current review ID/version/status nếu có,
detectionMethod, snapshotKey, rankingScore/signals/warnings của matcher hiện tại,
currentness và allowedActions. Không copy hồ sơ/các ghi chú riêng tư vào review.
Cặp còn eligible nhưng không match trả 200, match=null; chỉ có thể REOPEN row đã
tồn tại. Không cho DISMISS/CONFIRM một cặp bất kỳ ngoài rule detector.

POST DTO strict:
`memberAId, memberBId, action, expectedTreeVersion, expectedAVersion,
expectedBVersion, expectedReviewVersion, detectionMethod, snapshotKey`.

- ID dương, hai ID khác nhau; tree/member versions >=0.
- `expectedReviewVersion=-1` nghĩa là kỳ vọng chưa có row; giá trị >=0 là CAS.
- action chỉ DISMISS/CONFIRM/REOPEN; key hex64, method whitelist đúng phiên bản.
- Không nhận reviewer/owner/status/score/note/profile/merge target, field lạ,
  số dạng chuỗi, null thay cho field bắt buộc hoặc enum dạng số.
- Response metadata: ID, tree/canonical pair, review version/status, reviewedAt,
  observed versions, method, currentness; không JWT/email/phone/note/profile JSON.

List status là **status đã lưu** (PENDING/CONFIRMED/REJECTED), không phải bộ lọc
currentness. Không post-filter stale row sau paging làm lệch totalElements.
Tính currentness trên bounded snapshot cho page đã chọn; nếu không tính đầy đủ
được, trả conflict scan-limit thay vì ghi CURRENT hoặc trả partial success.
Size 1–50; page >=0, offset không quá Integer.MAX_VALUE; không sort tùy ý.

### Tích hợp GET candidates 01A

Giữ nguyên path, DTO, tên field và allowed parameter `limit`.
Sau khi có kết quả matcher đầy đủ, loại **chỉ** row MVP REJECTED có binding,
reviewer và hai profile vẫn current. Loại trước totalCandidates/top-N/hasMore,
không lấy top20 rồi mới loại làm thiếu ứng viên.

CONFIRMED vẫn có thể xuất hiện: chưa merge không có nghĩa không còn trùng.
Muốn xem quyết định, dùng preview/list mới; không nhồi status vào DTO 01A.
Legacy rows không ảnh hưởng ranking, suppression, quyền hoặc totalCandidates.
Ngưỡng đầu vào 10.000 profile/20.000 alias/40.000 edge giữ nguyên trước suppression:
review không được dùng để lách cap hoặc làm kết quả quét một phần thành thành công.
Suppression chỉ đọc các review MVP REJECTED incident với member đang xét và các
candidate eligible trong snapshot, không load mọi review của cây hoặc truy vấn
riêng từng candidate. Canonical pair unique giới hạn số cặp cho một nguồn; cần
kiểm tra SQL/plan và query count thực, không lấy paging của list làm bảo đảm cho
truy vấn suppression này.

### Lỗi và retry

400 validation/field/query sai; 401/403/404 như mục 3; 409 cho VERSION_CONFLICT,
DUPLICATE_CONTEXT_CHANGED, DUPLICATE_NOT_A_CANDIDATE, STATE_UNCHANGED hoặc
DUPLICATE_SCAN_LIMIT_REACHED; message chung, không kèm dữ liệu hồ sơ.

CAS đảm bảo không có hai cập nhật từ cùng review version. Không tuyên bố POST
có transparent idempotency/exactly-once: mất response thì GET preview/list mới;
retry version cũ có thể nhận409. Không tự đổi request sang version mới hoặc
ghi thêm audit để "retry thành công". Không thêm bảng command-id riêng trong MVP.

Chỉ named unique/FK/check đã nhận diện và SQLSTATE đúng mới được map409.
Lỗi DB không liên quan vẫn500 đã sanitize; không tìm chuỗi "duplicate" chung
trong exception hoặc log raw SQL/PII. Không bắt lỗi rồi tiếp tục dùng transaction
đã bị PostgreSQL đánh dấu rollback-only.

## 6. Storage đề xuất: tái sử dụng scaffold, không thêm bảng

**Cần schema approval riêng. Chưa có SQL mới trong task contract này.**

Mở rộng `duplicate_suggestions`; reuse `modification_histories` để lưu audit
metadata cùng transaction, không tạo duplicate_review_history hoặc queue mới.

| Field | Đề xuất |
|---|---|
| record_origin | LEGACY_UNRECONCILED cho tất cả row cũ; MVP chỉ writer mới |
| family_tree_id | NULL cho legacy; bắt buộc cho MVP |
| version | bigint >=0, default0, JPA @Version; không dùng BaseEntity.updatedAt làm CAS |
| observed_tree_version | Version cây tại review |
| observed_source_version / observed_duplicate_version | Gắn với canonical pair, không thứ tự A/B client |
| detection_method | Phiên bản matcher whitelist |
| context_key | SHA-256 metadata binding, độ dài64 |
| reviewed_at | Instant/timestamptz cho command mới; không reinterpret timestamp legacy |
| reviewer/status | Reuse fields cũ, server-set; status MVP chỉ PENDING/CONFIRMED/REJECTED |
| note/confidence_score | Legacy giữ nguyên; MVP luôn NULL, không coi confidence là xác suất |

Ràng buộc đề xuất:
- `uk_duplicate_review_pair`: UNIQUE(family_tree_id,source_member_id,duplicate_member_id).
- `ck_duplicate_review_origin`: chỉ hai origin, NOT NULL.
- `ck_duplicate_review_mvp`: MVP bắt buộc metadata/reviewer/status/key hợp lệ,
  version không âm, source<duplicate, note/confidence_score NULL.
- Legacy giữ treeId và snapshot metadata NULL, không tự normalize/swap/backfill
  owner hoặc chuyển CONFIRMED/MERGED cũ thành quyết định có hiệu lực.
- `fk_duplicate_review_source_tree` và `fk_duplicate_review_candidate_tree`:
  composite FK về uk_member_tree_id có sẵn. Không ON DELETE CASCADE.
- Index list (tree,status,id) và candidate-side (tree,duplicate_member_id,id)
  được chốt cùng migration/tests, không thêm index trên nội dung cá nhân.

Legacy treeId NULL cho phép giữ các cặp trùng/cùng-ID/khác-tree cũ mà không
canonicalize phá dữ liệu. MVP phải NOT NULL theo CHECK tường minh, tránh việc
CHECK nhận UNKNOWN làm lọt dữ liệu thiếu. Unique mặc định của PG phân biệt NULL;
composite FK giữ hai đầu mút cùng tree mà không phải CHECK truy vấn bảng khác.
Cơ sở: [PostgreSQL16 Constraints, mục5.4.1/5.4.3/5.4.5](https://www.postgresql.org/docs/16/ddl-constraints.html).
Đây là lý do thiết kế, **chưa phải constraint đã tạo hoặc test PASS**.

Audit action DUPLICATE_DISMISS/CONFIRM/REOPEN, entityType DUPLICATE_REVIEW, entityId
review row, actor và thời điểm server. Payload chỉ status/version/pair ID/method/
observed versions; không raw note, key vector, tên hoặc profile snapshots. Không
trả raw JPA collections. Existing history owner-only giữ nguyên; quyết định
review không là bằng chứng độc lập hoặc quyền cấp thêm cho actor.

### Hai lineage và dữ liệu đang dùng

Đề xuất migration kế tiếp:
- Legacy: `V10__duplicate_review_workflow.sql`, giữ V1–V9 bất biến.
- Fresh: `V7__duplicate_review_workflow.sql`, giữ fresh V1–V6 bất biến.
- Guarded fresh-upgrade target7, prefix lịch sử và validate/clean-disabled/
  no-baseline/out-of-order guard phải giữ, không regenerate fresh V1.
- Schema/model đi cùng nhau; không để H2 ddl-auto=update thay chứng minh migration.
- Chỉ implement/test sau approval, trên **PostgreSQL16 TEMP mới do runner sở hữu**.
  Không migrate DB đang dùng, repair/checksum/baseline shortcut hoặc sửa ERD.
- Migration phải giữ mọi row/field legacy cũ; chỉ thêm metadata origin/version.
  Nếu inventory khác giả định thì dừng, không xóa/đổi tên/đoán cặp để cho migrate PASS.

## 7. Transaction, cạnh tranh và tích hợp

Read snapshot theo REPEATABLE_READ như detector hiện tại. Mutation một transaction
ngắn, đề xuất **caller shared -> clan shared -> tree write -> review write**;
owner không cần khóa membership để tự có quyền. Khóa scalar ID trước hydration/
refresh, kiểm tra lại ACTIVE và persisted owner sau khóa, không nâng quyền từ
reviewer cũ. Không lấy user/clan lock lần đầu sau khi đã giữ tree/review lock.
Pattern caller/clan shared đã có tại
[DonationAuthorization](../src/main/java/com/company/project/module/donation/support/DonationAuthorization.java)
và [ReportTargetAccess](../src/main/java/com/company/project/module/moderation/support/ReportTargetAccess.java);
đây là đối chiếu thứ tự, không import helper Donation/Report vào familytree hoặc
refactor authority của các module đó. Phải kiểm tra lock graph hiện hữu và race
deactivation/owner change trước nghiệm thu; không giữ khóa qua provider I/O.

Sau khóa tree: đọc lại hai member, lấy snapshot matcher đầy đủ, kiểm tra tree/
member versions + context key + current owner; rồi mới đọc/khóa review row và
kiểm tra expectedReviewVersion. Candidate eligibility trước mọi mutation.
Unique là lớp bảo vệ DB, không chỉ application pre-check. Không touch tree/member
để lưu review, không lazy-load ba profile lớn qua EntityGraph chỉ để cập nhật note.

Hai lệnh cùng version: một thắng, một409; tăng version một lần, append một audit.
Audit lỗi rollback cả review, không partial decision. Cạnh tranh với profile/
alias/edge/merge/hold: hoặc review commit trước rồi bị coi stale/hidden, hoặc
command thua kiểm tra version/context/eligibility; không lấy snapshot cũ ghi lại.
Phải test bằng connection/transaction độc lập, latch/barrier timeout, không sleep.

Không tự gọi merge sau CONFIRM. Người dùng xem merge-preview hiện có, chọn source/
target/preferSourceFields/consent rồi gọi merge với version tươi. Conflict của
preview/merge không được bỏ qua chỉ vì review CONFIRMED. Failed merge không đổi
review thành MERGED; successful merge giữ historical IDs, không retarget A→C.

Read transaction bắt đầu sau hold/erasure commit phải loại profile/review khỏi
reader/list/count. Read REPEATABLE_READ đã bắt đầu trước commit có thể còn snapshot
cũ; không tuyên bố đã hủy response đang truyền hoặc cung cấp linearizable read.
Old review body không chứa dữ liệu để khôi phục tên/note, command luôn revalidate
dưới khóa; không thêm PII vào row/audit.
Legacy note đã tồn tại **không được 01B tự công bố**; privacy scrub hiện chưa
đọc/xóa note legacy này. Việc xử lý dữ liệu legacy đó cần inventory/policy riêng,
không gọi workflow metadata-only là đã xóa mọi PII trong scaffold/backup.

Các thay đổi genealogy hiện hành thường serialize bằng tree lock, nhưng planner/
ORM/session cũ vẫn cần thử nghiệm thực; không lấy thiết kế lock làm bằng chứng
race PASS. Cơ sở về row lock/refresh sau chờ:
[PostgreSQL16 Explicit Locking, mục13.3.2](https://www.postgresql.org/docs/16/explicit-locking.html).

## 8. Ma trận nghiệm thu đề xuất

Các case sau được lập là **PLANNED / NOT TESTED ở bước contract**. Trạng thái
đã thực chạy và giới hạn từng nhóm được cập nhật trong báo cáo implementation,
không dùng hồi quy1933 cũ làm PASS cho endpoint/schema/suppression/race mới.

| ID | Case và assertion chính |
|---|---|
| B01 | Owner ACTIVE preview/candidates đúng scope; GET không ghi row/audit/version |
| B02 | No JWT/invalid/INACTIVE401; member403; outsider404; response không PII |
| B03 | A=B400; nonpositive ID400; cross-tree404; role/reviewer/status injection400 |
| B04 | Archive/merge/unknown/hold/erased ở một đầu mút: content/count đều không có |
| B05 | A→B/B→A tạo đúng một canonical row; không chọn ngầm merge survivor |
| B06 | DISMISS mới201/REJECTED, restart/refresh vẫn giữ khi snapshot không đổi |
| B07 | Suppression trước total/top-N/hasMore; đối xứng A/B; CONFIRMED không suppression |
| B08 | CONFIRM ghi decision, không đổi profile/graph/links/evidence/media hoặc tự merge |
| B09 | REOPEN version tươi200/PENDING; gợi ý chỉ xuất hiện khi matcher hiện còn match |
| B10 | REOPEN row không tồn tại409; lệnh cùng status/binding409, không audit/version mới |
| B11 | expectedReviewVersion=-1 đã có row409; missing/null/coercion/unknown field400 |
| B12 | Đổi tên/alias/ngày/gender làm context stale; old POST409, bỏ qua cũ hết hiệu lực |
| B13 | Chỉ đổi accepted parent/partner/edge status/third-endpoint eligibility: stale dù hai member chính chưa đổi |
| B14 | Đổi method/owner/tree metadata: stale; owner cũ mất quyền, owner mới không inherit suppression |
| B15 | Reorder input SQL không đổi key; thay tập ID/version đổi key; A/B đảo không đổi key |
| B16 | Vector/DB/audit/response/log không chứa tên/DOB/note/URL hoặc hash từ các giá trị đó |
| B17 | Review command không đổi tree/member versions; quyết định vừa ghi vẫn current |
| B18 | No match200/match=null; DISMISS/CONFIRM409; REOPEN không tạo match giả |
| B19 | Hết cap detector409 trước suppression; không partial-success hoặc coi không tìm thấy trùng |
| B20 | List status/page/size/order, count cùng ACL; stale không bị post-filter lệch count |
| B21 | Hai command cùng version: một thành công/một409; một version increment/audit |
| B22 | Hai create A/B đảo chiều: unique thật chặn duplicate kể cả bỏ Java pre-check |
| B23 | Review với profile/alias/relationship change, cả hai thứ tự commit, không stale write |
| B24 | Review với merge/hold/erasure, cả hai thứ tự; hidden/count đúng, không retarget/khôi phục PII |
| B25 | Merge-preview báo conflict dù CONFIRMED; failed merge không đổi review thành MERGED |
| B26 | Successful merge flow hiện có: historical IDs giữ, list/count loại merged source |
| B27 | Audit failure rollback review; unknown DB lỗi500; named unique/FK+SQLSTATE đúng mới409 |
| B28 | Raw DB insert cross-tree/self-pair/null metadata/negative version vi phạm constraint MVP |
| B29 | Legacy null/status/note/confidence/self-pair/duplicate/cross-tree giữ nguyên và không ảnh hưởng suppression |
| B30 | Delete member đang có review409; không cascade mất row/audit; race insert/delete không orphan |
| B31 | Fresh/legacy migrate+validate PG16 thật; checksum cũ nguyên; schema/constraint/test selection tương đương |
| B32 | Ngưỡng JDBC batch/scan/paging và N+1: chỉ tối ưu khi có phép đo, không hạ cap để PASS |
| B33 | Fake corpus: thật sự trùng, cùng tên khác người, anh em chung cha/mẹ, alias, thiếu/xung đột ngày |
| B34 | Bộ dữ liệu gán nhãn tách unit/integration; báo false-positive/false-negative, không suy score=probability |
| B35 | Real HTTP curl fake users qua register/mock-email verify/login; assert status+JSON, không dùng JWT fixture thay E2E |
| B36 | Deactivation/owner change với command, cả hai thứ tự: fresh authority quyết định, không former-owner write/PII/500 bất ngờ |

Native races/migration/unique/FK phải chạy PG16 thật, không gọi H2 compatibility là
PG PASS. Providers mock; không SQL bypass emailVerified/passwordHash để lấy JWT.
Standalone chỉ backend/DB test riêng, không restart IntelliJ hoặc dùng tài khoản
thật. PG full/HTTP được báo riêng, không cộng số request vào JUnit total.

## 9. Lịch sử bàn giao bước contract, trước approval implementation

File này là thiết kế và test plan, không tạo Java/SQL/config/API/DB mới.
Cần duyệt trước implementation: mở rộng scaffold + audit metadata, V10 legacy/
V7 fresh và guard target7, chỉ test DB TEMP; không mặc định đồng ý DB rollout.

Hồi quy thực chạy ngày16/10 trên snapshot mới, không clean workspace/target cũ:

| Lượt | Tests/suites | Fail/Error/Skip | BUILD |
|---|---|---|---|
| H2 fast mvn clean install, UTC, halt-on-DDL-error | 1933/141 | 0/0/0 | SUCCESS, exit0, 10:47 |

23 file native-tagged postgres-concurrency được loại tường minh; không phải H2
unfiltered hoặc PostgreSQL/race PASS. 141 XML có UTC/halt-DDL, XML/log/summary
khớp, 0 DDL error. 842 POM/src inputs và inventory giữ byte-identical trước/
snapshot/sau; cả19SQL trong src không đổi. JAR không chứa test helper. Ca
ReportQuotaHttpIntegrationTest có failure lịch sử đã PASS trong lượt này, nhưng
root cause cũ vẫn UNKNOWN; không sửa Report hoặc nói failure đó đã được chữa.

Evidence private/ignored:
`E:/SEP_490/target/duplicate01b-contract-h2-62bebb3102da4d6f8924d845faadbccb`
(log, source manifest, XML, summary, JAR). Đây không phải kho bằng chứng dài hạn
hoặc policy retention mới; không export/purge/chỉnh các artifact cũ.

Kiểm tra bàn giao: 10 local source links hợp lệ, B01–B36 không trùng/thiếu ID;
UTF-8/no BOM, không conflict marker/trailing whitespace trên contract và memory.
`git diff --check` exit0, chỉ cảnh báo LF/CRLF, không đổi config để che cảnh báo.
Scan285log/XML/txt không thấy JWT lexeme (không phải audit PII/secret toàn diện),
không còn JVM do lượt này sở hữu. Branch feat/clan-member-onboarding/HEAD7043e8c
giữ nguyên;15tracked modified/66untracked entries gồm các task trước, staged0,
research tracked0 và vẫn untracked. Chỉ contract này và memory được sửa ở bước này.

Không chạy PostgreSQL/curl mới, không tạo DB hoặc test user thật trong bước này.
Không coi hồi quy source không đổi là nghiệm thu36case B01–B36 hoặc migration/
API mới. 36 case tại thời điểm bàn giao contract vẫn PLANNED/NOT TESTED;
kết quả sau approval implementation nằm trong báo cáo liên kết đầu tài liệu.

Capacity/retention cho review/audit thật chưa được quyết định: trần scan của
detector không phải trần số row quyết định hoặc thời hạn lưu lịch sử. Không tự
sinh queue/PENDING trên GET, không hứa lưu vô hạn hoặc tự purge row cũ; cần
đánh giá dung lượng/policy riêng trước sử dụng dữ liệu thật quy mô lớn.

Giới hạn giữ: không commit/push, không sửa ERD/research/DB đang dùng/IntelliJ,
không chọn bank/proof policy, không mở sharing/Report và không gọi provider thật.


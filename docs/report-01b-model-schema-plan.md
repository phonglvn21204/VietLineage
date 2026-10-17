# REPORT-01B - Kế hoạch model/schema để duyệt

Ngày bắt đầu: 14/10/2026; hoàn thiện: 15/10/2026 (giờ Việt Nam).
Baseline source: `7043e8c96d20b78eb1de05a8ed9ef2f3b0104a72`.
Trạng thái hiện tại: **FOUNDATION SCHEMA ĐÃ ĐƯỢC NGƯỜI DÙNG DUYỆT 15/10/2026,
CHỈ IMPLEMENT/TEST TEMP**. Phần đề xuất bên dưới giữ lại để truy vết bản đã duyệt.
Phiên kế hoạch14-15/10 chỉ docs; phiên triển khai tiếp theo thêm Java foundation,
V8 legacy/fresh V5/guard5, không API Report hoặc rollout DB đang dùng. Kết quả
triển khai thực tế xem `report-01b-foundation-verification.md`, không suy PASS từ plan.

## 1. Phạm vi và nguồn quyết định

Giữ phạm vi REPORT-01A: CLAN_WEBSITE, POST, FAMILY_MEMBER,
FAMILY_RELATIONSHIP; owner hiện tại không tự xử lý case mình có liên quan.
Không thêm platform admin, reviewer ủy quyền, guest reporting, BRANCH,
Event/Media/Donation/USER target, upload chứng cứ hoặc endpoint mới ngoài tám
route được đề xuất trong `report-01a-business-api-contract.md`.

Approval01A trước đây chỉ chốt phạm vi target và nguyên tắc xung đột lợi ích.
Approval lập kế hoạch không đồng nghĩa duyệt migration, action/provenance policy,
retention, quota, deployment hoặc cho phép đối soát độc lập bằng role label.
60 case RP-01..RP-60 vẫn PLANNED, không phải 60 test PASS.

Tài liệu liên quan:
- `report-01a-business-api-contract.md`: ACL, receipt, lifecycle và API đề xuất.
- `report-01a-acceptance-tests.md`: acceptance matrix, chưa implement.
- `report-01a-implementation-report.md`: baseline lịch sử của phiên 01A.
- `report-01b-implementation-report.md`: bằng chứng thực hiện phiên kế hoạch này.

## 2. Điều source hiện tại thực sự có

| Bằng chứng source | Kết luận có thể sử dụng |
|---|---|
| `module/moderation/entity/Report.java`, `enums/ReportStatus.java` | Chỉ entity khung: reporter, targetType/targetId, reason/description, bốn status. Không repository/service/controller/DTO Report. |
| `db/migration/V1__baseline.sql`, bảng reports | Polymorphic target không FK, status nullable; FK reporter tới users. Không có scope, version, requestId, reviewer hoặc history riêng. |
| `module/website/entity/ClanWebsite.java`, `Post.java` | Có version, publication owner/audience metadata; Post có author. Không có complete revision-actor coverage trên entity. |
| `WebsiteServiceImpl.record`, `PostServiceImpl.record` | Audit có actor/action/entityId và version sau thao tác. Không phải chuỗi before/after đầy đủ đã được chứng nhận cho Report. |
| `familytree/support/GenealogyAudit.record` | ModificationHistory ghi actor và before/after version dạng JSON metadata. Audit là bằng chứng ứng viên; vắng audit không chứng minh độc lập. |
| `MemberAccountLink` | Có flow CONFIRMED và metadata xác nhận. Không được thay bằng tên/email trùng hoặc legacy FamilyMember.user. |
| `FamilyMemberServiceImpl.deleteMember` | Có hard delete khi chưa được tham chiếu; thêm FK RESTRICT từ Report sẽ thay đổi nghiệp vụ này. |
| `PostServiceImpl.delete` | Soft delete sang DELETED; không được dùng row còn tồn tại để tiếp tục cấp nội dung Report. |
| `MemberPrivacyServiceImpl.scrub` | Làm sạch profile và references hiện có; chưa có repository/hook scrub Report. Che response không chứng minh đã xóa Report text/backup. |
| `FamilyTreeAuthorization`, `WebsiteAuthorization` | Cách khóa writer khác nhau: gia phả khóa tree; Website khóa caller/clan trước Website/Post. Không có một protocol Report tích hợp đã kiểm chứng. |

Đây là audit source, không là kiểm tra dữ liệu DB đang dùng. Không kết nối DB
15433/5432, không đọc tài khoản thật hoặc giả định legacy rows sạch.

## 3. Mô hình tối thiểu đề xuất

Tái sử dụng **reports**, thêm **report_histories** và
**report_context_actors**. Không tạo bảng target registry hoặc command ledger
riêng: requestId chỉ dành cho create, có thể bind trực tiếp vào Report.
Nếu quota cần durable store mới, phải thiết kế/duyệt riêng; không ngầm đưa vào
migration này hoặc coi limiter local là production protection.

```text
Report 1 ---- N ReportHistory 1 ---- N ReportContextActor
  |
  +-- typed live reference, nullable khi target bị hard delete
  +-- canonical scope/identity metadata bất biến, không chứa target content
```

Không cascade REMOVE hoặc orphanRemoval từ Clan/Tree/Member/Post/User tới
Report/history/actors. Không thêm collection Report vào các domain target chỉ
để expose entity. Response luôn qua DTO/projection, không serialize relations.

### 3.1 Report: mở rộng bảng hiện có

| Nhóm | Fields đề xuất | Invariant |
|---|---|---|
| Legacy classification | `record_origin` = LEGACY_UNTRUSTED / MVP | Default LEGACY_UNTRUSTED. Không promote legacy bằng migration hoặc sửa status. |
| Legacy fields | Giữ id, reporter_id, target_type, target_id, reason, description, status, created_at, updated_at | Không đổi dữ liệu/timestamps cũ, tên type/reason lạ hoặc status NULL. |
| Command version | `version bigint NOT NULL DEFAULT 0`, JPA @Version | Tăng một lần mỗi transition thành công; không giả định bằng target version. |
| Business time | `submitted_at`, `changed_at` Instant/timestamptz | Bắt buộc với MVP; BaseEntity LocalDateTime cũ không được reinterpret/backfill sang UTC. |
| Canonical snapshot | `clan_id`, `tree_id`, `website_scope_id` | Server resolve tại submit. Clan luôn có; tree chỉ genealogy; website_scope_id chỉ POST. Metadata lịch sử, không dùng để lookup lại target đã detach. |
| Live typed scope | `live_clan_id`, `live_tree_id`, `live_website_id` | Nullable; nếu còn reference thì bằng canonical snapshot tương ứng. |
| Live typed target | `live_post_id`, `live_member_id`, `live_relationship_id` | WEBSITE dùng live_website_id làm target. POST dùng live_website_id làm parent. Mỗi loại chỉ có fields phù hợp. |
| Intake | `concerns_owner`, reason dùng cột reason hiện có | Boolean bắt buộc; reason code allowlist theo type chỉ áp MVP. False không xóa actor conflict. |
| Replay | `request_id UUID`, `request_fingerprint`, `fingerprint_version`, `fingerprint_key_id` | Unique reporter/requestId. Fingerprint keyed, không raw payload/response cache; key ID không là secret. |
| Lifecycle summary | `reviewer_id`, `review_started_at`, `outcome_code` | NULL tại PENDING; trạng thái REVIEWING/terminal phải có review context phù hợp. Không ghi free text vào outcome. |
| Active duplicate guard | `open_target_type`, `open_target_id` | Với MVP PENDING/REVIEWING phải bằng target_type/target_id; terminal hoặc legacy phải cùng NULL. |
| Text scrub marker | `description_scrubbed_at` | Có thể null hóa description sau scrub được duyệt; không biến text trống sau scrub thành request mới. |

Fingerprint đề xuất HMAC-SHA256 trên canonical input có version: principal,
clan, typed selectors, reason, text đã normalize và concernsOwner; UUID được
bind bằng unique key. Không resolve slug/target lại để so replay sau đổi slug,
hold hoặc delete. Dùng test key giả khi kiểm thử; real key custody/rotation và
retention chưa được duyệt. Không dùng JWT_SECRET/OTP_PEPPER như key Report.

Own replay lookup theo ACTIVE principal/requestId trước lookup target mới; cùng
input trả cùng reportId, project theo quyền hiện tại, kể cả mất membership.
Khác fingerprint trả generic409; không trả input cũ. Key version của receipt
không còn khả dụng ->503, không so bằng plain hash hoặc mở replay vô điều kiện.
Digest còn lưu sau scrub
là dữ liệu nhạy cảm dẫn xuất, cần retention/key policy riêng, không coi là PII-free.

### 3.2 ReportHistory: history và context trong cùng một bảng

- ID, report_id, event_type SUBMITTED / REVIEW_STARTED / CONCLUDED và
  CONTENT_SCRUBBED dành cho workflow privacy riêng khi được duyệt,
  report_version, actor_id, occurred_at Instant, from_status/to_status.
- owner ID tại context, observed_target_version và provenance assessment
  UNKNOWN / SUFFICIENT; assessment/policy version do server quyết định.
- SUBMITTED giữ revision lúc nhận; REVIEW_STARTED giữ revision thật được duyệt.
  Không overwrite submission context khi target hoặc owner đổi.
- Conclusion có outcome, reviewed/current revision và typed action-reference
  metadata nếu policy xác minh được. Chưa cấp quyền nhận actionReference tự do.
- `note` private tối đa 2000 ký tự và `note_scrubbed_at`, không copy target text.
  Metadata/context bất biến; note chỉ có thể bị làm sạch bởi policy workflow
  riêng sau khi được duyệt. Append-only không có nghĩa giữ PII vĩnh viễn.
- `uk_report_history_version(report_id,report_version)` và
  `uk_report_history_slot(report_id,lifecycle_slot)`: slot SUBMIT / START / CONCLUDE
  cho ba lifecycle events; CONTENT_SCRUBBED có slot NULL, không thay đổi status.
  CHECK event/slot mapping không cho bypass uniqueness bằng lifecycle slot NULL.
  Lifecycle MVP chỉ một lần submit/start/conclude; không thêm refresh/reopen/reassign.
- Report FK không cascade; actor FK không cascade. ID của actor không trả trong
  receipt và không đồng nghĩa actor còn ACTIVE hoặc có quyền hiện tại.

### 3.3 ReportContextActor: conflict evidence, không phải danh sách reviewer

Mỗi row: history_id, actor_id, actor_kind REPORTER / CONCERNED_OWNER /
CREATOR / EDITOR / PUBLISHER / CONFIRMED_SUBJECT / REMEDIAL_ACTOR,
source_kind/source_id/source_version và policy version nếu có bằng chứng.
Unique tuple `(history_id,actor_id,actor_kind)`; cùng actor nhiều vai trò vẫn
được đánh dấu. Metadata không chứa email/phone/profile/source JSON.

Chỉ server viết, không nhận từ client; không cấp quyền cho actor trong bảng.
Context actors bất biến; actor mới trong review/remedy không xóa context cũ.
Đề xuất trần 256 actor rows/context; vượt trần hoặc thiếu coverage -> UNKNOWN,
không truncate rồi kết luận sạch. Đây là bound cần review, không policy live đã duyệt.

Không có source writer đủ tin cậy => SUFFICIENT không được sinh trong runtime.
Fake fixtures có thể kiểm đường known-independent với policy test-only, nhưng
không chứng minh dữ liệu thật có provenance đó.

## 4. Typed scope, tombstone và integrity DB

### 4.1 Foreign keys đề xuất

| Named FK | Live columns -> parent key |
|---|---|
| fk_report_live_website | (live_clan_id,live_website_id) -> clan_websites(clan_id,id) |
| fk_report_live_post | (live_website_id,live_post_id) -> posts(website_id,id) |
| fk_report_live_tree | (live_clan_id,live_tree_id) -> family_trees(clan_id,id) |
| fk_report_live_member | (live_tree_id,live_member_id) -> family_members(family_tree_id,id) |
| fk_report_live_relationship | (live_tree_id,live_relationship_id) -> family_relationships(family_tree_id,id) |

Đề xuất **ON DELETE SET NULL toàn tuple live**, ON UPDATE NO ACTION, MATCH
SIMPLE. Canonical scope/type/id nằm ở cột riêng, không bị set NULL cùng FK.
Đây là thiết kế tombstone, không là cho phép reference sống trỏ ID không tồn tại.
Report không thêm FK trực tiếp từ canonical snapshots tới Clan/Tree/target,
để không chặn xóa parent khi references sống đã hết. Existing domain FK vẫn giữ.

Tại insert MVP: bắt buộc tuple live đầy đủ cho loại target; target_id bằng
live target, clan/tree/website snapshot bằng live scope. Các loại còn lại NULL.
Insert MVP chỉ PENDING/version0, chưa reviewer/outcome; không insert thẳng terminal.
Named insertion guard `tr_report_insert_guard` và `ck_report_live_shape` phải
phân biệt initial LIVE với nullable tombstone sau delete, không dùng FK nullable
để chấp nhận một report mới chưa từng có target. Checks bắt buộc phải dùng
IS NOT NULL tường minh; biểu thức trả NULL không được coi là đã kiểm dữ liệu.

Named update guard `tr_report_immutable_identity` cấm đổi canonical identity,
request binding, origin hoặc phục hồi/đổi typed live ID sau detach. Chỉ cho live
tuple chuyển non-null -> NULL; điều này không cấp thêm quyền, current target ACL
vẫn được kiểm. Soft-delete/merge/hold không detach sang hồ sơ khác; adapter trả
unavailable theo trạng thái thật. Không tìm lại target bằng canonical ID hoặc slug.

Nếu FK detach không tăng JPA version, expectedVersion vẫn không đủ để conclude:
phải đọc lại row/target sau locks và kiểm live reference/current availability.
changed_at là thời điểm command lifecycle, không khẳng định là thời điểm FK detach.

Parent keys cần thêm bằng migration mới (không đổi rows hoặc migration cũ):
- `uk_rpt_website_clan_id(clan_id,id)` trên clan_websites.
- `uk_rpt_post_website_id(website_id,id)` trên posts.
- `uk_rpt_tree_clan_id(clan_id,id)` trên family_trees.
- `uk_rpt_relationship_tree_id(family_tree_id,id)` trên family_relationships.
- Tái sử dụng `uk_member_tree_id(family_tree_id,id)` đã có ở FamilyMember.

JPA mapping đề xuất scalar IDs + LAZY khi thực sự cần; không để shared columns
có nhiều writable associations hoặc Hibernate tạo FK khác nghĩa migration.
01B phải kiểm ddl-auto=validate trên native PG16. H2 mapping/tests chỉ kiểm
subset tương thích; không coi Hibernate update là đã tạo đủ native guards.

### 4.2 Unique/check/index khác

- `uk_report_request(reporter_id,request_id)`: legacy NULL không phải requestId;
  MVP bắt buộc non-null. Không đổi reporter FK hiện có hoặc xóa User history.
- `uk_report_open(reporter_id,open_target_type,open_target_id)` cùng
  `ck_report_open_key`: không chỉ pre-check Java; không cần partial index hoặc
  một bảng claim thêm. Key giữ khi case unavailable vẫn PENDING/REVIEWING.
- `ck_report_mvp_fields`, `ck_report_reason_type`, `ck_report_outcome_state`,
  `ck_report_context_shape`: có điều kiện theo origin, không reject legacy NULL.
- History/actor parent FK, unique và immutable metadata guards; cần test bypass
  Java. Không cho xóa Report để né active uniqueness hoặc mất audit/history.
- Own queue index `(reporter_id,submitted_at DESC,id DESC)`; owner queue
  `(clan_id,status,submitted_at DESC,id DESC)`; history/actor FK indexes và
  indexes live tuples cần cho delete checks. Không thêm full-text/PII search.

Cross-table lifecycle consistency cần native deferred constraint trigger
`ct_report_lifecycle_history`: cuối transaction, MVP phải có đúng history/context
phù hợp status/version/reviewer. Không khẳng định một CHECK trong reports có thể
đọc bảng history. Report/history/actors/audit phải commit hoặc rollback cùng nhau.
Controlled text scrub phải tăng Report version, append CONTENT_SCRUBBED metadata
và audit trong cùng TX, không sửa immutable context để xóa conflict. Privacy
workflow này chưa được duyệt/implement; không thêm public command hoặc quyền scrub.
Trigger chỉ bảo đảm cấu trúc, không chứng minh reviewer độc lập; policy vẫn bắt buộc.

### 4.3 Phân loại lỗi

PG SQLSTATE23505 chỉ map409 khi đúng uk_report_request/uk_report_open hoặc
named constraint tương ứng đã kiểm chứng. Replay lookup sau rollback chỉ trả
response re-projected, không đọc trong transaction đã bị lỗi.
23503 chỉ409 khi đúng Report live reference FK và đã authorize scope. Unknown
DB exceptions giữ generic500; 23514/trigger integrity faults nội bộ không mặc
định là client conflict. Không substring-match reason/target/table trong message.

Cơ sở kỹ thuật: [PostgreSQL16 Constraints](https://www.postgresql.org/docs/16/ddl-constraints.html)
mô tả FK composite, nullable references, UNIQUE/NULL và giới hạn CHECK cross-table;
[Error Codes](https://www.postgresql.org/docs/16/errcodes-appendix.html) phân biệt
23503,23505,23514. Lựa chọn tombstone/open-key/trigger ở trên là đề xuất thiết kế
của VietLineage, chưa là DDL đã chạy hoặc business rule từ PostgreSQL.

## 5. Reviewer, action và privacy không được mở ngầm

- Reviewer phải ACTIVE, current persisted owner, không reporter/subject/actor
  liên quan; tự nhận role hoặc đổi owner không xóa conflict từ các context cũ.
- Đề xuất conclusion chỉ bởi chính người start-review và vẫn là owner hiện tại.
  Owner đổi/stale revision => giữ REVIEWING, không implicit reassignment. Quy tắc
  này cần duyệt cùng contract; recovery là gate riêng, không thêm trạng thái mới.
- UNKNOWN provenance chặn start/conclusion. Có actor match là đủ phát hiện conflict;
  không có actor match chỉ chứng minh độc lập khi coverage thật sự SUFFICIENT.
- APPROVED ChangeProposal/audit Website có thể là action candidate. Chưa xác minh
  đúng target/tree/revision/semantics và complete before/after chain =>409.
  `ReportActionPolicy` mặc định UNVERIFIABLE; không parser tự tin arbitrary auditId.
- Chưa duyệt action allowlist/source coverage: chưa claim RESOLVED end-to-end hoạt
  động với dữ liệu thật. 01B không refactor writer khác để tạo bằng chứng giả.
- Hold/directIdentifiersRemoved/merge/hard-delete/ACL mất phải che text/reference
  trên receipt/detail/history/replay. Conflicted owner history404, queue metadata.
- Description/note có thể là PII do người gửi nhập. Hiện chưa có Report scrub hook.
  Cần contract tích hợp MemberPrivacy và retention/backup scope riêng trước live;
  không báo erasure complete chỉ vì DTO vắng text hoặc source target đã scrub.
- Không tác động target, tiền/media hoặc membership khi submit/start/conclude.
  Existing emergency hide/privacy command vẫn độc lập, không tự resolve Report.

## 6. Transaction và khóa cần kiểm chứng khi implement

Không đề xuất một lock order xuyên tất cả domain chưa có bằng chứng.
Website adapter tham gia protocol caller/clan -> Website -> Post -> Report.
Genealogy adapter lấy scalar scope, khóa tree theo writer hiện tại, refresh target
trước khi khóa Report. Khóa current caller/owner/membership cho genealogy cần audit
các writer Clan/User và race hai thứ tự trước khi chốt; SELECT thuần không khóa revoke.
Nếu không thiết lập được authorization boundary chung, task tích hợp đó BLOCKED,
không ghi concurrency đã an toàn hoặc sửa module khác ngoài scope mà chưa hỏi.

Create: strict input -> ACTIVE principal -> own replay branch nếu key đã có;
case mới kiểm policy/capacity/scope/current target -> insert Report + context,
actors/history/audit atomic. Persist actor/context trước commit, không snapshot text.
Start/conclude: authorize + refresh context -> eligibility -> version/state ->
verified action nếu cần -> transition/history/audit atomic. No external I/O in TX.

Read/list/count: projection dựa quyền hiện tại, count cùng reporter/clan/status.
Đề xuất default page0/size20, size1..100, `(long)page*size <= 100000`; sai/overflow400.
Đây là bound kỹ thuật cần duyệt, không hứa capacity hay latency. Sort cố định
submitted_at DESC,id DESC và history id ASC; không hứa snapshot giữa nhiều request.
Parser8192 ký tự của01A không thay thế transport byte/header/timeout guard.
Live quota/capacity/transport thiếu policy -> fail-closed; không bật real intake.

## 7. Migration lineage đề xuất, chưa tạo file

| Lineage | Migration mới dự kiến | Gate |
|---|---|---|
| Legacy V1..V7 | V8__report_foundation.sql | Giữ byte/checksum V1..V7; test từ V7 có fake legacy Report rows. |
| Fresh V1..V4 | V5__report_foundation.sql tại fresh-upgrades | Giữ fresh V1..V4; không fold vào fresh V1 hoặc dùng legacy V8 trong fresh history. |
| Guarded fresh upgrade | Target5, chỉ thêm allowlist migration mới | Giữ PG16/profile/public/validateOnMigrate/cleanDisabled checks; test target rỗng, prefix hợp lệ, wrong lineage/extra rows/checksum refusal. |

Chỉ sau approval mới tạo SQL/entity/repository/tests và cập nhật guard/profile
liên quan một cách scoped. Kiểm trên DB PostgreSQL16 TEMP mới, không áp DB đang dùng,
không baseline/repair/drop/clean DB cũ. Migration versions phải kiểm lại chưa bị
nhánh mới chiếm trước khi tạo. Không bật sharing hoặc dùng config secret thật.

Legacy Report classification không sửa target/reason/status/timestamps/reporter.
Version default0 là technical field mới, không nói legacy được verify. Không tạo
synthetic review history/provenance/requestId cho legacy. Không tự đưa legacy vào
trusted queue/own submittedContent; inventory/recovery cần quy trình được duyệt.
Đề xuất cả tám route MVP/list/count chỉ lấy origin MVP; không biến status NULL
của legacy thành PENDING để đưa vào receipt. Inventory legacy là việc riêng,
không xóa rows hoặc mặc định đó là dữ liệu không cần giữ.

## 8. Gate kiểm thử 01B sau approval

| ID | Test cần chạy trên schema/model thực, không chỉ mock/precheck |
|---|---|
| MD-01 | Legacy unknown type/statusNULL/text/timestamps giữ nguyên, origin untrusted; không auto-promote. |
| MD-02 | Bốn typed targets insert đúng, wrong clan/tree/website và thiếu target bị DB chặn khi bypass Java. |
| MD-03 | Insert MVP toàn liveNULL hoặc sống thiếu scope bị chặn; FK NULL semantics không bypass insertion guard. |
| MD-04 | FK live detach giữ canonical metadata/receipt/history; không cascade, không tự redirect merged source. |
| MD-05 | Parent hard-delete được phép theo existing domain rules; Report không tạo MEMBER_IN_USE mới do RESTRICT. |
| MD-06 | Identity/origin/request binding/context/actor update-delete bị guards chặn; detached ID không revive. |
| MD-07 | Hai physical TX cùng reporter/target khác requestId: một insert/một23505 uk_report_open. |
| MD-08 | Same reporter/requestId: DB unique; khác actor có key riêng; replay sau revoked ACL không thêm history/text leak. |
| MD-09 | Terminal atomic release open key; NULL/incorrect key với trạng thái open bị CHECK chặn; legacy không chiếm key. |
| MD-10 | Hai reporter cùng target được hai case, không global dedup; unavailable open case vẫn chặn duplicate của chính reporter. |
| MD-11 | History/context/version/reviewer consistency kiểm cuối commit; audit/history/actors failure rollback toàn TX. |
| MD-12 | UNKNOWN không thành SUFFICIENT vì không có actor rows; context cap không truncate thành clean. |
| MD-13 | HMAC canonical input/rotation/test key, no token/description logs; no raw successful-response cache. |
| MD-14 | Soft-delete/hide/hold/merge không expose live-but-unreadable reference; current projection không chỉ dựa FK. |
| MD-15 | Known constraint/SQLSTATE mapping vs unrelated23505/23503/23514 và DB outage giữ đúng server error. |
| MD-16 | Legacy V8 và fresh V5 độc lập, Hibernate validate, retained restore gồm tombstone/scrub/history, actual pg_constraint/pg_trigger/pg_indexes. |
| MD-17 | Wrong lineage/target/checksum/PGmajor bị guard từ chối trước mutate; migrations cũ byte-identical. |
| MD-18 | UTC/Asia Instant, paging/count cùng ACL, stable tie-break và bounded offset overflow. |

MD-01..18 là **PLANNED**, không phải test mới đã chạy. H2 dùng để test model,
logic và subset tương thích; native guards/FK/race/restore phải có bằng chứng PG16
riêng. DDL/provenance test-only fixtures không chứng minh operational policy.
Sau01B cần01C API/ACL/integration + native race/curl gate của RP-01..60; mocked
authorization không thay security tests và MockMvc không thay curl HTTP.

## 9. Approval cần trước bước kế tiếp

**Đã nhận “Duyệt” ngày15/10 cho foundation/model/schema/TEMP theo mục này.**
Real policies/nguồn/quyền/rollout liệt kê cuối mục vẫn chưa được duyệt.

Đề xuất duyệt theo nhóm sau, chỉ implement/test trên DB TEMP mới:
1. reports mở rộng + hai bảng history/actors; legacy untrusted, typed live FK
   SET NULL + canonical metadata bất biến, không cascade hoặc block domain delete.
2. DB open-case/request uniqueness, insert/immutable/deferred lifecycle guards;
   bound context256, page offset100000 và reviewer-start identity guard.
3. V8 legacy / fresh V5 / guarded target5; giữ tất cả migration đã có bất biến.

Approval đó **không** duyệt real provenance/action source, independent reviewer,
stale-review recovery, retention/key/backup, durable quota/transport hoặc rollout.
Các mục thiếu tiếp tục fail-closed, không tìm admin/actor giả để đạt test PASS.

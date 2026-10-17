# REPORT-01C - API, ACL và tích hợp

Ngày 15/10/2026, branch `feat/clan-member-onboarding`, baseline HEAD
`7043e8c96d20b78eb1de05a8ed9ef2f3b0104a72`.

**ĐÃ TRIỂN KHAI VÀ KIỂM THỬ TEMP. Intake thật vẫn503; chưa Report curl hoặc live-policy acceptance.**

## Phạm vi

Triển khai tám route theo `report-01a-business-api-contract.md`, trên foundation
01B hiện có. Không thêm migration, target, quyền admin/delegation, BRANCH, scrub,
refresh/reopen, attachment, notification hoặc command sửa domain target.
Giữ tất cả thay đổi 01A/01B và research untracked; không rollout DB đang dùng,
restart IntelliJ, gọi provider thật hoặc commit/push.

| Route | Chức năng |
|---|---|
| POST /api/v1/clans/{clanId}/reports | Tạo receipt 201, replay 200 |
| GET /api/v1/reports/me | Page receipt của principal |
| GET /api/v1/reports/me/{reportId} | Own receipt/content theo ACL hiện tại |
| GET /api/v1/clans/{clanId}/reports | Owner queue, redaction từng case |
| GET /api/v1/clans/{clanId}/reports/{reportId} | Owner detail hoặc receipt khi blocked |
| GET /api/v1/clans/{clanId}/reports/{reportId}/history | Metadata, chỉ eligible owner |
| POST /api/v1/clans/{clanId}/reports/{reportId}/start-review | Versioned start |
| POST /api/v1/clans/{clanId}/reports/{reportId}/conclusion | Versioned terminal decision |

## Ranh giới vận hành

`UnapprovedReportPolicy` mặc định chặn intake/key bằng503, provenance UNKNOWN,
không hỗ trợ action. Không có property bật positive policy, key ngẫu nhiên tự
sinh, JWT_SECRET reuse, limiter local hoặc fallback từ lỗi store sang allow.
Retention/free-text scrub, key custody/rotation, quota/durable capacity/transport,
verified provenance/action source và independent reviewer vẫn cần duyệt riêng.

Positive policy chỉ ở test source `SyntheticReportPolicyConfiguration`.
SUFFICIENT, nguồn SYNTHETIC_TEST và action SYNTHETIC_TEST_ACTION là khai báo có
kiểm soát để thử contract/transaction, không chứng minh dữ liệu thật độc lập
hoặc xác minh được action thật. Authorization vẫn dùng JWT, caller ACTIVE,
persisted clan owner/membership và target ACL thật; không mocked approve-all ACL.

## Thiết kế triển khai

- Strict JSON duplicate/unknown fields, typed selectors, không coercion; reason
  allowlist theo target, UUID, positive IDs, bounded versions, plain text trim
  Unicode và code-point bounds. Parser8192 đơn vị UTF-16 (`String.length`)
  không là transport byte bound hoặc cam kết mọi grapheme có cùng độ dài.
- DTO không serialize entity/User/target body. Own list chỉ receipt; own detail
  chỉ thêm submittedContent khi target còn readable. Reviewer note không nằm
  trong receipt/own response/history metadata. Owner conflicted/UNKNOWN chỉ
  receipt/queue summary, không target/reason/text/note, history404.
- HMAC binding principal/clan/semantic payload, không requestId trong digest.
  Lookup own replay trước resolve target mới; response project lại dưới ACL hiện
  tại. Key cũ không có ->503, khác payload ->409. Không cache successful response.
- Caller READ lock -> clan READ lock -> membership READ lock nếu cần -> một tree
  WRITE lock hoặc Website -> Post -> Report. Refresh entity sau locks. Target
  source đã merge/hold/archive/removed không redirect hoặc revive từ canonical ID.
- Page receipt metadata/count được lấy cùng repeatable-read snapshot, scope
  reporter/clan/status. ACL/availability và optional queue reference được kiểm
  lại từng item trong transaction ngắn riêng, tránh giữ nhiều tree locks theo
  thứ tự report IDs. Status/version của page là snapshot đã chọn, không giả là
  revision mới nhất sau mutation. Không hứa snapshot xuyên page hoặc giữ quyền
  sau revoke. Sort/bounds dùng01B. Chỉ metadata read SQLSTATE40001 được retry một
  lần sau transaction đã kết thúc; hết retry503, lỗi DB khác vẫn generic500.
- Submit/status/version/history/context/actors/seal/audit atomic; DB uniqueness
  vẫn bảo vệ ngoài Java precheck. Known constraint retry chỉ sau rollback, không
  đọc persistence context của transaction đã lỗi. Lỗi DB khác generic500.
- Submission context không nâng UNKNOWN thành SUFFICIENT về sau. Review kiểm cả
  context đã lưu và assessment/known actors hiện tại; concernsOwner/subject và
  creator/publisher evidence không bị client false xóa. Conclusion vẫn phải do
  chính người start và còn là ACTIVE persisted owner.
- REJECTED cần target revision không đổi từ start; RESOLVED chỉ chấp nhận ngoại
  lệ before/after chain do policy kiểm, actor khắc phục khác reviewer. Không gọi
  mutation của domain target trong conclusion.

## Lịch sử kiểm thử

Lượt diagnostic đầu H2 có135 tests,1 failure/0 errors/0 skipped; PostgreSQL chưa
chạy ở lượt đó, runner đã stop cluster. Lỗi tái hiện: Post có cùng actor là
publisher Website và Post, context đã coi hai source cho cùng actor/kind là
khác nhau và trả503. Sửa gộp tuple actor/kind đúng unique của01B, giữ actor ID
trong conflict set; Post-source metadata được ưu tiên trước Website-source.
Không suy việc gộp này thành complete provenance. Bổ sung assertion owner vẫn
bị403; không nới eligibility hoặc sửa schema để qua test.

Tắt MockMvc raw request/response printing ở fixtures Report. Hai artifact của
lượt đỏ được redact JWT test bằng mechanical replacement, giữ nguyên failure
và counts; không in token/email/password hoặc đưa raw logs vào Git.

Lượt2 H2140 PASS nhưng PG195 có4 failures/5 errors, BUILD FAILURE07:51:
năm errors do fixture SPOUSE thiếu episode/canonical/source-note theo invariant
legacy (`ck_accepted_episode` là constraint quan sát được), không sửa DDL.
Bốn failures race privacy/merge do Mockito `callRealMethod` trên repository
abstract method, domain writer lỗi trước khi tới latch. Đây chưa là bằng chứng
lock protocol sai hoặc race PASS. Sáu native API cases còn lại và45 native
foundation cases xanh; phải sửa test hook/fixture rồi chạy lại trước bàn giao.

Fixture relationship đã chuyển sang create API gia phả thật (episode/sourceNote
và canonical key do domain writer tạo); fixture đổi status không-ACCEPTED xóa
canonical key theo invariant cũ. Race hook chuyển sang component
FamilyTreeAuthorization.writeTree, vẫn gọi thật và chờ lock DB. Các sửa này đã
PASS ở focused3 và full sau đó; không nới SQL hoặc sửa writer gia phả.

Một preflight sau đó dừng trước Maven do cache runtime cũ thiếu nhiều exe;
nguyên nhân mất file UNKNOWN. ZIP cached đầy đủ được giải nén vào runtime TEMP
mới, postgres --version xác nhận16.15; không download, sửa cache cũ, dùng DB cũ
hoặc thay cấu hình bảo vệ. Preflight đó không được tính thành tests FAIL/PASS.

Paging repro đầu chưa trúng boundary: hook bắt commit của JWT user lookup trước
query page, nên trả empty page hợp lệ sau review. Đã phân biệt stack của ownList
metadata transaction với lookup security. Repro2 H2 có1 test/1 failure/0 errors,
BUILD FAILURE03:27: page lọc PENDING nhưng item trả REVIEWING sau concurrent
start commit. Đây mới là bằng chứng race production, không phải assert count
của harness đầu. Đã sửa bằng immutable ReportPageEntry + repeatable-read metadata
snapshot; current ACL/availability vẫn refresh ở projection. Fix đã PASS focused3,
hai full PG lineage và H2 UTC/Asia sau đó. Thêm owner queue native scenario và fault injection
cho bounded40001 retry/unknown DB500, không retry command hoặc hide deadlock.

Focused H2 và PostgreSQL16 TEMP mới qua guarded runner. API/race fixtures không
outer transaction bao test; mapping read ReportRepositoryIntegrationTest của01B
vẫn outer transaction rollback, không giả là committed command. JWT dùng test
fixture, không phải standalone HTTP login.
Tất cả provider ngoài mock. Native race kiểm physical PIDs, barrier/latch có
timeout và actual pg_blocking_pids wait, không điều phối bằng sleep.

Owner transfer/deactivation race dùng adversarial transaction trên rows giả
trong TEMP DB để thử boundary; không khẳng định có owner-transfer API và không
đổi owner/tài khoản thật. Privacy hold/completion và merge dùng domain flow thật.
Giữ Report text sau privacy completion được kiểm như residual risk: redaction
không là physical scrub/backup erasure và không được dùng để mở live intake.

| Gate | Kết quả |
|---|---|
| Focused lượt2 H2 UTC | 140/140,7 suites,0F/E/S,BUILD SUCCESS03:56 |
| Focused lượt2 PG16 | 195 tests/9 suites,4 failures/5 errors/0 skipped,BUILD FAILURE07:51 |
| Focused lượt3 H2 UTC | 144/144,8 suites,0F/E/S,BUILD SUCCESS01:15 |
| Focused lượt3 PG16 legacy | 200/200,10 suites,0F/E/S,BUILD SUCCESS03:29 |
| Full H2 UTC/halt-DDL clean install | 1771/1771,128 suites,0F/E/S,BUILD SUCCESS03:06 |
| Full PG16.15 legacy V1..V8 clean install UTC | 1967/1967,148 suites,0F/E/S,BUILD SUCCESS07:38 |
| Full PG16.15 fresh V1..V5 clean install UTC | 1967/1967,148 suites,0F/E/S,BUILD SUCCESS07:46 |
| H2 Asia/Ho_Chi_Minh supplement | 144/144,8 suites,0F/E/S,BUILD SUCCESS01:21; fork timezone XML đã kiểm |
| Report standalone curl | NOT TESTED |
| Real provenance/action/retention/quota policy | NOT APPROVED/NOT TESTED |
| Current DB rollout/FE | NOT PERFORMED |

RP01..60 chưa blanket PASS. MockMvc/native SQL/controlled policy không thay curl,
real policy acceptance, physical purge hoặc operational approval.

Không ghi pagination concurrency PASS từ test paging dữ liệu đứng yên; kết quả
red/green bổ sung ở trên phải được đối chiếu với full regression trước bàn giao.

Lượt focused3 đã PASS cả11 native API cases (gồm owner queue snapshot) và45 native
foundation cases, cùng paging4/strict input47/API39/default policy2/rollback3 và
các regression model/guard. Source795 before/snapshot/after byte-identical,
runner diagnostic exit0/cluster stopped. Không cộng focused vào full hoặc coi
đây là curl/production policy acceptance. Full release bắt đầu từ cùng source.

## Đối chiếu kết quả cuối

Full H2 có117 tests moderation; mỗi full PG có173, trong đó45 native foundation
và11 native API cases. Focused có thêm27 guard tests. Không cộng reruns/focused/
timezone hoặc native cases lần nữa vào full. H2 loại `postgres-concurrency` công
khai; Skipped0 không nghĩa native tests đã chạy trên H2. Hai PG case sets bằng
nhau, PostgreSQL-only196/H2-only0. XML, Maven log và summary cả ba full gates
khớp nhau,0 unexpected Hibernate DDL failures. Native timezone Asia NOT TESTED.

Native API cases gồm hai start cùng version, hai create cùng requestId,
deactivation và owner transfer ở hai commit orders, privacy hold và merge ở hai
orders với observed lock wait, cùng owner-queue snapshot. Snapshot interleaving
không được gọi là simultaneous two-PID lock race; case cần overlap có PIDs và
pg_blocking_pids witness. Domain privacy/merge có integration flow thật, không
sửa domain writer để tạo provenance hoặc để qua test.

Hồi quy ngoài Report: historical baseline11, Donation curl132 cases/168 requests,
restore16/SQL10; Website curl124 cases/133 requests/22 routes, restore14/default5/
SQL4,0FAIL/BLOCKED. Fake accounts đi qua register/mock email verification/HTTP
login200, không SQL sửa passwordHash/emailVerified. Custom archive384823 bytes
đọc được;68 tables/63 sequences, full rows/sequences/schema fingerprints khớp
restore vào DB mới. Hai bảng Report rỗng trong HTTP archive này; retained Report
tombstone/history/context/audit restore là bằng chứng native suite45 riêng,
chưa Report HTTP projection sau restore. Không LOAD/sharing-recovery rerun.

## Coverage và giới hạn

| Nhóm | Bằng chứng01C | Chưa được chứng nhận |
|---|---|---|
| RP01..17 | JWT thiếu/sai/REFRESH trên8route; inactive/banned;4target; parser47; HTTP syntax/media/headers; scope/visibility | Không riêng expired/deleted-user matrix cho8route hoặc transport byte/slow-body gate |
| RP18..32 | Own receipt/detail/list/replay sau revoke; owner queue redaction; legacy exclusion; LEADER label denied; confirmed-link fixture vs legacy user_id; UNKNOWN/owner context | Không real provenance coverage, mọi role label/grant/donation matrix hoặc operational independent reviewer |
| RP33..49 | Synthetic start/reject/resolve exception; state/version/idempotency/open duplicate; rollback; read retry; stable/filter snapshot paging | Real action verification, real key rotation/quota/capacity và recovery vẫn unapproved |
| RP50..59 | Native caller/owner/start/replay/hold/merge races; Website unpublish/Post hide sequential flow; constraint45; UTC + H2 Asia | Không mọi conclusion-vs-hold/delete, membership-revoke race, Website both-orders race hoặc native Asia |
| RP60 | Hồi quy HTTP module liên quan + native retained Report restore | Report curl/login/headers/projection sau restore chưa chạy; không live-policy/DR/physical purge acceptance |

Schema/helper tests và controlled policy không làm đủ60 acceptance scenarios;
ma trận01A vẫn là contract lịch sử PLANNED, không sửa thành blanket PASS.

## Files và evidence

So ảnh01B còn758 `src` inputs: chỉ existing ReportRepository thay đổi, không
missing source;36 source files mới đều trong module moderation, gồm28 main và8
test. Old snapshot POM không còn nên không tuyên bố raw POM compare với ảnh đó;
POM worktree không Git diff và nằm trong795 inputs đã so byte với full/Asia
snapshots. Không sửa source domain khác. Cả13 SQL raw SHA-256 giữ nguyên từ01B,
bao gồm V8/freshV5; không thêm migration/config/POM/ERD trong01C.

Nhóm main mới: controller/privacy filter, request/response DTOs, availability enum,
scoped exception/advice, mapper, immutable internal models, policy seam/default
unapproved policy, target access và ReportService/Impl. Test-only policy không
đóng gói vào main artifact. ReportRepository thêm scalar scopes và receipt-page
projections; các finder foundation cũ giữ nguyên.

Private local evidence (không commit raw log/dump/fixtures):
- Full release: `%TEMP%\vietlineage-donation01f-report01c-release-1792047621554`.
- Focused green: `%TEMP%\vietlineage-donation01f-report01c-diagnostic3-1792047023168`.
- H2 Asia: `%TEMP%\vietlineage-report01c-asia-1792048303447`.
- Diagnostic red2: `%TEMP%\vietlineage-donation01f-report01c-diagnostic2-1792044639046`.
- Repro snapshot red2: `%TEMP%\vietlineage-donation01f-report01c-page-repro2-1792046350734`;
  1 test/1 failure0errors là evidence meaningful PENDING/REVIEWING đã mô tả.
- Runtime mới: `%TEMP%\vietlineage-report01c-pg16-runtime-1792045789820\pgsql\bin`.

Full runner exit0; kiểm riêng postmaster absent/owned helpers0/listener15442=0.
Asia verifier exit0, source795 match, không mở backend hoặc PG process. TEMP
artifacts vẫn còn; stop/ACL không phải purge, không áp hoặc extend Sharing
retention/deadlines cho Report hoặc tạo cleanup/reminder job.

Git bàn giao giữ `feat/clan-member-onboarding`/HEAD7043e8c,0 staged; research
untracked/tracked0. Memory cập nhật scoped, giữ lịch sử01A/01B; ba docs01A không
sửa. Không fetch/add/commit/push, không connect DB15433/5432, không restart/kill
IntelliJ8080, không real providers hoặc mở sharing/bank/proof.

Bước tiếp: REPORT-01D standalone curl trên backend/DB TEMP riêng, fake accounts
login thật và policy test-only có label rõ; không tự bật real intake từ test PASS.
M01..M05/legacy recovery/retention/verified source/quotas/transport/FE/DB rollout
vẫn cần quyết định và scope riêng.

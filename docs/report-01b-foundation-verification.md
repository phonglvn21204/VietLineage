# REPORT-01B - Foundation Model/Schema Verification

Ngày15/10/2026, branch `feat/clan-member-onboarding`, baseline HEAD
`7043e8c96d20b78eb1de05a8ed9ef2f3b0104a72`.

## Phạm vi được duyệt và đã triển khai

Người dùng duyệt model/schema ở mục9 của `report-01b-model-schema-plan.md`:
chỉ triển khai và kiểm thử trên PostgreSQL16 TEMP mới; không áp DB đang dùng.
Không suy approval này thành operational policy hoặc quyền admin/reviewer mới.

- Mở rộng Report, giữ nguyên business columns/giá trị legacy và bốn status cũ.
  Origin mặc định LEGACY_UNTRUSTED; không promote hoặc bịa history cho legacy.
- Thêm ReportHistory, ReportContextActor và ba repository trong module moderation.
  Context tách metadata khỏi note; không cascade/orphanRemoval qua domain targets.
- Canonical identity/scope/request binding bất biến, live typed composite FK
  ON DELETE SET NULL. Hard delete giữ metadata/history, không tự redirect merge.
- Named request/open-case UNIQUE, open key CHECK; chỉ release open key khi terminal.
  Initial insert phải có live target; nullable FK không cho tạo tombstone giả mới.
- History có lifecycle slot, version, Instant và audit FK. Context seal một chiều
  trước commit; actor insert khóa parent history và trần256; sealed context không
  được thêm/sửa/xóa actors. Guard bảo vệ audit đã được history tham chiếu, không
  khóa sửa/xóa audit không thuộc Report. Deferred triggers kiểm final TX integrity.
- Pure helpers: bounded paging/offset100000, HMAC fingerprint canonical object
  ordering và principal/clan binding, reviewer context/start identity rule,
  named-constraint + SQLSTATE classification. Helpers không authenticate caller,
  cài real key/policy hoặc chứng nhận provenance chỉ từ metadata.
- V8__report_foundation.sql cho legacy, byte-identical fresh V5 payload; guarded
  fresh-upgrade target5/exact ordered prefixes1..5. Bootstrap V1/generator/archive
  và toàn bộ migration cũ giữ nguyên. Không sửa ERD hoặc các domain writers.

Hai implementation details trong schema: `context_sealed` để không cho append
actors sau commit context, `audit_id` FK/unique để kiểm audit-command atomically.
Chúng không tạo endpoint, policy source hoặc quyền mới. CONTENT_SCRUBBED chỉ là
metadata schema dự phòng/test; không có live scrub API/policy hook được mở.

## Giới hạn cần hiểu đúng

**Chưa có tám API Report, service/DTO/ACL adapters hoặc live intake.**
SUFFICIENT trong native fixture là khai báo metadata giả để test structural
guards, không chứng minh creator/editor/source coverage của dữ liệu thật.
Default entity provenance UNKNOWN; không runtime policy fake/approve-all bean.

Current owner/ACTIVE/hold/merge/subject-link/read projection/replay/real action
chain phải được service01C kiểm lại dưới đúng authorization boundary. Native
FK và pure reviewer rule không thay thế các kiểm tra đó. Không chứng nhận mọi
RP-01..60 đã PASS chỉ vì full baseline hoặc schema tests xanh.

Reporter receipt HTTP, legacy inventory/recovery, stale-review recovery,
independent reviewer/escalation, retention/scrub/backup/key custody/rotation,
quota/capacity/transport policy vẫn cần phần việc riêng. Không auto-resolve,
hide/merge/delete/ban/refund hoặc thay đổi tiền khi có Report.

## Môi trường và an toàn

Java17/Maven3.9.9; PostgreSQL **16.15** native Windows binaries đã có, không H2
MODE=PostgreSQL để thay native acceptance. Runner dùng initdb/pg_ctl khởi cluster
TEMP mới, bind127.0.0.1:15442, role trust-auth giả chỉ trong cluster đó.
Trước kết nối test: URL/name/role/output-TEMP và runtime data_directory/major16
được đối chiếu. Không connect localhost15433/5432, không restart/kill IntelliJ8080.

Child env scrub datasource/Spring/provider/secret overrides; copy chỉ pom/src,
không .env/target/research. Scheduler tắt, Hibernate validate trên PG; H2 tests
theo subset riêng. Mail/Twilio/Goong/storage/evidence/bank/proof đều mock hoặc
không instantiate trong pure JDBC tests. Không SMS/email/bank/storage thật.

Pure JDBC fixture dùng dữ liệu giả để bypass Java và thử DB constraints; không
login hoặc claim authentication PASS. HTTP regression riêng dùng register/mock
email verification/login thật, không SQL sửa emailVerified/passwordHash.
JWT/key/token không in hoặc đưa vào report. TEMP evidence ACL hạn chế, còn lưu;
stop process không chứng minh physical purge. Không auto-extend/apply retention
Sharing lên các artifacts Report hoặc tạo cleanup job/reminder.

## Lịch sử red/green trung thực

1. Compile/focused đầu: năm unit prefix-guard lỗi do fixture stub ResultSet bằng
   column label trong khi guard đọc column index. Sửa test fixture, không nới guard.
2. Diagnostic sau sửa: H2 49/49, PG16 107/107 (38 native Report +20 migration
   Website và các tests khác) PASS. Đây chưa là bản bổ sung audit/guard tests cuối.
3. Release đầu sau bổ sung tests: testCompile lỗi hai method thiếu throws cho
   SQLException từ helper fingerprint; sửa khai báo test, không đổi business.
4. Release2: focused H2 **198/198**, PG16 **263/263** PASS (45 native Report).
   Dừng tại HTTP backup census vì helper còn đòi66 tables/61 sequences của
   schema cũ; **full suites chưa chạy ở lượt này**.
5. Chỉ cập nhật compatibility census thành68 tables/63 sequences, đồng thời
   bắt buộc có đúng hai bảng/identity sequences Report. Không hạ financial,
   restore fingerprint hoặc HTTP assertions; không đổi production để qua test.

## Kết quả kiểm thử

| Gate | Kết quả thực tế |
|---|---|
| Focused H2 UTC, trước census-only helper fix | 198/198,14 suites,0F/E/S,BUILD SUCCESS01:27 |
| Focused PG16 UTC, trước census-only helper fix | 263/263,16 suites,0F/E/S,BUILD SUCCESS04:46 |
| Final full H2 UTC/halt-DDL clean install | 1676/1676,123 suites,0F/E/S,BUILD SUCCESS02:53 |
| Final full PG16 legacy V1..V8 | 1861/1861,142 suites,0F/E/S,BUILD SUCCESS09:57 |
| Final full PG16 fresh V1..V5 | 1861/1861,142 suites,0F/E/S,BUILD SUCCESS16:10 |
| H2 Asia/Ho_Chi_Minh focused model/guard | 49/49,3 suites,0F/E/S,BUILD SUCCESS01:06 |
| Historical four-source baseline regression | 11/11 PASS; không rewrite fresh V1 |
| Donation curl regression | 132 cases/168 requests, restore16, SQL10,0FAIL |
| Website curl regression | 124 cases/133 requests/22 routes, restore14/default-policy5/SQL4,0FAIL |
| Backup/restore regression | 384816-byte custom archive readable,68 tables/63 sequences, full fake rows + canonical schema fingerprints match |

Focused không cộng vào full. Full H2 loại native-tagged tests công khai bằng
excludedGroups=postgres-concurrency; Skipped0 không nghĩa native đã chạy.
Source/schema tests Report nằm trong full, không cộng45 hoặc reruns lần nữa.
XML của cả ba full suites khớp Maven logs/summary: 0 failures, errors, skipped
và DDL failures. Hai PG lineage có cùng test-case set; PostgreSQL-only185,
H2-only0. Source trước/snapshot/sau có759 input byte-identical; branch/HEAD
không đổi. Không cộng focused, timezone rerun hoặc native cases vào full lần nữa.

## Native foundation coverage

ReportPostgresFoundationTest có45 cases ở focused và cả hai full PG lineage: bốn target valid,
wrong clan/tree/website FK; mandatory NULL không bypass; immutable canonical/
request/origin, tombstone detach/no revive/no cascade/no active-key release;
UNKNOWN và concerned-owner fail closed; typed terminal transition/release;
missing/unsealed/bad history/audit/actor rollback; sealed actors/capacity;
legacy preservation hai lineage; two-PID unique races; attach/delete hai thứ tự
với pg_blocking_pids witness và bounded coordination; retained tombstone/scrub
history pg_dump/pg_restore; report migration failure atomic rollback; actual
fresh V5 failed/unknown/extra/checksum/old-target refusals và scoped audit integrity.

Native tests không có outer test transaction, không sleep để điều phối race;
assert commit/rollback/rows và physical backend PIDs. Mapping read test dùng
outer transaction rollback được ghi rõ, không giả đó là native committed command.
Restore source/destination đều DB mới trong owned cluster; fingerprint đủ rows,
sequences/columns/constraints/indexes/functions/triggers, không claim binary DR/SLA.

## Bằng chứng lưu local

- Lượt release cuối: `%TEMP%\vietlineage-donation01f-report01b-release3-1792040793516`.
  Summary, Maven logs và XML từng suite được giữ riêng theo engine/lineage;
  không đưa dump/log/raw fixture vào Git hoặc báo cáo công khai.
- Lượt H2 Asia: `%TEMP%\vietlineage-report01b-asia-3a5bbac084f446a1b54ea46cecd6400f`.
- Lượt release2 (focused xanh, HTTP census đỏ):
  `%TEMP%\vietlineage-donation01f-report01b-release2-1792000225698`.
  Không dùng lượt này làm bằng chứng full regression hoặc xóa dấu vết failure.

Backup HTTP regression ở trên chứa hai bảng Report rỗng; không dùng nó để
khẳng định retained Report rows đã được restore. Bằng chứng có dữ liệu tombstone,
history CONTENT_SCRUBBED và context/audit là test native Report riêng trong suite45.

MD coverage cần tách: MD01-03/06-07/09-12/15(native classification)/16-17 có
foundation evidence; MD04-05 mới chứng minh DB metadata/delete behavior, chưa
receipt HTTP/domain-service regression của Report; MD08 mới unique/replay binding
helper, chưa current-ACL replay API; MD13 mới keyed canonical fingerprint, chưa
real rotation/key lifecycle; MD14 và phần current ACL/count của MD18 chờ01C.
MD18 có Instant/paging mapping UTC+Asia và stable tie-break/bounds, không native
Asia hoặc privacy/count concurrency acceptance. RP01..60 chưa được blanket PASS.

## Files và bàn giao

Production scope: module/moderation entity/enums/repository/support; hai SQL mới;
FreshPostgresUpgradeStrategy và opt-in profile target5. Không controller/service
Report, không Storage/S3/R2/Donation/Website/genealogy writer changes.
Compatibility tests: guard, Website migration equivalence và Donation schema/
backup census theo model mới; runner thêm ReportFoundationOnly diagnostic mode.
Metadata/docs: pin EOL hai SQL mới, db-baseline guide, approved plan/old report
link đến report này, memory scoped. Không sửa ba docs01A hoặc research.

Runner cuối exit0, owned cluster đã stop; kiểm tra riêng xác nhận không còn
postmaster.pid, owned helpers0 và listener15442=0. Các TEMP artifacts còn lưu,
không khẳng định đã xóa dữ liệu vật lý. 11 migration cũ raw SHA-256 không đổi;
hai payload mới giống byte. Source759 input trước/snapshot/sau không đổi.

Git giữ branch `feat/clan-member-onboarding`, HEAD7043e8c; staged0, research
untracked/tracked0. Không add/commit/push/fetch/merge. Memory chỉ đổi header,
receipt, status, next-step và decision được nêu; kiểm so sánh toàn văn sau khi
đảo các edit xác nhận không mất lịch sử cũ. Không sửa ba docs01A/research.

PG/curl của **API Report NOT IMPLEMENTED/NOT TESTED**; real sharing vẫn
default503, Donation bank/proof thật blocked/mock. Không current DB rollout,
không restart/kill IntelliJ và không gọi provider thật. Bước tiếp là01C API/
service/DTO/ACL theo contract, không tự suy foundation PASS thành quyền bật live.

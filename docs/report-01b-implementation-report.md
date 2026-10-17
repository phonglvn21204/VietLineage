# REPORT-01B - Báo cáo phiên model/schema plan

**Ghi chú15/10:** báo cáo này giữ evidence phiên lập kế hoạch trước approval.
Người dùng đã duyệt triển khai foundation sau đó; evidence code/schema/test mới
được tách tại `report-01b-foundation-verification.md`. Không thay149/1642 lịch sử
bằng kết quả của source mới hoặc coi “chưa implement” bên dưới là current status.

Bắt đầu 14/10/2026, hoàn thiện 15/10/2026 giờ Việt Nam.
Source HEAD: `7043e8c96d20b78eb1de05a8ed9ef2f3b0104a72`.
Branch: `feat/clan-member-onboarding`.

## Kết quả thực hiện

**DOCS ONLY; SCHEMA/API REPORT CHƯA IMPLEMENT.** Người dùng duyệt bước lập
kế hoạch tiếp theo, không phải migration hoặc thay đổi Java.

Đã đọc memory đầy đủ, AGENTS/style, REPORT-01A contract/acceptance/report và
đối chiếu current moderation/Website/Post/gia phả/audit/authorization/migration
guard. Codebase report16/09 chỉ là lịch sử, không dùng số test cũ làm current result.

Thêm `report-01b-model-schema-plan.md`: reuse reports + history/context actors,
typed FK nullable/tombstone giữ receipt mà không thêm RESTRICT chặn existing
hard-delete, open-case/request uniqueness, immutable provenance và deferred
lifecycle consistency. Đề xuất V8 legacy/fresh V5/guard target5, **chưa tạo SQL**.
Đề xuất bound context256/offset100000 và reviewer conclusion identity cần review.

Legacy không tự promote/backfill creator/owner/history. UNKNOWN provenance
fail-closed; audit thiếu không chứng minh độc lập. Real action nguồn chưa đủ
bằng chứng thì UNVERIFIABLE; không tự sửa writer/role để tạo positive outcome.
Hold/redaction không chứng minh text/backup đã scrub; operational gates vẫn đóng.

## Kiểm thử thực sự đã chạy

Chỉ chạy baseline regression của source hiện tại trên bản sao TEMP mới; không
thêm test Report. Windows Java17/Maven3.9.9, H2 memory/Flyway off theo test hiện
có, JVM UTC/halt-on-DDL-error, scheduler Event tắt, context cache8/Hikari min0.
Child process scrub Spring/datasource/provider/secret environment và config
classpath-only; không sao chép .env/target/research. Existing fake fixtures và
provider mocks, không gửi SMS/mail hoặc gọi Goong/storage/bank thật.

Full command (các logging/environment isolation flags không đổi source/config):

```powershell
mvn clean install "-Duser.timezone=UTC" "-DexcludedGroups=postgres-concurrency" "-Dspring.jpa.properties.hibernate.hbm2ddl.halt_on_error=true" "-Dapp.event-reminders.enabled=false" "-Dspring.test.context.cache.maxSize=8" "-Dspring.datasource.hikari.minimum-idle=0"
```

| Lượt | Suites | Tests | Failures | Errors | Skipped | Unexpected DDL | Maven |
|---|---:|---:|---:|---:|---:|---:|---|
| Full H2 selection UTC, clean install | 121 | 1642 | 0 | 0 | 0 | 0 | BUILD SUCCESS, 02:52 |
| Focused AUTH/Website/gia phả UTC, test | 11 | 149 | 0 | 0 | 0 | 0 | BUILD SUCCESS, 01:00 |

Count lấy từ Surefire XML và Maven summary, khớp nhau. Không cộng149 vào1642.
`excludedGroups=postgres-concurrency` công khai loại18 native-tagged files;
Skipped0 của lượt H2 không có nghĩa suite native đã chạy. H2 MODE=PostgreSQL
không phải PostgreSQL16. Không sửa known H2 behavior hoặc nới assertion để PASS.

Focused `-Dtest` gồm:

| Suite | Tests |
|---|---:|
| WebsiteIntegrationTest | 16 |
| PostIntegrationTest | 28 |
| WebsiteSharingInputTest | 18 |
| WebsiteSharingIntegrationTest | 28 |
| WebsiteSharingGateIntegrationTest | 1 |
| AuthSecurityIntegrationTest | 15 |
| Auth01UserPrivacyIntegrationTest | 9 |
| ChangeProposalIntegrationTest | 6 |
| MemberPrivacyIntegrationTest | 8 |
| MemberLifecycleIntegrationTest | 13 |
| FamilyMemberVersionIntegrationTest | 7 |

738 pom/src/resource inputs của workspace và snapshot byte-identical sau test,
không source/config/schema rewrite trong bản test. Full XML được giữ riêng trước
focused rerun, focused chỉ đếm đúng11 XML, không đếm stale full-suite XML.
Hai Maven sessions exit0; không DB cluster/backend service mới được khởi chạy.
Cuối phiên che85 occurrences của generated test security password trong đúng
owned logs/Surefire artifacts; không in giá trị, không JWT match. Sau mechanical
redaction XML vẫn parse được và counts121/1642,11/149/0F-E-S giữ nguyên. Không đổi
source, assertions hoặc test result để PASS; logs không phải byte-original stdout.

## Không được hiểu là đã verify

- Report API/schema/model tests mới: **NOT IMPLEMENTED**.
- RP-01..60 và MD-01..18: **PLANNED**, không phải PASS.
- PostgreSQL16 Report constraints/races/restore: **NOT TESTED**.
- Report curl standalone, timezone Asia và deployment: **NOT TESTED**.
- SUFFICIENT provenance/action source thật, independent reviewer, stale recovery,
  key/retention/scrub/backup/quota/transport policy: **CHỜ DUYỆT**.
- Website sharing thật vẫn default503; Donation bank/proof vẫn fail-closed/mock.
- Các native1782/WebsiteHTTP124/recovery15 ở delivery14/10 là evidence lịch sử,
  không chạy lại hoặc coi là gate Report trong phiên này.

## Bảo toàn và Git

Files mới của phiên này: kế hoạch01B và báo cáo này; memory cập nhật scoped.
Không sửa các ba docs01A đã untracked trước phiên; research giữ nguyên/untracked,
0 tracked research, 0 staged. Không tạo migration V8/V5 hoặc đổi guard target4,
không Java/SQL/POM/config/ERD/DB changes, không commit/push/fetch/branch switch.
Không truy cập DB15433/5432 hoặc restart/kill IntelliJ8080.

Evidence riêng, ACL hạn chế theo current user/SYSTEM:
`%TEMP%\vietlineage-report01b-plan-0207953060464ef8af19f565687ea22c\`
gồm baseline copy, full/focused sanitized-console logs và XML fake fixtures.
Không public artifact/JWT/PII thật. Evidence vẫn lưu, không khẳng định đã purge;
không tự gán retention7day staging cho phiên docs/H2 này hoặc gia hạn deadline
Sharing cũ. Không tạo cleanup job/reminder.

Final Git đã đối chiếu: memory M, năm Report docs untracked và research/;
0 staged/0 tracked research, HEAD/branch không đổi. git diff --check exit0.
Hai docs mới UTF8-noBOM/fences-balanced/0whitespace-conflict-markers,18 unique
MD cases và local references tồn tại. Nội dung memory ngoài đúng5 scoped edits
khớp bản đầu phiên (so sánh normalized line endings), không mất lịch sử task.

## Bước kế tiếp cần duyệt

Review mục9 của model/schema plan. Nếu duyệt, triển khai foundation model,
repositories/named constraints/guards và migration mới trên PostgreSQL16 TEMP
mới, giữ toàn bộ migration cũ bất biến và không áp DB đang dùng. Sau đó mới làm
API/ACL/integration/native race/curl theo01C, không mở live reporting/sharing.

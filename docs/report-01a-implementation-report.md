# REPORT-01A - Báo cáo bàn giao contract

Ngày: 2026-10-13. Branch `feat/clan-member-onboarding`, HEAD
`dc59abeea929bc4a958d7f6337552a738d505c6c` giữ nguyên.

**Hoàn tất tài liệu01A, không phải Report implementation.** Không thêm Java/test
code, endpoint, DTO, schema/migration, profile hoặc quyền. Chưa thực hiện Report
trên database, HTTP hoặc dữ liệu thật. Không commit/push.

## 1. Deliverables và quyết định

| File | Nội dung |
|---|---|
| [Business/API contract](report-01a-business-api-contract.md) | Căn cứ source, bốn target, phân biệt Report/Proposal/Privacy, ACL/receipt/redaction/conflict, lifecycle, tám route đề xuất, transaction/error và gates. |
| [Acceptance matrix](report-01a-acceptance-tests.md) |60 unique RP-01..RP-60, toàn bộ PLANNED, không suite Report mới. |
| Báo cáo này |Actual baseline/evidence/boundaries và các việc chưa triển khai. |
| [memory](../memory.md) |Kết quả thực chạy, quyết định người dùng và việc tiếp theo; giữ toàn bộ lịch sử cũ. |

Người dùng trực tiếp chọn Website/Post + FamilyMember/FamilyRelationship và chặn
owner tự kết luận nội dung do mình tạo/hành vi của mình. Không có approval về
platform-admin, independent reviewer mới, schema hoặc rollout trong01A.

Đã đọc AGENTS/quy ước .agent/memory, báo cáo codebase lịch sử và đối chiếu source
Report/enums, hai V1, JWT/SecurityConfig/ClanAuthorization, Website reader/management
DTO và provenance, genealogy ACL/relationship/Proposal/Privacy/audit. Các field
missing và route trong contract là đề xuất, không ghi scaffolding như feature đã có.

## 2. Điểm nghiệp vụ quan trọng

- Report tiếp nhận tín hiệu, không tự sửa gia phả, merge hồ sơ, hide/delete bài,
  ban tài khoản, quyết định danh tính hoặc tác động tiền Donation.
- Người gửi phải hiện được đọc target trong clan; member Post dùng postSlug vì
  reader không có ID/version nội bộ. Typed selectors không yêu cầu nới DTO cũ.
- Receipt của reporter còn theo dõi được khi mất membership nhưng không trả
  target/text. Nội dung submitted/history áp current ACL và hold, không cached replay.
- Nguồn review vẫn là ACTIVE persisted owner, nhưng eligibility riêng chặn tự
  báo/tự xử, creator/editor/publisher/subject và UNKNOWN provenance.
- Website/Post thường owner-authored/published, gia phả owner-write-only: nhiều
  case sẽ chờ độc lập. Không invent admin hoặc infer independence từ audit vắng.
- Chặn review không cấm biện pháp giảm rủi ro qua domain workflow được phép.
  Hide/hold không tự RESOLVED; conclusion cần version và action đã kiểm chứng.
- Sau start, target đổi ngoài action đã kiểm chứng phải conflict. ACTION_VERIFIED
  phải xác minh chuỗi before/after tới current revision và không tự kiểm chứng
  hành động do reviewer thực hiện; thiếu provenance thì fail-closed. Recovery
  case stale không thuộc ngoại lệ này chưa có trong MVP, không âm thầm re-review.
- Stored free text vẫn có thể chứa PII; response redaction không chứng minh purge
  DB/backups. Retention/independent reviewer/kênh outsider/provenance/capacity/live
  policy cần review riêng trước triển khai/vận hành.

## 3. Baseline thật chạy trong01A

Chỉ pom.xml/src được copy byte-exact sang TEMP mới có ACL riêng; không .env,
research hoặc target của checkout/IntelliJ.722 source/resource/POM inputs trước,
snapshot và sau khớp SHA256. Parent workspace environment không bị đổi; child
process loại bỏ datasource/SPRING/provider credentials/JAVA_TOOL_OPTIONS và dùng
classpath application.yml/H2. JWT/OTP keys giả sinh RAM; mail loopback, storage
private confirmation false, scheduler off, provider mocks theo fixture hiện có.

Java Microsoft17.0.16, Maven3.9.9. Lệnh trong child snapshot:

```powershell
mvn.cmd -B -ntp clean test "-Dtest=<focused classes below>" "-Duser.timezone=UTC" `
  "-Dspring.jpa.properties.hibernate.hbm2ddl.halt_on_error=true" `
  "-Dapp.event-reminders.enabled=false" "-Dspring.test.context.cache.maxSize=8" `
  "-Dspring.datasource.hikari.minimum-idle=0" "-Dlogging.level.root=WARN" `
  "-Dlogging.level.com.company.project=WARN" `
  "-Dlogging.level.org.springframework.boot.autoconfigure.security.servlet.UserDetailsServiceAutoConfiguration=OFF" `
  "-DskipTests=false" "-Dmaven.test.skip=false" "-Dgroups=" `
  "-DexcludedGroups=postgres-concurrency"
```

Full lượt sau dùng `clean install`, bỏ `-Dtest`, giữ cùng các override UTC/safety.
Focused gồm WebsiteIntegrationTest, PostIntegrationTest, WebsiteSharingInputTest,
WebsiteSharingIntegrationTest, WebsiteSharingGateIntegrationTest,
AuthSecurityIntegrationTest, Auth01UserPrivacyIntegrationTest,
ChangeProposalIntegrationTest, MemberPrivacyIntegrationTest,
MemberLifecycleIntegrationTest, FamilyMemberVersionIntegrationTest.

| Lượt thực chạy | Suites / Tests | Fail / Error / Skip | Kết quả |
|---|---|---|---|
| Focused H2, JVM UTC |11 /149 |0 /0 /0 |BUILD SUCCESS,01:27, exit0. |
| Full H2 fast clean install, JVM UTC |117 /1617 |0 /0 /0 |BUILD SUCCESS,02:47, exit0. |
| Website subset trong focused / full |91 /159 |0 /0 /0 |Đã nằm trong149/1617, không cộng lại. |
| DDL + XML/Maven count consistency |0 DDL errors; hai lượt khớp XML/log |0 unexpected |PASS. |
| Input integrity + Git identity/status trước khi sửa docs |722 byte-exact /branch+HEAD+status unchanged |0 drift |PASS. |
| Test cho Report mới |0 |Không áp dụng |60 acceptance còn PLANNED. |

Full H2 fast loại công khai17 suite tag postgres-concurrency, không tính chúng
PASS/skipped. Known H2 FK anomaly không được sửa/bỏ assertion trong phiên này.
Hai test-only Website load mains không tự được chạy bởi default Surefire.

Evidence ngoài Git, chỉ tài khoản hiện tại có quyền truy cập:

```text
C:\Users\ngocp\AppData\Local\Temp\vietlineage-report01a-20261013-1455a9e3162f496e83fb0b7bb7e83916\
  Verify-Report01A.ps1
  verification-summary.json
  h2-focused.log
  h2-fast.log
  h2-focused-reports\TEST-*.xml
  h2-fast-reports\TEST-*.xml
```

Runner exit0; mọi Maven process kết thúc. Không khởi động DB service/backend mới.
Logs giữ riêng, không đưa response fixture/token/hash/note vào Git/report.

## 4. Bảo toàn và kiểm tra tài liệu

Chỉ ba docs Report mới và memory thay đổi trong01A; các thay đổi Donation/Website/
Event/gia phả có sẵn giữ nguyên. Không sửa source/resource/POM/config/SQL/ERD,
không tạo dữ liệu hoặc truy cập PostgreSQL15433/5432/backend8080, không provider
thật và không restart/kill IntelliJ. Không stage/commit/push; research vẫn untracked.

Static gate thực chạy PASS:60 ID liên tục/duy nhất/tất cả PLANNED, tám route ID
liên tục/duy nhất,25 relative links tồn tại trong repo, hai cặp code fences cân
bằng, không conflict marker/trailing whitespace và UTF-8 không BOM. Sau khi viết
docs, toàn bộ722 source/resource/POM inputs vẫn khớp snapshot đã build.
`git diff --check` exit0; chỉ hai cảnh báo LF->CRLF trên file Event dirty có sẵn,
không sửa/reformat chúng.

| Final Git / cleanup | Thực tế |
|---|---|
| Branch / HEAD |feat/clan-member-onboarding /dc59abeea929bc4a958d7f6337552a738d505c6c, không đổi. |
| Tracked dirty / untracked entries / staged |11 /98 /0; trước01A11 /95 /0, chỉ thêm ba docs Report và sửa memory đã dirty. |
| research |Untracked;0 file tracked; không copy vào build snapshot/stage/commit. |
| Owned helper processes theo evidence root |0; runner exit0, tất cả Maven đã kết thúc; không DB/backend service mới. |
| Commit / push |Không. |

## 5. Chưa triển khai / việc tiếp theo

| Mục | Trạng thái |
|---|---|
| Tám Report endpoints/DTO/service/ACL/lifecycle/history/idempotency |NOT IMPLEMENTED / NOT TESTED. |
|60 Report acceptance cases |PLANNED;0 đã chạy. |
| Typed target DB integrity/named constraints/provenance schema |NOT IMPLEMENTED; approval01B riêng. |
| Report native PostgreSQL16/concurrency/restore |NOT TESTED; không chạy lại PostgreSQL cho docs-only01A. |
| Report curl standalone |NOT TESTED, không dùng MockMvc baseline làm E2E thay thế. |
| UTC+7 Report semantics |NOT TESTED; baseline phiên này chỉ UTC. |
| Independent reviewer/delegation, stale-review recovery, outsider/incident channel |CHỜ DUYỆT; không tự thêm quyền hoặc terminal transition. |
| Retention/scrub/backup/proxy/transport/quota/provenance/action/live-policy |CHỜ REVIEW/DUYỆT; không suy từ parser bound hoặc H2 PASS. |
| Live DB inventory/migration/deploy/real providers/FE |NOT AUTHORIZED / NOT TESTED. |

Tiếp theo **REPORT-01B**: review các chi tiết contract còn đề xuất, lập model/schema
plan cho bốn target và eligibility/history/idempotency, xin duyệt migration mới
trên DB test trước khi triển khai slice. Không sửa V1 cũ/fresh hoặc áp DB hiện tại.
Nếu provenance hiện có không đủ cho một target, giữ fail-closed và báo rõ phần
chờ thiết kế; không tạo author/history giả để mở review.01C kiểm thử security,
transaction/concurrency/integration và native/HTTP gates theo phạm vi được duyệt.

Website real sharing vẫn503 theo policy chưa duyệt; Donation real bank/proof vẫn
blocked/mock.01A Report không mở các gate đó hoặc thay dòng tiền trực tiếp.

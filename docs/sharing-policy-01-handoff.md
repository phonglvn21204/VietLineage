# SHARING-POLICY-01 - Bàn giao và baseline

Ngày: 2026-10-13. Branch `feat/clan-member-onboarding`, HEAD
`dc59abeea929bc4a958d7f6337552a738d505c6c` giữ nguyên.

**Docs-only, chưa mở sharing.** Người dùng chọn PROTECTED/text-only/fake-only,
loopback riêng, mã60 phút/1 exchange, retention tối đa7 ngày cho staging mới.
Không Java/test/config/schema/quyền/endpoint/deployment change hoặc dữ liệu thật.

Đây là historical baseline POLICY-01. Follow-up
[SHARING-ENABLE-01](sharing-enable-01-verification.md) đã được giao implementation/
verification; numeric transport được duyệt ở LP-D05. Không sửa lại count hoặc
biến các PLANNED/NOT TESTED của baseline thành PASS.

## 1. Bàn giao

| File | Nội dung |
|---|---|
| [Local policy](sharing-policy-01-local-protected.md) |4 approved decisions/12 S mappings/8 exact source gaps/24 acceptance PLANNED, boundaries và ENABLE requirements. |
| Báo cáo này |Actual H2 baseline/integrity/NOT TESTED/next gate. |
| [OPS policy](clan-web-ops-01-operating-policy.md), [OPS checklist](clan-web-ops-01-acceptance-checklist.md) |Link local revision, real S01-S12/D01-D08 vẫn pending; phân biệt LOAD evidence với acceptance production. |
| [memory](../memory.md) |Actual results/decisions, toàn bộ lịch sử cũ giữ. |

Transport numbers, người/kênh xử lý độc lập, manifest/key supply/retention cleanup
và activation evidence còn review/implementation.7 ngày không retroactive vào
repo/research/log/DB/evidence cũ hoặc H2 baseline artifact của task tài liệu này.
T0 staging mới chưa bắt đầu, không có reminder/purge hoặc deployment hôm nay.

## 2. Source gaps

WebsiteSharingPolicy.requireApproved/limiterSecret là global two-method gate,
không audience/run/revision; đổi approve-all có thể mở PUBLIC. SharingService.create
hiện default7d/max30d và maxUses tới1000, chưa local1h/1use. Parser bounds sau
String không transport limits; lifecycle giữ rows, không retention proof. Ghi
exact file/method LP-E01..08, không sửa code/gọi core bug đã fix trong policy task.

## 3. Baseline thực chạy

Chỉ pom.xml/src copy byte-exact sang new TEMP restricted ACL, không .env/research/
checkout target;722 source/resource/POM hashes before/snapshot/after match, Git
identity/status trước docs không đổi. Java Microsoft17.0.16/Maven3.9.9. Child scrub
SPRING/datasource/provider/JAVA_TOOL_OPTIONS; classpath application.yml/H2,
JWT/OTP fake random RAM, mail loopback/storage confirmation false/scheduler off.
Fixtures mock providers, không DB/backend service/provider thật được khởi động.

Focused: WebsiteIntegrationTest, PostIntegrationTest, WebsiteSharingInputTest,
WebsiteSharingIntegrationTest, WebsiteSharingGateIntegrationTest,
AuthSecurityIntegrationTest, Auth01UserPrivacyIntegrationTest.

```powershell
mvn.cmd -B -ntp clean test "-Dtest=<focused classes above>" "-Duser.timezone=UTC" `
  "-Dspring.jpa.properties.hibernate.hbm2ddl.halt_on_error=true" `
  "-Dapp.event-reminders.enabled=false" "-Dspring.test.context.cache.maxSize=8" `
  "-Dspring.datasource.hikari.minimum-idle=0" "-Dlogging.level.root=WARN" `
  "-Dlogging.level.com.company.project=WARN" `
  "-Dlogging.level.org.springframework.boot.autoconfigure.security.servlet.UserDetailsServiceAutoConfiguration=OFF" `
  "-DskipTests=false" "-Dmaven.test.skip=false" "-Dgroups=" `
  "-DexcludedGroups=postgres-concurrency"
```

Full dùng clean install, bỏ -Dtest, giữ UTC/halt-DDL/safety overrides.

| Gate | Suites / tests | Fail / Error / Skip | Kết quả |
|---|---|---|---|
| Focused H2 UTC |7 /115 |0 /0 /0 |BUILD SUCCESS,03:12, exit0. |
| Full H2 fast clean install UTC |117 /1617 |0 /0 /0 |BUILD SUCCESS,03:44, exit0. |
| Website subset focused/full |91 /159 |0 /0 /0 |Đã nằm trong115/1617, không cộng lại. |
| DDL/XML-Maven consistency |0 DDL error markers/counts matched |0 unexpected |PASS. |
| Source/Git baseline |722 byte-exact/branch-HEAD-status unchanged |0 drift |PASS. |
|24 SP policy cases mới |0 đã chạy |Không áp dụng |PLANNED, chưa implementation. |

H2 fast loại công khai17 native-tagged suites, không tính PASS/skipped, known H2
FK anomaly không sửa. Website load mains không default Surefire discovery.
Không PG/curl/UTC+7 rerun; [LOAD01](clan-web-load-01-verification.md) PG16.15
full1749 mỗi lineage/scale2/two-JVM HTTP11 và [01E](clan-web-01e-verification-report.md)
curl124/restore14 là historical evidence riêng, không enforcement policy mới.

Evidence restricted ngoài Git:

```text
C:\Users\ngocp\AppData\Local\Temp\vietlineage-sharingpolicy01-20261013-fc3fef06d498482bb055be88b5be28b3\
  Verify-SharingPolicy01.ps1
  verification-summary.json
  h2-focused.log
  h2-fast.log
  h2-focused-reports\TEST-*.xml
  h2-fast-reports\TEST-*.xml
```

Runner exit0/all Maven completed, no DB/backend service mới. Private fixture logs
không đưa vào docs/Git/console, không chứng minh log policy staging đã nghiệm thu.

## 4. Chưa triển khai / chưa test

- Scoped admission, PROTECTED-only write/guest SQL guard, server1h/1use/explicit expiry.
- Transport before allocation, actual deadline/clock/key delivery/recovery.
- Inventory/owned cleanup/removal proof/closed restore7 ngày, no old artifact deletion.
- Assignments/manual independent intake/incident rehearsal/activation sign-off.
- 24 SP cases, actual local policy nativePG16/curl/third-default-app/browser.
- PUBLIC/PII thật/Internet/HTTPS/proxy/real provider/live rollout/FE.

Chỉ4 docs (2new/2existing) và memory; không src/POM/config/SQL/ERD/DB15433-5432/
8080/IntelliJ/provider/research/stage/commit/push. Default sharing503 giữ.
Doc patch context mismatches refused atomically; không
partial files/source change hoặc test failure, sửa đúng document anchors.

Static thực chạy PASS:4 unique sequential decision IDs/12 S mappings/8 gap IDs/
24 sequential SP IDs toàn bộ PLANNED;38 local links/2 fence pairs/UTF8-noBOM/
whitespace-conflict checks.722 source/resource/POM inputs sau docs vẫn khớp build
snapshot. git diff --check exit0, chỉ hai Event LF->CRLF warnings dirty có sẵn.

| Final Git / process | Thực tế |
|---|---|
| Branch / HEAD |feat/clan-member-onboarding /dc59abeea929bc4a958d7f6337552a738d505c6c, không đổi. |
| Tracked dirty / untracked / staged |11 /100 /0; trước task11 /98 /0, chỉ hai docs mới thêm vào entries, OPS/memory đã untracked/dirty giữ. |
| research |Untracked,0 tracked files, không stage/copy build/commit/delete. |
| Owned helpers theo evidence root |0, runner exit0, mọi Maven kết thúc, không service DB/backend mới. |
| Commit/push |Không. |

## 5. Tiếp theo

SHARING-ENABLE-01 review implementation plan LP-E01..08 và transport/actor/
manifest/key choices, rồi implement/test chỉ new owned fake DB/runtime. Preserve22
API/DTO/owner-member/lifecycle/schema/migrations; quyền/schema/current DB approval
riêng. Không bật local bằng replace approve-all bean. Code/negative tests có thể
hoàn thiện nhưng activation chỉ sau đủ local gates/sign-off. S01-S12 thật/D01-D08,
Report01B/Donation bank-proof/FE tiếp tục scope riêng.

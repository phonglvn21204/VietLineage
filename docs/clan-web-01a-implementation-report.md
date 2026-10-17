# CLAN-WEB-01A - Báo cáo bàn giao contract

Ngày thực hiện: 12/10/2026. Branch `feat/clan-member-onboarding`, HEAD `dc59abeea929bc4a958d7f6337552a738d505c6c` không đổi.

**Kết quả: hoàn tất phần tài liệu 01A, không phải Website implementation.** Chưa có endpoint/controller/service/repository Website mới, chưa có migration hoặc DB rollout. Những lựa chọn MVP dưới đây là contract đề xuất; approval vận hành/schema vẫn là gate riêng.

## 1. Deliverables

| File | Nội dung |
|---|---|
| [Business/API contract](clan-web-01a-business-api-contract.md) | Source evidence, phạm vi text-only, owner/member/guest ACL, publication/lifecycle, strict DTO,22 target routes, code/grant/revoke, concurrency/error/schema gates |
| [Acceptance matrix](clan-web-01a-acceptance-tests.md) |60 unique CW-01..CW-60, toàn bộ PLANNED; không tạo/chạy Website test mới |
| Báo cáo này | Baseline thực chạy, giới hạn, bảo toàn source và việc tiếp theo |
| [memory](../memory.md) | Trạng thái/việc tiếp/rủi ro/quyết định cập nhật theo kết quả thật |

Đã đọc AGENTS.md, quy ước .agent, memory và báo cáo codebase lịch sử; đối chiếu Website entities, V1, SecurityConfig, ClanAuthorization, EventAuthorization, Donation authority locking, response envelope và fixture/mock strategy hiện có. Bản đăng ký Capstone là nguồn yêu cầu do người dùng cung cấp, không sao chép thông tin cá nhân của nhóm vào báo cáo.

## 2. Những điểm contract làm rõ

- Website không mở toàn bộ dữ liệu clan: CMS text-only độc lập, không private genealogy/Event/Donation/media projection hoặc BRANCH.
- Management owner-only dựa trên owner_id hiện tại và caller ACTIVE; role label/access code/đóng góp không cấp quyền. Member ACTIVE đọc published content; guest chỉ PUBLIC hoặc PROTECTED có grant.
- PRIVATE là default và scope implementation đầu; guest routes chưa được permit. DTO guest không author/User/contact/account/raw property/legacy media URL.
- Metadata không live-edit website published; bài publish phải hide trước sửa. Soft-delete không purge free text/binary/backups hoặc cascade tài nguyên liên quan.
- Audience change khi unpublished hide các bài published/invalidate approval và grant atomic, không public bài private cũ tự động. Owner change/inactive/null fail-closed cho reader.
- Mã plaintext entity hiện tại không được sử dụng như sharing implementation. Code random/digest/one-time, scoped grant có expiry/live revoke/usage guard và limiter là target01D, không feature đã chạy.
- Owner attestation không là consent của người được nhắc trong text. Public free-text incident/retention/backup-access và media publication cần policy riêng.
- Chưa sửa migration để thêm version/visibility/publication/grant fields. Incremental path cho old/fresh lineage phải được duyệt trước implementation cần schema.

## 3. Baseline thực chạy

Build trên bản sao source byte-identical trong TEMP riêng, không dùng target của IntelliJ/checkout. Java Microsoft17.0.16, Maven3.9.9; copy chỉ pom.xml/src, không research/, .env hoặc secret config. Process environment datasource/provider được loại bỏ; classpath application.yml H2/Flyway off, JWT/OTP secrets giả sinh RAM, mail loopback, storage private confirmation false, scheduler off. Các provider trong suite dùng mock; không gọi SMTP/SMS/Goong/cloud thật.

Lệnh chính (các override chỉ có hiệu lực trong process build):

```powershell
mvn.cmd -B -ntp clean install "-Duser.timezone=UTC" `
  "-Dspring.jpa.properties.hibernate.hbm2ddl.halt_on_error=true" `
  "-Dapp.event-reminders.enabled=false" `
  "-Dspring.test.context.cache.maxSize=8" `
  "-Dspring.datasource.hikari.minimum-idle=0" `
  "-Dlogging.level.root=WARN" `
  "-Dlogging.level.com.company.project=WARN" `
  "-Dlogging.level.org.springframework.boot.autoconfigure.security.servlet.UserDetailsServiceAutoConfiguration=OFF" `
  "-DskipTests=false" "-Dmaven.test.skip=false" "-Dgroups=" `
  "-DexcludedGroups=postgres-concurrency"
```

| Gate thực chạy | Suites / cases | Fail / Error / Skip | Kết quả |
|---|---|---|---|
| H2 fast clean install, JVM UTC |108 suites /1436 tests |0 /0 /0 |BUILD SUCCESS, exit0,03:14 |
| Donation subset trong cùng lượt trên |305 tests, đã nằm trong1436 |0 /0 /0 |PASS, không cộng lại |
| Website implementation tests |0 |Không áp dụng |Chưa có suite mới;60 acceptance vẫn PLANNED |
| DDL/log consistency |0 DDL error markers; XML tổng1436 khớp Maven summary |0 unexpected |PASS |
| Source integrity |644 pom/src/resource inputs trước/snapshot/sau khớp SHA256 byte-exact |0 thay đổi |PASS |

H2 fast **loại công khai postgres-concurrency**;11 tagged native suites không nằm trong XML, không tính PASS hoặc skipped. Đây không phải default full H2, không sửa known H2 FK anomaly và không chứng minh PostgreSQL race.

Evidence riêng ngoài Git:

```text
C:\Users\ngocp\AppData\Local\Temp\vietlineage-clanweb01a-2cf2a9d9c4f645e69b0a31409d916002\
  h2-fast-clean-install.log
  source\target\surefire-reports\TEST-*.xml
```

Thư mục evidence có ACL chỉ user hiện tại; log không được đưa vào report hay commit vì fixture có thể chứa danh tính giả/hash. Maven runner đã exit, không có backend/cluster mới hoặc process dài hạn cần dừng.

## 4. Kiểm tra tài liệu và bảo toàn

- 60 case IDs duy nhất và liên tục, toàn bộ PLANNED;22 target route IDs duy nhất.
- 19 local links, code fences, conflict markers, UTF-8 không BOM và whitespace được kiểm tra PASS; không link tới API đã tồn tại giả.
- Chỉ thêm3 tài liệu Website và cập nhật memory. Các tracked/untracked changes Donation/Event/db-baseline trước phiên giữ nguyên;644 code/resource/POM hashes không đổi.
- Không Java/test code mới, POM/config/SQL/ERD/database changes, không truy cập DB đang dùng hoặc localhost5432, không restart/kill IntelliJ, không provider thật.
- Staged files0; HEAD/branch không đổi. research/ vẫn untracked, tracked research files0. Không commit/push.
- git diff --check không có whitespace error. Git có cảnh báo LF->CRLF đối với hai file Event đã dirty từ trước; không rewrite chúng.

## 5. NOT TESTED và việc tiếp

| Mục | Trạng thái |
|---|---|
|22 Website endpoints/DTO/lifecycle/ACL |NOT IMPLEMENTED / NOT TESTED |
|60 acceptance situations |PLANNED,0 đã chạy |
| Website PG16 schema/SQLSTATE/race |NOT TESTED; không chạy lại PG vì không đổi source/schema |
| Website curl standalone |NOT TESTED; chưa có runtime mới |
| Public/access code/grant/limiter/revoke |Contract-only, chưa bật |
| Logo/banner/cover/private media publication |DEFERRED; không dùng public uploader/legacy URL |
| Retention/free-text withdrawal/access logs/backup policy |CHỜ DUYỆT, không pháp lý/privacy attestation |
| DB đang dùng/rollout/IntelliJ startup |NOT TESTED và không thao tác |
| FE |DEFERRED theo người dùng; không tạo repo/framework |

Tiếp theo **01B**: lập model/schema plan, phân loại legacy fail-closed, xác định incremental migration path sau applied old/fresh V1 theo approval riêng; rồi mới Website management +PRIVATE authenticated content.01C Post;01D sharing/security;01E PG16/curl regression. Không đi thẳng tới guest public hoặc sửa applied migration chỉ vì baseline xanh.

Donation bank/proof thật vẫn fail-closed/mock theo quyết định OPS.01A Website không mở các gate đó hoặc thay dòng tiền trực tiếp donor->receiver.

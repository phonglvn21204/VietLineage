# DONATION-01B - Báo cáo model và schema gate

Ngày: 11/10/2026. Branch `feat/clan-member-onboarding`; HEAD `dc59abeea929bc4a958d7f6337552a738d505c6c`.

**Cập nhật sau quyết định migration:** nhóm đã duyệt migration mới sau V1, giữ V1 bất biến. Đã bổ sung JPA/schema foundation; phần core ban đầu bên dưới được giữ làm lịch sử, không còn là trạng thái schema hiện tại. [Kế hoạch schema](donation-01b-model-schema-plan.md); contract nghiệp vụ gốc ở [01A](donation-01a-business-api-contract.md).

## Lượt JPA/schema foundation hiện tại

### Phạm vi

- 5 entity mới: FundAccountIdentity, FundAccount, FundAccountVersion, DonationCampaign, DonationCommand; 2 enum origin/operation. Donation thêm version, origin, campaign/account snapshot và 4 monetary projections. Không thêm repository/service/controller hoặc endpoint Donation.
- `V2__donation_foundation.sql`: 5 bảng mới, 52→57 bảng ứng dụng/join. Named unique/CHECK/FK, composite scope cùng clan/campaign snapshot, 6 trigger bảo vệ immutable identity/snapshot/applied command, fund scope, campaign transition/frozen terms và Donation declaration/reference.
- Campaign có planned window riêng với audit mở/đóng/hủy, không reopen. Row checks/trigger không chứng minh owner/ACTIVE membership, account enabled/Event published/readable/privacy hold; service 01C/01D phải kiểm và khóa lại trước commit.
- Donation legacy mặc định LEGACY_UNRECONCILED/version0, projection/snapshot null. Không suy confirmed từ amount/SUCCESS/REFUNDED, sinh bank reference/consent hoặc đổi trạng thái legacy. Legacy inserts vẫn được hỗ trợ cho tương thích; API mới phải server-set MVP_RECORDED, không nhận origin từ client. Đây không phải cơ chế auth chống DBA.
- `DonationCommand` là record APPLIED, không half-committed reservation. Unique principal/operation/key và immutable DB record đã có; canonical digest/replay/fresh ACL/atomic command service còn chưa triển khai.
- Review/private proof/bank registry/từng refund transfer/request/issue/adjustment/disposition consent chưa có JPA/DDL/API; thuộc 01D. Không dùng projections để tuyên bố đã ghi lịch sử từng giao dịch hoàn hoặc ngân hàng xác minh.

### Hai vấn đề đã tái hiện và xử lý

1. PostgreSQL 16.15: `numeric(38,2)` làm tròn 1.001 thành 1.00 trước CHECK. V2 widen `donations.amount` thành numeric không ép scale và dùng cùng kiểu cho projection/target mới; không truncate/round/backfill legacy. Native SQL fractional checks thực sự reject, kể cả 1.001; target NaN/Infinity bị chặn. JPA `Donation.amount`/projection và `DonationCampaign.targetAmount` dùng columnDefinition numeric.
2. `EventServiceImpl.delete` qua `EventConstraintViolation.deleteDependency`: Campaign FK mới không nằm trong allowlist V1 nên DELETE Event đang được tham chiếu trả 500. Test H2 đầu tái hiện actual500/expected409 (6/7 PASS); chỉ thêm fk_campaign_event/fk_campaign_event_scope với SQLSTATE23503 vào classifier và regression. Unknown FK/SQLSTATE khác vẫn không bị biến thành conflict giả; không sửa API/quyền/storage/Event lifecycle.

### Kết quả đã hoàn tất

| Lượt hiện tại | Tests / Suites | Fail/Error/Skip | Kết quả |
|---|---:|---|---|
| H2 focused Donation + Event constraint classifier | 121 / 8 | 0/0/0 | BUILD SUCCESS |
| H2 fast clean install UTC | 1227 / 98 | 0/0/0 | BUILD SUCCESS, exit0, 08:13 |
| PG16.15 opt-in migration/direct SQL | 46 / 1 | 0/0/0 | BUILD SUCCESS, exit0 |
| PG16.15 focused Donation + Event constraint classifier | 121 / 8 | 0/0/0 | BUILD SUCCESS, exit0 |
| PG16.15 full clean install UTC | 1272 / 102 | 0/0/0 | BUILD SUCCESS, exit0, 08:52 |

H2 fast loại công khai 45 tagged postgres-concurrency, không phải full unfiltered H2/race proof. Mỗi focused121 gồm104 core,6 JPA,1 Event integration và10 classifier unit; không gọi121 là số DB integration tests hoặc cộng focused vào tổng1227. XML/log/DDL marker gate H2 PASS. PG focused/full dùng Flyway bật/Hibernate validate trên DB mới; Event dependency response409 và DB rows giữ nguyên, no external provider interactions. PG full1272 gồm đủ45 tagged cases (chênh45 so H2 fast), groups/excludedGroups rỗng; XML102 suites khớp summary,0 DDL markers. Đây là tổng suite gồm unit/integration/regression, không1272 native SQL tests; không cộng focused121 hoặc opt-in46 vào số test duy nhất của full suite. Các race Event/notification/merge/privacy cũ đã chạy, không là Donation review/refund race chưa implement.

46 opt-in cases gồm41 direct SQL rejection cases và5 migration/projection/lifecycle gates: V1→V2; legacy11-column fingerprint, Donation sequence và V1 checksum giữ nguyên; named constraints validated, không cascade ledger; replay0; baseline1→V2 không replayV1; schema drift duplicate column làm toàn bộ V2 rollback, không history2/partial tables/extra Event key. Test fixture đầu có2 lỗi (45 tests:1 failure/1 error): OPEN incomplete đồng thời vi phạm audit nên PostgreSQL chọn audit trước; raw V1 dump reset search_path rỗng. Sửa fixture để cô lập đúng open CHECK và reset search_path public trên connection test; không đổi V1/schema/business để qua test, rerun46 PASS trên DB mới.

Backup custom **254434 bytes**, restore sang DB mới donation01b_restore: **7 aggregate comparisons PASS** (Donation fingerprint, sequence, history, unvalidated constraints, trigger count, partial/reserved/allocated and full-refund projections). Chỉ synthetic projections/schema, chưa backup/restore bank/refund-transfer/proof history hoặc dữ liệu thực tế.

### Môi trường và an toàn

Java17.0.16/Maven3.9.9. Checkout TEMP riêng bằng git archive HEAD + allowlist overlay; **546 inputs** source/resources/POM khớp nội dung workspace (440 byte hashes,106 CRLF-only). Không copy .env/research hoặc clean/build target IntelliJ. Không chỉnh config/POM/ERD. DDL halt-on-error, cache8/min-idle0, scheduler off, env provider thật được bỏ khỏi process test; JWT/pepper test sinh RAM, không ghi report.

PostgreSQL native **16.15** đã có, initdb tạo **data directory mới trong TEMP**, listen127.0.0.1:15438, role giả riêng, trust chỉ loopback/cluster tạm. DBs mới donation01b_rehearsal/baseline/rollback/focused/full/restore; URL guard và empty-public gate trước seed. Không kết nối/áp V2/seed vào vietlineage_test15433, localhost5432 hoặc DB production. Không dùng Docker/DB đã có để chạy fixture. Postflight full DB version16.15/tables57/history1,2/unvalidated0; cluster đã pg_ctl fast stop, listener15438/postmaster.pid không còn. Chỉ evidence/data test trong TEMP được giữ, không dịch vụ test đang chạy.

Startup helper Windows pg_ctl có log server started nhưng không trả về cho wrapper cho tới khi server shutdown; DB được tạo bằng lệnh riêng sau khi đã query version/owned data_directory. Wrapper trả exit1 ở lệnh createdb muộn sau shutdown (connection refused), không phải Maven hoặc lỗi schema/login. Không kill backend để giải quyết helper; lệnh stop đúng cluster owned thành công, wrapper/session cũng đã kết thúc. Lệnh Stop-Process thử cho đúng startup helper bị Access denied, không có process bị tắt bằng lệnh đó; không dùng force cleanup.

Evidence hiện tại: `%TEMP%\vietlineage-donation-schema-20261011-a8f16b`: source, h2-integration-first.log, h2-focused-final.log/XML, h2-fast.log/XML, pg-migration-first.log/XML, pg-migration-final.log/XML, pg-focused.log/XML, pg-full.log/XML, restore.log, stop.log và foundation-fixture.dump. Lượt failed và final được giữ riêng, không dùng XML cũ để tăng số test. Cả hai clean install dùng JVM UTC/Java17, halt-on-DDL-error/cache8/min-idle0/scheduler off và skipTests/maven.test.skip=false; không đổi runtime config để chạy test.

**Rollout chưa được duyệt:** V1 và legacy V1 snapshot hash giữ nguyên. Source mới có V2 nên restart postgres có thể tự migrate; không restart/deploy vào DB giữ dữ liệu trước inventory/backup/restore/review và yêu cầu riêng. V2 cũng phải bất biến khi apply. API tài chính/HTTP/curl/real bank/provider/storage/notification Donation **NOT TESTED**; 72 acceptance01A vẫn PLANNED. Tiếp theo01C fund/campaign; phần finance/history/schema tiếp theo thuộc01D, cần bank source/reference/release-refund/retention policy riêng.

Git cuối: branch/HEAD vẫn feat/clan-member-onboarding/dc59abeea929bc4a958d7f6337552a738d505c6c; **5 tracked files modified**, Donation/SQL/test/docs mới untracked, staged0, không commit/push. `research/` còn nguyên/untracked/tracked0, không .env/backup/artifact trong index. `git diff --check`, whitespace/conflict-marker/credential-pattern checks PASS. Main Java đổi chỉ Donation và Event dependency classifier; ngoài module chỉ cập nhật hướng dẫn schema/memory, không refactor feature khác. Các thay đổi core01B/tài liệu01A đã có trước lượt migration được giữ lại.

## Lượt core ban đầu (trước quyết định migration)

Các mục dưới ghi kết quả ở thời điểm chỉ có model Java thuần, không phủ nhận JPA/V2 đã bổ sung trong lượt trên.

### Đã triển khai lúc đó

9 file Java mới dưới `module/donation`:

- DTO `CreateDonationRequest`: JsonNode allowlist, integer VND, currency exact, message optional tối đa 255, hai expectedVersion bắt buộc; không nhận actor/status/snapshot của client.
- `DonationValidation`, `DonationException`: exact whole BigDecimal, technical cap từng khoản 999999999999, aggregates không cap; lỗi 400/409 generic không echo giá trị private.
- `DonationAmounts`: immutable declared/confirmed/refunded/reserved/allocated; reserve/complete/release/correct arithmetic, không over-reserve hoặc dùng lại tiền đã allocation; partial/full refund state riêng.
- `DonationTotals`: gross giữ khoản đã full refund, net không trừ reservation, allocation không là receipt mới; không gọi tổng là bank balance.
- `DonationWindow`, `DonationCampaignLifecycle`, `DonationCampaignStatus`, `DonationRefundState`: half-open window, business zone rõ ràng và đủ 16 cặp trạng thái, không reopen/default legacy OPEN.

5 test class Java thuần mới. Không có bean/service/JPA/controller/repository Donation mới hoặc endpoint tài chính. Không thay `Donation.java`/`DonationStatus` đang mapped; không mutate legacy data, tạo bank transaction/consent giả hoặc bypass login.

Các model chỉ tạo candidate/số học; cần service authorize/lock/evidence/request-scoped reservation/history/idempotency trong cùng TX trước khi ghi tài chính. DTO JsonNode chưa được nối raw HTTP reader; duplicate raw JSON field detection còn là gate khi nối API. Không dùng helper arithmetic để khẳng định receipt/refund đã đối soát hoặc hai race transactions đã an toàn.

## Kiểm thử đã chạy

Java 17.0.16, Maven 3.9.9, source lấy bằng `git archive HEAD` + overlay chính xác 14 file Java mới vào checkout TEMP riêng. Không build/clean target IntelliJ hoặc copy `.env`/research. So 534 input source/resources/POM với working copy: 426 byte hashes khớp, 108 chỉ khác CRLF/LF; nội dung khớp sau duy nhất normalization CRLF, không rewrite file.

| Lượt | Số test thực tế | Fail/Error/Skip | Kết quả |
|---|---:|---|---|
| Focused Donation, JVM UTC | 104, 5 suites | 0/0/0 | BUILD SUCCESS |
| DonationWindowTest, JVM Asia/Ho_Chi_Minh | 7, 1 suite | 0/0/0 | BUILD SUCCESS |
| H2 fast clean install, JVM UTC | 1218, 96 suites | 0/0/0 | BUILD SUCCESS, exit 0, 08:12 |

Focused breakdown: `CreateDonationRequestTest` 54, `DonationAmountsTest` 19, `DonationTotalsTest` 7, `DonationWindowTest` 7, `DonationCampaignLifecycleTest` 17. XML focused đầy đủ đã snapshot và đối chiếu totals. Lượt Asia là chạy lại cùng 7 case, không cộng thành 111 test mới.

H2 fast chạy `mvn clean install "-Duser.timezone=UTC"`, halt-on-DDL-error, context cache 8, scheduler off, groups rỗng, excludedGroups=postgres-concurrency, skipTests/maven.test.skip=false. Process-only datasource H2 in-memory riêng/Flyway false/Hibernate update; xóa inherited provider/DB/JVM override env trước test, JWT/pepper test sinh trong RAM, không đọc .env hoặc credential thật. **1218/1218 PASS**, gồm 104 Donation thuần mới + 1114 regression, XML đầy đủ khớp summary Maven, 0 DDL error markers. Không phải full unfiltered H2 hoặc bằng chứng PostgreSQL race; 45 tagged cases loại công khai, không gọi là PASS/skipped. Không cộng focused/Asia vào tổng test duy nhất.

Lượt focused đầu fail **testCompile**, vì `var fields = ObjectNode.setAll(...)` được Java suy luận JsonNode, không có `put`; chưa chạy test. Sửa duy nhất fixture về `ObjectNode` tường minh, giữ assertions rồi rerun 104 PASS. Không sửa logic production để làm xanh test.

Evidence: `%TEMP%\vietlineage-donation01b-20261011-49c0a1`: checkout/source.tar, focused.log (compile fail), focused-final.log, focused-xml, window-asia.log/window-asia-xml, h2-fast.log/h2-fast-xml và checkout/target/surefire-reports. Maven đã kết thúc. Gate đọc log ad hoc ban đầu sai vì giả summary nằm sát BUILD SUCCESS và dùng biến trùng `$Matches` của PowerShell; sửa verifier để so bốn totals XML với dòng aggregate riêng, cuối gate PASS, không rerun/sửa assertion hoặc production code vì lỗi parser báo cáo.

## Không suy từ test model sang nghiệm thu API/DB

| Acceptance 01A được hỗ trợ một phần | Bằng chứng hiện có | Phần chưa nghiệm thu |
|---|---|---|
| DN-A06, DN-D01 | Allowlist/coercion/amount/currency/version unit tests | HTTP status/filter/atomic insert/DB CHECK |
| DN-C05, DN-C07 | Transition/window helper | Owner/version/Event ACL/disable/concurrency |
| DN-C10, DN-R06 | Gross/net/reservation/allocation/refundState arithmetic | DB aggregate/scope/DonationStatus persisted/history |
| DN-R03, DN-R05, DN-R14 | Không over-reserve, nhiều partial operations, correction lower bound | Request binding/unique transfer/TX rollback/race/real bank attestation |

**72 acceptance cases gốc vẫn PLANNED**, không bulk-mark PASS hoặc đổi số specification thành số test. 104 case mới là test Java thuần, không 104 DB integration tests.

## Schema và giới hạn

- V1/config/POM/migrations/ERD/DB hiện tại giữ nguyên; V1 SHA256 `9ED9335A674ED9F684F5F0F6792BE395ED76A745252F51D8A55F86A6B9B0BFD2` khớp trước task.
- Inventory trong plan là đọc source DDL 11 cột Donation; không claim đã query live DB trong phiên. Không tạo V2/V3, maintenance SQL mới, callback hoặc history repair.
- Physical model/named constraints/composite bindings/private owner-proof routes là **đề xuất**, chưa DDL/JPA/API. Bank reference policy từ nguồn ngân hàng và trạng thái release refund vẫn cần review; không tự dùng UUID/random reference thay giao dịch thật.
- PostgreSQL Donation schema/SQL constraints/refund locks/concurrency và full PostgreSQL regression: **NOT TESTED trong 01B hiện tại**.
- Donation HTTP/curl/private storage/bank transfers/notification và onboarding standalone permissions: **NOT TESTED**, không lấy Event/Media/PG lịch sử thay thế.
- Không connect DB người dùng, seed, chuyển/hoàn tiền, gửi SMS/mail/cloud/Goong thật hoặc restart/kill IntelliJ. Model tests không có provider I/O.

## Bàn giao và việc tiếp theo

9 main Java + 5 test Java + 2 docs 01B mới; memory cập nhật bằng kết quả cuối đã chạy. 3 docs 01A và thay đổi memory đã có trước phiên được giữ. Static 14 Java mới package/import/whitespace PASS; hai docs/four local links/BOM/fences PASS, credential-pattern scan 16 file mới không thấy mẫu khớp, git diff --check sạch. Không stage/commit/push, HEAD/branch không đổi; research untracked/0 tracked/0 staged.

Đã hỏi nhóm chính sách migration mới sau V1 đã baseline, không tự coi option được preselect là đồng ý. Trước JPA/01C: cần quyết định migration, bank source/reference identity và release refund state; inventory/backup/restore rehearsal riêng; chỉ DB test mới/owned để kiểm DDL và PG16 bypass-precheck/rollback. Áp DB đang dùng phải có yêu cầu riêng, không nằm trong approval chạy model.

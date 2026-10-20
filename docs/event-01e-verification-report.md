# EVENT-01E - PostgreSQL và standalone HTTP

**Cập nhật 01E.1 (11/10):** người dùng chốt PG16 và DB chưa triển khai. [PG16/test strategy/schema gate](event-01e1-test-strategy-and-schema.md) đã đạt focused 350/350, full 1043/1043, range Asia 16/16, curl 48/48 và H2-fast subset 1012/1012 PASS. H2 FK anomaly không được coi đã sửa; PG16 trở thành gate concurrency bắt buộc. Nội dung bên dưới giữ bằng chứng lịch sử 01E/PG18; deployment baseline vẫn là gate riêng.

**Trạng thái lịch sử tại lượt 01E gốc (10/10): chưa chốt toàn bộ 01E.** PG18.1 và curl PASS; full H2 cuối 1043/1043 PASS nhưng các lượt trước và JDBC thuần đã tái hiện FK orphan. Kết quả race không ổn định chưa được giải quyết; không đổi assertion/skip test để tạo PASS. PG16/PG17 chưa chạy trong lượt này; xem cập nhật PG16 riêng của 01E.1 phía trên.

Ngày: 10/10/2026. Branch: `feat/clan-member-onboarding`, HEAD `985bb692b8fd275086d4c7160f1f2c0c524c414d`.
Contract: [01A](event-01a-business-api-contract.md); nền H2: [01D](event-01d-implementation-report.md).

## Môi trường thực tế

- Docker CLI không kết nối được `dockerDesktopLinuxEngine`; không có listener 8080/15433/15434/15435 khi bắt đầu. Không dùng kết quả container/IntelliJ từ phiên cũ.
- PostgreSQL **18.1 native**, Java Corretto **17.0.16**, Maven **3.9.9**. **PG16/PG17 NOT TESTED trong 01E**; không gọi PG18 là PG16.
- Tạo cluster hoàn toàn mới bằng `initdb`, chạy `pg_ctl` chỉ trên **127.0.0.1:15436**. Thư mục TEMP: `C:\Users\ngocp\AppData\Local\Temp\vietlineage-event01e_mv2fn9qy`.
- Hai DB mới: `genealogy_event01b_event01e_mv2fn9qy` cho focused/range/curl; `genealogy_event01b_event01e_mv2fn9qy_full` cho full suite. User chỉ trong cluster test: `vl_event_test`. Trust chỉ ở cluster loopback chứa dữ liệu giả này, không phải khuyến nghị cấu hình production.
- Không kết nối localhost:5432/vietlineage, không đọc credential DB người dùng, không sửa `.env`, V1, config, pom hoặc Flyway history. JWT_SECRET/OTP_PEPPER ngẫu nhiên trong tiến trình, credential provider rỗng.
- Hai DB rỗng được chuẩn bị bằng opt-in `EventPostgresUpgradeVerification`: Flyway V1 nguyên bản, fixture legacy giả, script rehearsal có guard `genealogy_event01b_*`. Mỗi lượt **1/1 PASS**, tổng hai lượt; script/history giữ nguyên. Không áp rehearsal lên DB đang dùng và không nới guard.
- Spring chạy profile **postgres**, Flyway **true**, Hibernate **validate**, halt-on-DDL-error. Backend HTTP kiểm JDBC URL hiệu lực qua connection metadata và product PostgreSQL; không lấy health 200 thay bằng chứng DB.

## Lỗi PostgreSQL tái hiện và sửa

Focused đầu: **350 tests, 349 PASS / 1 FAIL**, 0 error/skip. Case `EventConcurrencyIntegrationTest.lifecycleRacesHaveOneWinnerAndAValidCommittedState` với thứ tự delete rồi publish nhận **409 thay vì 404**.

Root cause được đối chiếu trong `EventRepository.findOneByIdAndClanId()` và đường gọi `EventServiceImpl.mutation()`: finder entity `@Lock(PESSIMISTIC_WRITE)` dùng Hibernate follow-on locking trên PostgreSQL. Log race có `HHH000444`; entity có thể được đọc trước lần SELECT khóa riêng. Khi transaction delete thắng, contender gặp optimistic conflict từ việc khóa row đã mất thay vì nhìn thấy record không còn tồn tại. H2 trước đó không tái hiện khác biệt này.

Sửa đúng finder: native scalar `SELECT id FROM events WHERE id=:id AND clan_id=:clanId FOR UPDATE`, chỉ khi khóa trả ID mới gọi finder entity. Không đọc Event trước khóa, không đổi authorization/lifecycle/DTO, không đổi thứ tự tree ID tăng dần -> Event -> Location. Không sửa module khác.

Một thử nghiệm ép query hint `followOnLocking=false` không đạt, sinh InvalidDataAccessApiUsageException; đã bỏ hoàn toàn hint và dừng riêng fork Surefire do phiên này tạo. Không lấy lượt bị dừng làm kết quả test PASS. Giải pháp cuối dùng scalar lock, không giữ query hint.

Focused source cuối **350/350 PASS**, Event subset **277/277**. Concurrency **31/31**, gồm **26 race thật** giữa connection/transaction độc lập, bốn fault injection, một HTTP bypass-precheck FK thật. Bao gồm hai PATCH/version, lifecycle, cross-tree locks, merge/hold/Location và dependency insert/delete. Không gọi 31 case là 31 race; không thay DB race bằng mock status.

## Constraint DB đã kiểm

Query `information_schema.columns`, `pg_constraint` và `flyway_schema_history` trên DB thực tế:

| Thành phần | Kết quả |
|---|---|
| event_type | varchar(32), NOT NULL, default OTHER |
| status | varchar(32), NOT NULL, default DRAFT |
| version | bigint, NOT NULL, default 0 |
| ck_events_type/status/version/published_time | Đủ bốn, convalidated=true |
| events.location_id | FK `fk7a9tiyl3gaugxrtjc2m97awui`, validated |
| donations.event_id | FK `fkfmuc0iur9gdu3nnlxjmslbito`, validated |
| notification_rules.event_id | FK `fkelftp4x6uecyry3nbjg8wv3rn`, validated |
| event_media.event_id | FK `fkh1op3uneorrw24lyv4eya6mg3`, validated |
| Flyway history | Một SQL V1 thành công; validate không repair/baseline lại |

Upgrade verification thử invalid type/status/version/NULL/chronology bằng INSERT trực tiếp và đối chiếu SQLSTATE/check thực. Event/Location tests thử DELETE native hoặc bypass riêng Java precheck, assert đúng FK/rollback; concurrency kiểm dependency không cascade mất ledger/media. Các case fault injection được báo riêng, không gọi là bằng chứng SQL constraint thật.

## Kết quả Maven

| Môi trường / lượt | Tests | Fail/Error/Skip | BUILD |
|---|---:|---|---|
| PG18.1 upgrade focused DB | 1 | 0/0/0 | SUCCESS |
| PG18.1 focused UTC | 350 | 0/0/0 | SUCCESS |
| PG18.1 range Asia/Ho_Chi_Minh | 16 | 0/0/0 | SUCCESS |
| PG18.1 upgrade full DB | 1 | 0/0/0 | SUCCESS |
| PG18.1 full clean install UTC | 1043 | 0/0/0 | SUCCESS |
| PG18.1 concurrency sau diagnostic assertions | 31 | 0/0/0 | SUCCESS |
| H2 full lượt đầu sau sửa scalar lock | 1043 | 1/0/0 | FAILURE |
| H2 focused dependency diagnostic | 3 | 1/0/0 | FAILURE |
| H2 bare-JDBC FK diagnostic (opt-in) | 1 | 1/0/0 | FAILURE, tái hiện lỗi |
| H2 full clean install UTC, source cuối | 1043 | 0/0/0 | SUCCESS |

Full PG18.1: **85 suites**, Maven exit 0, **07:04 min**, Surefire XML xác nhận 1043/1043 và **0 DDL/schema error marker**. XML được giữ riêng ở TEMP trước khi chạy H2 clean. Sau chỉnh diagnostic assertions trong test, concurrency chạy lại **31/31 PASS**, exit 0/BUILD SUCCESS, 01:28 min; production source không thay đổi giữa các lượt này.

Focused dùng `mvn test` không clean: snapshot có XML của suite không được chọn từ lượt cũ. Chỉ tính **18 suite đúng -Dtest selector**, tổng **350/350**, khớp summary log của lượt focused cuối (03:32 min); không cộng toàn bộ file XML còn lại trong folder thành số tests executed của lượt đó.

Full H2 cuối: **1043/1043 PASS**, **85 suites**, 0 fail/error/skip, Maven exit 0, **BUILD SUCCESS**, **07:06 min**, 0 DDL/schema error marker. Surefire XML được giữ riêng ở TEMP. Đây là kết quả một lượt full suite, không phủ nhận những race failure và FK orphan đã tái hiện. Diagnostic JDBC opt-in không nằm trong default `*Test` selection; lượt chạy riêng của nó vẫn là 1 FAIL, không được gộp thành PASS từ clean build.

UTC range **16/16** nằm trong focused; lượt riêng Asia/Ho_Chi_Minh **16/16**, log runtime +07:00. Nhóm focused/full có cả unit/serialization và integration; không gọi toàn bộ test count là số DB tests. DataJpaTest đều Replace.NONE, không tự thay PostgreSQL bằng H2.

```powershell
mvn test "-Dtest=EventPostgresUpgradeVerification" "-Duser.timezone=UTC"
mvn test "-Dtest=Event*Test,Location*Test,MemberLifecycleIntegrationTest,MemberPrivacyIntegrationTest,Auth01UserPrivacyIntegrationTest,AuthSecurityIntegrationTest" "-Duser.timezone=UTC" "-Dspring.jpa.properties.hibernate.hbm2ddl.halt_on_error=true"
mvn test "-Dtest=EventRangeIntegrationTest" "-Duser.timezone=Asia/Ho_Chi_Minh" "-Dspring.jpa.properties.hibernate.hbm2ddl.halt_on_error=true"
mvn clean install "-Duser.timezone=UTC" "-Dspring.jpa.properties.hibernate.hbm2ddl.halt_on_error=true"
```

Postgres các lượt dùng process-only DB_URL/DB_USER/DB_PASS và datasource PostgreSQL/driver đúng test DB, profile postgres/Flyway true/validate. Full H2 dùng process-only profile default, H2 mem MODE=PostgreSQL, Flyway false/update theo H2. Không sửa config file và không coi H2 MODE là PostgreSQL thật.

## Rủi ro FK concurrency H2 chưa giải quyết

Full H2 đầu: **1042 PASS / 1 FAIL**, 0 error/skip, 06:47 min. Case media dependency concurrent insert/delete không nhận FK rejection như kỳ vọng. Thêm kiểm trạng thái DB trước assertion exception và thông tin exception type/SQLSTATE, không raw message/SQL/PII; chạy riêng ba dependency variants thì **2 PASS / 1 FAIL**, phát hiện Event đã mất nhưng còn NotificationRule tham chiếu. Không nới assertion cho phép orphan.

Opt-in `EventH2ForeignKeyRaceVerification`: JDBC thuần, database H2 in-memory hoàn toàn mới, FK kiểm tồn tại, ba connection riêng; một transaction giữ SELECT FOR UPDATE của parent, hai transaction delete/insert khởi động bằng barrier, commit/rollback độc lập rồi đọc trạng thái bằng connection khác. Hai bảng diag_parent/diag_child chỉ trong DB H2 mới này, không thêm entity/migration/schema VietLineage. Không Spring/ORM/MockMvc/provider, không sleep hoặc transaction bao test. Một JUnit test tối đa 200 lần tranh chấp, không tính thành 200 tests.

**Đã tái hiện H2 2.2.224 (2023-09-17): deleteState=COMMITTED, insertState=COMMITTED, parentCount=0, childCount=1.** Đây là bằng chứng lỗi referential integrity dưới concurrent delete/insert ở engine đang dùng, không chỉ exception mapping hoặc mock fixture. Diagnostic trả **1 FAIL/BUILD FAILURE** đúng assertion nghiêm, không gọi nó là test PASS.

Tham khảo quy định row locking/nhiều connection: [tài liệu chính thức H2](https://h2database.com/html/features.html). Kết luận lỗi ở đây dựa trên reproduction local; chưa xác minh upstream issue hay phiên bản H2 thay thế đã sửa. Không nâng pom/dependency, đổi schema hoặc thêm lock đặc thù H2 vào production trong phạm vi 01E. Cần quyết định follow-up cho H2/test strategy; kết quả 01D H2 PASS là lịch sử, không thay regression 01E vừa fail. PostgreSQL được kiểm lại riêng sau khi bổ sung diagnostic assertions.

Đối chiếu thêm ứng viên [H2 2.5.252 từ release chính thức](https://github.com/h2database/h2database/releases/tag/version-2.5.252): tải artifact qua Maven dependency:get, bỏ jar H2 cũ khỏi classpath của **JVM JShell riêng** rồi invoke đúng reproduction JDBC. Runtime metadata xác nhận **2.5.252 (2026-09-23)** và cũng có **parentCount=0, childCount=1, deleteState=COMMITTED, insertState=COMMITTED**. Đây là thí nghiệm diagnostic, không JUnit test count hoặc full acceptance cho H2 mới; Maven download SUCCESS không được gọi là tests PASS. Project vẫn dùng 2.2.224 từ pom hiện có, không đổi dependency/config. Chưa có căn cứ đề xuất blind upgrade để sửa lỗi này.

```powershell
mvn test "-Dtest=EventConcurrencyIntegrationTest#dependencyInsertedDuringDeleteCannotDisappearThroughCascade" "-Duser.timezone=UTC"
mvn test "-Dtest=EventH2ForeignKeyRaceVerification" "-Duser.timezone=UTC"
```

## Standalone curl thực tế

Runner: `src/test/java/com/company/project/module/event/EventHttpE2EVerification.java`, một **Java process riêng** chạy SpringApplication/Tomcat loopback port tự cấp. Không JUnit/MockMvc, không backend IntelliJ, không thêm endpoint test vào API. Được gọi opt-in bằng `java -cp target/test-classes;target/classes;<test dependencies> ...EventHttpE2EVerification` sau test-compile; EVENT_HTTP_E2E=true và DB_URL phải đúng guard loopback/port/tên DB test.

Provider được thay bằng primary mock trong TestConfiguration chỉ ở test classpath: MailService, TwilioVerifyClient, GoongMapsService, StorageService, EvidenceFileStorage. Kết thúc assert mail chỉ ba lần capture activation OTP, bốn port khác không có interaction. **Không SMS/email/Goong/cloud storage thật.** Server test tự đóng sau runner.

- OWNER, MEMBER, OUTSIDER: mỗi tài khoản register HTTP 201, nhận OTP qua mail mock trong RAM, verify-email HTTP 200, login HTTP 200, `/me` xác nhận đúng principal; ba ID khác nhau. Không UPDATE emailVerified/passwordHash trực tiếp hoặc ký JWT fixture.
- Curl thật với `-sS -o response.json -w "%{http_code}"`, body file UTF-8 không BOM và `--data-binary @file`. Authorization đưa qua curl config stdin, không command line/token file. Response login cần file tạm theo curl -o; đọc/parse ngay rồi xóa, accessToken được giữ RAM và không ghi báo cáo/log.
- Mỗi case assert HTTP status thật, envelope/JSON data hoặc 204 rỗng, cache no-store; case lỗi assert không data/marker/PII, list kiểm content/count/IDs, lifecycle và integration đối chiếu DB sau commit.
- **48/48 PASS, 0 FAIL, 0 BLOCKED; 77 HTTP requests** gồm prerequisite/setup/integration calls. Đây là 48 case EV-HTTP mới, **không đồng nhất với 48 specification EV-A/V/R/L/Q/C/G của 01A**, không bulk-mark ma trận specification PASS.
- Lượt đầu login ba account đều 200 nhưng setup clan thiếu `code` gặp NOT NULL clans.code/500. Đã sửa fixture gửi code hợp lệ, không sửa Clan API. Các lần chạy trước test-compile hoàn tất gặp ClassNotFoundException được chạy lại; không tính chúng vào kết quả cuối.

| TC | Nội dung | Expected | Actual | Data | Kết quả |
|---|---|---:|---:|---|---|
| 01 | No JWT | 401 | 401 | PASS | PASS |
| 02 | Invalid JWT | 401 | 401 | PASS | PASS |
| 03 | Create undated draft | 201 | 201 | PASS | PASS |
| 04 | Member draft detail | 404 | 404 | PASS | PASS |
| 05 | Member draft list/count | 200 | 200 | PASS | PASS |
| 06 | Outsider list | 404 | 404 | PASS | PASS |
| 07 | Outsider detail | 404 | 404 | PASS | PASS |
| 08 | Member create denied | 403 | 403 | PASS | PASS |
| 09 | Member PATCH denied | 403 | 403 | PASS | PASS |
| 10 | Member publish denied | 403 | 403 | PASS | PASS |
| 11 | Member cancel denied | 403 | 403 | PASS | PASS |
| 12 | Member delete denied | 403 | 403 | PASS | PASS |
| 13 | Outsider create denied | 403 | 403 | PASS | PASS |
| 14 | Outsider PATCH denied | 403 | 403 | PASS | PASS |
| 15 | Outsider publish denied | 403 | 403 | PASS | PASS |
| 16 | Outsider cancel denied | 403 | 403 | PASS | PASS |
| 17 | Outsider delete denied | 403 | 403 | PASS | PASS |
| 18 | Publish without time | 400 | 400 | PASS | PASS |
| 19 | PATCH civil time | 200 | 200 | PASS | PASS |
| 20 | Stale PATCH | 409 | 409 | PASS | PASS |
| 21 | Atomic invalid PATCH | 400 | 400 | PASS | PASS |
| 22 | Publish | 200 | 200 | PASS | PASS |
| 23 | Member published detail | 200 | 200 | PASS | PASS |
| 24 | Member page/count | 200 | 200 | PASS | PASS |
| 25 | Inclusive range from | 200 | 200 | PASS | PASS |
| 26 | Exclusive range to | 200 | 200 | PASS | PASS |
| 27 | Repeat publish | 409 | 409 | PASS | PASS |
| 28 | Cancel | 200 | 200 | PASS | PASS |
| 29 | Member cancelled detail | 200 | 200 | PASS | PASS |
| 30 | Delete cancelled | 409 | 409 | PASS | PASS |
| 31 | Create references | 201 | 201 | PASS | PASS |
| 32 | Location in use | 409 | 409 | PASS | PASS |
| 33 | Cross-clan reference | 400 | 400 | PASS | PASS |
| 34 | Publish private reference | 409 | 409 | PASS | PASS |
| 35 | Publish shareable reference | 200 | 200 | PASS | PASS |
| 36 | Location privacy detail | 404 | 404 | PASS | PASS |
| 37 | Location privacy count | 200 | 200 | PASS | PASS |
| 38 | Owner private reference | 200 | 200 | PASS | PASS |
| 39 | Real merge canonical reference | 200 | 200 | PASS | PASS |
| 40 | Stale PATCH after merge | 409 | 409 | PASS | PASS |
| 41 | Reattach merged source | 400 | 400 | PASS | PASS |
| 42 | Privacy owner hidden | 404 | 404 | PASS | PASS |
| 43 | Privacy member hidden | 404 | 404 | PASS | PASS |
| 44 | Privacy count | 200 | 200 | PASS | PASS |
| 45 | Detach cannot bypass hold | 409 | 409 | PASS | PASS |
| 46 | Stale restore cannot bypass erasure | 409 | 409 | PASS | PASS |
| 47 | Create deletable draft | 201 | 201 | PASS | PASS |
| 48 | Delete empty draft | 204 | 204 | PASS | PASS |

## Files và giới hạn

Production: chỉ `module/event/repository/EventRepository.java` bổ sung scalar lock trước hydration. Test: runner standalone mới, diagnostic assertions trong EventConcurrencyIntegrationTest và opt-in EventH2ForeignKeyRaceVerification. Tài liệu: báo cáo này và memory/contract/acceptance cập nhật kết quả cuối. Giữ toàn bộ thay đổi 01A-D đã có.

PG16/PG17, backend IntelliJ/production artifact HTTP, cloud provider thật, throughput/multi-instance benchmark và migration triển khai trên bản sao DB đang dùng: **NOT TESTED** trong phiên này. Flyway hiện cảnh báo PG18 mới hơn phạm vi phiên bản được thư viện chính thức thử; không nâng dependency hoặc coi warning đã giải quyết. PG18 PASS không thay verification PG16 khi môi trường đó là yêu cầu triển khai.

Backend HTTP riêng đã tự đóng; cluster PostgreSQL do phiên này tạo được dừng sau full PG, chỉ mở lại để recheck race với diagnostic assertions mới rồi đã dừng lần cuối. Data/diagnostic evidence giả giữ trong TEMP, không xóa/reset cluster cũ hoặc DB người dùng. Không restart/kill IntelliJ; listener cuối được kiểm khi bàn giao.

Kiểm cuối: không có listener 8080/15436; `pg_ctl status` của cluster mới báo không có server đang chạy. Không có Maven/test process cần chờ nữa.

Git cuối: branch `feat/clan-member-onboarding`, HEAD `985bb692b8fd275086d4c7160f1f2c0c524c414d` không đổi; working tree vẫn dirty do các thay đổi 01A-E, staged 0. `git diff --check` sạch; `research/` vẫn untracked, không có file research tracked. Không commit/push/stage. Không thay V1/config/pom/ERD hoặc làm task Clan trong phiên này.

Các file trực tiếp sửa/tạo trong 01E:

- `src/main/java/com/company/project/module/event/repository/EventRepository.java`
- `src/test/java/com/company/project/module/event/EventHttpE2EVerification.java`
- `src/test/java/com/company/project/module/event/EventH2ForeignKeyRaceVerification.java`
- `src/test/java/com/company/project/module/event/controller/EventConcurrencyIntegrationTest.java`
- `docs/event-01e-verification-report.md`
- `docs/event-01a-business-api-contract.md`
- `docs/event-01a-acceptance-tests.md`
- `docs/event-schema/README.md`
- `memory.md`

**Bàn giao:** PostgreSQL 18.1/HTTP đã kiểm chứng trên DB mới có schema rehearsal, nhưng chưa đóng toàn bộ 01E. Cần quyết định phạm vi hỗ trợ H2 và chiến lược test concurrency dựa trên reproduction FK, đồng thời chạy đúng PostgreSQL phiên bản triển khai và phê duyệt đường schema theo applied history. Không tự bỏ test/đổi dependency/schema; chưa bắt đầu lịch âm/reminder hoặc FE.

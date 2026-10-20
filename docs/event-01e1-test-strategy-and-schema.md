# EVENT-01E.1 - PostgreSQL 16, test strategy và gate schema

Cập nhật 11/10/2026; logs verification thực thi 10/10/2026. Kế tiếp [01E](event-01e-verification-report.md).

**Verification gate PG16/H2-fast/HTTP PASS.** Không phải xác nhận H2 FK anomaly đã được sửa hoặc baseline hiện tại đã deployable trên DB rỗng.

## Phạm vi đã được chốt với người dùng

- Đích triển khai là PostgreSQL 16; nhóm xác nhận chưa triển khai database.
- PostgreSQL thật là môi trường nghiệm thu FK, khóa, transaction và concurrency. H2 chỉ là kiểm thử nhanh, không là bằng chứng tương thích PostgreSQL.
- Không sửa business logic, quyền, DTO, endpoint, POM, config hoặc V1 trong 01E.1. Không áp SQL vào DB đang dùng, không restart IntelliJ, không gọi provider thật hoặc commit/push.
- Giữ bằng chứng FK orphan của H2 2.2.224 và thí nghiệm riêng 2.5.252. Không coi việc đổi test strategy là đã sửa engine H2.

## Selection test công khai

`EventConcurrencyIntegrationTest` có tag JUnit `postgres-concurrency`. Tag không thay đổi assertion hoặc tự skip theo vendor; lệnh Maven mặc định vẫn chạy suite này. Không dùng `@Disabled`, assumption hoặc retry tới khi xanh.

| Lượt | Selection | Giá trị nghiệm thu |
|---|---|---|
| H2 fast regression | clean install, excludedGroups=postgres-concurrency | Regression nhanh; không gồm 31 case Event concurrency hiện tại |
| PostgreSQL 16 focused | Event/Location/merge/privacy/AUTH, không exclude tag | ACL, lịch, reference và concurrency thật |
| PostgreSQL 16 range Asia/Ho_Chi_Minh | EventRangeIntegrationTest | Đối chiếu timezone với UTC |
| PostgreSQL 16 full | clean install, không groups/excludedGroups/test selector | Toàn bộ default suite, bao gồm Event concurrency |
| Standalone HTTP | Java process riêng + curl.exe, provider mock | HTTP status và dữ liệu thật, không thay bằng MockMvc |

**H2 fast PASS một mình không đủ nghiệm thu.** Script gate chỉ PASS khi các lượt PostgreSQL/full/HTTP cũng PASS. Nó đọc Surefire XML sau clean, từ chối zero tests/failure/error/skipped hoặc thiếu Event concurrency trên PG focused/full. Counts thực tế được ghi sau khi chạy; số case ở selection không phải kết quả đã thực thi.

H2 diagnostic `EventH2ForeignKeyRaceVerification` vẫn là opt-in; không đổi tên/logic/assertion của reproduction. Plain `mvn clean install` trên H2 không có excludedGroups vẫn có thể gặp race failure đã ghi ở 01E; không tuyên bố default H2 ổn định từ kết quả subset.

Tag filtering dùng chức năng [groups/excludedGroups chính thức của Maven Surefire 3.1.2](https://maven.apache.org/surefire-archives/surefire-3.1.2/maven-surefire-plugin/examples/junit-platform.html). Không thêm Maven profile hoặc nâng H2/Surefire dependency.

## Runner có thể chạy lại

`scripts/Verify-Event01E.ps1` yêu cầu PgBin của PostgreSQL 16 và JavaHome. Script không tải/cài phần mềm hoặc đọc `.env`.

```powershell
& .\scripts\Verify-Event01E.ps1 `
    -PgBin '<thu-muc-binary-PG16>\bin' `
    -JavaHome '<thu-muc-JDK17>' `
    -Maven '<duong-dan-mvn.cmd>'
```

- OutputRoot phải mới và nằm trong TEMP; initdb tạo cluster hoàn toàn mới. Nếu port 15436 có server đang listen, dừng trước khi làm việc; không dừng server đó.
- Binaries và `SHOW server_version_num` phải là major 16. Cluster chỉ bind 127.0.0.1:15436; trust dành riêng cho dữ liệu giả ở cluster tạm này, không là policy bảo mật triển khai.
- Chỉ tạo các DB `genealogy_event01b_event01e_<uuid>` cùng hậu tố full/restore trong cluster vừa tạo; không nhận DB_URL của người dùng hoặc kết nối localhost:5432/vietlineage.
- Provider credentials được gỡ khỏi môi trường tiến trình; JWT/OTP/DB nonce sinh trong RAM. Mocks thật trong các test/HTTP runner; không in token, password, OTP hoặc PII. Không sửa trực tiếp emailVerified/passwordHash để tạo login PASS.
- Mỗi DB dùng V1 nguyên bản + rehearsal opt-in có guard, rồi postgres/Flyway true/Hibernate validate. Không gọi rehearsal là migration production.
- Backup custom-format từ fixture giả được restore transaction vào DB mới khác; so sánh counts/checks/history. Không backup dữ liệu người dùng.
- Hai lượt clean install tách môi trường. Reports/XML/logs lưu ngoài repo; cuối script dừng đúng cluster của nó và khôi phục environment, giữ evidence giả trong TEMP.
- Script không sửa protected POM/application/V1; hash được đối chiếu khi bàn giao. Không stage hoặc commit research/.

Binary sử dụng được chọn từ [trang Windows chính thức PostgreSQL](https://www.postgresql.org/download/windows/) dẫn tới [EDB binaries](https://www.enterprisedb.com/download-postgresql-binaries), không từ mirror không xác minh. Phiên bản runtime và kết quả cụ thể ghi ở phần bàn giao sau khi chạy.

## Quyết định đường schema cho DB mới PG16

**Đã chốt đối tượng:** DB mới, chưa triển khai, PostgreSQL 16. **Chưa phát hành baseline deployable trong task này.**

V1 trong repo đã có lịch sử apply trên DB test/local ở các task trước, nhưng chưa có event_type/status/version và bốn checks. Vì vậy source Event mới không được coi là sẵn sàng khởi động trên DB rỗng chỉ bằng V1 hiện tại. DDL rehearsal có guard chỉ phục vụ DB test, không được copy sang DB vận hành hoặc nới guard.

Trước triển khai lần đầu cần task chuẩn hóa baseline cuối, với các gate:

1. Chủ dự án duyệt phương án **một V1 cuối của giai đoạn base cho DB triển khai mới**, bao gồm metadata Event. Task riêng phải giải quyết rõ lịch sử V1 test/local cũ, không ghi đè history/repair checksum hoặc áp V1 mới lên database đã apply phiên bản cũ.
2. Sinh/đối chiếu baseline trên PG16 rỗng riêng: mọi model hiện tại, columns/defaults/checks/FKs và constraints gia phả đều đủ. Không cộng dồn V2/V3 tùy tiện trong giai đoạn base hoặc dùng ddl-auto update.
3. Chạy **Flyway V1 -> Hibernate validate -> full suite -> curl** trên DB mới **không có DDL rehearsal hoặc thao tác sửa schema ngoài migration**. Đây mới là gate cold-start/deployment cho baseline.
4. Backup/restore bằng công cụ PG16, đối chiếu data/constraints/history; ghi checksum và phiên bản artifact. Nếu thực tế xuất hiện DB đã có history, dừng nhánh DB-mới và lập kế hoạch tương thích trên bản sao riêng.
5. Sau khi baseline cuối đã deploy, migration applied là bất biến; mọi thay đổi sau đó cần migration mới được duyệt và rehearsal backup/restore, không sửa V1.

Task 01E.1 chỉ chốt **đường đi và gate**, không tự coi câu trả lời "chưa triển khai DB" là quyền sửa migration đã apply trên local/test. Chưa áp, baseline, repair, reset hoặc nâng DB đang dùng.

## Kết quả thực thi

Runtime thực tế là **PostgreSQL 16.15**, binary ZIP EDB Windows x64 16.15-5. Archive tải qua `https://sbp.enterprisedb.com/getfile.jsp?fileid=1260623`, redirect tới `https://get.enterprisedb.com/postgresql/postgresql-16.15-5-windows-x64-binaries.zip`; SHA-256 local `43BB45F173A6F08CF1D29A97A6D8DEB119E8E8093A24C00D2D1001A0CCAA8281`. Hash này là fingerprint local, không gọi là chữ ký hoặc checksum độc lập của nhà phát hành. Không cài service hoặc thay PATH/PostgreSQL 18 đang có.

Evidence nằm ngoài repo: `C:\Users\ngocp\AppData\Local\Temp\vietlineage-event01e1_mv2i3p1h\verification-final-gate`.
DB focused: `genealogy_event01b_event01e_b2d3df9c57b6486390e204f82cd848ce`; full/restore có hậu tố tương ứng, đều trong cluster mới này.

| Lượt | Tests | Fail/Error/Skip | BUILD |
|---|---:|---|---|
| PG16 upgrade focused | 1 | 0/0/0 | SUCCESS |
| PG16 focused UTC | 350 | 0/0/0 | SUCCESS |
| PG16 range Asia/Ho_Chi_Minh | 16 | 0/0/0 | SUCCESS |
| H2 fast clean install | 1012 | 0/0/0 | SUCCESS |
| PG16 upgrade full | 1 | 0/0/0 | SUCCESS |
| PG16 full clean install UTC | 1043 | 0/0/0 | SUCCESS |

Focused có **18 suite**, đủ **31 case EventConcurrencyIntegrationTest**, 0 skipped, 05:46 min; XML khớp summary Maven. Upgrade 01:52 min. Native metadata được query thật: bốn ck_events_* và FK Event/Location/donation/rule/media đều validated; PostgreSQL JDBC Driver được quan sát qua pg_stat_activity trên đúng DB focused.

Range Asia **16/16**, 02:10 min, JVM runtime log +07:00; UTC range có đủ 16 case trong focused. HTTP runtime metadata xác nhận PostgreSQL **16.15** và đúng JDBC; OWNER/MEMBER/OUTSIDER đều login **HTTP 200**, ID khác nhau qua register/verify-email thực tế với mail mock. Curl **48/48 PASS, 0 FAIL, 0 BLOCKED, 77 requests**, cùng runner/case assertions của 01E; không gọi 48 case này là 48 hàng specification 01A. HTTP backend test process riêng đã đóng sau runner, không thay IntelliJ/production artifact E2E.

H2 fast **1012/1012 PASS**, **84 suites**, 0 fail/error/skipped, BUILD SUCCESS, **07:05 min**; Surefire XML không có EventConcurrencyIntegrationTest. **31 case bị loại bằng selection công khai**, không bị chuyển thành 31 PASS hoặc 31 skipped. Đây không phải full H2 1043 và không khẳng định đã sửa FK anomaly. Môi trường H2 mem độc lập, không dùng PostgreSQL compatibility mode làm bằng chứng PG16.

Full PG16 **1043/1043 PASS**, **85 suites**, đủ **31 case Event concurrency** (26 race thật, bốn fault injection, một FK bypass-precheck), 0 fail/error/skipped, Maven exit 0, **BUILD SUCCESS**, **05:45 min**. Không test selector/tag exclusion ở lượt này. Upgrade full **1/1 PASS**, 01:18 min. Focused, range, H2 fast và PG full đều có **0 DDL/schema error marker**; counts XML và results.json khớp summary log. Không cộng các lượt lặp thành số test duy nhất hoặc gọi toàn bộ 1043 là DB tests.

Backup fixture giả dạng custom **201465 bytes**, restore transaction vào DB mới khác, counts `events,donations,notification_rules,event_media,successful_history,validated_event_checks` khớp **6,1,1,1,1,4**. Đây là counts/checks/history và khả năng restore artifact giả, không xác minh backup/retention dữ liệu vận hành thật.

Ba preflight negative checks PASS: từ chối PG18, output đã có và port bận; không có thay đổi lên DB đang dùng. Lượt chuẩn bị đầu gặp unset environment thành chuỗi rỗng (PGPORT) và chờ process tree của pg_ctl; đã sửa harness bằng Env provider removal và chờ riêng PID pg_ctl. Các cluster chuẩn bị do phiên tạo đã dừng; không có test result Event nào từ những lượt đó và không thay business logic để xử lý lỗi harness.

Gate script hoàn tất với exit 0. Shutdown log xác nhận cluster PG16 mới đã dừng; pg_ctl status không có server, **0 listener 15436**, **0 owned Java/PostgreSQL/test process còn chạy**. Không dừng/restart IntelliJ hoặc cluster người dùng. Evidence/backup đều là fixture giả và giữ ở TEMP, không đưa vào repo.

Git cuối: branch `feat/clan-member-onboarding`, HEAD `985bb692b8fd275086d4c7160f1f2c0c524c414d` không đổi, working tree vẫn dirty với các thay đổi 01A-E đã có; staged 0, git diff --check sạch. Không sửa production Java trong 01E.1; protected POM/application/V1 không đổi. research/ vẫn untracked, không bị sửa/xóa/commit.

Files trực tiếp của 01E.1: tag trong `src/test/java/com/company/project/module/event/controller/EventConcurrencyIntegrationTest.java`, runner `scripts/Verify-Event01E.ps1`, báo cáo này, `memory.md`, và cập nhật liên kết/trạng thái trong báo cáo 01E/contract/acceptance/docs/event-schema/README.md. Không tạo endpoint, permission, migration hoặc dependency mới.

**Còn lại:** H2 FK anomaly vẫn tồn tại theo bằng chứng 01E; chưa chạy lại diagnostic hoặc full H2 không filter trong 01E.1. PG17, provider thật, IntelliJ/production artifact HTTP, benchmark/multi-instance và baseline cold-start không rehearsal **NOT TESTED**. Flyway warning phạm vi PG16 vẫn giữ nguyên, không nâng dependency. Test strategy PG16 có thể nghiệm thu cho schema đã chuẩn bị; trước deploy DB mới phải chuẩn hóa baseline theo gate ở trên bằng task riêng được duyệt. Chưa bắt đầu lịch âm/reminder/FE hoặc áp schema thật.

# EVENT-01B - Model, mapper và kế hoạch schema Event

Ngày: 10/10/2026. Contract: [EVENT-01A](event-01a-business-api-contract.md).

## Chính sách đã đối chiếu lại với memory

- memory và `docs/genealogy-schema/README.md` đã ghi giai đoạn base một V1 chưa deploy; không cần hỏi lại quyết định này. Lịch sử cũng ghi V1 đã apply trên DB test/local, không được coi tất cả DB là rỗng.
- **Giữ nguyên file/hash V1, không thêm V2/V3 hoặc sửa Flyway history/checksum.** Config postgres vẫn Flyway bật, baseline-on-migrate=false, ddl-auto=validate. Không đổi schema của DB người dùng hoặc restart/kill backend IntelliJ.
- Java entity đã có type/status/@Version và EventMapper. `docs/event-schema/upgrade-event-metadata.sql` là DDL rehearsal được chạy riêng trên DB test mới, không được Flyway tự discover và không phải migration production được phê duyệt.
- **V1 hiện tại một mình chưa tạo metadata Event mới.** PostgreSQL chưa có ba cột sẽ fail Hibernate validate với source mới; không che lỗi bằng update/repair. Chỉ kết nối source này vào DB đã qua đường schema được verify. DB đã apply V1 cần migration triển khai riêng được duyệt; không dùng script test để tự thay lịch sử.
- Docker CLI vẫn không kết nối được pipe dockerDesktopLinuxEngine; cổng 15433/15434 không có listener lúc kiểm tra. Tìm thêm thấy PostgreSQL 18.1 tại Program Files, dù psql/pg_ctl không ở PATH. PG18 rehearsal là kết quả bổ sung, không thay PG16/17.

## Java đã triển khai

- EventType/EventStatus và DTO create/update/version/detail/summary ở module/event. Response chỉ có scalar contract fields, không serialize User/FamilyMember/Location hoặc collection phụ thuộc.
- Dùng `CreateEventRequest.fromJson`, `UpdateEventRequest.fromJson` và `EventVersionRequest.fromJson` khi nối controller/service ở 01C; không thay bằng binding DTO trực tiếp rồi giả định đã có strict allowlist/coercion checks. Các parser kiểm object/field/type/range và không giữ JsonNode mutable trong request.
- Update giữ cờ fieldProvided riêng để omission giữ giá trị và null xóa optional field. expectedVersion bắt buộc, integer trong miền long không âm; đây mới là validation đầu vào, chưa so phiên bản persistent.
- EventCandidateFactory merge trên EventValues bất biến rồi validate toàn candidate trước khi cập nhật managed entity. Không thực hiện ACL/reference lookup, lifecycle transitions, transaction hoặc optimistic locking; các việc đó vẫn cần service và DB tests sau gate.
- Input ngày chính xác đến giây, năm 0001-9999, không offset/fraction/coercion. Response giữ phần thập phân giây legacy nếu có; không tự truncate timestamp(6) hoặc đổi zone JVM. Contract 01A đã làm rõ trường hợp legacy này.
- Event entity dùng enum STRING có default OTHER/DRAFT cho builder/no-args, version bigint @Version default 0. Giữ organizer User, FK hiện có và các collection không cascade delete. Bốn named checks khớp DDL rehearsal; chronology sai legacy DRAFT không bị tự sửa hoặc chặn sanitization.
- EventMapper MapStruct có unmappedTargetPolicy=ERROR, map detail/summary và scalar snapshot; không có write mapper nhận request để vượt ACL/reference lookup. Mapper không thực hiện authorization: service 01C phải kiểm ACL toàn Event/reference trước khi gọi.
- Model tests commit/reload enum/time/reference/media/audit và dùng hai EntityManager/transaction độc lập chứng minh stale flush bị OptimisticLockException. Test merge/erasure thực tế có thêm assertion version Event tăng; đây là hồi quy tuần tự, chưa chứng minh các race Event API của 01D.
- Không tạo CRUD endpoint, lunar converter, job/reminder hoặc FE trong phần việc này.

## Mapping đã triển khai và DDL rehearsal tương ứng

| Java | SQL | Chính sách |
|---|---|---|
| Event.type, EnumType.STRING | event_type varchar(32), NOT NULL, default OTHER | Không dùng ordinal; check đúng bốn EventType |
| Event.status, EnumType.STRING | status varchar(32), NOT NULL, default DRAFT | Không tự publish legacy; check đúng ba EventStatus |
| Event.version, @Version | version bigint, NOT NULL, default 0 | Theo pattern FamilyTree; check >=0, optimistic locking |
| startTime/endTime | Giữ timestamp(6) without time zone hiện có | Không tự convert timezone/điền ngày hoặc cắt mất độ chính xác legacy |
| clan/organizer/member/location/media/rule/donation | Giữ FK/join hiện có | Không đổi organizer thành membership, không cascade delete |

Builder và no-args có OTHER/DRAFT/version 0. @ColumnDefault và enum length khớp DDL; model test kiểm persistence và stale update, không chỉ kiểm annotation.

Named constraints: ck_events_type, ck_events_status, ck_events_version và ck_events_published_time. Published/cancelled cần start_time và end_time lớn hơn start_time nếu có. **Không thêm check toàn bộ chronology của DRAFT lên dữ liệu legacy chưa inventory**: các row cũ có thể thiếu/sai ngày và phải được giữ để owner rà soát, không để schema mới vô tình chặn privacy sanitization hoặc buộc tạo ngày giả. API vẫn phải validate tất cả candidate mới, kể cả draft.

Index phải đối chiếu query thật ở 01C/01D và inventory hiện có; không thêm hàng loạt index suy đoán. Clan/status/range và FK related_member/location là các query cần đánh giá.

## Đường rehearsal đã thực hiện và giới hạn triển khai

1. Khởi tạo cluster/DB test hoàn toàn mới. Test opt-in EventPostgresUpgradeVerification từ chối DB không phải loopback/genealogy_event01b_* hoặc public schema không rỗng trước khi làm việc; credentials qua DB_URL/DB_USER/DB_PASS, không đọc `.env` hoặc in secret.
2. Flyway migrate V1 không sửa đổi; nạp fixture tổng hợp gồm ba Event (có timestamp(6), chronology sai và ngày null) cùng reference/media/rule/donation. Không dùng người hoặc dữ liệu gia phả thật.
3. Áp DDL rehearsal trong transaction với lock/statement timeout, ACCESS EXCLUSIVE lock và guards V1/history/schema. Script từ chối DB ngoài genealogy_event01b_*, metadata đã có/partial/replay và history khác. Không sửa nội dung/ngày/reference/history; backfill chỉ qua defaults OTHER/DRAFT/0.
4. Đối chiếu toàn bộ 11 cột Event cũ, dependent rows và Flyway history trước/sau; validate Flyway và named constraints bằng SQL bypass Java; replay phải bị chặn và rollback không làm mất dữ liệu.
5. Chạy JPA/regression với profile postgres, Flyway bật và ddl-auto=validate trên DB đã chuẩn bị. Đây chứng minh source khởi tạo Spring context/JPA trên schema nâng cấp, **không** chứng minh V1 một mình đủ cho DB mới.
6. DB test/local đã có hoặc rollout production vẫn cần inventory/backup/restore và đường migration được phê duyệt đúng history. Script rehearsal có guard từ chối DB thật; không tự nới guard, baseline/repair/checksum hoặc reset DB để chạy source mới.

Rehearsal giữ name/description/start/end/clan/organizer/member/location và join/dependent rows. Legacy OTHER/DRAFT/version 0, không auto-publish/reparent, không suy lịch âm hay năm mất. Chỉ đã áp lên DB test tạm mới; không áp lên DB người dùng. Khi có migration triển khai được duyệt, chuyển đúng DDL này vào chiến lược đã chốt và chạy lại fresh/upgrade tests; không để thao tác schema vận hành dựa vào H2.

## Verification cần có trước nghiệm thu model/schema

- Fresh PostgreSQL test riêng: Flyway migrate và Hibernate validate đều PASS; ghi nhận server version và database đích đã sanitize.
- Upgrade bản sao có dữ liệu: row counts/reference/defaults giữ lại, hash/history V1 không bị repair, legacy chronology không bị sửa hoặc mất; owner review được dữ liệu lỗi.
- SQL bypass Java kiểm enum/version và điều kiện published, kể cả NULL; xác nhận named constraints thực tế, không chỉ Hibernate-generated H2.
- Optimistic locking, merge và privacy erasure cập nhật version Event đúng; hồi quy Location deletion guard không bị phá.
- Nếu PG không khả dụng: ghi NOT TESTED, không suy từ H2. Không kết nối localhost:5432/vietlineage hoặc DB thật, không start/kill backend, không gửi SMS/email/Goong/storage live.

## Lượt DTO ban đầu ngày 10/10/2026 (lịch sử)

| Phạm vi thực chạy | Tests | Failures / Errors / Skipped | Kết quả |
|---|---:|---|---|
| EventRequestTest: allowlist, JSON types, version, text/date/reference validation | 77 | 0 / 0 / 0 | PASS |
| EventCandidateFactoryTest: merged candidate, omission/null, nonmutation, legacy correction, timezone | 8 | 0 / 0 / 0 | PASS |
| EventResponseTest: scalar fields, null omission, timezone, legacy subsecond precision | 5 | 0 / 0 / 0 | PASS |
| Full Maven H2, bao gồm 90 Event tests ở trên | 848 (76 suite) | 0 / 0 / 0 | BUILD SUCCESS |
| PostgreSQL schema / JPA model / optimistic locking / Event HTTP ACL | Chưa thực chạy | NOT TESTED | Chưa nghiệm thu |

Đọc counts từ Surefire XML của bản source cuối. `mvn clean install "-Duser.timezone=UTC"` dùng process-only overrides: profile default, H2 in-memory/driver H2, Flyway false, ddl-auto update và halt-on-DDL-error true; không đổi config file hoặc strategy postgres Flyway/validate. Maven exit 0, thời gian 07:14, không có marker Error executing DDL/CommandAcceptanceException. Focused request/candidate trước đó 85/85 PASS; lượt full trung gian 847/847 cũng PASS nhưng không dùng thay kết quả source cuối sau khi thêm test giữ độ chính xác legacy.

15 Java file mới qua kiểm package declaration/path, import tường minh, whitespace/conflict marker; git diff --check PASS. Automated providers dùng mock, credential external rỗng trong tiến trình Maven; không gọi SMS/email/Goong/storage live, không áp SQL hoặc restart/kill IntelliJ. Không commit/push; research/ giữ nguyên untracked. **Tại lượt DTO này** EVENT-01B còn thiếu entity/@Version/MapStruct/schema và persistence verification; kết quả model/rehearsal mới được ghi riêng, không viết ngược lịch sử này.

## Verification model/mapper/schema mới nhất ngày 10/10/2026

| Môi trường / phạm vi | Tests | Failures / Errors / Skipped | Kết quả |
|---|---:|---|---|
| Event suite H2: request 77, candidate 8, response 5, mapper 4, model 12 | 106 | 0 / 0 / 0 | PASS |
| H2 focused Event + merge 13/erasure 8 + Location 25 | 152 | 0 / 0 / 0 | BUILD SUCCESS |
| Full H2 clean install, source cuối | 864 (78 suite) | 0 / 0 / 0 | BUILD SUCCESS |
| PG18.1 opt-in fresh V1/legacy upgrade/SQL guards | 1 | 0 / 0 / 0 | BUILD SUCCESS |
| PG18.1 focused cùng nhóm 152, Flyway true/JPA validate | 152 | 0 / 0 / 0 | BUILD SUCCESS |
| PG16 / PG17 / full PG suite / Event HTTP standalone | Chưa chạy | NOT TESTED | Không suy từ H2/PG18 |

Full `mvn clean install "-Duser.timezone=UTC"` H2 đọc Surefire XML: 864 tests/78 suites, Maven exit 0, 02:00, 0 Error executing DDL/CommandAcceptanceException marker. Override H2/default/driver/Flyway false/ddl-auto update/halt-on-error chỉ trong tiến trình test, không đổi config postgres. Đây không phải build/test của API Event 01C.

PG dùng PostgreSQL **18.1 native**, cluster mới TEMP/loopback 15435, DB `genealogy_event01b_pg18_20261010_4c99f77c`, không DB hiện có hoặc password người dùng. Profile postgres với Flyway bật/ddl-auto validate có log active profile, Flyway validate và JPA initialization, 0 schema validation error marker. Nhóm focused có cả unit/serialization và DB integration; không gọi tất cả 152 là các testcase truy cập database. Không chạy HTTP server/Event E2E hoặc full Maven trên PG18 trong lượt này.

Flyway hiện có phát cảnh báo PostgreSQL 18 mới hơn phạm vi phiên bản đã được thư viện kiểm thử chính thức. Rehearsal/regression ở trên vẫn PASS; cảnh báo là rủi ro tương thích còn lại, không tự nâng dependency/pom hoặc suy rằng PG16/17 đã chạy. Static check 21 Java files của Event đúng package-path/import/whitespace/marker, sáu tài liệu đạt whitespace/marker/fence; 48 acceptance rows không trùng ID vẫn PLANNED. git diff --check PASS.

Test upgrade thực sự chạy V1 nguyên bản qua Flyway, nạp fixture và DDL rehearsal, giữ 11 cột Event cũ + dependent rows/history. Truy vấn sau test xác nhận ck_events_type/status/version/published_time đều CHECK, event_type/status/version đều NOT NULL, history vẫn success V1 và ba legacy row còn OTHER/DRAFT/0. SQL bypass Java kiểm invalid enum, NULL, âm version, thiếu/sai thời gian published/cancelled và defaults; replay bị chặn/rollback, Flyway validate vẫn PASS. Đây là **1 JUnit test có nhiều assertions**, không công bố số assertion thành số test.

Model test dùng hai EntityManager/transaction độc lập: winner commit, stale flush bị OptimisticLockException và không mất dữ liệu. Hồi quy merge/erasure thực tế tăng version Event; chưa kiểm race API Event với các flow này (01D). DDL/reference content/legacy timestamp(6) không bị tự sửa; mapper chỉ đọc IDs/scalars và không cấp quyền.

Cụm PG18 test đã dừng, không còn listener 15435. Không restart/kill IntelliJ, không kết nối localhost:5432/vietlineage, không sửa ERD/V1/config/database người dùng, không SMS/email/Goong/storage live hoặc commit/push. research/ vẫn untracked. **01B implementation model/DTO/mapper và schema rehearsal đã verify, có thể tiếp tục phát triển 01C; chưa coi schema deployment hoặc API/Event E2E là hoàn tất.** Hướng dẫn chạy lại và giới hạn rollout: [event-schema/README.md](event-schema/README.md).

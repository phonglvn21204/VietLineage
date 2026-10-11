# EVENT-01D - Range, tích hợp và concurrency

Ngày: 10/10/2026. Branch: `feat/clan-member-onboarding`.
Hợp đồng: [EVENT-01A](event-01a-business-api-contract.md).
Nền API: [EVENT-01C](event-01c-implementation-report.md).

## Phạm vi đã triển khai

Giữ nguyên bảy endpoint, DTO, lifecycle DRAFT/PUBLISHED/CANCELLED, owner-only writes và quyền đọc ACTIVE member. Không sửa EventService/EventReferenceGuard/Criteria của 01C vì các test mới không tái hiện lỗi ở những implementation đó. Không thêm quyền, cache, endpoint, schema hoặc migration.

Thêm 64 test: 56 trong module Event và tám unit test nhận diện constraint của Location. Fixture tái sử dụng GenealogyTestFixture, chỉ tạo users/clans/members/events giả trong H2 của tiến trình test; JWT đi qua filter thật, không phải login HTTP standalone.

### Range và phân trang

- Khoảng `[from,to)` bao gồm điểm `from`, loại điểm `to` và interval kết thúc đúng `from`; interval bắt đầu trước range nhưng vẫn giao range được nhận.
- Owner thấy draft chưa có ngày khi không truyền range; truyền range loại sự kiện chưa có ngày. Thứ tự startTime ASC NULLS LAST/id ASC được kiểm tra qua nhiều trang và đọc lại dữ liệu không đổi.
- Draft/reference kín xen giữa các record được phép đọc không chiếm trang hoặc tăng totalElements. Type/status/range dùng cùng điều kiện content/count; trang ngoài kết quả vẫn giữ tổng đúng.
- Thời gian civil qua POST/publish/detail/persistence/range không bị đổi giờ. Timestamp legacy có microsecond không bị làm tròn qua biên range.

### Tích hợp reference

- Merge thật chuyển Event sang target, tăng Event version và giữ mức riêng tư của hồ sơ đích. PATCH stale không phục hồi source; gắn mới source đã merge bị từ chối, không tự canonicalize ID do client gửi.
- Privacy process thật commit hold; Event bị ẩn khỏi owner/member detail/list/count, không thể detach/publish/delete qua API thường. Hoàn tất khử định danh làm sạch name/description/event_media; stale PATCH không phục hồi nội dung.
- Archive/restore thành viên và đổi visibility Location qua API thật làm thay đổi khả năng đọc Event, không tự tăng Event version khi chỉ đổi đối tượng reference.
- Location có Event không xóa được; sau khi draft detach reference có thể xóa. Native DELETE Location bypass service thật bị FK chặn và rollback giữ Event/Location.

### Concurrency

EventConcurrencyIntegrationTest có 31 case, trong đó 26 case tranh chấp thật giữa hai transaction/connection; bốn case fault injection để kiểm error policy/rollback và một case bypass Java precheck để kiểm HTTP mapping của FK thật.

- Hai PATCH cùng version: một 200/một 409, một lần tăng version và giữ cả các field của winner.
- Publish/PATCH/delete và cancel/PATCH chạy theo các thứ tự tranh chấp đã khai báo; không xóa sự kiện đã publish, không lost update hoặc deadlock. Delete thắng làm request sau nhận 404, không bịa version conflict cho record đã mất.
- Chuyển reference ngược chiều giữa hai cây kiểm chứng thứ tự tree ID tăng dần. Attach/PATCH với merge, attach với privacy hold và PATCH với privacy completion đều chạy cả hai thứ tự.
- Attach Location với delete và PATCH published với Location restriction đều chạy hai thứ tự; không FK orphan hoặc private Event leak sau commit.
- Donation FAILED, NotificationRule disabled và event_media được insert trong transaction khác cùng lúc với delete draft. Chỉ chấp nhận các trạng thái cuối hợp lệ: dependency giữ lại/Event tồn tại và delete 409, hoặc delete thành công/insert bị đúng FK chặn và rollback. H2 có thể trả 23506 cho child insert mất parent; điều này không được dùng để mở rộng classifier delete vốn chỉ nhận 23503.

Spies quan sát trước/sau các query/lock thật và chuyển tiếp bằng default delegate answer của Spring Data proxy. Không stub trạng thái thắng/thua trong race. Latch có timeout 15 giây, futures/pool có timeout 20 giây; không dùng sleep hoặc transaction bao toàn testcase. Tại hai boundary xác minh transaction active và physical connection identity khác nhau, rồi chờ cả hai worker kết thúc trước assertion DB.

## Lỗi production đã tái hiện và sửa

Root cause: `LocationServiceImpl.deleteLocation()` catch mọi DataIntegrityViolationException thành LOCATION_IN_USE. Ba test fault injection với unique/NOT NULL/FK không liên quan nhận HTTP 409 thay vì 500 trước khi sửa.

- Chỉ FK hiện có `fk7a9tiyl3gaugxrtjc2m97awui` của events.location_id và SQLSTATE 23503 được chuyển thành LOCATION_IN_USE. Tên bare chính xác hoặc identifier đầu metadata H2 đúng vendor được nhận diện; không tìm substring trong arbitrary exception/SQL message.
- Lỗi không thuộc FK đó được rethrow. LocationDatabaseExceptionHandler chỉ áp dụng LocationController/DataIntegrityViolationException, trả 500 chung và log type/SQLState, không raw message/SQL/stack. CapturedOutput kiểm marker SQL không xuất hiện.
- FK thật được kiểm bằng native DELETE trực tiếp và HTTP DELETE với riêng precheck existsByLocationId được bypass; rollback vẫn giữ các row. Fault injection không được gọi là bằng chứng constraint DB thật.
- Unknown Event database failure vẫn trả sanitized 500 và rollback, không đổi thành EVENT_IN_USE/EVENT_VERSION_CONFLICT.

Production chỉ đổi `module/location/service/impl/LocationServiceImpl.java`, thêm `module/location/support/LocationConstraintViolation.java` và `module/location/exception/LocationDatabaseExceptionHandler.java`. Không sửa common handler hoặc business source gia phả/storage/auth.

## Kiểm thử thực tế

| Suite mới | Tests | Fail/Error/Skip |
|---|---:|---|
| EventRangeIntegrationTest | 16 | 0/0/0 |
| EventReferenceIntegrationTest | 9 | 0/0/0 |
| EventConcurrencyIntegrationTest | 31 | 0/0/0 |
| LocationConstraintViolationTest | 8 | 0/0/0 |
| Tổng mới so với 01C | **64** | **0/0/0** |

Focused bản cuối: **350/350 PASS**, 0 failures/errors/skipped, Maven exit 0, BUILD SUCCESS; Event subset **277/277**. Nhóm gồm Event*Test, Location*Test, MemberLifecycleIntegrationTest, MemberPrivacyIntegrationTest, Auth01UserPrivacyIntegrationTest, AuthSecurityIntegrationTest. Khác focused 01C còn bao gồm bốn LocationVisibilityRepositoryTest có sẵn.

Range: **16/16 PASS** trong focused JVM UTC và **16/16 PASS** trong lượt riêng JVM Asia/Ho_Chi_Minh; cả hai dùng cùng assertion start/end/range. Lượt Asia/Ho_Chi_Minh Maven exit 0, BUILD SUCCESS; log runtime có offset +07:00.

Full source cuối: `mvn clean install "-Duser.timezone=UTC" "-Dspring.jpa.properties.hibernate.hbm2ddl.halt_on_error=true"` **1043/1043 PASS**, **85 suites**, 0 failures/errors/skipped; Maven exit 0, **BUILD SUCCESS**, 07:04 min. Surefire XML xác nhận Event **277/277** và bốn suite mới **64/64**. Log có **0 DDL/schema error marker**; các lỗi được fault injection có chủ đích không phải build failure.

Lệnh kiểm tra:

```powershell
mvn test "-Duser.timezone=UTC" "-Dspring.jpa.properties.hibernate.hbm2ddl.halt_on_error=true" "-Dtest=Event*Test,Location*Test,MemberLifecycleIntegrationTest,MemberPrivacyIntegrationTest,Auth01UserPrivacyIntegrationTest,AuthSecurityIntegrationTest"
mvn test "-Duser.timezone=Asia/Ho_Chi_Minh" "-Dspring.jpa.properties.hibernate.hbm2ddl.halt_on_error=true" "-Dtest=EventRangeIntegrationTest"
mvn clean install "-Duser.timezone=UTC" "-Dspring.jpa.properties.hibernate.hbm2ddl.halt_on_error=true"
```

Chỉ override trong tiến trình Maven: profile default, datasource H2 in-memory MODE=PostgreSQL, driver H2/sa, Flyway false và ddl-auto update theo môi trường H2. Đây không phải PostgreSQL thật. Credential provider để rỗng/mail host loopback; Event fixture mock TwilioVerifyClient/MailService/GoongMapsService/StorageService/EvidenceFileStorage và assert không tương tác. Không đọc/in secret hoặc gọi provider thật.

Lượt trung gian: range/ref 20/21 do fixture gọi sai đường merge-preview, đã sửa test theo route thật; lượt race đầu bị dừng riêng fork Maven vì test spy gọi abstract callRealMethod trên Spring Data JDK proxy, đã sửa harness, không sửa logic ứng dụng. Sau đó 11 case với ba lỗi false-409 Location tái hiện root cause bên trên. Lượt 59/59 và regression 348/348 PASS trước các case cuối; bản cuối dùng focused 350/350, không lấy lượt cũ thay kết quả mới.

## Giới hạn và bước tiếp theo

- **PostgreSQL Event/race/full suite và curl standalone: NOT TESTED trong 01D.** H2 FK/lock tests không thay nghiệm thu PostgreSQL; PG18 ở 01B là kết quả lịch sử, không phải test API/race bản 01D.
- EVENT-01E dùng PostgreSQL dedicated và curl sau khi có đường schema được phê duyệt. V1 cũ chưa có metadata Event; giữ Flyway/ddl-auto validate trên postgres, không repair checksum/update/automatic baseline hoặc tự áp rehearsal vào DB đang dùng.
- Không benchmark tải production/multi-instance. Lịch âm/reminder/RSVP/media upload/donation API/FE ngoài phạm vi.
- Không sửa V1/config/pom/ERD/DB người dùng, không restart/kill backend IntelliJ. Chỉ dừng fork test do chính phiên này tạo khi harness lỗi.
- Không commit/push/stage; giữ thay đổi 01A-C và research/ untracked. Static check tám Java file trực tiếp của 01D: package/import/whitespace/conflict marker PASS; git diff --check sạch.

Test files: EventIntegrationFixture và ba integration suite dưới `src/test/java/com/company/project/module/event`; LocationConstraintViolationTest dưới `src/test/java/com/company/project/module/location/support`.

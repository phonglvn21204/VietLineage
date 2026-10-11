# Event schema - baseline mới và rehearsal lịch sử

**Hiện tại 11/10: [EVENT-02 backend](../event-02-backend-report.md)** bổ sung
occurrence metadata/unique key, rule version, preference unique và bảng
event_reminder_jobs vào V1 cho DB mới. [EVENT-01E.2](../event-01e2-baseline-report.md)
ghi kết quả baseline trước khi thêm 02A/02B; kết quả source cuối ở báo cáo 02.
DB đã apply V1 cũ không được dùng baseline mới hoặc repair checksum. Phần
rehearsal bên dưới là lịch sử; opt-in upgrade test dùng snapshot V1 cũ trong
test resources, không dùng V1 mới làm nguồn legacy.

Gate hiện tại: `scripts/Verify-Event01E.ps1` tạo cluster PG16 tạm, các DB rỗng
riêng, migrate/validate V1 rồi Hibernate validate, focused/full/curl và
backup/restore. Không chuẩn bị DB baseline bằng rehearsal. Schema cũ cần
migration riêng được duyệt; upgrade-event-metadata.sql chỉ thêm metadata 01B,
không tạo schema hoàn chỉnh cho source 02A/02B.

Ngày 10/10/2026. Model/DTO: [EVENT-01B](../event-01b-schema-plan.md). Contract API: [EVENT-01A](../event-01a-business-api-contract.md).

**Cập nhật 11/10 - [EVENT-01E.1](../event-01e1-test-strategy-and-schema.md):** DB đích chưa triển khai, PostgreSQL 16. Native **16.15** cluster mới đã PASS upgrade hai lượt mỗi lượt **1/1**, focused **350/350**, full **1043/1043**, range Asia **16/16**, concurrency đủ 31 case và curl **48/48**. Backup/restore fixture/counts/checks/history đã kiểm; V1/config/history giữ nguyên. Đây là verification schema đã chuẩn bị bằng rehearsal, **không phải cold-start bằng V1 hoặc baseline deployable**. Trước deploy cần task duyệt một V1 cuối cho DB mới và chạy V1 -> validate -> full/curl không rehearsal; không áp vào DB local/test đã có history cũ hoặc repair checksum. Các kết quả PG18/PG16 NOT TESTED phía dưới là lịch sử 01B/01E gốc.

H2 fast regression hiện dùng selection công khai loại 35 tagged cases (31 Event cũ, một anniversary, ba notification); PG16 focused/full không loại chúng. H2 FK anomaly vẫn tồn tại theo bằng chứng 01E, không dùng lệnh H2 full lịch sử phía dưới làm gate concurrency hoặc coi subset PASS là sửa engine. Runner hiện tại: `scripts/Verify-Event01E.ps1`, chi tiết selection và guard ở báo cáo 02.

## Phạm vi và chính sách lịch sử 01B

Giữ nguyên `src/main/resources/db/migration/V1__baseline.sql` và config postgres; không thêm V2/V3, repeatable migration hoặc callback tự sửa DB. Ba cột mới là event_type/status/version. **V1 cũ một mình không tạo các cột đó; source mới sẽ fail Hibernate validate nếu DB chưa được chuẩn bị.** Đây là fail-closed có chủ đích, không bật ddl-auto=update cho PostgreSQL.

`upgrade-event-metadata.sql` là DDL rehearsal, không phải script production hoặc migration tự discover. Nó chỉ chấp nhận database tên bắt đầu `genealogy_event01b_`, Flyway SQL V1 thành công, events đúng layout legacy chưa có metadata. Transaction có timeout và khóa bảng; replay/partial/history khác bị từ chối. Không cập nhật 11 cột cũ, dependent rows hoặc Flyway history; legacy nhận OTHER/DRAFT/0 qua default, không tự publish hoặc sửa ngày.

DB local/test đang có hoặc DB triển khai phải được inventory/backup/restore và có đường migration riêng được duyệt. Không nới guard để chạy vào DB thật, không repair checksum, xóa history, reset hoặc baseline lại DB đã apply. Chuẩn hóa baseline base hoặc đóng gói migration triển khai là quyết định tiếp theo có phạm vi history cụ thể, không được suy từ việc rehearsal PASS.

## Rehearsal opt-in và lệnh lịch sử 01B

Các bước 3-4 dưới đây là lệnh dùng với source 01B tại thời điểm đó, không phải
gate cho model hiện tại. DB legacy sau rehearsal không đủ cột/bảng cho 02A/02B;
không dùng Hibernate update hoặc sửa rehearsal để làm migration triển khai.
Với source hiện tại, dùng runner baseline ở đầu trang trên DB tạm hoàn toàn mới.

1. Chuẩn bị PostgreSQL và database rỗng riêng, tên `genealogy_event01b_<run>`. Chỉ endpoint test/loopback, không localhost:5432/vietlineage. DB_PASS qua môi trường an toàn; không đưa vào command line hoặc báo cáo. JWT_SECRET/OTP_PEPPER đủ mạnh cũng qua môi trường khi chạy Spring profile postgres. Không đọc `.env` để đoán DB đích.
2. Set DB_URL/DB_USER/DB_PASS đúng DB test và chạy:

```powershell
mvn test "-Dtest=EventPostgresUpgradeVerification" "-Duser.timezone=UTC"
```

Case opt-in từ chối public schema không rỗng trước khi làm việc. Nó chạy Flyway V1 nguyên bản, fixture giả có ba Event và dependent rows, DDL rehearsal, đối chiếu dữ liệu/history, SQLSTATE/named checks/defaults/NULL và chặn replay. Tổng là **một JUnit test**, không tính mỗi assertion thành một test riêng. Không chạy case này lên DB đã có hoặc chỉ định nó trong default H2 suite.

3. Với DB vừa được chuẩn bị, giữ DB_URL/DB_USER/DB_PASS và chạy model/regression:

```powershell
mvn test "-Dtest=EventRequestTest,EventCandidateFactoryTest,EventResponseTest,EventMapperTest,EventModelTest,MemberLifecycleIntegrationTest,MemberPrivacyIntegrationTest,AncestralLocationModelTest,LocationSecurityIntegrationTest,LocationVisibilityRepositoryTest" "-Dspring.profiles.active=postgres" "-Dspring.jpa.hibernate.ddl-auto=validate" "-Dspring.flyway.enabled=true" "-Duser.timezone=UTC"
```

Nhóm có cả unit/serialization tests và DB/HTTP integration qua MockMvc; không gọi chúng là toàn bộ PostgreSQL database tests hoặc standalone HTTP E2E. Không có API Event mới trong 01B. Dùng credential provider rỗng/mock, không SMS/email/Goong/storage live.

4. Chốt kết quả H2 full riêng bằng `mvn clean install "-Duser.timezone=UTC"` với process-only H2 override nếu môi trường có datasource/profile khác. Không đổi file config postgres. DB/Event HTTP/concurrency nghiệm thu đầy đủ trên PG16 thuộc 01D/01E, chưa suy từ PG18.

## Rehearsal đã chạy

PostgreSQL **18.1 native** (`C:\Program Files\PostgreSQL\18\bin`), cluster mới ở TEMP, chỉ listen 127.0.0.1:15435; database `genealogy_event01b_pg18_20261010_4c99f77c`. Cluster dùng trust chỉ trong môi trường loopback/fake data tạm này, không là cấu hình bảo mật production. Không lấy password hoặc kết nối DB của người dùng. Cụm test đã dừng sau verification; không restart/kill IntelliJ, không xóa/reset cluster hoặc volume cũ.

- Upgrade/SQL verification: **1/1 PASS**, BUILD SUCCESS. Ba legacy rows cùng reference/media/rule/donation giữ nguyên, history V1 không đổi; bốn ck_events_* tồn tại, type/status/version NOT NULL, defaults OTHER/DRAFT/0. Invalid enums/version/NULL/published chronology bị đúng SQLSTATE/constraint, replay rollback.
- Focused nhóm trên: **152/152 PASS**, 0 failure/error/skip, BUILD SUCCESS; profile postgres, Flyway validate và JPA initialization có log, 0 schema validation error marker.
- Focused H2 cùng nhóm: **152/152 PASS**, 0 failure/error/skip, BUILD SUCCESS.
- PG16/PG17 trong lượt Event này: **NOT TESTED**; Docker engine pipe chưa có. Kết quả gia phả/phone/clan PG trước đây không thay verification Event mới.
- Flyway có cảnh báo phạm vi hỗ trợ PostgreSQL 18; test thực vẫn PASS. Không nâng dependency hoặc coi cảnh báo đã được giải quyết trong 01B.
- Full H2 mới nhất và tổng suite: xem báo cáo [EVENT-01B](../event-01b-schema-plan.md); không dùng kết quả focused hoặc lịch sử thay cho clean install source cuối.

## Cập nhật verification 01E

[EVENT-01E](../event-01e-verification-report.md) dùng hai DB hoàn toàn mới trong cluster PostgreSQL 18.1 riêng, loopback 15436; giữ nguyên V1/rehearsal/history/Flyway true/Hibernate validate. Hai lượt upgrade mỗi lượt 1/1, focused 350/350, full PG 1043/1043, range Asia 16/16 và standalone curl 48/48 PASS. Constraint metadata được query trực tiếp; PostgreSQL concurrency recheck 31/31 PASS. Không lấy PG18 làm bằng chứng PG16/PG17 hoặc migration production.

H2 full cuối 1043/1043 PASS nhưng regression trước và JDBC thuần đã tái hiện concurrent FK orphan trên H2 2.2.224; thí nghiệm riêng 2.5.252 cũng gặp lỗi. Một lượt PASS không giải quyết rủi ro này, chưa chốt toàn bộ 01E. Không đổi V1/config/pom hoặc dùng ddl-auto update trên PostgreSQL để qua test. Rehearsal vẫn không phải đường deployment cho DB đang dùng; inventory/backup/restore và approval theo history là bắt buộc.

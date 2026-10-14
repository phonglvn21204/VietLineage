# PostgreSQL baseline và chuyển dữ liệu

**DB-BASELINE-01 (12/10):** có đường khởi tạo DB PostgreSQL 16 mới bằng một V1
đầy đủ ở `db/fresh-baseline`, dùng đồng thời profile `postgres,postgres-fresh`.
Đường `postgres` / `db/migration` và các file V1–V4 cũ vẫn được giữ bất biến để
tương thích history hiện có; không tự đổi profile, apply pending migration,
repair hoặc reset DB đang dùng. Xem [hướng dẫn baseline mới](../db-baseline/README.md).
Các thông tin V1/V2/V3 và số bảng ngày 11/10 bên dưới là lịch sử theo từng task;
V4 Donation IN_APP hiện đưa schema đầy đủ lên 63 bảng ứng dụng/join.

**DONATION-01D (11/10):** source có thêm `V3__donation_financial_history.sql`
(5 bảng bank registry/refund/journal/proof/ticket; tổng 62 bảng ứng dụng/join).
Chỉ migrate trên PostgreSQL 16 TEMP mới, **không áp V2/V3 vào DB hiện tại**.
V1/V2 bất biến; xem [API 01D](../donation-01d-api-contract.md) và
[báo cáo 01D](../donation-01d-implementation-report.md). Policy ngân hàng thật và
upload chứng từ thật fail-closed; mock PASS không là nghiệm thu vận hành.
Startup postgres mới sẽ có thể chạy cả V2 và V3: không restart/deploy DB giữ
dữ liệu trước inventory/backup/restore và yêu cầu rollout riêng.

**DONATION-01B (11/10):** nhóm đã duyệt migration mới sau V1, giữ V1 bất biến.
Source mới có `V2__donation_foundation.sql`, thêm 5 bảng và mở rộng Donation;
xem [model/schema](../donation-01b-model-schema-plan.md) và
[báo cáo kiểm thử](../donation-01b-implementation-report.md).
Chỉ kiểm thử DB PostgreSQL 16 mới trong TEMP, **chưa áp vào DB hiện tại**.
Lần startup postgres tiếp theo có thể tự chạy V2: không restart/deploy vào
DB giữ dữ liệu trước review inventory/backup/restore và yêu cầu rollout riêng.
Không chạy lại script nâng V1/baseline hoặc sửa checksum để bổ sung Donation.
Các hướng dẫn/startup verification V1 dưới đây là đường lịch sử; không dùng
chúng để tự nâng DB đang vận hành với source Donation mới.

**Hiện tại 11/10: [Event private media](../event-media-backend-report.md)** thêm
event_media_uploads và unique event_media pair vào V1 cho DB mới (52 bảng
ứng dụng/join). [EVENT-02 backend](../event-02-backend-report.md) trước đó thêm
occurrence/rule/preference/jobs. [EVENT-01E.2](../event-01e2-baseline-report.md)
đã kiểm cold-start PG16 không rehearsal trước các bổ sung 02; kết quả source
cuối ở báo cáo media. Nội dung EVENT-01B bên dưới là lịch sử. Không áp V1 mới lên
DB có history cũ hoặc repair.

**DB test cũ không có Flyway history:** có đường bảo trì bổ sung
`upgrade-event-notification-media.sql` sau `upgrade-from-main-65f8d77.sql`.
Chỉ dùng khi inventory xác nhận đúng schema đầu vào, backup đã thử restore và
không có writer. Chạy **cả hai file trong một transaction** bằng `psql -1 -v
ON_ERROR_STOP=1`; không áp V1 trực tiếp, không sửa V1 hoặc bật baseline tự động.
Script bổ sung chỉ nhận PostgreSQL 16 và DB `vietlineage_test`/rehearsal
`genealogy_upgrade_*`, từ chối history/partial upgrade/replay; giữ Event legacy
OTHER/DRAFT và không cấp quyền hay xóa dữ liệu. Hai CHECK Location hiện có trong
V1 được thêm nếu schema thủ công cũ còn thiếu và dữ liệu hợp lệ. Giữ nguyên
defaults và index legacy, không ép xóa chúng chỉ để giống schema V1 rỗng.

Trên bản restore, đối chiếu metadata với V1 rỗng, kiểm fingerprint các cột cũ,
rebuild search bằng Java nếu có hồ sơ, rồi chạy opt-in
`ExistingDatabaseStartupVerification` với `vietlineage.schema.startup.verify=true`
và Hibernate validate. Flyway chỉ tắt trong bước kiểm tra **trước baseline**;
sau đó đăng ký baseline 1 bằng maintenance CLI đã có, bật lại Flyway và kiểm
startup/HTTP health. Test này không seed user, mock toàn bộ provider và tắt
mail health probe; không chứng minh SMTP/S3/Twilio hoạt động thật.

Maintenance CLI phải chạy Java với `-Duser.timezone=UTC` như các lệnh Maven.
Full regression chỉ trên DB test mới, không trên DB giữ dữ liệu; giới hạn context
cache/pool ở process test nếu nhiều Spring contexts vượt max_connections của PG.
DB `vietlineage_test` đã nâng cấp và kiểm startup với Flyway bật ngày 11/10;
[báo cáo thực thi](existing-test-database-upgrade-2026-10-11.md) có backup,
kiểm bảo toàn dữ liệu và kết quả PostgreSQL 1159/1159. Không chạy lại hai script.

Script upgrade-from-main-65f8d77.sql bên dưới là đường nâng cấp gia phả lịch sử,
không tạo schema Event/notification 02A/02B đầy đủ. Không chạy bước mark-baseline
với source mới sau script này khi Hibernate validate chưa đạt. DB có dữ liệu
hoặc history cũ cần diff/migration được duyệt riêng; không tự cập nhật script
legacy, checksum hoặc dùng ddl-auto=update để vượt gate.

Ngày 04/10/2026. Chỉ áp dụng trong maintenance window với backup đã thử restore. Script không reset database và không đọc `.env`; credentials qua DB_URL/DB_USER/DB_PASS hoặc biến PG* của PostgreSQL CLI. Không ghi những biến này vào report.

**Bổ sung EVENT-01B (10/10/2026):** Event model mới cần event_type/status/version; V1 và script gia phả dưới đây giữ nguyên, chưa tự tạo metadata Event. Không chạy source mới lên DB chưa nâng cấp rồi bật update/repair để che lỗi. DDL và đường rehearsal riêng, giữ V1/history, ở [docs/event-schema/README.md](../event-schema/README.md); đây không phải migration triển khai tự động hoặc cho phép sửa DB đang có.

## Database mới

Profile postgres bật Flyway, baseline-on-migrate=false, Hibernate validate. Với source Donation mới, database rỗng chạy V1 (52 bảng ứng dụng/join), V2 (57), V3 (62), sau đó validate model; DB đã baseline1 chỉ chạy V2/V3 sau khi được duyệt rollout. Settings xưng hô bổ sung kinship_vocabulary (mặc định NORTHERN), kinship_junior_address (CHAU) và bảng family_tree_kinship_terms gồm tối đa 16 khóa enum được API hỗ trợ; nhãn tùy chỉnh không thay đổi quan hệ hoặc quyền. Không dùng Hibernate update trong vận hành. V1/V2 đã apply/baseline phải giữ bất biến; thay đổi tiếp theo dùng migration mới, không sửa checksum.

## Database hiện có từ main 65f8d77

1. Dừng tất cả instance API/writer. Chạy inventory.sql, kiểm tra schema đúng nguồn main, history và dữ liệu lỗi. Script hỗ trợ schema Hibernate của main 65f8d77; schema đã có member_names hoặc Flyway history sẽ bị từ chối. Schema khác cần diff/review riêng, không dùng repair để bỏ qua.
2. Backup bằng pg_dump --format=custom, thử restore vào database riêng, lưu backup hạn chế quyền truy cập. Ghi row counts và thời điểm cutoff; không đưa dump PII vào Git. Rollback trước mở API bằng restore backup sang DB riêng rồi chuyển kết nối, không DROP database để “undo”. Dữ liệu viết sau cutoff phải reconcile riêng.
3. Chạy `psql -1 -v ON_ERROR_STOP=1 -f docs/genealogy-schema/upgrade-from-main-65f8d77.sql` với kết nối PG* đúng DB đích. Các thay đổi DDL/backfill ngày/visibility trong một transaction; lỗi rollback. Không chạy script hai lần.
4. Rebuild search bằng Java normalizer dùng trong API. Tạo classpath: `mvn -q test-compile dependency:build-classpath -Dmdep.outputFile=target/maintenance-classpath.txt`. PowerShell: `$taskClasspath = 'target/classes;' + (Get-Content target/maintenance-classpath.txt -Raw).Trim()`. Chạy `java --class-path "$taskClasspath" scripts/GenealogySchemaMaintenance.java dry-run`; mặc định chỉ in counts. Sau khi dừng API/verify backup, set GENEALOGY_MAINTENANCE_MODE=true và thay dry-run bằng rebuild-search. Một transaction, tree locks, batches 500, tăng version khi sửa; chạy lại idempotent.
5. Verify schema trước baseline bằng profile postgres nhưng `spring.flyway.enabled=false`, `spring.jpa.hibernate.ddl-auto=validate` trên DB staging đã restore/upgrade; chạy integration regression và đối chiếu counts/legacy values. Không dùng update để che cột thiếu.
6. Chỉ sau verify, set GENEALOGY_SCHEMA_VALIDATED=true rồi chạy Java command mark-baseline. Command dùng Flyway API baselineVersion=1, không tự repair history cũ. Mở API với profile postgres bình thường; Flyway validate và Hibernate validate phải đều pass. Nếu DB đã có history V1 cũ, **không dùng đường này**: giữ migration đã apply, thiết kế incremental migration trên bản sao DB.

## Chính sách dữ liệu cũ

Không suy cha mẹ từ tên hoặc thứ tự ADOPTIVE_CHILD. Cạnh cùng cây chỉ được điền tree_id, mọi statement cũ vẫn DISPUTED/RESTRICTED; cạnh khác cây để tree_id NULL, không vào suy luận. Self statement cũ vẫn lưu disputed để rà nguồn, API không cho tạo mới. Owner xác minh rồi tạo lại typed relationship qua API, giữ bản cũ làm nguồn. Hồ sơ legacy RESTRICTED, UNKNOWN trừ khi có date_of_death; ngày SQL cũ trở thành SOLAR/DAY/EXACT giữ cùng giá trị. Không auto consent user_id, không dựa role legacy để gán clan owner.

Ancestry/order cycles vẫn được chặn bằng validator + database tree lock trong API; FK/check/partial unique không thay thế việc đó. Deploy phải kiểm quyền private bucket, versioning/object lock/lifecycle, backup retention, ví dụ xưng hô của gia đình và dữ liệu lịch âm; báo cáo test ghi rõ những bước không thể xác minh bằng fixture.

## Bằng chứng và lệnh kiểm tra staging

Kết quả trước khi thêm settings/bộ xưng hô vùng miền: ngày 04/10/2026 full clean install H2, PostgreSQL 16.15 và 17.10 mỗi môi trường 607/607 PASS. PG16 fresh schema 4/4, upgrade từ bản restore main 48/48 trước baseline, sau baseline 17/17 PASS. Backfill cùng normalizer API đổi 3 rows rồi 0 ở lần chạy lại. Các kết quả này không chứng minh schema 50 bảng mới đã được verify; trạng thái mới nhất tại [báo cáo kiểm thử](../genealogy-search-test-report.md).

Schema 50 bảng mới đã verify trong phiên bộ xưng hô: full H2/PG17.10 clean install 737/737 mỗi môi trường; fresh PG17 SQL 6/6. Bản sao fixture main restore vào DB riêng, chạy script transaction từ 43→50 bảng giữ 3/4/1/1 rows, defaults NORTHERN/CHAU; Java backfill 3 rồi 0, regression upgrade 34/34 trước baseline và 9/9 sau baseline (Flyway bật, Hibernate validate). PG16 chưa chạy lại cho schema mới; không áp script vào DB thật của người dùng.

Chỉ chạy các fixture kiểm tra trên database test dùng riêng, tên bắt đầu bằng `genealogy_`, không chạy lên DB production. Full suite tạo dữ liệu, có fixture OTP cố định nên dùng DB mới cho mỗi full run. Schema checks explicit: `mvn -q test -Dtest=GenealogyPostgresSchemaVerification -Dspring.profiles.active=postgres -Duser.timezone=UTC`. Legacy checks chỉ chạy sau nạp `src/test/resources/genealogy/legacy-main-fixture.sql` vào schema main **trên DB test**, upgrade và backfill; dùng `-Dtest=GenealogyLegacyUpgradeVerification`. Không nạp legacy fixture vào dữ liệu thật. Regression trước baseline thêm `-Dspring.flyway.enabled=false` nhưng giữ `ddl-auto=validate`; sau baseline bỏ override đó.

Chuyển backup PG17 sang staging PG16 trong phiên thử nghiệm dùng pg_restore 17 xuất SQL, bỏ riêng `SET transaction_timeout = 0` (PG17-only), restore transaction vào DB test mới; không dùng pg_restore 16 đọc custom dump của 17. Production phải dùng công cụ/phiên bản backup phù hợp DB nguồn và thử restore đúng phiên bản đích.

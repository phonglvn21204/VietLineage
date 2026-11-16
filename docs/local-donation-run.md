# Chạy BE local với lịch sử SePay

DB local này đã áp V18 SePay, V19 hoàn tiền Sandbox và V20 Event Finance. Khuyến nghị hai profile `postgres,postgres-donation-local`. Để cấu hình IntelliJ cũ chỉ đặt `postgres` vẫn chạy được, `.env` local hiện chọn rõ nhánh Flyway của DB này; default trong source của nhóm vẫn giữ lịch sử canonical. Không dùng Flyway repair, xóa history hoặc đổi checksum để chuyển giữa hai lịch sử.

## Chạy trong IntelliJ

1. Chọn cấu hình **VietLineage Local (SePay history)** từ danh sách Run, nguồn tại `.run/VietLineageLocal.run.xml`.
2. Cấu hình đã có main class, module, UTC, working directory và EnvFile đọc `.env`. Giữ plugin EnvFile hiện có của dự án; không đưa giá trị secret vào file Run.
3. Kiểm tra Active profiles là `postgres,postgres-donation-local`. Cấu hình `VietLineageApplication` cũ có thể ghi đè profile từ `.env` thành `postgres`; sáu biến Flyway local bên dưới vẫn chọn đúng history, nên cấu hình cũ cũng được hỗ trợ.
4. Chỉ chạy một BE trên cổng8080. Nếu BE đã được khởi động sẵn thì dùng tiến trình đó, không bấm Run thêm một bản cùng cổng.
5. Mở [Swagger](http://localhost:8080/swagger-ui/index.html). Log đúng phải có cả hai profile, Flyway v23/up to date và Hibernate validate thành công.

Java17 được xác minh chạy thành công trên bản JAR đã kiểm thử. `.env` local cũng đã đổi duy nhất `SPRING_PROFILES_ACTIVE`; các giá trị khác được giữ nguyên.

## Bổ sung: hỗ trợ nút Run cũ của IntelliJ

EnvFile trong cấu hình cũ đã bật và đọc `.env`. Các biến sau chỉ được cấu hình ở `.env` ignored của máy này, không thay default của nhóm:

```dotenv
SPRING_FLYWAY_LOCATIONS=classpath:db/local-donation-migration
SPRING_FLYWAY_TARGET=23
SPRING_FLYWAY_BASELINE_ON_MIGRATE=false
SPRING_FLYWAY_VALIDATE_ON_MIGRATE=true
SPRING_FLYWAY_CLEAN_DISABLED=true
SPRING_FLYWAY_OUT_OF_ORDER=false
```

Log có thể vẫn ghi một profile `postgres`; kiểm chứng quan trọng là Flyway đọc local history và schema up to dateV23. Đã thử đúng Java17.0.16,173classpath entries từ log IntelliJ, ép `-Dspring.profiles.active=postgres` và không truyền locations/target qua CLI: khởi động PASS, Swagger200,22finance operations, history/số tiền không đổi. Evidence `target/ide-profile-env-probe-result.json`. Không chạy lại Maven/JUnit cho thay đổi `.env` ignored này; Java/SQL không đổi, lượt full2656PASS trước đó giữ nguyên.

Đã dừng đúng BE chạy nền do trợ lý tạo (PID30932), xác minh cổng8080 trống để người dùng bấm Run trong IntelliJ. Không dừng IDE/compiler hoặc process lạ. Run probe18160 đã kết thúc; không có migration mới, repair, xóa history hoặc giao dịch tài chính.

## Xử lý ngày 16/11/2026

- Lỗi ban đầu: IntelliJ chạy `-Dspring.profiles.active=postgres`, Flyway báo checksum mismatch18/19/20.
- Kiểm DB: đúng lịch sử SePay V20, committee terms/memberships đều0,3donations, tổng confirmed20000đ, refunded0 và1refund request.
- Backup custom đã kiểm tra TOC, lưu trong thư mục ACL riêng; metadata tại `target/local-profile-fix-backup.json`. Bản sao được restore trên chính PostgreSQL local có xác thực, cùng quyền truy cập, không đưa dữ liệu main vào cluster test trust.
- Thử nâng bản sao lênV23 bằng Java17 trước. Sau khi qua Hibernate validate/OpenAPI, mới áp3migration tiếp theo lên DB local. Giữ nguyên20history rows đầu và các chỉ số tài chính. Không sửa SQL đã apply, không repair, không ghi giao dịch tiền.
- Main BE8080 đã chạy bằng JAR đã kiểm thử với hai profile đúng. Swagger HTTP200,22finance operations và API riêng tư không JWT trả401. Runtime tại `target/local-profile-fix-main-runtime.json`, kết quả tại `target/local-profile-fix-main-verification.json`.
- Bản sao tạm đã dọn sau kiểm chứng; giữ backup gốc và evidence. Không khởi động FE/ngrok, không thay cấu hình kho file, không commit/push.
- Full `mvn clean install` ngày16/11: JDK21/release17/UTC/halt-DDL-error/excludedGroups=postgres-concurrency, **2656/2656 PASS**,0failure/error/skip; log `target/local-profile-fix-clean-install.log`. Không đổi Java/SQL, không chạy lại native selection32 của ngày15/11.
- Điều khiển UI IntelliJ được dừng khi người dùng nhấn Escape. File Run Local đã được lưu; không tuyên bố đã chỉnh thành công cấu hình cũ trong bộ nhớ IDE qua giao diện.

Mặc định migration của nhóm và các giới hạn rollout khác được mô tả tại [hướng dẫn hợp nhất Git](git-sync-2026-11-15.md).

## Bổ sung V24 — chuyển khoản thử ngày 16/11/2026

User đã duyệt V24. Target `.env` hiện là24; log cần Flyway v24/up to date. BE8080 final chạy Java17.0.16 từ `target/sandbox-payment-final-build/project-0.0.1-SNAPSHOT.jar`, PID21388; không Run thêm một BE cùng cổng. FE5173 proxy8080; ngrok đã chuyển upstream18086 sang8080, giữ URL Notify hiện tại.

Backup/rehearsal và24history/số tiền đã kiểm; không repair hoặc sửa appliedSQL. Lượt full cuối2676/2676PASS, native32/32PASS, H2 browser1/1PASS (provider mock). Xem [chuyển khoản thử](donation-sandbox-payments.md) cho contract, kiểm thử và giới hạn. Hướng dẫn V23/30932 ở trên là lịch sử sửa profile trước tính năng này.

## Sau reboot và fix IPN/clock ngày 16/11

BE hiện chạy trong IntelliJ bằng cấu hình VietLineage Local (SePay history), Java17/PID2268/8080. Không khởi động thêm JAR nền khi dùng IDE. MainDB15433, FE5173 và ngrok8080 đã bật lại. Lỗi callback400/INVALID_BANK_TIME đã sửa; donation100000/200000 và30000 cũ tựSUCCESS, tổng350000đ, không OwnerMATCH. Chi tiết [báo cáo IPN/clock](sepay-ipn-clock-recovery-2026-11-16.md). Cần đăng nhập lại FE sau reboot. Các PID nền và hướng dẫn nhường cổng ở trên là lịch sử.

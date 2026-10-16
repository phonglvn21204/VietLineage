# REPORT-M03 - Kiểm thử quota qua hai JVM

## Phạm vi

Lượt 2026-10-16 tiếp tục M03 bằng test component/JDBC trên PostgreSQL 16
TEMP mới. Hai JVM tham gia admission là JVM JUnit và đúng một worker Java
con do test sở hữu. Worker restart tuần tự, không chạy thêm worker thứ hai
cùng lúc. Không phải hai Spring Boot/Tomcat backend hoặc HTTP/JWT E2E.

Thêm `ReportQuotaMultiProcessTest` và `ReportQuotaProcessWorker` trong
`src/test` của module moderation. Dùng nguyên `ReportQuotaAdmission`,
transaction manager/JDBC thật và fixture sealed Report/history/audit/charge
hiện có. Fixture SQL chỉ chứa dữ liệu giả, không phải tài khoản hợp lệ dùng
để chứng minh login. Không khởi tạo provider thật hoặc gọi mạng ngoài.

Không sửa main Java, POM, migration, profile, quyền, API hoặc recovery logic.
Policy dương chỉ do test cung cấp; real Report vẫn đóng theo policy hiện có.

## Các tình huống

| Mã | Kiểm chứng |
|---|---|
| MP01 | Hai JVM tranh slot global thứ 16: một admission 200, một 429; DB chỉ có 16 permit. |
| MP02 | Hai JVM tranh slot thứ 4 của cùng actor: một bind 200, một 429; bind bị từ chối vẫn giữ global permit cho đến completion thật. |
| MP03 | Bốn case đã kết thúc vẫn chiếm rolling quota; hai JVM tranh case thứ 5 trong giờ: một 201, một 429; đúng 5 case/5 charge/13 sealed histories. |
| MP04 | Worker dừng rồi JVM mới khởi động: DB giữ credit/refill timestamp, tiêu thụ theo công thức refill; instance mới không complete được permit cũ. |
| MP05 | Kill worker khi domain transaction chưa commit: report/history/audit/charge rollback, attempt đã commit và permit cũ còn nguyên. |
| MP06 | Kill worker sau domain commit, trước complete: giữ đúng số case/history/audit/charge; attempt và permit cũ không được reset. |

Admission 200/201/429/503 ở bảng là kết quả component ánh xạ từ
`ReportException`, **không phải HTTP status đo bằng curl**. Các race dùng
stdin/stdout JSON, latch có timeout và gate ngay trước singleton lock trong
transaction thật. Kiểm tra PID JVM khác nhau và hai PostgreSQL backend PID
khác nhau. MP03 gate nằm trong domain admission, sau transaction bind riêng.
Không dùng sleep làm cơ chế đồng bộ hoặc giả lập restart bằng new adapter.
MP03 dùng hai request UUID mới trên cùng target giả; chưa thay toàn bộ ma
trận khác target/clan hoặc HTTP principal đã xác minh trên hai backend.

Worker chỉ nhận database `reportquota2jvm_<uuid>` trên 127.0.0.1:15442,
PG major 16, role test và `data_directory` bằng root TEMP của runner. Class
worker phải được nạp từ snapshot `source/target/test-classes` của root đó.
Chỉ kill Process do chính test tạo; đóng input/đợi exit và kết thúc reader.
Không liệt kê hay kill IntelliJ/backend khác. Không đưa secret vào command,
response hoặc báo cáo; thông báo lỗi worker chỉ chứa tên lớp exception.

## Kết quả

Focused trên PostgreSQL **16.15**, runner exit **0**:

- H2: **32/32**, 2 suites, 02:46, BUILD SUCCESS.
- PostgreSQL legacy: **44/44**, 4 suites, 03:08, BUILD SUCCESS. Gồm 6 ca
  hai-JVM mới, 6 ca native admission cũ và 32 unit cases; không cộng thành
  76 ca duy nhất. Suite mới có 6/6, 33.89 giây, 0 failure/error/skipped.
- Hai suite native bị loại khỏi H2 có chủ đích. Trường
  `PostgreSQLOnlyCases=0` trong summary diagnostic không phải phép so sánh
  selection; counts và chênh lệch 12 ca native ở đây lấy từ XML thực tế.
- Snapshot 823 đầu vào khớp workspace, owned cluster đã dừng/port được trả.

Evidence focused: `%TEMP%\vietlineage-donation01f-multiprocess-focus1`,
`verification-summary.json`, `h2-focused-reports`, `pg-focused-reports`.

Full tại `%TEMP%\vietlineage-donation01f-multiprocess-release`, runner exit
**0**, PostgreSQL thực dùng **16.15**. Runner `Verify-Donation01F.ps1` tạo
cluster mới bằng `initdb/pg_ctl` trên loopback15442, không Docker hoặc DB
15433/5432 đang dùng. Cả ba lượt đều `mvn clean install`, JVM UTC,
halt-on-DDL-error và provider mock:

| Lượt | Tests PASS | Suites | Thời gian | BUILD |
|---|---:|---:|---|---|
| H2 fast | 1849/1849 | 135 | 11:05 | SUCCESS |
| PostgreSQL legacy V1-V9 | 2077/2077 | 157 | 11:48 | SUCCESS |
| PostgreSQL fresh V1-V6 | 2077/2077 | 157 | 09:12 | SUCCESS |

0 failure/error/skipped/DDL error; cả449suite XML xác nhận UTC và
halt-on-DDL-error=true. Hai tập test PostgreSQL bằng nhau; PG-only228,
H2-only0. 22 file suite native-tagged bị loại có chủ đích khỏi H2, không
coi H2 là concurrency proof. Sáu ca mới chạy đủ trên cả hai lineage:
legacy6/6 trong23.77giây, fresh6/6 trong26.40giây; không gọi đó là12ca mới.

Đã hoàn tất baseline 11/11, Donation HTTP132/168 requests + restore16/SQL10,
Website HTTP124/133 requests + restore14/default5/SQL4, đều PASS. Archive
Donation409032bytes đọc/restore được, full row/sequence/schema fingerprints
bằng nhau; đây không phải bằng chứng stale-restore reconciliation.

Report HTTP143 + restore21 + default7 = **171 ca / 217 request**, 8 route
và6probe SQL constraint PASS. Archive403511bytes đọc/restore được,
72tables/63sequences/13reports/18sealed histories/40actors, full row/sequence/
schema fingerprints bằng nhau. Default realIntakeEnabled=false giữ nguyên.

Transport regression **30/30**, 40curl+9raw-socket requests, 0failure;
3case/3charge và0permit sau actual completion. Native execution10073ms,
body idle2012ms/absolute5021ms, transport log0ERROR. Đây là test-source
prototype đã có, không được đóng gói hoặc mở trong app thật.

Đối chiếu đầu/cuối: 821đầu vào cũ giữ nguyên byte, chỉ2testJava mới thành
823inputs; POM/main/resources/cả19SQL không đổi,0delete. Snapshot release
khớp workspace. JAR đã cài có App/Admission,0two-JVM/transport test helpers.
Scan961log/XML/txt của release:0JWT lexical matches, không coi là formal
secret audit. Owned Java helpers0, postmaster absent,15442free; không xóa
DB/artifacts, chỉ dừng process thuộc test. Focused cũng exit0/stopped.

Thay đổi riêng lượt này: hai file test, báo cáo này và `memory.md`; không
sửa runner hoặc bất kỳ code cũ. Git `feat/clan-member-onboarding`, HEAD
`7043e8c96d20b78eb1de05a8ed9ef2f3b0104a72`,12tracked modified/46untracked
entries gồm thay đổi có sẵn,0staged/research tracked0. `git diff --check`
PASS, chỉ cảnh báo LF/CRLF có sẵn. Không commit/push hoặc áp schema lên DB
đang dùng. Chưa nghiệm thu toàn M03 từ các kết quả riêng ở trên.

## Giới hạn

Đối chiếu [checklist M03](report-ops-m03-acceptance-checklist.md):

| Gate/case | Bằng chứng của lượt này | Phần chưa được nghiệm thu |
|---|---|---|
| G02, T15/T16 | Phân biệt attempt đã commit với số case/history/audit/charge trước và sau kill | Không thay toàn bộ HTTP retry/projection/restore acceptance |
| G03/G11, T13/T22 | Hai JVM component/JDBC, slot shared và restart thật | Chưa hai HTTP backend/JWT, topology hoặc recovery |
| T21 | Permit còn lại sau EOF/kill, instance mới bị chặn completion | Không có cơ chế reclaim/reconciliation được cấp quyền |
| T31 | Không có test stale restore mới | NO-GO nếu thiếu watermark/journal/coverage đáng tin cậy |
| G04/G12 | Không đổi counter retention hoặc policy vận hành | Cleanup/100000 charges/retention/operator/rollout vẫn thiếu |

Sáu ca MP không được cộng thành PASS cho toàn bộ T01..T32 hoặc 18 native
acceptance đề xuất trước đây. So sánh số hàng sau kill không phải full
fingerprint của từng case hay chứng minh xóa dữ liệu trên mọi bản sao.

Process chết không chứng minh mọi công việc bên ngoài đã dừng an toàn để
reclaim. Các permit bị bỏ lại được giữ cố ý trong DB TEMP; không thêm TTL,
PID-based reclaim, orphan recovery, script xóa hoặc quyền operator mới.

Chưa kiểm thử hai HTTP backend Report, stale-restore reconciliation,
cleanup/capacity 100000 committed charges, native Asia/Ho_Chi_Minh hoặc SLA.
Transport/header/connect/pool/thread/queue và query/history cost còn các
giới hạn đã ghi trong báo cáo transport. M01/M02/M04/M05 vẫn chưa đủ duyệt
vận hành; không dùng kết quả component này để mở Report/Sharing thật.
Default intake/key503, assessmentUNKNOWN và actionunsupported giữ; không
diễn giải thành mọi own-content read đều503.

Log PostgreSQL còn WARN của phiên bản Flyway hiện có về mức hỗ trợ PG16.
Migration/validation thực chạy trong các lượt PASS không thay chứng nhận
upstream hoặc mọi môi trường PG16. Không nâng dependency để che cảnh báo
trong task chỉ kiểm thử này; main/POM giữ nguyên.

Evidence chỉ giữ trong root TEMP riêng có ACL của runner, không áp retention
48 giờ cho artifact/Report/Sharing hoặc tuyên bố TEMP là kho lưu bền vững.
Không thay DB đang dùng, IntelliJ 8080, ERD, research, commit hoặc push.

# M03-TEST-01 - Thông số đã duyệt cho test

Ngày 15/10/2026. **ĐÃ DUYỆT THÔNG SỐ TEST; KHÔNG LÀ PHÊ DUYỆT VẬN HÀNH.**

Lúc chốt24P chưa có schema approval. Người dùng đã duyệt foundation riêng sau
đó: bốn bảng/V9-freshV6/guard6, chỉ PG16 TEMP mới. Theo dõi implementation và
actual test tại [verification](report-ops-m03-quota-foundation-verification.md).
Các giá trị P01..P24 bên dưới không đổi; intake/limiter activation vẫn đóng.

Cập nhật tiếp: admission adapter test-only đã được triển khai theo P01..P24;
xem [báo cáo admission](report-ops-m03-admission-verification.md) để phân biệt
kết quả thực chạy với transport/recovery và mọi gate vận hành chưa hoàn tất.

Người dùng trả lời đồng ý cho bộ M03-TEST-01 được trình bày trong chat.
Approval chỉ áp dữ liệu giả, backend loopback riêng và PostgreSQL 16 TEMP mới;
không mở Report thật, không dùng DB hiện tại hoặc restart IntelliJ 8080.

## 1. Giá trị được duyệt

| ID | Hạng mục | Giá trị/phạm vi đã duyệt |
|---|---|---|
| M03-P01 | Môi trường/store | Dữ liệu giả, backend loopback riêng, PostgreSQL16 TEMP dùng chung tối đa hai JVM; H2 không là durability/concurrency proof |
| M03-P02 | GET theo user | Token bucket nạp 60 token/phút, burst 10 |
| M03-P03 | POST theo user | Bucket chung cho submit/replay/start/conclusion, nạp20/phút, burst5 |
| M03-P04 | Pre-auth theo peer | Token bucket nạp300/phút, burst30 |
| M03-P05 | Tổng request Report | Token bucket nạp600/phút, burst60 cho toàn deployment test |
| M03-P06 | Case mới/user+clan | Tối đa5/giờ và10/24giờ, cửa sổ trượt |
| M03-P07 | Case mới/user mọi clan | Tối đa20/24giờ, cửa sổ trượt |
| M03-P08 | Case mới/clan | Tối đa100/24giờ, cửa sổ trượt |
| M03-P09 | Case mới/toàn đợt test | Tối đa1000/24giờ, cửa sổ trượt, không chia quota lại cho mỗi JVM |
| M03-P10 | Case còn mở/user+clan | Tối đa3, tính PENDING/REVIEWING trong scope MVP |
| M03-P11 | Request đồng thời | Tối đa4/user và16 cho toàn deployment test, không phải16 mỗi JVM |
| M03-P12 | Body create/start/conclusion | 32/4/16 KiB, giữ validation DTO/raw String hiện có |
| M03-P13 | Headers | Tổng16KiB, một header8KiB, tối đa64 header |
| M03-P14 | URI/query | URI4KiB, query2KiB; cách đo ở connector/filter cần test, không tự nhân trần theo lớp |
| M03-P15 | Đọc body | Idle2giây, absolute5giây; idle không thay absolute |
| M03-P16 | Execution budget | 10giây/request; không suy timeout đã rollback hoặc worker đã ngừng |
| M03-P17 | DB timeout | statement3giây, chờ khóa1giây; chỉ session/transaction test riêng, không sửa PostgreSQL global |
| M03-P18 | Response | Tối đa1MiB, không cắt nội dung/list âm thầm để trả success |
| M03-P19 | Encoding | UTF-8, không nhận body nén |
| M03-P20 | Dung lượng quota store | Tối đa20000 counter keys,100000 sự kiện tính quota |
| M03-P21 | Lưu dữ liệu counter giả | Dự kiến48giờ, không xóa budget còn hiệu lực; không áp cho Report thật, DB/dump/log cũ hoặc Sharing |
| M03-P22 | Accounting | Case chỉ tăng khi commit; replay+0case nhưng vẫn chịu attempt limit; domain rollback không hoàn attempt đã nhận |
| M03-P23 | Lỗi | 429quota hết,413body vượt cap,503store không khả dụng; không fallback allow |
| M03-P24 | Giới hạn approval | Report thật vẫn đóng, schema quota phải duyệt riêng trước code; không commit/push |

KiB=1024byte, MiB=1024KiB. Token bucket mô tả tốc độ nạp và sức chứa burst,
không phải trần cứng trong mọi cửa sổ60giây. Các quota case mới là cửa sổ trượt
1giờ/24giờ, không reset lúc0giờ, deploy, đổi key hoặc case terminal.

Các số này là điểm khởi đầu cho kiểm thử, không phải SLA, số đã benchmark hoặc
chuẩn bắt buộc cho production. Không biến approval thông số thành quyền truy
cập/quản trị hay cho phép DDL trên database hiện tại.

## 2. Những mục chưa được approval này chốt

- Thiết kế bảng/index/constraint/trigger, migration, guard và thay đổi Java.
- Điểm thời gian tuyến tính hóa quota trong transaction, DB clock/backward-clock
  behavior và thuật toán số học token. Không dùng submitted_at từ JVM rồi tự
  coi là clock quota chung của hai JVM.
- Header/connect/pool-acquisition deadline, số connection/thread/queue; không
  tự lấy default framework hay số Sharing để lấp các mục còn trống.
- Số history/context rows được phép materialize, tổng open-case/storage cap
  ngoài P10 và cost cap cho count/query; response1MiB chưa giải quyết hết Q07.
- Batch/interval cleanup, quyền thực hiện và recovery orphan in-flight permit;
  không có scheduler/purge job hoặc hạn xóa evidence mới được tạo bởi approval.
- Topology production/proxy/TLS/peer-retention, M01 nhân sự/kênh/quyền, M02
  retention/key/backup thật, M04 provenance/action và M05 activation/rollout.
- Hành vi ingress431/414/408/connection-close và Retry-After đầy đủ phải test
  theo runtime; chưa có error factory mới trong source.

Trong loopback, nhiều client có chung TCP peer nên chung P04. Không tin XFF hay
Forwarded để né giới hạn. Quyền/case scope vẫn dựa principal và ACL hiện có,
không IP, tên vai trò hoặc lời khai của client.

## 3. Bằng chứng lịch sử trước schema approval

[Thiết kế schema](report-ops-m03-quota-schema-plan.md) là đề xuất cần duyệt riêng.
Chưa tạo bảng/migration hoặc cài positive policy. Sau approval schema/scope mới
implement và test, giữ [contract M03](report-ops-m03-abuse-resource-contract.md)
và [32ca M03](report-ops-m03-acceptance-checklist.md) không tự chuyển thành PASS.

Phiên này chỉ docs/memory. H2 fast `mvn clean install` JVM UTC/halt-on-DDL-error,
provider mock trên snapshot TEMP: **1782/1782 PASS,129suites,0failure/error/skipped,
BUILD SUCCESS**,08:59,runner exit0. XML/log/summary khớp,799source inputs giữ nguyên,
cả17SQL;20file native-tagged bị loại trừ rõ, không coi H2 là native acceptance.
Không native PostgreSQL/curl/quota runtime test mới hoặc real provider.

Evidence tại `%TEMP%\vietlineage-report-m03schema-1792058920825\summary.json`
và `h2-fast.log`, root hạn chế ACL/vẫn lưu.48giờ của P21 không là hạn xóa bộ
evidence này/Sharing, không tạo purge/job hoặc tuyên bố đã physical disposal.

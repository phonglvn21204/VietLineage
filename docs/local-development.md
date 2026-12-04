# PostgreSQL, MinIO và dữ liệu demo local

Docker Compose chạy backend Java 17, PostgreSQL 17 và MinIO; hai service một lần tạo bucket và seed dữ liệu. Chỉ mở cổng trên loopback. Database và object lưu ở named volumes của project `vietlineage-local`.

## Khởi động

Từ thư mục gốc dự án, bật Docker Desktop rồi chạy:

```powershell
powershell -ExecutionPolicy Bypass -File .\scripts\Start-LocalDev.ps1
```

Script sinh `.env.docker` ở lần đầu, giữ nguyên file ở các lần sau. File này được Git và Docker build context bỏ qua; chứa các giá trị ngẫu nhiên cho DB, MinIO, JWT, OTP và mật khẩu demo. Script không đọc hoặc sửa `.env` của dự án. Nếu mất `.env.docker` nhưng volumes còn tồn tại, khôi phục file gốc trước khi khởi động; script không tự đổi thông tin đăng nhập của dữ liệu đã có.

Lần đầu cần tải dependencies và build MinIO từ source nên lâu hơn các lần sau. MinIO pin release `RELEASE.2025-10-15T17-29-55Z`, mc pin `RELEASE.2025-08-13T08-35-41Z`; dùng [source distribution chính thức](https://github.com/minio/minio#source-only-distribution), không cần image MinIO cũ đã mất tag. Backend dùng Maven cache trong Docker build.

| Dịch vụ | Địa chỉ / thông tin |
|---|---|
| API | http://localhost:18080 |
| Swagger | http://localhost:18080/swagger-ui/index.html |
| Health | http://localhost:18080/actuator/health |
| PostgreSQL | localhost:15432; database `vietlineage_local`; user `vietlineage`; password tại `LOCAL_DB_PASSWORD` |
| MinIO S3 | http://localhost:19000 |
| MinIO Console | http://localhost:19001; user `vietlineage-local`; password tại `LOCAL_MINIO_PASSWORD` |

Các port có thể đổi bằng bốn biến `LOCAL_*_PORT` trong `.env.docker` rồi chạy lại script. Presigned URL dành cho máy chạy Docker; nếu cần truy cập từ máy khác, cấu hình lại binding và hostname được ký.

## Tài khoản và dữ liệu giả lập

Ba tài khoản ACTIVE, đã xác minh email, dùng chung mật khẩu tại `LOCAL_DEMO_PASSWORD`:

| Email | Quyền |
|---|---|
| `owner@vietlineage.test` | Chủ clan/cây, sửa settings và hồ sơ |
| `reader@vietlineage.test` | Thành viên ACTIVE, đọc dữ liệu MEMBERS_ONLY |
| `outsider@vietlineage.test` | Không thuộc clan; dùng kiểm tra từ chối truy cập |

Không gửi email/SMS khi seed; mật khẩu lưu BCrypt bằng pgcrypto. Resend chỉ gửi khi tiến trình được cấu hình `RESEND_API_KEY` và `RESEND_FROM_EMAIL`. Trên Render, đặt hai biến này ở Environment của backend; `RESEND_FROM_EMAIL` phải là sender thuộc domain đã xác minh trong Resend. Không dùng lại `MAIL_HOST`, `MAIL_PORT`, `MAIL_USERNAME` hoặc `MAIL_PASSWORD`.

| Cây | ID | Vocabulary / chiều cháu | Base ID hồ sơ |
|---|---:|---|---:|
| Demo Bắc | 900001 | NORTHERN / CHAU | 901000 |
| Demo Trung | 900002 | CENTRAL / CHAU | 902000 |
| Demo Nam | 900003 | SOUTHERN / CON | 903000 |

Cả ba cây dùng `PARENT_ORDER` và cùng một gia đình hư cấu, mỗi cây 28 hồ sơ. Không có quản lý nhánh/chi hoặc trưởng chi.

Ba cây là fixture so sánh cấu hình mặc định; một cây thực tế vẫn có thể chọn vùng trong từng request bằng `kinshipVocabulary` và `kinshipJuniorAddress`, không cần sao chép hồ sơ hoặc đổi settings.

ID người = base + số dưới đây. Ví dụ An ở Demo Bắc là **901019**, Hồng là **901014**; ở Demo Nam lần lượt **903019**, **903014**.

| Số | Người / vai trò |
|---:|---|
| 1, 2 | Đức, Mai — ông bà nội |
| 3, 4 | Bình, Lan — cha mẹ của An |
| 5, 6, 7 | Hùng, Hoa, Nam — anh/em của cha |
| 8, 9, 10 | Thu, Hạnh, Tuấn — phối ngẫu của Hùng, Nam, Hoa |
| 11, 12 | Phúc, Hương — ông bà ngoại |
| 13, 14, 15, 16 | Thành, Hồng, Hải, Ngọc — anh/chị/em của mẹ |
| 17, 18 | Yến, Sơn — phối ngẫu của Thành, Hồng |
| 19, 20 | An, Anh — anh em ruột |
| 21 | Bảo — con Hùng/Thu, anh em họ của An |
| 22 | Vy — con nuôi của Bình/Lan; FAMILY có cơ sở nuôi, BLOOD không dựng tuyến sinh học |
| 23 | Hoài Linh — mất tích, chưa có ngày sinh/giới tính; không đoán anh/em |
| 24 | Người chưa rõ tên — hồ sơ RESTRICTED, chỉ owner đọc |
| 25 | Cường — hồ sơ archived; cạnh cha của An DISPUTED không dùng suy luận |
| 26, 27 | Long và mẹ Liên — Long cùng cha khác mẹ với An, không tự suy hôn phối |
| 28 | Khang — sinh đôi cùng ngày với An, chưa có nguồn thứ tự |

Tổng seed: **3 cây, 84 hồ sơ, 129 quan hệ, 21 nguồn thứ bậc, 3 alias và 3 evidence metadata**. Đức/Phúc là DECEASED; ngày giỗ của Đức giữ ngày/tháng âm không năm. Các ngày sinh chỉ biết năm được ghi precision YEAR, không tạo ngày sinh 01/01 giả. Có alias “Bé An” để thử search không dấu.

Seed nằm ngoài Flyway tại `docker/seed.sql`, chỉ chạy sau backend healthy: Flyway V1 đã migrate và Hibernate validate xong. Không thay V1. Seed chặn database khác `vietlineage_local`, dùng transaction, giữ các bản ghi đã tồn tại và cập nhật sequences để API tạo mới không trùng ID. Chạy lại không reset hồ sơ/settings/password đã sửa.

Ví dụ tra quan hệ sau khi login lấy Bearer token:

```text
GET /api/v1/family-trees/900001/members/search?q=tran%20minh%20an
GET /api/v1/family-trees/900001/kinship?fromMemberId=901019&toMemberId=901014&mode=BLOOD
GET /api/v1/family-trees/900003/kinship?fromMemberId=903019&toMemberId=903018&mode=FAMILY
GET /api/v1/family-trees/900001/kinship?fromMemberId=901019&toMemberId=901014&mode=BLOOD&kinshipVocabulary=SOUTHERN&kinshipJuniorAddress=CON
GET /api/v1/family-trees/900001/kinship?fromMemberId=901019&toMemberId=901018&mode=FAMILY&kinshipVocabulary=SOUTHERN&kinshipJuniorAddress=CON
```

Trường hợp tra Hồng về vai vế: Bắc gọi Hồng là bác, Trung/Nam gọi dì. Trường hợp tra Sơn ở Demo Nam: gọi Sơn là dượng, chiều ngược gọi con; mô tả vẫn cháu qua phối ngẫu. READ không được phép trả 404 để giữ scope, không tiết lộ dữ liệu của cây/hồ sơ khác.

Hai request có parameter dùng cùng cây Demo Bắc nhưng gọi Hồng là dì và Sơn là dượng, chiều ngược gọi con. Không truyền parameter sẽ trở lại cấu hình Bắc/CHAU đã lưu. Mỗi parameter có fallback riêng; response trả cấu hình đã dùng. DESCRIPTIVE vẫn giữ mô tả và nhãn tùy chỉnh gia đình vẫn ưu tiên preset; xem [API contract](genealogy-search-api-contract.md).

## Hai bucket S3

- `vietlineage-media`: tải ảnh qua API storage; cho phép GET public để thử avatar/media local.
- `vietlineage-evidence`: private, bật versioning; init ghi một object thử và kiểm anonymous GET trả 403 trước khi backend dùng `STORAGE_PRIVATE_BUCKET_CONFIRMED=true`.

SDK backend truy cập `http://minio:9000`; presigner ký `http://localhost:19000` để URL dùng được ở browser/Postman. Hai endpoint tách qua `STORAGE_S3_ENDPOINT` và `STORAGE_S3_PRESIGNER_ENDPOINT`; không thay hostname sau khi ký vì sẽ sai chữ ký. `STORAGE_S3_PATH_STYLE=true` áp dụng cho cả client và presigner. Cấu hình mặc định của ứng dụng vẫn là false và endpoint ký fallback về endpoint cũ. [AWS S3Presigner](https://docs.aws.amazon.com/java/api/latest/software/amazon/awssdk/services/s3/presigner/S3Presigner.html) yêu cầu tắt checksum validation khi cấu hình presigner riêng; config đã giữ điều kiện này.

Luồng evidence: tạo metadata → upload-url → PUT đúng requiredHeaders → verify-file dùng expectedVersion được trả → download-url sau kiểm quyền. Verify dùng HEAD và conditional Copy sang key `evidence/` chưa từng ký PUT. Signed GET đọc được, GET không chữ ký vẫn bị từ chối.

## Kiểm tra và quản lý stack

```powershell
python -u .\scripts\smoke-local-dev.py
docker compose --env-file .env.docker ps --all
docker compose --env-file .env.docker logs backend seed minio-init
docker compose --env-file .env.docker run --rm --no-deps seed
docker compose --env-file .env.docker down
```

`down` dừng stack và giữ volumes. Script smoke không in password/JWT/signed URL; mỗi lần tạo một ảnh public và một evidence riêng để tránh ghi đè file đã VERIFIED. Vì vậy số evidence/object tăng sau khi chạy smoke; seed ban đầu vẫn có 3 evidence metadata.

Nếu muốn chạy backend bằng IDE, chỉ dựng hạ tầng bằng `Start-LocalDev.ps1 -InfrastructureOnly`. Cấu hình profile `postgres`, DB_URL=`jdbc:postgresql://localhost:15432/vietlineage_local`, DB_USER=`vietlineage`, DB_PASS/JWT_SECRET/OTP_PEPPER từ các biến tương ứng trong `.env.docker`. Storage dùng endpoint và presigner-endpoint `http://localhost:19000`, region `us-east-1`, path-style true, bucket/access key/secret như Compose. Sau khi IDE migrate xong, dùng lệnh seed ở trên (`--no-deps`). Nếu Docker backend đang chạy, dừng riêng service `backend` trước khi đổi sang IDE. Script không tự import `.env.docker` vào tiến trình IDE.

## Kết quả thực chạy ngày 04/10/2026

- `mvn clean install`: H2 **741/741** và PostgreSQL 17.10 Docker **741/741**, 72 suite, 0 fail/error/skip mỗi môi trường. Regression dùng DB riêng `vietlineage_local_regression_20261004`, không dùng DB demo.
- Build backend bằng Java 17 trong Docker thành công; backend/DB/MinIO healthy, init và seed exit 0; fresh V1 migrate rồi Hibernate validate.
- Smoke API/MinIO thật **30/30 PASS**: login ba quyền, search/alias, scope, vùng miền/hai chiều, thiếu thứ bậc/sinh đôi, half siblings, adoption BLOOD/FAMILY; public PUT/GET và private PUT/HEAD/Copy/signed GET, anonymous GET và outsider bị chặn.
- Chạy lại seed vẫn 3 cây/84 hồ sơ, không nhân bản; chạy seed sang DB regression bị chặn với exit 3.

Đây là kết quả local; không thay cho kiểm bucket S3/R2 triển khai thật, migration dữ liệu thực tế hoặc kiểm lịch âm. Không commit/push trong phiên triển khai.

## Parameter xưng hô ngày 05/10/2026

GET kinship chọn vùng/cách gọi cháu theo request đã có 17 HTTP test mới; focused query/settings **42/42**, full H2 `mvn clean install` **758/758 PASS**, 73 suite, 0 fail/error/skip. Script smoke thêm 3 check để so sánh cách gọi trên cùng cây và chứng minh cấu hình mặc định giữ nguyên; Python syntax PASS.

PostgreSQL và smoke script cập nhật chưa chạy vì Docker Desktop lỗi boot ở socket `dockerInference` (`The file cannot be accessed by the system`). Không reset volumes/settings. Sau khi Docker hoạt động lại, chạy `Start-LocalDev.ps1` để build backend mới rồi `python -u scripts/smoke-local-dev.py`. Kết quả 741/30 ngày 04/10 ở trên là lịch sử, không phải kết quả cho parameter mới.

# Chuyển khoản thử từ màn QR

Người đóng góp bấm **Mô phỏng giao dịch** (không nhập tài khoản gửi) và chờ trạng thái donation được xác nhận bằng IPN hoặc đối soát SePay thông thường. Chỉ hỗ trợ Bank Hub Sandbox với tài khoản nhận chính; giao dịch vào tài khoản ảo VA không được mô phỏng vì API tạo giao dịch không có trường chọn VA.

Client mới không gửi số tài khoản nguồn. Trường legacy tùy chọn gồm 6–32 chữ số vẫn được chấp nhận và giữ nguyên trong lịch sử/idempotency của client cũ. [API giả lập chính thức của SePay](https://developer.sepay.vn/vi/bankhub/api/api-giao-dich/gia-lap-giao-dich) nhận tài khoản nhận, chiều giao dịch, số tiền và nội dung; không xác minh hay trừ tiền tài khoản gửi. FE không gửi credentials hoặc gọi provider trực tiếp.

## API

JWT, `Cache-Control: no-store`, chỉ donor của donation được đọc/tạo lần thử. Owner không được tạo thay donor. Người ngoài nhận 404. Không nhận query parameter.

| Method | Path | Kết quả |
| --- | --- | --- |
| GET | `/api/v1/donations/{donationId}/sandbox-payments` | `ApiResponse<{enabled,environment,attempt}>` |
| POST | Cùng path | `ApiResponse<SandboxPaymentResponse>`, HTTP 200; bắt buộc `Idempotency-Key` và JSON |

POST mới nhận `{"expectedVersion":0}`; `senderAccountNumber` tùy chọn cho client cũ. Không nhận số tiền, ngân hàng, tài khoản nhận, mã donation hoặc môi trường từ client. BE đọc các giá trị đó từ payment intent và kiểm tra lại tài khoản liên kết, quyền thành viên, version, trạng thái, hạn hiệu lực dưới khóa tài chính. LIVE hoặc provider bị tắt trả 503, không gọi SePay.

Response attempt gồm `id,status,senderAccountNumber,amount,issuedAt`; sender có thể null/vắng nếu không được nhập; thời gian nghiệp vụ ở UTC+7 như payment intent. GET trả `attempt:null` khi chưa thử.

## Chống trùng và đối soát

Mỗi donation tối đa một attempt, ghi bền vững `SUBMITTING` trước khi gọi provider ngoài transaction. Cùng key/nội dung phát lại kết quả cũ; key khác hoặc đổi nội dung trả 409. Khóa unique ở DB bảo vệ request đồng thời. Snapshot không được sửa/xóa, chỉ cho phép một lần chuyển từ `SUBMITTING` sang `SUBMITTED` hoặc `UNKNOWN`.

`SUBMITTED` chỉ nói SePay đã nhận POST. Timeout, phản hồi không hợp lệ hoặc BE dừng sau POST không cho phép tự gửi lại giao dịch; dùng GET và theo dõi donation. `UNKNOWN`/`SUBMITTING` không có nút tạo lần thử mới. Không tự suy ra giao dịch thất bại hoặc đã nhận tiền.

Không có đường ghi receipt mới: IPN/worker/reconciliation và các guard receipt hiện tại tiếp tục quyết định `SUCCESS`, journal và tổng thu. Bấm nút, quét QR hoặc nhận HTTP 200 từ simulator đều chưa xác nhận đóng góp.

## Migration và chạy thử

Bản đơn giản hóa: thêm migration nullable sender (canonical/local/committee V39, fresh V35, local fresh V36), giữ nguyên bản ghi cũ và trigger. Cập nhật target đúng lịch sử đang dùng sau backup/rehearsal; không chuyển lineage.

Bốn bản SQL mới byte-identical: canonical legacy V24, local legacy V24, canonical fresh V20, local fresh V21. Không sửa migration đã áp. Target source local legacy là 24; target `.env` của DB đang chạy chỉ đổi khi rollout được duyệt. Cần backup/restore rehearsal trước khi áp DB hiện tại.

Kiểm thử browser HTTP/H2 thật chạy riêng bằng Java 21, compile release 17:

```powershell
mvn clean install '-Dtest=SandboxPaymentBrowserIT#realBrowserUsesNormalLoginAndWaitsForAuthenticatedIpn' '-Ddonation.sandbox.browser=true' '-Ddonation.sandbox.fe-root=E:/SEP490_FE/VietLineage---FrontEnd' '-Dvietlineage.build.directory=E:/SEP_490/target/sandbox-payment-live-build' '-Duser.timezone=UTC'
```

Harness đăng ký, xác minh OTP và đăng nhập bình thường; chỉ email delivery và SePay được mock. Spring dùng H2 memory riêng, FE Vite 5181 riêng, không chạm DB/ngrok/provider thật. Chrome phải có sẵn. Không chạy harness vào DB dùng chung hoặc thay thế config chính bằng fixture.

## Kết quả ngày 16/11/2026

- BE final `mvn clean install`, JDK21/release17/UTC, loại tag `postgres-concurrency`: **2676/2676 PASS**, 0 failure/error/skip. Native PostgreSQL16 riêng: **32/32 PASS** (4 lineage, 15 finance, 13 simulator/guard/race). Đợt đã đóng được tái hiện đỏ 409/200 trước khi dùng lại gate `DonationFinancialService.instructions` dưới transaction. Guard VA và hạn hiệu lực đã kiểm thử.
- Browser thật với HTTP/H2 riêng: **1/1 PASS**, đăng ký/OTP/login thật, provider mock, chỉ IPN xác nhận 100000đ. Đã xem screenshot 1280×720 có đầy đủ form và nút. Chưa nghiệm thu POST tới SePay thật từ nút mới.
- FE 7 gates: typecheck/lint/unit/build/build:mock/check:api-build PASS, **1197/1197 unit PASS**. Full format còn **802 file** chưa đạt; 8 file trực tiếp đã kiểm Prettier riêng. SePay browser **15/15 PASS**. Toàn bộ 50 API specs: **301 PASS / 6 SKIP / 20 FAIL**; 18 ca trùng lượt trước, 2 calendar-motion mới trong broad run chạy lại riêng **2/2 PASS**. Không sửa calendar hoặc tuyên bố toàn FE xanh.
- User đã duyệt áp V24 và chạy BE8080. Backup custom **658021 bytes**, TOC/restore trên cùng PostgreSQL có xác thực PASS. Java17 rehearsal V23→24 giữ nguyên 23 history rows và số liệu. Main đã áp V24, `.env` target24, BE8080 final PID21388, Java17.0.16, profile `postgres,postgres-donation-local`. Restart bản cuối giữ nguyên cả 24 history rows và số liệu: 5 donations, confirmed20000đ, refunded0. Không tạo provider transaction trong DB main.
- FE5173 đang chạy, proxy8080 và đã đọc component mới. Ngrok giữ domain đã cấu hình, đổi upstream18086→8080; public IPN thiếu key trả401 đúng. Không sửa credentials/kho file. Bản sao rehearsal đã dọn, giữ backup ACL riêng; PostgreSQL16 testcontainer đã dừng. Không commit/push.

Evidence trong `target/`: `sandbox-payment-final-clean-install.log`, `sandbox-payment-native-final.log`, `sandbox-payment-live-final.log`, `sandbox-payment-live-result.json`, `sandbox-payment-live-1280.png`, `sandbox-fe-gates.json`, `sandbox-fe-api-comparison.json`, `sandbox-payment-clone-result.json`, `sandbox-payment-main-result.json`, `sandbox-payment-backup.json`, `sandbox-payment-ngrok-result.json`.

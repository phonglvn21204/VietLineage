# Sửa IPN Sandbox và tự phục hồi lỗi giờ máy — 16/11/2026

Ảnh người dùng cho thấy attempt đã SUBMITTED nhưng donation6/7 vẫn PENDING. Read-only DB và ngrok xác định hai lỗi riêng: callback thật chứa thêm `id` (number) và `bank_account_id` (string) nên parser trả400; polling đã nhận được giao dịch nhưng OS chậm khoảng172giây làm receipt trả INVALID_BANK_TIME. Worker cũ chỉ quét RECEIVED nên các lỗi thời gian đã chuyển REVIEW_REQUIRED không được thử lại.

## Thay đổi

- `SePayIpnValidator`: nhận thêm hai metadata đã quan sát từ Sandbox, kiểm kiểu/giới hạn, không dùng chúng thay `bank_account_xid` hoặc `transaction_id`. Vẫn chặn unknown field, duplicate JSON, payload quá lớn và canonical identity bị thiếu. Metadata không đổi digest nên IPN/polling cùng giao dịch vẫn chống trùng.
- `SePayBankEventRepository` và `SePayDonationServiceImpl`: worker dùng phần batch còn lại, tối đa100 tổng, để tìm REVIEW_REQUIRED/INVALID_BANK_TIME chưa có reviewedById/reviewReason, có bank time đã tới và nằm trong issuedAt/expiresAt của intent. Sau khóa event, service kiểm lại điều kiện này và chạy nguyên pipeline apply/receipt. Account, amount, transaction, campaign và unique journal vẫn kiểm như cũ; không sửa bank timestamp, không xác nhận giao dịch tương lai, không tự mở lại quyết định Owner hoặc tự xử lý lỗi khác.
- Windows Time đã bật Running/Automatic theo quyền user đã cho trước. Lệnh resync riêng báo không có dữ liệu NTP; không dùng exit code0 để kết luận đồng bộ thành công. HTTPS Date của SePay và Google được kiểm độc lập: OS lệch dưới1giây trước/sau reboot. Không nới guard tương lai của receipt.

Tài liệu [IPN Bank Hub](https://developer.sepay.vn/vi/bankhub/thong-bao-bien-dong-so-du) vẫn mô tả12field; hai metadata bổ sung ở đây được lấy từ callback Sandbox thực tế đã quan sát, không suy từ schema Webhooks của sản phẩm SePay khác.

## Kiểm thử và chạy local

- Red trước sửa:2ca,1failure +1error (không tự phục hồi clock error; callback metadata bị từ chối).
- Máy reboot18:44 làm green/native đầu bị ngắt; không tính lượt đó là PASS. Đã bật lại đúng2container main/test, FE5173/ngrok và mở IntelliJ.
- `mvn clean install -Dtest=SePayIpnValidatorTest,SePayDonationIntegrationTest,SePayReconciliationIntegrationTest,SandboxPaymentIntegrationTest,SePayRefundIntegrationTest`, JDK21/release17/UTC/haltDDL: **70/70 PASS**,0failure/error/skip. Gồm parser/canonical authority, metadata malformed, IPN/poll replay, tự phục hồi, không vượt quyết định Owner, không credit time ngoài cửa sổ hoặc amount mismatch.
- PostgreSQL16 owned DB `sepay_native`, port15458, usersepay_test: **17/17 PASS** qua HTTP, gồm các regression trên và receipt/ACL/provenance. Đây là selection native, không phải full suite. Không chạy lại FE hoặc full BE2676 của lượt feature trước vì không sửa FE và chỉ thay3class BE liên quan.
- Chạy đúng cấu hình **VietLineage Local (SePay history)** trong IntelliJ bằng computer-use, Java17.0.16/PID2268/8080; không tạo thêm BE nền. Source target/classes có query mới, Swagger200. Profile postgres,postgres-donation-local, schema24 giữ nguyên; không SQL migration/repair, không đổi `.env` credentials.
- Worker tự CONFIRMED events2/3/4, donation2=30000đ,6=200000đ,7=100000đ thành SUCCESS, reviewedById đều null. Mỗi donation có đúng1SEPAY entry. Tổng confirmed350000đ, refunded0 (trước đó20000đ). Không dùng nút Owner MATCH hoặc SQL đổi trạng thái.
- Đã GET xác minh transaction7 từ SePay Sandbox rồi replay payload canonical lưu từ event qua ngrok, thêm metadata ID đại diện để smoke shape. Public callback trả200/success:true; tổng tiền và số bút toán vẫn giữ nguyên. Không tuyên bố đây là delivery gốc byte-identical; provider detail không trả metadata ID. Không tạo thêm transaction provider mới.
- FE5173/ngrok domain cũ đã bật lại, upstream8080 đúng. Testcontainer đã dừng; main DB/IDE BE/FE/ngrok giữ chạy. User cần đăng nhập lại sau reboot, xem các khoản đã SUCCESS. Không commit/push.

Evidence `target/sepay-ipn-clock-{red,focused-after-reboot,native-after-reboot}.log`, `sepay-clock-{verification,recovery-before,recovery-after}.json`, `sepay-ipn-public-replay-result.json`, `sepay-ipn-final-dedup.json`, `sepay-recovery-runtime.json`. Các log trước reboot dở dang được giữ, không cộng vào số PASS.

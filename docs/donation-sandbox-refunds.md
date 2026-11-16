# Hoàn tiền đóng góp trong SePay Bank Hub Sandbox

> **Migration sau hợp nhất Git 15/11/2026:** mặc định dùng legacy V22/fresh V18; bản local đã áp V19/fresh V16 được giữ trong profile `postgres-donation-local`. Xem [hai lịch sử migration](git-sync-2026-11-15.md); không đổi checksum hoặc repair.

Phạm vi này mô phỏng giao dịch tiền ra của tài khoản SePay Sandbox. Không tạo lệnh chi tiền thật, không xác nhận ngân hàng đã chuyển tiền tới tài khoản nhận hoàn. Chỉ khi inbox nhận đúng giao dịch provider đã ràng buộc với một lần mô phỏng thì sổ thử nghiệm mới cập nhật tiền đã hoàn, nguồn `SEPAY_SANDBOX`.

## Luồng sử dụng

1. Thành viên mở khoản đã nhận tiền, chọn **Yêu cầu hoàn tiền**. Nhập số tiền, lý do và ngân hàng/số tài khoản/tên chủ tài khoản nhận hoàn. Đây là thông tin tự khai, chưa được ngân hàng xác minh; không yêu cầu người quyên góp đăng ký SePay.
2. BE cố định thông tin nhận hoàn và lý do theo từng yêu cầu. Chỉ donor của khoản đó và Owner hiện tại được đọc. Owner thấy lý do đề nghị, nhập lý do duyệt/từ chối và có thể duyệt một phần. Thành viên có thể rút yêu cầu còn chờ duyệt.
3. Duyệt chỉ giữ lại số tiền cần hoàn, chưa cộng `refundedAmount`. Owner xác nhận chế độ thử nghiệm rồi chọn **Mô phỏng hoàn tiền**. Chỉ hiện thao tác khi BE xác nhận kết nối Sandbox.
4. BE lưu một attempt bền vững trước HTTP, gắn mã RF riêng, số tiền, tài khoản nguồn, người ra lệnh và request digest/key chống trùng. Sau đó gọi API `POST /v1/transaction/create` với `transfer_type=debit`. Không có HTTP provider dưới transaction/financial lock.
5. IPN hoặc polling nhập giao dịch thật từ provider Sandbox. Chỉ khớp debit đúng mã/amount/account/transaction/time và yêu cầu đã duyệt còn reservation mới ghi `SANDBOX_REFUND` cùng bank provenance, trạng thái request, số tiền, phiên bản và notice trong cùng transaction. Hoàn một phần hoặc toàn bộ đều giữ nguyên gross đã nhận.

Tài khoản nguồn hoàn tiền là tài khoản chính trong snapshot ngân hàng nhận đóng góp. Nếu QR dùng tài khoản định danh (VA), không dùng số VA làm tài khoản nguồn của giao dịch debit. Giao dịch sai tài khoản nguồn không được gắn vào khoản đóng góp.

Ví dụ gross100000, đã hoàn30000, còn reservation0: refunded30000 và net70000, donation vẫn SUCCESS/refundStatePARTIAL. Khi refunded=confirmed, donation REFUNDED; không xóa gross hoặc lịch sử cũ.

## Ràng buộc khi thất bại

- Retry cùng command/key/digest trả attempt cũ, không phát lại POST provider. Body khác với cùng key409.
- Timeout hoặc phản hồi provider không đủ tin cậy thành UNKNOWN. UI giữ trạng thái đang đối soát và khóa lần gửi mới. Không suy lỗi mạng là chưa tạo giao dịch.
- Mỗi request có tối đa một attempt chưa xác nhận. Không ghi hoàn manual hoặc giải phóng reservation khi còn attempt SUBMITTING/SUBMITTED/UNKNOWN.
- Sai tiền, tài khoản, transaction ID hoặc thời gian vào review; không tự hoàn. Debit thường không có attempt tương ứng vẫn IGNORED.
- Thời gian giao dịch còn ở tương lai trong cửa sổ attempt giữ inbox RECEIVED để retry, chưa cộng tiền; quá cửa sổ vào review. Không sửa đồng hồ Windows hoặc bỏ kiểm tra thời gian để giả lập thành công.
- Endpoint mô phỏng từ chối khi integration disabled hoặc môi trường LIVE. Nguồn tài chính `SEPAY_SANDBOX` và database guard chỉ chấp nhận evidence Sandbox; không mở proof store/manual bank policy đang đóng.
- Bank Hub debit chỉ cho thấy tiền ra từ tài khoản nguồn, không chứng minh tài khoản nhận hoàn. Vì vậy không dùng adapter này cho hoàn tiền LIVE. Một adapter chi/hoàn thật cần kiểm chứng đích nhận và trạng thái chuyển riêng.

## API

Các API tài chính hiện có vẫn dùng JWT, `Idempotency-Key`, `expectedVersion` và reason. Request/response không chứa credentials provider.

- `POST /donations/{id}/refund-requests`: thêm `destinationBankCode`, `destinationAccountNumber`, `destinationHolderName`; bắt buộc cho khoản có SePay intent. Giữ tương thích request manual cũ. Response list thêm ba field này cùng `requestReason`, `decisionReason`, nullable cho lịch sử cũ.
- `POST /donations/{id}/refund-requests/{requestId}/sandbox-transfers`: Owner, body `{expectedVersion,expectedRequestVersion,amount}`, header `Idempotency-Key`.
- `GET /donations/{id}/refund-requests/{requestId}/sandbox-transfers`: donor/Owner, trả các attempt cùng `environment=SANDBOX`, amount/status/transferCode.

## Schema và triển khai

Migration mới `V19__donation_sandbox_refunds.sql`, bản tương ứng fresh `V16__donation_sandbox_refunds.sql` byte-identical. Không sửa V1–V18 hoặc fresh V1–V15 đã có. Fresh upgrade target16 giữ guard PG16 và history prefix tường minh.

Migration bổ sung destination/reasons trên refund request và bảng durable attempt, unique active attempt/key/code, mở loại provenance Sandbox riêng, trigger snapshot bất biến và kiểm scope/nguồn/journal. Không backfill hoặc chuyển trạng thái lịch sử; field mới nullable cho dữ liệu cũ.

Áp dụng database đang dùng cần inventory, backup và xác nhận triển khai riêng theo memory.md. Chạy thử migration/restore và financial API trên database test mới trước. Chưa áp main chỉ bằng việc source hoặc test đã qua.

Ngày 14/11/2026, user đã duyệt rollout riêng cho DB local. Đã backup, áp V19 và chạy JAR đã test trên BE8080, FE5173 và ngrok attach. Có sẵn request1 hoàn10000đ từ donation1 đã nhận20000đ, đang REQUESTED; chưa duyệt hoặc gọi mô phỏng debit trên main. User chọn tự test bước Owner sau.

## Kiểm chứng ngày 14/11/2026

- Full BE clean install:2584/2584 PASS; PostgreSQL18.1 riêng:14/14 PASS. Các ca refund kiểm hoàn một phần/toàn bộ, replay/trùng, lỗi provider, sai amount/account/time/transaction, VA, quyền và destination.
- PostgreSQL16.15 riêng:9refund+4provenance/race PASS;1 native fresh-probe fail vì Docker listen_addresses khác guard127.0.0.1. Không sửa guard; JAR với profile fresh-upgrade bảo vệ đã chạy đủ16 migrations và Hibernate validate trên DB16 mới. Backup/restore fixture khớp sáu aggregate checks; không restore dữ liệu main vào DB trust test.
- FE unit1167 PASS; typecheck/lint/build API/mock/isolation PASS;12/12 browser cases refund/SePay tại1280×720 PASS. Full API contracts275 PASS/12 SKIP/3 FAIL ở cây gia phả; format toàn repo còn754 tệp baseline.
- Browser contracts dùng response chặn có chủ đích, provider trong BE tests được mock. Chưa nghiệm thu provider refund end-to-end hoặc hoàn tiền thật. Local mới kiểm request thật qua API; bước Owner do user tự test.

## Tài liệu provider

- [API giả lập giao dịch Bank Hub](https://developer.sepay.vn/vi/bankhub/api/api-giao-dich/gia-lap-giao-dich).
- [IPN Bank Hub](https://developer.sepay.vn/vi/bankhub/thong-bao-bien-dong-so-du).

# Cấu hình backend Clan Website

Ngày 2026-10-23. Implementation mới giữ 22 API/schema và quyền owner/member hiện có.

## Cấu hình

| Biến môi trường | Mặc định | Ý nghĩa |
|---|---|---|
| `WEBSITE_SHARING_ENABLED` | `false` | Bật policy chia sẻ và giới hạn request. Khi tắt, guest và thao tác mở chia sẻ trả 503 như trước. PRIVATE và thao tác thu hồi vẫn theo quyền hiện hành. |
| `WEBSITE_SHARING_PUBLIC_ENABLED` | `false` | Khi sharing bật, cho phép thêm PUBLIC. Nếu false, PUBLIC bị chặn cả lúc xuất bản lẫn truy vấn site/post/list/count của dữ liệu cũ; PROTECTED hoạt động. |
| `WEBSITE_SHARING_LIMITER_KEY` | trống | Base64 chuẩn của khóa ngẫu nhiên ít nhất 32 byte, độc lập với JWT_SECRET/OTP_PEPPER. Thiếu, sai định dạng hoặc tái sử dụng khóa làm startup thất bại khi sharing bật. |

Tạo và cấp khóa qua secret manager/kênh cấu hình riêng, không commit hoặc ghi log. Mọi instance dùng chung DB phải nhận cùng khóa. Không đặt giá trị thật trong collection hoặc ví dụ request.

## Hành vi

- Owner phải xác nhận audience khi publish; mã chỉ dùng cho website PROTECTED đã xuất bản hợp lệ.
- Giữ giới hạn code hiện tại: mặc định 7 ngày, tối đa 30 ngày, maxUses 1–1000; grant tối đa 15 phút và không dài hơn hạn mã. Không áp giới hạn local test 1 giờ/1 lượt lên policy triển khai.
- Cấp grant và tăng lượt dùng cùng transaction; mất response sau commit không hoàn lại lượt.
- Policy triển khai quyết định audience được bật. Nó không tự chứng minh đồng ý của chủ thể, rà PII trong text, hoặc triển khai cơ chế kiểm duyệt độc lập.
- Đổi visibility/unpublish/revoke tiếp tục dùng version/epoch và current owner. Các thao tác này không xóa dữ liệu vật lý.

## Giới hạn HTTP khi sharing bật

- Website 64 KiB; tạo/sửa post 1 MiB; exchange 4 KiB. Kiểm cả Content-Length lẫn số byte thực đọc, trước MVC chuyển body thành String.
- GET/HEAD không nhận body; từ chối Content-Encoding ngoài identity; response lỗi có no-store/no-referrer, không echo body/secret.
- Tomcat header tối đa 8 KiB, connection/upload idle timeout 5 giây. Cấu hình connector áp dụng toàn ứng dụng khi sharing bật, cần kiểm tương thích các endpoint khác trên staging.
- Idle timeout không phải giới hạn tổng thời gian request; ingress cần giới hạn tổng thời gian, connection/concurrency phù hợp môi trường. Chưa chứng minh chống slow-drip kéo dài.
- `server.forward-headers-strategy` phải NONE. Limiter dùng peer trực tiếp; sau reverse proxy, nhiều người có thể chung shard của proxy. Chưa cung cấp chế độ tin forwarded header theo danh sách proxy.
- Limiter giữ 129 dòng DB và 500/global, 30/shard mỗi 60 giây; không fallback memory khi DB lỗi. Các ngưỡng này không phải SLA công suất.

## Bật/tắt và thay khóa

Mặc định repository không bật sharing hoặc cấp khóa. Chỉ cấu hình môi trường đích sau khi kiểm policy nội dung, TLS/ingress, logging và backup theo hồ sơ OPS.

Đóng chia sẻ: chặn guest ingress trước, cấu hình `WEBSITE_SHARING_ENABLED=false`, restart toàn bộ instance có kiểm soát và xác minh guest 503. Unpublish/revoke theo owner API khi quyền và DB còn hoạt động. Không tự tạo quyền admin để vượt ACL.

Thay khóa: đóng ingress và dừng toàn bộ instance sharing trước khi thay, dùng một khóa mới chung rồi kiểm lại trước khi mở. Không rolling rotation với mixed keys; không reset budget. Key được đọc lúc startup, không có hot reload hay bộ điều phối rotation tự động.

Restore bắt đầu với sharing tắt và đối chiếu các revoke/unpublish sau backup trước khi mở lại. Công việc này chưa tự động hóa trong thay đổi hiện tại; không suy restore an toàn từ startup thành công.

## Kiểm chứng

Test mới gồm chọn policy theo cấu hình, thiếu/sai/tái sử dụng key, PUBLIC opt-in, key copy/close, forwarding guard, body chunked quá giới hạn và HTTP PROTECTED dùng policy thật cùng revoke/PUBLIC legacy exclusion. Provider mail/storage vẫn mock. LocalSharingTransport giữ giới hạn loopback cũ, dùng chung bộ đọc body bounded với filter triển khai.

Kết quả chạy thực tế ghi trong memory.md sau build; không xem danh sách test dự kiến là PASS. Chưa deploy, bật cấu hình thật hoặc thay DB đang dùng.

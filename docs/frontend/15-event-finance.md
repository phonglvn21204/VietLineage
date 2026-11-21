# 15 — Kế hoạch, thu tiền mặt, chi và quyết toán sự kiện

**Hướng dẫn kết nối đầy đủ cho FE (21/11/2026): [payload, quyền, version, 22 endpoint và DTO TypeScript](15-event-finance-integration.md).**

22 endpoint mới dưới `/api/v1/clans/{clanId}/events/{eventId}/finance`.

Hợp đồng, ví dụ JSON, trạng thái và quyền xem nằm tại [Event Finance BE](../event-finance-backend.md). Source chuẩn: EventFinanceController, EventFinanceInput và service/impl trong module/eventfinance.

- FE cần bổ sung màn dự toán theo hạng mục, thu tiền mặt, khoản chi và báo cáo/quyết toán. Lượt này chỉ triển khai BE.
- Event mới yêu cầu kế hoạch đã duyệt trước khi mở chiến dịch; event lịch sử giữ tương thích. Kế hoạch có thể mở thu tiền mặt khi không liên kết ngân hàng.
- UI phải tách trạng thái nhập phiếu, xác nhận tiền, giữ tiền chi và đã chi. Pending cash hoặc approved expense chưa được coi là thu/chi đã xảy ra.
- Dùng combined contributions cho Owner, own cash list cho donor; API donation cũ vẫn là khoản ngân hàng. Không dùng ID cash làm ID donation.
- Không diễn giải source OWNER_ATTESTED thành SePay xác nhận. Environment SANDBOX/LIVE thuộc kế hoạch và báo cáo; tiền thử không trộn vào nguồn LIVE.
- Khoản ngân hàng do provider xác nhận có recorder/actorId null; FE hiển thị hệ thống SePay theo source và trạng thái, không gán giả cho Owner.
- Version/key: idempotency key mới cho mỗi hành động mới; retry cùng hành động giữ nguyên key/body,409 version phải tải lại và để người dùng chọn lại. Acknowledgement replay là kết quả gốc; lấy detail/report để hiển thị trạng thái hiện tại.
- Proof phải reserve → PUT đúng requiredHeaders → finalize → gửi proofId cho thao tác xác nhận. Không lưu presigned URL vào Web Storage/cache lâu dài hoặc tự xác nhận thành công khi upload còn chờ.
- Chưa có private bucket/credentials trên local, user chọn cấu hình sau. Cần hiển thị chưa sẵn sàng khi nhận503, không tự bỏ yêu cầu minh chứng hoặc dựng URL thay thế.
- Member đọc tổng hợp và khoản chi APPROVED/PAID đã ẩn payee/reference/proof; Owner mới đọc đầy đủ và history. Donor đọc/download phiếu cash của chính mình kể cả sau rời clan.

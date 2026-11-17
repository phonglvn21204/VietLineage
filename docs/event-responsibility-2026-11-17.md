# Phân công người phụ trách tổ chức giỗ — 17/11/2026

Owner mở **Sự kiện dòng họ → Tạo sự kiện → Ngày giỗ**. Ngay dưới người được giỗ có ô **Người phụ trách tổ chức giỗ**. Chọn tài khoản đang hoạt động cùng dòng họ (hoặc Owner), lưu nháp/công bố theo luồng sự kiện hiện có. Chi tiết hiển thị người tạo và người phụ trách riêng. Owner vào Sửa để đổi người hoặc chọn Chưa phân công; sự kiện cũ không tự được gán người.

## Phạm vi và quyền

- Đây là phân công trách nhiệm, chưa có quy trình thành viên đề xuất → trưởng tộc duyệt. Một sự kiện có tối đa một người phụ trách, không bắt buộc chọn.
- Quyền ghi vẫn kiểm tra clan.owner_id; chức danh trưởng tộc/CLAN_HEAD không thay thế quyền Owner. Người được giao không tự có quyền sửa sự kiện, quản lý chiến dịch, ngân hàng, thu–chi hoặc hoàn tiền.
- relatedMemberId vẫn là hồ sơ người được giỗ; organizerId vẫn là tài khoản tạo sự kiện; responsibleUserId là tài khoản được phân công. Ba vai trò độc lập.
- Người ngoài dòng họ, membership không ACTIVE hoặc User không ACTIVE không được gán mới. Phân công cũ được giữ khi sửa thông tin khác, kể cả tài khoản đã rời dòng họ; tên tài khoản bị vô hiệu hóa không được trả trong responsibleName. Không tự chuyển trách nhiệm khi đổi Owner.

## API bổ sung

GET /api/v1/clans/{clanId}/events/responsible-candidates?page=0&size=20: JWT + Owner, ApiResponse<PageResponse<EventResponsibleResponse>>. Mỗi phần tử gồm userId, fullName; không trả email/điện thoại. Chỉ chấp nhận page/size một lần, page≥0, size 1–100, mặc định 0/20; tham số lạ/lặp/rỗng hoặc tràn số trả 400. Không Owner trả 403, thiếu JWT trả 401.

POST /api/v1/clans/{clanId}/events và POST /api/v1/clans/{clanId}/members/{memberId}/anniversaries nhận responsibleUserId tùy chọn (số nguyên dương hoặc null). PATCH events/{id} nhận cùng trường kèm expectedVersion: bỏ qua trường thì giữ nguyên, null bỏ phân công, ID đổi người. Kiểm quyền, optimistic version và trạng thái CANCELLED như trước. ID không đủ điều kiện trả 400 INVALID_EVENT_REFERENCE. Response chi tiết bổ sung responsibleUserId/responsibleName; không có giá trị có thể vắng mặt. Danh sách EventSummaryResponse giữ contract cũ. Anniversary generate idempotent không âm thầm ghi đè phân công nếu gửi lại khác ID (409).

## Migration và local

Append-only: canonical legacy V25, local donation legacy V25, canonical fresh-upgrade V21, local donation fresh-upgrade V22. Cùng SQL thêm events.responsible_user_id nullable, FK users và index; không sửa migration đã apply.

Đã backup custom dump + thử restore/migrate trên bản sao DB local trước khi áp V25 bằng Flyway. Kiểm sau áp giữ nguyên 26 sự kiện, 11 donations, confirmed 525000, refunded 65000, 3 yêu cầu hoàn, completed 65000, 26 ledger entries, 0 plans; lịch sử cũ/checksum không đổi, 26 sự kiện cũ chưa phân công. Bản sao đã xóa sau kiểm tra, backup giữ trong target/event-responsibility-2026-11-17 (ignored/private). BE8080 Java17 trong IntelliJ đã nạp bản mới; Swagger200 có endpoint/DTO mới, endpoint thiếu JWT401. FE5173 giữ API mode. Không tạo giao dịch SePay hay chuyển tiền.

## Kiểm chứng

- BE focused clean install 184/184 PASS; full clean install 2695/2695 PASS, 0 fail/error/skip, BUILD SUCCESS. Native PostgreSQL16 riêng 23/23 PASS gồm migration4, anniversary15, responsibility4.
- FE typecheck/lint/unit/build/build:mock/check:api-build PASS; unit1199/1199. Format toàn repo còn774 file chưa đạt, file code sửa được format riêng, không sửa hàng loạt.
- Browser riêng tính năng1/1 PASS tại1280×720: tạo/sửa/bỏ phân công. FE–BE thật H2/mailbox riêng1/1 PASS: đăng ký/OTP/login, Owner tạo giỗ công bố, thành viên đọc nhưng PATCH403, Owner đổi người và API xác nhận. Không intercept API nghiệp vụ trong live test; chỉ mail delivery dùng sink local.
- Full API browser307 PASS /6 SKIP /18 FAIL (baseline302/6/19); không có failure mới theo file+tên test. Nhóm event/donation34/34 PASS. Các lỗi UI ngoài scope chưa được khắc phục.
- Artifacts/log/report nằm target/event-responsibility-2026-11-17. User đã yêu cầu commit/push ngày17/11: BE main, FE codex/donation-sepay-refunds; giữ fix donation snapshot và stash sẵn có.

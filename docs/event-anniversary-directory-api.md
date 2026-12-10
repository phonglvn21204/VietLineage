# Danh sách ngày giỗ theo dòng họ

## GET /api/v1/clans/{clanId}/anniversaries

Bearer JWT; owner hoặc thành viên ACTIVE cùng clan. Owner đọc hồ sơ restricted; Manager và member thường chỉ đọc hồ sơ MEMBERS_ONLY. Không trả người còn sống, trạng thái sống UNKNOWN, hồ sơ archived/merged/imported hoặc đang xóa định danh. Không suy ngày giỗ từ ngày mất. Không trả rawText, tài khoản, dữ liệu tài chính.

Query:
- year (bắt buộc): năm dương lịch 1900–2098.
- month (tùy chọn): 1–12.
- from/to (tùy chọn, phải có cả hai): YYYY-MM-DD, cùng năm dương lịch đã chọn, hai đầu bao gồm.
- search: tên thành viên (không phân biệt dấu/chữ hoa), tối đa 120 ký tự.
- page mặc định 0, size mặc định 20, tối đa 100. Không chấp nhận tham số lặp hay ngoài allowlist.

Dữ liệu nằm trong ApiResponse.data, wrapper PageResponse: content, pageNumber, pageSize, totalElements, totalPages, last. Mỗi phần tử là một kỳ giỗ (không phải một hồ sơ):
```json
{
  "memberId": 42,
  "treeId": 8,
  "fullName": "Nguyễn Văn A",
  "avatarUrl": null,
  "calendar": "LUNAR",
  "originalMonth": 1,
  "originalDay": 1,
  "originalLeapMonth": false,
  "occurrenceYear": 2024,
  "solarDate": "2024-02-10",
  "leapMonth": false,
  "dayAdjusted": false,
  "creationStatus": "CREATED",
  "eventId": 100,
  "eventStatus": "DRAFT"
}
```

Sắp xếp theo solarDate tăng dần, sau đó memberId và kỳ giỗ. Đối với ngày âm đầu năm dương lịch, occurrenceYear có thể là năm trước; dùng occurrenceYear chứ không dùng year của bộ lọc khi gọi preview/generate. Năm 1900 không tính kỳ âm 1899 ngoài miền hỗ trợ của calculator.

Nếu sự kiện không tồn tại hoặc caller không được đọc, trả NOT_VISIBLE_OR_NOT_CREATED và eventId/eventStatus null (hoặc được bỏ bởi Jackson). Không tiết lộ sự tồn tại bản nháp với thành viên thường. Nếu CREATED thì eventStatus là DRAFT/PUBLISHED/CANCELLED. Dùng lại GET/POST /clans/{clanId}/members/{memberId}/anniversaries; POST có expectedTreeVersion/expectedMemberVersion và tạo toàn bộ kỳ hợp lệ trong occurrenceYear, giữ idempotency/409 hiện có. Không tự công bố, không sao chép tài chính. Không thêm migration.

## Bàn giao kiểm thử

Mã nguồn và test source đã commit, chưa chạy Maven/H2/PostgreSQL trong phiên connector. Chạy EventAnniversaryIntegrationTest, EventAnniversaryCalculatorTest, EventAnniversaryConcurrencyTest, EventRangeIntegrationTest và full suite. Kiểm tra quyền owner/Manager/member/outsider, hồ sơ bị erasure/archived/imported, tháng nhuận, tháng thiếu ngày, năm dương có kỳ âm năm trước, phân trang và dữ liệu trùng slot. Đo tải clan lớn: hiện lọc ACL trong query rồi tính/sắp xếp ngày trong bộ nhớ, tra sự kiện cho trang kết quả; chưa có load benchmark. Chưa có recurrence chung hoặc Excel.

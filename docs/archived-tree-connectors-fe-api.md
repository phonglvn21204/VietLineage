# Hồ sơ lưu trữ trên cây — hợp đồng FE

Cập nhật 2026-12-12. Áp dụng cây trong dòng họ mà tài khoản được phép xem:

- `GET /api/v1/family-trees/{treeId}/graph`: toàn cây hoặc focus theo ANCESTORS/DESCENDANTS/FAMILY.
- `GET /api/v1/family-trees/{treeId}/branch-graph`: tổng quan theo chi/cây con.
- `GET /api/v1/family-trees/{treeId}/branches/{branchId}/graph`: mở chi.
- `GET /api/v1/family-trees/{treeId}/branch-graph/members/{memberId}/expand`: mở tiếp con/phối ngẫu.

## Dữ liệu nút nối

```json
{
  "id": 120,
  "fullName": "Hồ sơ đã lưu trữ",
  "gender": null,
  "lifeStatus": null,
  "birthYear": null,
  "earliestBirth": null,
  "latestBirth": null,
  "earliestDeath": null,
  "latestDeath": null,
  "archived": true,
  "mergedIntoId": null,
  "avatarUrl": null
}
```

ID và quan hệ ACCEPTED thật được giữ theo quyền và giới hạn tải. Ví dụ A → B lưu trữ → C vẫn có ba node và hai cạnh; không tạo cạnh A → C. Khả năng thấy C còn phụ thuộc depth, ngân sách và trạng thái thu gọn. `hasMore`, `limitReached` và continuation vẫn phải được xử lý, không coi một slice là toàn bộ cây.

Toàn cây đặt node trong `data.nodes`; các API theo chi đặt trong `data.graph.nodes`. Cùng hợp đồng nút, không cần gửi tham số bật lưu trữ. Riêng `/graph` giữ `includeArchived` để tương thích: true chỉ owner (người khác 403), nhưng node vẫn che dữ kiện. API theo chi không nhận tham số này.

## FE hiển thị và thao tác

1. Giữ node, cạnh và ID trong layout. Hiện màu nhạt, viền nét đứt và nhãn **Đã lưu trữ**. Không dùng avatar, tên hoặc ngày tháng từ cache cũ để thay các field null.
2. Click node mở thông báo hồ sơ đã lưu trữ. Người không có quyền không gọi API chi tiết để cố khôi phục dữ kiện. Owner có thể đi đến màn quản lý/khôi phục qua quyền API chi tiết hiện có.
3. Cho mở tiếp con/phối ngẫu qua continuation nếu có. Gốc chi lưu trữ chỉ trả marker chi cho owner; người đọc dùng expand/cây con, không suy metadata chi từ ID.
4. Sau archive/restore, làm mới graph, chi, chi tiết và danh sách liên quan; bỏ continuation của version cũ. Gửi `expectedVersion` mới khi mở tiếp; 409 yêu cầu tải lại.

## Ranh giới quyền

- Lưu trữ không tự cấp quyền đọc RESTRICTED. Hồ sơ ngoài ACL không xuất hiện làm nút nối.
- Hồ sơ merged, đang xóa riêng tư hoặc đã gỡ định danh không làm nút nối, kể cả owner.
- Tìm kiếm, kinship, snapshot nghiệp vụ, liên kết điều hướng giữa dòng họ và website dùng chính sách hiện có; thay đổi này không tự mở hồ sơ lưu trữ ở các luồng đó.
- Lưu trữ **chi** khác lưu trữ **người**. Chi ARCHIVED vẫn không mở graph chi; lưu trữ chi không tự lưu trữ thành viên.

Không thay schema/database và không cần migration mới. BE phải được merge/deploy mới có hợp đồng này; FE hỗ trợ `archived=true` đơn lẻ không đủ nếu API cũ vẫn loại node.

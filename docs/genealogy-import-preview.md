# Đối chiếu trực tiếp trên cây dự kiến

Luồng nhận gia phả mới tạo kế hoạch từ các hồ sơ đã được hai chủ họ đồng ý chia sẻ. FE mở cây kết quả ngay sau khi chọn cây nhận, không yêu cầu chọn một điểm nối bằng biểu mẫu riêng.

## API

`POST /api/v1/genealogy-imports/{id}/draft` chỉ dành cho chủ dòng họ nhận hiện tại, khi đề nghị ở trạng thái `REVIEW` và đã có cây nhận.

```json
{
  "expectedVersion": 3,
  "decisions": [
    { "sourceId": 18, "targetId": 291, "reviewed": true },
    { "sourceId": 19, "targetId": null, "reviewed": true }
  ],
  "rootSourceMemberId": 18,
  "branchName": "Chi sau nhập",
  "visibility": "MEMBERS_ONLY"
}
```

Chỉ `expectedVersion` bắt buộc. Khi thiếu quyết định cho một người, BE tính gợi ý cho người đó. `targetId: null` nghĩa là tạo người riêng. Không cho nhiều người nguồn dùng chung một hồ sơ đích. FE gửi toàn bộ quyết định hiện tại khi sửa một cặp để bảo toàn các lựa chọn trước.

Response là chi tiết đề nghị như các lệnh hiện có. `plan.review` chứa `decisions` và `suggestions`; mỗi gợi ý có `sourceId`, `targetId`, `reasons`, `conflicts`, `suggested`. `plan.connection.type = FOREST` dùng các ánh xạ danh tính để nhập quan hệ nội bộ nguồn vào cây nhận, không tự tạo đường cha/mẹ–con giữa hai cây. `PUT /plan` cũ không nhận marker `review` do client truyền vào.

Mỗi lần lưu draft tăng phiên bản, xóa hash preview và cả hai xác nhận. FE gọi `/preview` rồi hai chủ họ xác nhận cùng hash theo quy trình hiện có. Lệnh draft không tự nhập dữ liệu.

## Quy tắc gợi ý và dữ liệu

- Chỉ dùng dữ kiện và quan hệ ACCEPTED trong phạm vi đã chia sẻ; bỏ hồ sơ unavailable hoặc chưa rõ tên. Tên và tên khác chuẩn hóa tiếng Việt để đối chiếu; chưa tìm gần đúng theo lỗi chính tả.
- Tên phù hợp cùng ngày/năm sinh tương thích, không có dữ kiện mâu thuẫn, là cơ sở đề xuất. Ngày sinh/mất chỉ so trực tiếp khi cùng lịch và độ xác định EXACT. Các thành phần ngày được biết ở cả hai phía phải tương thích.
- Cặp người thân đã được đề xuất duy nhất theo tên/ngày sinh hỗ trợ đối chiếu cha–con hoặc hôn phối tương ứng. Giữ chiều quan hệ cha–con; không coi cha và con là tương đương. Đây là gợi ý cần con người duyệt, không phải bằng chứng danh tính.
- Cặp nhiều ứng viên hoặc khác ngày sinh/mất/giới tính không tự chọn. Hồ sơ có ứng viên phải được bên nhận duyệt trước khi xác nhận; hồ sơ không có ứng viên mặc định tạo mới. FE có thể chọn thủ công hồ sơ khác trong phạm vi chia sẻ.
- Hồ sơ dùng lại giữ các trường của bên nhận. Hồ sơ mới dùng trường đã chia sẻ ở nguồn. Quan hệ từ nguồn vẫn qua toàn bộ kiểm tra xung đột và vòng lặp hiện có.
- Người gốc mặc định là người không có cha/mẹ trong phạm vi nguồn, ưu tiên ID nhỏ khi có nhiều gốc. Nếu gốc được ghép vào gốc chi đang hoạt động ở đích, dùng lại chi đó; nếu không, tạo chi mới. Có thể đổi gốc/tên/quyền xem trong phần tùy chỉnh.

## Xác nhận và triển khai

Kế hoạch do endpoint draft sinh cho phép hai chủ họ xác nhận danh tính trên cây chung mà không bắt buộc tư liệu cho từng cặp. Kế hoạch cũ vẫn áp dụng kiểm tra tư liệu. Cả hai đường đều giữ quyền chủ họ, version, hash dữ liệu, kiểm tra dưới transaction/lock, hạn mức, kiểm tra quan hệ và yêu cầu hai chủ họ xác nhận trước execute. Phần nguồn được lưu trữ như luồng cũ; chưa có tự phục hồi.

Không thêm migration. Triển khai BE hỗ trợ draft trước FE mới. FE cũ không hiểu `FOREST`; cần cập nhật cả hai ứng dụng trước khi dùng đề nghị ở định dạng mới.

## Sự kiện giữ tại dòng họ gửi

Sự kiện liên quan không chặn nhập, dù đang nháp, đã công bố, còn diễn ra hoặc chưa có giờ kết thúc. `KEEP_SOURCE` giữ nguyên ID sự kiện, dòng họ sở hữu, lịch, trạng thái, dữ liệu thu chi và liên kết tới hồ sơ nguồn. Hồ sơ đó được lưu trữ như lịch sử sau nhập; không đổi liên kết sang người ở dòng họ nhận và không tạo bản sao sự kiện.

Sự kiện đã liên kết với hồ sơ có `importedToTreeId` tiếp tục được xem, chỉnh sửa và nhắc lịch trong dòng họ gửi theo quyền hiện có. Chỉ ngoại lệ trạng thái lưu trữ do nhập được áp dụng: hồ sơ hạn chế, đang xử lý quyền riêng tư, đã xóa định danh hoặc đã gộp vẫn chịu các kiểm tra tương ứng. Quyền chi, địa điểm và website khách giữ nguyên. Không cho tạo sự kiện mới gắn vào hồ sơ đã lưu trữ. Tạo mới ngày giỗ/lịch kỷ niệm cho hồ sơ đã chuyển vẫn theo quy tắc hồ sơ đang hoạt động.

FE hiển thị số sự kiện giữ tại nguồn như thông tin, không yêu cầu hủy hoặc sửa ngày sự kiện để nhập. Đề nghị cũ đang REVIEW có thể dùng tiếp: sau khi cập nhật BE, tạo lại bản xem trước và xác nhận bình thường. Những xung đột gia phả, quyền chủ, phiên bản và yêu cầu riêng tư khác vẫn có thể chặn nhập.

Kiểm tra nghiệp vụ: `GenealogyImportMatcherTest`, `GenealogyImportIntegrationTest`, `ImportIdentityAndBranchBoundaryTest`, `ImportPlanningDisclosureBoundaryTest`. Kiểm tra trình duyệt ghi thật trên H2 riêng: `ImportPreviewBrowserIT`, bật `-Dimport.browser=true -Dimport.fe-root=<frontend checkout>`; script FE `tests/support/import-preview-live.mjs` chỉ nhận fixture loopback và tài khoản `@example.test` qua stdin.

# Cảnh báo tên trùng và QR hồ sơ

## API kiểm tra trước khi tạo

`POST /api/v1/family-trees/{treeId}/members/duplicate-check`

Yêu cầu đăng nhập và quyền owner như luồng tạo thành viên. Payload:

```json
{"fullName":"Lê Văn An","birthYear":1995,"parentIds":[12,13]}
```

`birthYear` và `parentIds` không bắt buộc. Tối đa hai parent ID, cùng cây. Trả `treeId`, `total`, tối đa 20 `candidates`; mỗi ứng viên có `memberId`, `fullName`, `birthYear`, `parents`, `exactName`, `sharedParent`, `sameBirthYear`.

So tên sau chuẩn hóa khoảng trắng/chữ hoa; bỏ dấu chỉ dùng tìm ứng viên gần giống. Cùng cha/mẹ được xếp trước, tiếp đến cùng năm sinh. Đây là cảnh báo, không quyết định hai hồ sơ là một người và không cấm tạo người cùng tên. Luồng review/gộp hiện tại độc lập.

Tái sử dụng snapshot duplicate đã lọc archived/merged/erasure/unknown-name. Giới hạn scan hiện tại 10.000 người; vượt giới hạn trả lỗi, FE báo chưa kiểm tra được và vẫn cho phép lưu. Không ghi DB khi kiểm tra.

## Frontend

Form thêm thành viên và hộp thêm nhanh trên cây kiểm tra sau 400 ms ngừng nhập. Thay đổi tên/cha mẹ/năm sinh bỏ kết quả cũ. Có Xem hồ sơ và Vẫn thêm người mới.

Nút Mã QR ở trang hồ sơ, menu thành viên và panel cây. QR chứa URL `/members/{id}?clanId={clanId}&treeId={treeId}`; không chứa JWT hay thông tin cá nhân. Đăng nhập dùng returnTo hiện có; chọn clan từ liên kết, đọc hồ sơ bằng API có phân quyền, chuyển cây theo hồ sơ. QR không cấp thêm quyền.

Thiết lập `VITE_APP_PUBLIC_URL=https://ten-mien-ung-dung` ở frontend khi tạo mã để in/chia sẻ. Mặc định dùng origin đang mở; giao diện cảnh báo khi đó là localhost. Tải PNG hoặc sao chép liên kết trực tiếp; không lưu QR lên storage.

## Kiểm tra

- Backend JDK21 focused `mvn clean install -Dtest=MemberDuplicateCheckIntegrationTest`: 1/1 PASS (trùng tên đơn thuần, khác dấu, phân tách cây, từ chối người ngoài và tên rỗng).
- Browser fixture 1280×720: 1/1 PASS (cảnh báo, bỏ qua cảnh báo, QR mở hồ sơ và liên kết tải PNG).
- Chưa nghiệm thu quét bằng điện thoại trên tên miền triển khai thật.

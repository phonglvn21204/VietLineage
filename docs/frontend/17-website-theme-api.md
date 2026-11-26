# API quản lý theme website — 2026-11-26

Phạm vi: backend. Admin nền tảng quản lý danh mục; chủ dòng họ chọn theme. Frontend hiện tại chưa được nối các API/cấu hình mới trong đợt này.

## Quyền và endpoints

Các response dùng envelope `ApiResponse` hiện có. API có đăng nhập; các route `/admin` yêu cầu `PLATFORM_ADMIN`, tài khoản ACTIVE, đã xác minh email, kiểm lại quyền trên user row trong transaction. Chức vụ ban liên lạc hay owner dòng họ không cấp quyền quản trị danh mục.

| Method | Endpoint | Quyền / kết quả |
|---|---|---|
| GET | `/api/v1/admin/website-themes?page=0&size=20` | Admin; danh sách cả bật/tắt, phân trang theo id tăng dần |
| GET | `/api/v1/admin/website-themes/{id}` | Admin; chi tiết |
| POST | `/api/v1/admin/website-themes` | Admin; tạo, HTTP 201 |
| PATCH | `/api/v1/admin/website-themes/{id}` | Admin; sửa, HTTP 200 |
| GET | `/api/v1/website-themes?page=0&size=20` | Tài khoản ACTIVE; chỉ các mẫu đang bật |

`page >= 0`, `1 <= size <= 100`, offset không vượt `Integer.MAX_VALUE`. Không có endpoint xóa theme.

## Tạo theme

```json
{
  "code": "HERITAGE_BLUE",
  "name": "Truyền thống xanh",
  "description": "Biến thể xanh của bố cục truyền thống",
  "previewImageUrl": "https://assets.example.test/themes/heritage-blue.webp",
  "active": true,
  "configuration": {
    "layout": "HERITAGE",
    "font": "BE_VIETNAM_PRO",
    "primaryColor": "#174538",
    "backgroundColor": "#FFF9EE",
    "textColor": "#172D24",
    "accentColor": "#B58A42",
    "backgroundImageUrl": null
  }
}
```

- `code`: 1–64 ký tự, regex `[A-Z][A-Z0-9_]{0,63}`, duy nhất và không đổi sau khi tạo.
- `name`: 1–120 ký tự; `description`: 1–1000; bỏ khoảng trắng đầu/cuối.
- `active`: boolean, mặc định `true` khi tạo; `DEFAULT` không được tắt.
- `previewImageUrl`: tùy chọn/null, URL HTTPS tối đa 2048 ký tự, không userinfo/fragment/ký tự điều khiển.
- `configuration`: bắt buộc; các field lạ bị từ chối. Không nhận HTML/CSS/JS tùy ý, không nhận URL tải font tùy ý.
- `layout`: `DEFAULT`, `HERITAGE`, `GARDEN`, `RONG_PHUONG`, `RONG_MAY`.
- `font`: `BE_VIETNAM_PRO`, `SERIF` — đây là mã cho FE ánh xạ sang font đã hỗ trợ.
- Bốn trường màu bắt buộc, dạng `#RRGGBB`.
- `backgroundImageUrl`: tùy chọn/null, cùng quy tắc URL ảnh. Backend chỉ lưu URL, không tải hoặc upload ảnh.

Tên/mô tả là plain text. FE phải render text và áp dụng các thuộc tính có cấu trúc, không ghép chuỗi HTML/CSS. Bố cục là hợp đồng hiển thị; thêm mã theme mới không tạo được bố cục FE mới nếu FE chưa triển khai renderer đó.

Response theme có `id`, `code`, `name`, `description`, `previewImageUrl`, `active`, `version`, `configuration`. Các field null có thể bị bỏ theo cấu hình Jackson của ứng dụng.

## Sửa theme

```json
{
  "version": 0,
  "name": "Tên mới",
  "active": false,
  "previewImageUrl": null
}
```

PATCH bắt buộc `version` và ít nhất một trường sửa. Field bỏ qua được giữ nguyên; `previewImageUrl: null` xóa ảnh xem trước. `name`, `description`, `active`, `configuration` không nhận null. Nếu truyền `configuration`, phải truyền một cấu hình đầy đủ; không merge từng trường con. Không nhận `id`, `code`, `ownerId` hoặc trường ngoài contract. No-op được trả trạng thái hiện tại; version chỉ tăng khi dữ liệu thực sự đổi.

Sửa cấu hình có hiệu lực với tất cả website đang dùng khi đọc lại API. Tắt mẫu chỉ ngăn chọn mới; website đã dùng vẫn đọc, chia sẻ và xuất bản lại được. Các lần ghi admin được audit bằng `WEBSITE_THEME_CREATE`/`WEBSITE_THEME_UPDATE`, không ghi nội dung cấu hình vào audit.

## Chọn theme cho website

POST `/api/v1/clans/{clanId}/website` nhận thêm `theme` tùy chọn, mặc định `DEFAULT`. PATCH cùng endpoint:

```json
{ "version": 3, "theme": "HERITAGE_BLUE" }
```

- Chỉ owner hiện tại được chọn; theme phải tồn tại và đang bật khi chọn mới. PATCH không truyền theme giữ nguyên.
- Website đang xuất bản chỉ cho phép request sửa riêng `theme` (và `version`). Request kèm title/description/visibility vẫn bị 409, kể cả gửi lại giá trị cũ.
- Đổi theme không sửa audience/access epoch, không ẩn bài viết, không thu hồi grant hoặc đổi trạng thái xuất bản. Quyền xem/policy sharing hiện có vẫn áp dụng.
- Response quản lý, `/content` và guest website bổ sung `themeConfiguration`; giữ `theme` là mã string để tương thích. Bài viết dùng cấu hình từ response website của nó.
- Metadata legacy có mã chưa được quản trị vẫn được owner đọc, cấu hình là null/omitted. Chưa có mẫu hợp lệ thì không được xuất bản hoặc đọc như nội dung đã xuất bản; không tự thay mã legacy bằng DEFAULT.

## Lỗi

| HTTP | Trường hợp |
|---|---|
| 400 | Sai định dạng/cấu hình/field/version, mã theme chọn không tồn tại |
| 401/403 | Thiếu xác thực hoặc thiếu quyền |
| 404 | Theme id không tồn tại; quy tắc che nội dung website giữ nguyên |
| 409 | Trùng mã (`WEBSITE_THEME_CODE_CONFLICT`), version cũ (`WEBSITE_VERSION_CONFLICT`), theme bị tắt hoặc thao tác không phù hợp trạng thái (`WEBSITE_STATE_CONFLICT`) |
| 415 | Content-Type không phải JSON |

Khi 409 version, FE tải lại dữ liệu trước khi cho người dùng lưu lại. Không tự ghi đè cấu hình mới của admin khác.

## Database và triển khai

- `website_themes` lưu dữ liệu danh mục, version và cấu hình JSON dạng text có validator server.
- Dữ liệu khởi tạo: `DEFAULT`, `HERITAGE`, `GARDEN`, `RONG_PHUONG`, `RONG_MAY`; chưa có URL ảnh xem trước.
- Migration mới: canonical/local-donation/committee-local **V28**; fresh **V24**; local-donation-fresh **V25**. Guard/profile fresh đã tăng target tương ứng.
- Không thay migration đã áp dụng. FK mã theme dùng `NOT VALID` để giữ các mã legacy chưa đối soát; FK vẫn kiểm tra tham chiếu mới và ngăn xóa mẫu đang dùng. Chỉ validate FK toàn bảng sau khi owner xử lý các mã legacy, không tự sửa dữ liệu cũ.
- Profile H2 in-memory không chạy Flyway: seed các mẫu thiếu khi startup, không ghi đè dữ liệu admin đã sửa. PostgreSQL chỉ seed qua migration.
- Nếu môi trường đặt `SPRING_FLYWAY_TARGET` riêng, cần cập nhật về target phù hợp trước khi triển khai bản BE này. Task không sửa `.env` hoặc áp migration vào DB đang dùng.
- Thứ tự rollout: backup/kiểm lịch sử DB → migration đúng lineage → BE → FE tích hợp sau. Không hạ BE về bản chỉ hiểu DEFAULT khi đã có website chọn theme khác.

## Kiểm chứng

- Theme H2: **32/32 PASS** (24 input + 8 API integration).
- PostgreSQL **17** tạm, `mvn clean install`: **13/13 PASS** (8 API integration bằng MockMvc + 5 lịch sử migration), Hibernate validate; database/cluster test đã dọn/dừng.
- Full H2 `mvn clean install -DexcludedGroups=postgres-concurrency -Duser.timezone=UTC -Dspring.jpa.properties.hibernate.hbm2ddl.halt_on_error=true`: **2776/2779 PASS**, 3 failures, 0 errors/skips. Không phải full suite xanh.
- Baseline HEAD không có theme: full **2742/2744 PASS**, tái hiện lỗi Committee migration (dòng trống cuối SQL) và SePay trả FREE. SePay chạy riêng pass 19/19; số lỗi thay đổi giữa các lượt, chưa kết luận nguyên nhân. Không sửa các phần này trong task theme.
- 127 migration SQL tracked giữ nguyên payload, `git diff --check` PASS. Chưa áp migration vào DB hiện tại, chưa chạy native PostgreSQL16 hoặc nghiệm thu frontend. Chi tiết ở `memory.md` và logs `target/theme-verification/`.

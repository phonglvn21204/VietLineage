# Tài liệu API cho Frontend — VietLineage

> Ngày tạo: 2026-10-19. Nguồn sự thật duy nhất: source code trong `src/main/java/com/company/project/**`.
> Cập nhật14/11/2026: inventory liệt kê **264 endpoint**, gồm **49 Donation** và **22 Event Finance**. Source có **299 HTTP mappings**;35 mapping admin/restoration/subscription chưa có hàng chi tiết trong inventory. Xem [độ phủ kiểm kê](_inventory.md#độ-phủ-so-với-source-ngày-2026-11-11); không suy toàn bộ backend đã được tài liệu hóa từ số hàng trong bảng.

**Bổ sung21/11/2026:** [Hướng dẫn nối FE dự toán, thu tiền mặt thay thành viên, chi, minh chứng và quyết toán](15-event-finance-integration.md).

**Bổ sung23/11/2026:** [Danh sách 48 endpoint FE chưa tích hợp](16-fe-missing-endpoints-2026-11-23.md), có mức ưu tiên, owner gợi ý và checklist hoàn thành.

## Bắt đầu đọc từ đâu

1. [`00-overview.md`](00-overview.md) — base URL, xác thực JWT, format `ApiResponse`/`PageResponse`, xử lý lỗi, optimistic locking, upload file, tính năng đang khóa.
   Riêng gia phả: bắt đầu với **[Familytree — Hướng dẫn tích hợp FE](05-familytree-integration-guide.md)**, cập nhật 20/10: 51 endpoint, quyền theo màn hình, payload mẫu, version, upload, cache và checklist nghiệm thu.
2. Module liên quan đến màn hình đang làm (bảng bên dưới).
3. [`_inventory.md`](_inventory.md) —264 endpoint đã liệt kê (method, path, quyền, DTO) và bảng độ phủ so với source.
4. [`99-open-questions.md`](99-open-questions.md) — 69 mục ghi nhận ban đầu, có đánh dấu các mục familytree đã đối chiếu source ngày 20/10.

## Bảng tài liệu theo module

| File | Nội dung | Số endpoint |
|------|----------|-------------|
| [`00-overview.md`](00-overview.md) | Quy ước chung + health check | 1 |
| [`01-auth.md`](01-auth.md) | Đăng ký/đăng nhập/refresh/logout/quên mật khẩu/OTP | 12 |
| [`02-user.md`](02-user.md) | Hồ sơ cá nhân, đổi mật khẩu, xác minh SĐT | 8 |
| [`03-clan.md`](03-clan.md) | Clan, thành viên, vai trò, chuyển quyền sở hữu Clan | 12 |
| [`04-invitation.md`](04-invitation.md) | Lời mời tham gia clan | 6 |
| [Subscription backend](../subscription-backend-2026-10-21.md) | Gói, đơn VNPay sandbox, IPN, quyền sử dụng, quota và đơn hàng clan | 9 |
| [`05-familytree-integration-guide.md`](05-familytree-integration-guide.md) | Hướng dẫn tích hợp toàn module theo luồng màn hình | Tổng hợp hướng dẫn |
| [`05-familytree-trees-members.md`](05-familytree-trees-members.md) | Cây gia phả, thành viên, tìm kiếm, quan hệ họ hàng, đồ thị | 16 |
| [`05-familytree-relationships.md`](05-familytree-relationships.md) | Quan hệ, quan hệ cấp clan, account link, sibling order | 16 |
| [`05-familytree-cross-clan-link.md`](05-familytree-cross-clan-link.md) | Liên kết gia phả giữa 2 clan (mã mời & trực tiếp) và tra cứu họ hàng liên clan | 14 |
| [`05-familytree-privacy-proposals.md`](05-familytree-privacy-proposals.md) | Yêu cầu riêng tư, đề xuất thay đổi, lịch sử | 9 |
| [`05-familytree-duplicates-merge.md`](05-familytree-duplicates-merge.md) | Gộp trùng, duyệt trùng, phục hồi | 7 |
| [`05-familytree-evidence.md`](05-familytree-evidence.md) | Nguồn/ chứng cứ, upload tài liệu | 7 |
| [`06-storage.md`](06-storage.md) | Presigned upload ảnh | 1 |
| [`07-location.md`](07-location.md) | Địa điểm của clan | 5 |
| [`08-geocoding.md`](08-geocoding.md) | Goong Maps: autocomplete, geocode | 4 |
| [`09-event.md`](09-event.md) | Sự kiện, kỷ niệm, media sự kiện | 15 |
| [`10-notification.md`](10-notification.md) | Inbox thông báo, quy tắc nhắc | 7 |
| [`11-donation.md`](11-donation.md) | Quỹ, chiến dịch, sổ cái, hoàn tiền, chứng từ, SePay Bank Hub/IPN/QR | 49 |
| [`15-event-finance.md`](15-event-finance.md) | Dự toán, thu tiền mặt, chi có minh chứng và quyết toán | 22 |
| [`12-website.md`](12-website.md) | Website dòng họ, bài viết, mã truy cập, khách | 22 |
| [`13-moderation.md`](13-moderation.md) | Báo cáo & kiểm duyệt | 8 |
| [`14-media.md`](14-media.md) | Album ảnh, tệp tin đa phương tiện và liên kết thành viên gia phả | 13 |
| [`_inventory.md`](_inventory.md) |264 endpoint đã liệt kê; source299 mappings, còn35 chưa có hàng chi tiết | — |
| [`_progress.md`](_progress.md) | Tiến độ viết tài liệu + kiểm tra chéo | — |
| [`99-open-questions.md`](99-open-questions.md) | Tổng hợp câu hỏi cần xác nhận | — |

`restoration`, `audit`, platform-admin và subscription-admin đã có controller trong source; inventory chưa mô tả đủ các nhóm này. `media` có tài liệu tại [`14-media.md`](14-media.md).

## Quy ước chung (tóm tắt)

- **Base URL dev**: `http://localhost:8080`, prefix `/api/v1`.
- **Xác thực**: `Authorization: Bearer <access_token>` (access token 15 phút, refresh token 7 ngày). Toàn bộ endpoint yêu cầu JWT trừ danh sách `permitAll` trong [`00-overview.md`](00-overview.md) mục 2.1.
- **Response chuẩn**: `ApiResponse<T>` gồm `status`, `message`, `errorCode`, `data`, `timestamp`. Một số endpoint trả 204 không body; endpoint raw-JSON (donation/website/moderation/event) tự parse body và có mã lỗi riêng.
- **Phân trang**: `PageResponse<T>` với `page` bắt đầu từ **0**, `size` tối đa 100 (tùy endpoint), mặc định thường là 20.
- **Bất nhất quán cần nhớ**: nhiều create trả HTTP 201 nhưng `body.status=200` (xem [`00-overview.md`](00-overview.md) mục 3.2). Luôn dựa vào HTTP status.
- **Optimistic locking**: gửi `expectedVersion` (body hoặc query tùy endpoint); mã lỗi 409 khác nhau theo module (`VERSION_CONFLICT`, `EVENT_VERSION_CONFLICT`, `DONATION_VERSION_CONFLICT`, `WEBSITE_VERSION_CONFLICT`, `REPORT_VERSION_CONFLICT`...).
- **Trong tài liệu**, các điểm cần quyết định thêm được đánh dấu `[CẦN XÁC NHẬN]`. Bộ familytree đã được bổ sung và sửa theo source ngày 20/10; các giới hạn API hiện có được ghi rõ, không phải tính năng đã triển khai.

## Tính năng chưa chạy được trên cấu hình hiện tại

| Tính năng | Hành vi | Chi tiết |
|-----------|---------|----------|
| Tạo report (moderation) | 503 `REPORT_POLICY_UNAVAILABLE`; review không bao giờ `AVAILABLE` | [`13-moderation.md`](13-moderation.md) |
| Luồng công khai website (guest, access code, visibility non-private) | 503 `WEBSITE_SHARING_UNAVAILABLE` | [`12-website.md`](12-website.md) |
| Donation SePay / manual bank policy | SePay mặc định tắt; bật cần merchant config + linked account của owner hiện tại. Nhánh manual còn 409 `DONATION_BANK_POLICY_UNAPPROVED` | [`11-donation.md`](11-donation.md), [SePay backend](../sepay-bank-hub-backend.md) |
| Chứng từ donation (6 endpoint) | Mặc định503; adapter S3 private opt-in đã có, local chưa cấu hình kho | [`11-donation.md`](11-donation.md) |

FE nên thiết kế UI theo contract trong tài liệu nhưng hiển thị "tính năng đang phát triển" khi gặp các lỗi này.

## Quy trình cập nhật tài liệu

Khi backend thay đổi code:

1. Đối chiếu lại source (controller → service → DTO) với file module tương ứng.
2. Cập nhật file module, `_inventory.md` (nếu thêm/xóa endpoint) và `_progress.md`.
3. Xóa/cập nhật mục tương ứng trong `99-open-questions.md` khi có câu trả lời.
4. Không sửa source code trong quá trình viết tài liệu.

## Kiểm chứng

- Kiểm kê annotation14/11/2026: source **299 HTTP mappings**, inventory **264 hàng**, Donation **49/49**, EventFinance **22/22**. Khoảng trống35 mapping được ghi rõ tại inventory; không claim bộ tài liệu đã khớp toàn source.
- Đã đối chiếu path/method của các controller chính (clan, familytree, event, notification, donation, website, moderation, storage, location, geocoding) với inventory.
- Tất cả file tài liệu là UTF-8 hợp lệ, không có ký tự lỗi encoding.

- [17 — API quản trị và chọn theme website](17-website-theme-api.md) — danh mục động, PLATFORM_ADMIN tạo/sửa, owner chọn mẫu.
- [18 — Chia sẻ hồ sơ bằng link và QR](18-profile-sharing-api.md) — owner hoặc chính chủ phát hành, chọn trường, anonymous read, hết hạn và thu hồi.

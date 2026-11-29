# Tiến độ tài liệu FE

## Cập nhật Clan, Quan hệ gia phả & Liên kết liên clan — 2026-11-07

- **Chuyển quyền Clan & Lịch sử gói cước (`03-clan.md`):**
  - Thêm `POST /api/v1/clans/{id}/transfer-ownership`: Chuyển quyền sở hữu cho thành viên ACTIVE, gán vai trò `CLAN_ADMINISTRATOR` cho chủ mới và chủ cũ.
  - Thêm `GET /api/v1/clans/{clanId}/subscription-orders`: Tra cứu đơn hàng gói cước bảo toàn theo `clanId`.
  - Cập nhật chuẩn hóa bộ vai trò: `CLAN_ADMINISTRATOR`, `CLAN_MANAGER`, `CLAN_MEMBER`.
- **Business Rules quan hệ & Quan hệ cấp Clan (`05-familytree-relationships.md`):**
  - Quy tắc con ruột: Bắt buộc chọn người cha/mẹ còn lại qua `otherParentId` (phải là vợ/chồng `ACCEPTED`), tự động tạo cạnh đối ứng cha/mẹ thứ hai.
  - Quy tắc con nuôi: Không bắt buộc `otherParentId`, cho phép tạo bởi cha/mẹ đơn thân.
  - Quy tắc vợ chồng: Bắt buộc có tình trạng hôn nhân `partnershipState` (`ACTIVE`, `DIVORCED`, `SEPARATED`, `WIDOWED`, `ANNULLED`, `ENDED`, `UNKNOWN`), thiếu sẽ bị 400.
  - Thêm 4 endpoint quan hệ cấp Clan xuyên cây: `POST/GET/PATCH /api/v1/clans/{clanId}/relationships` và Picker tìm kiếm thành viên toàn Clan `GET /api/v1/clans/{clanId}/family-members`.
- **Liên kết gia phả giữa 2 Clan & Họ hàng liên Clan (`05-familytree-cross-clan-link.md`):**
  - Thêm tài liệu trọn vẹn cho quy trình liên kết: Gửi đề xuất liên kết, xem danh sách incoming/outgoing, chấp nhận/từ chối (`decision`), hủy yêu cầu (`cancel`), thu hồi quyền chia sẻ (`sharing-grant`).
  - Hướng dẫn tra cứu họ hàng liên Clan qua `GET /api/v1/clans/{clanId}/kinship?linkedClanId=...`.
- **Kiểm kê API (`_inventory.md`):** Đã bổ sung 21 route mới (1 clan, 9 subscription, 11 familytree cấp clan & cross-clan link), nâng tổng số endpoint được kiểm kê lên **224**.

## Cập nhật Subscription — 2026-10-21

- Backend đã bổ sung 9 route Subscription/VNPay sandbox. Hợp đồng hiện tại ở [Subscription backend](../subscription-backend-2026-10-21.md); inventory 190 route bên dưới là snapshot 19/10, chưa cộng 9 route mới.

> Cập nhật liên tục trong quá trình viết.

## Cập nhật familytree — 2026-10-20

- Thêm `05-familytree-integration-guide.md`: 51 endpoint, ma trận quyền, workflow màn hình, phiên bản dữ liệu, graph/search/kinship, proposal, duplicate/merge, account link, privacy, evidence, client Fetch và checklist FE.
- Đối chiếu controller/DTO/service/validator; sửa 5 tài liệu chi tiết: HTTP409 invariant, payloadJson của list, lịch review chưa expose, ngày giỗ không năm, ruleSetVersion, matchedBy, URL tải không dùng một lần, privacy hold/purge và điều kiện duplicate khác merge.
- Ghi rõ các khoảng trống cần BE/product thống nhất: nguồn Owner/capability cho UI, review feedback, resubmit proposal và danh mục sourceType.
- Các con số trong bảng dưới là kiểm kê ban đầu; trạng thái giải đáp mới xem `99-open-questions.md`. Không thay route hoặc source backend.

| Module | Số endpoint đã tài liệu | File | Mục CẦN XÁC NHẬN |
|--------|-------------------------|------|-------------------|
| overview | — | `00-overview.md` | 0 |
| common | 1 | `00-overview.md` | 0 |
| auth | 12 | `01-auth.md` | 2 |
| user | 8 | `02-user.md` | 2 |
| clan | 12 | `03-clan.md` | 4 |
| invitation | 6 | `04-invitation.md` | 4 |
| subscription | 9 | `03-clan.md` & [Subscription backend](../subscription-backend-2026-10-21.md) | 0 |
| familytree | 62 | `05-familytree-*.md` (1 hướng dẫn + 6 tài liệu endpoint) | Xem trạng thái cập nhật ở 99 |
| storage | 1 | `06-storage.md` | 0 |
| location | 5 | `07-location.md` | 2 |
| geocoding | 4 | `08-geocoding.md` | 1 |
| event | 15 | `09-event.md` | 4 |
| notification | 7 | `10-notification.md` | 3 |
| donation | 39 | `11-donation.md` | 10 |
| website | 22 | `12-website.md` | 10 |
| moderation | 8 | `13-moderation.md` | 9 |
| media | 13 | `14-media.md` | 0 |
| restoration | 0 | _Không có controller_ | 0 |
| audit | 0 | _Không có controller_ | 0 |

## Kiểm tra chéo (Bước 4)

- Tổng mapping trong source (`@GetMapping/@PostMapping/@PutMapping/@PatchMapping/@DeleteMapping`) = **224**; khớp `_inventory.md` (190 dòng) và tổng theo module.
- Đối chiếu path/method controller với inventory (clan, familytree, source evidence, event media, notification, reminder rule, donation financial/proof, website guest/post/access-code, moderation): khớp.
- Số mục `[CẦN XÁC NHẬN]` đã đối soát với file: auth 2, user 2, clan 4, invitation 4, familytree 4+3+5+3+3 = 18, location 2, geocoding 1, event 4, notification 3, donation 10, website 10, moderation 9 → **tổng 69**.
- `00-overview.md` đã sửa: bảng `body.status` vs HTTP status (create trả body 200), mã lỗi version theo module, header `Idempotency-Key`, mục tính năng khóa (report/website/donation), body presigned upload, bỏ dòng 413, ghi chú h2-console, rate limit geocoding/phone.
- Kiểm tra encoding: toàn bộ `.md` là UTF-8 hợp lệ, không có ký tự thay thế (mojibake trước đó chỉ là hiển thị console).
- Đã tạo `README.md` và `99-open-questions.md` (69 mục, link về file nguồn).

## Bổ sung 27/11/2026 — Profile sharing

- Đã đối chiếu 7 endpoint `ProfileShareController`, quyền owner/confirmed self/account self, allowlist field, version, consent, expiry và public read trong `18-profile-sharing-api.md`.
- Đã tích hợp frontend hồ sơ gia phả, tài khoản và trang public; QR sinh tại client, thu hồi/rotate do BE quyết định.
- Các số kiểm kê cũ phía trên là snapshot lịch sử, không đại diện tổng endpoint hiện tại.

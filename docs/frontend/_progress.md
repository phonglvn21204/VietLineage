# Tiến độ tài liệu FE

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
| clan | 11 | `03-clan.md` | 4 |
| invitation | 6 | `04-invitation.md` | 4 |
| subscription | 9 mới, ngoài inventory 19/10 | [Subscription backend](../subscription-backend-2026-10-21.md) | Giá và hạn mức thương mại chưa chốt |
| familytree | 51 | `05-familytree-*.md` (1 hướng dẫn + 5 tài liệu endpoint) | Xem trạng thái cập nhật ở 99 |
| storage | 1 | `06-storage.md` | 0 |
| location | 5 | `07-location.md` | 2 |
| geocoding | 4 | `08-geocoding.md` | 1 |
| event | 15 | `09-event.md` | 4 |
| notification | 7 | `10-notification.md` | 3 |
| donation | 39 | `11-donation.md` | 10 |
| website | 22 | `12-website.md` | 10 |
| moderation | 8 | `13-moderation.md` | 9 |
| media | 0 | _Không có controller riêng_ | 0 |
| restoration | 0 | _Không có controller_ | 0 |
| audit | 0 | _Không có controller_ | 0 |

## Kiểm tra chéo (Bước 4)

- Tổng mapping trong source (`@GetMapping/@PostMapping/@PutMapping/@PatchMapping/@DeleteMapping`) = **190**; khớp `_inventory.md` (190 dòng) và tổng theo module.
- Đối chiếu path/method controller với inventory (clan, familytree, source evidence, event media, notification, reminder rule, donation financial/proof, website guest/post/access-code, moderation): khớp.
- Số mục `[CẦN XÁC NHẬN]` đã đối soát với file: auth 2, user 2, clan 4, invitation 4, familytree 4+3+5+3+3 = 18, location 2, geocoding 1, event 4, notification 3, donation 10, website 10, moderation 9 → **tổng 69**.
- `00-overview.md` đã sửa: bảng `body.status` vs HTTP status (create trả body 200), mã lỗi version theo module, header `Idempotency-Key`, mục tính năng khóa (report/website/donation), body presigned upload, bỏ dòng 413, ghi chú h2-console, rate limit geocoding/phone.
- Kiểm tra encoding: toàn bộ `.md` là UTF-8 hợp lệ, không có ký tự thay thế (mojibake trước đó chỉ là hiển thị console).
- Đã tạo `README.md` và `99-open-questions.md` (69 mục, link về file nguồn).

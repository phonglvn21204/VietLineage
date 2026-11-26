# FE endpoint gap note — 2026-11-23

> Phạm vi đối chiếu: BE `e082c41`, FE `54f06e3`.
> Base path chung: `/api/v1`.
> Trạng thái dưới đây nghĩa là chưa tìm thấy lời gọi tương ứng trong FE tại commit đã đối chiếu; không có nghĩa endpoint BE bị lỗi.

## Tổng quan

| Ưu tiên | Module | Số endpoint FE chưa gọi | Owner gợi ý |
|---|---|---:|---|
| P0 | Event Finance | 22 | Phong |
| P0 | Event — người phụ trách | 1 | Duy |
| P1 | Family Tree | 15 | Hùng |
| P1 | Website | 1 | Duy |
| P1 | AI Restoration | 2 | Hiếu |
| P1 | Subscription / Manager | 4 | Hiếu |
| P2 | Auth | 1 | Hiếu |
| P2 | Geocoding | 2 | Duy |
|  | **Tổng** | **48** |  |

Owner chỉ là gợi ý theo phân công module hiện tại; đổi người không làm thay đổi phạm vi endpoint.

## P0 — Event Finance (22)

Base: `/clans/{clanId}/events/{eventId}/finance`

- [ ] `POST /plan` — tạo kế hoạch tài chính.
- [ ] `PUT /plan` — cập nhật kế hoạch tài chính.
- [ ] `GET /plan` — đọc kế hoạch tài chính.
- [ ] `POST /plan/actions` — duyệt/từ chối/thực hiện action của kế hoạch.
- [ ] `PATCH /plan/items/{itemId}/progress` — cập nhật tiến độ hạng mục.
- [ ] `POST /cash-contributions` — ghi nhận đóng góp tiền mặt.
- [ ] `GET /cash-contributions` — danh sách đóng góp tiền mặt.
- [ ] `GET /cash-contributions/me` — đóng góp tiền mặt của người dùng hiện tại.
- [ ] `GET /cash-contributions/{cashId}` — chi tiết đóng góp tiền mặt.
- [ ] `POST /cash-contributions/{cashId}/actions` — xác nhận/từ chối đóng góp.
- [ ] `POST /expenses` — tạo khoản chi.
- [ ] `PUT /expenses/{expenseId}` — cập nhật khoản chi.
- [ ] `GET /expenses/{expenseId}` — chi tiết khoản chi.
- [ ] `GET /expenses` — danh sách khoản chi.
- [ ] `POST /expenses/{expenseId}/actions` — duyệt/từ chối khoản chi.
- [ ] `GET /entries` — sổ giao dịch.
- [ ] `GET /history` — lịch sử thay đổi.
- [ ] `GET /report` — báo cáo/quyết toán.
- [ ] `GET /contributions` — tổng hợp đóng góp.
- [ ] `POST /proof-uploads` — tạo upload ticket cho minh chứng.
- [ ] `POST /proof-uploads/{ticketId}/finalize` — hoàn tất upload minh chứng.
- [ ] `GET /proofs/{proofId}/download` — tải minh chứng.

Tài liệu payload và luồng UI: [15-event-finance-integration.md](15-event-finance-integration.md).

## P0 — Event: người phụ trách (1)

- [ ] `GET /clans/{clanId}/events/responsible-candidates` — lấy danh sách người có thể phụ trách sự kiện.

Ngoài endpoint trên, FE cần nối các field người phụ trách đã có trong payload create/update/detail của event; đây không phải endpoint mới nên không tính vào tổng 48.

## P1 — Family Tree (15)

### Yêu cầu liên kết gia phả giữa clan (6)

Base: `/clans/{clanId}/genealogy-link-requests`

- [ ] `POST /` — tạo yêu cầu liên kết.
- [ ] `GET /` — danh sách yêu cầu liên kết.
- [ ] `GET /{requestId}` — chi tiết yêu cầu.
- [ ] `POST /{requestId}/decision` — chấp nhận/từ chối yêu cầu.
- [ ] `POST /{requestId}/cancel` — hủy yêu cầu.
- [ ] `DELETE /{requestId}/sharing-grant` — thu hồi quyền chia sẻ đã cấp.

### Quan hệ cấp clan (4)

Base: `/clans/{clanId}/relationships`

- [ ] `POST /` — tạo quan hệ.
- [ ] `GET /` — danh sách quan hệ.
- [ ] `GET /{id}` — chi tiết quan hệ.
- [ ] `PATCH /{id}` — cập nhật quan hệ.

### Detail/recovery còn thiếu (5)

- [ ] `GET /family-trees/{treeId}/members/suggestions` — gợi ý hồ sơ thành viên.
- [ ] `GET /family-trees/{treeId}/account-links/{id}` — chi tiết liên kết tài khoản.
- [ ] `GET /family-trees/{treeId}/privacy-requests/{id}` — chi tiết yêu cầu riêng tư.
- [ ] `GET /family-trees/{treeId}/evidence/{id}` — chi tiết chứng cứ.
- [ ] `GET /family-trees/{treeId}/merge-records/{id}` — chi tiết bản ghi gộp/phục hồi.

## P1 — Website (1)

- [ ] `GET /clans/{clanId}/website/suggest-slug` — gợi ý slug trước khi tạo/cập nhật website.

Các endpoint website còn lại đã có lời gọi FE tại thời điểm đối chiếu.

## P1 — AI Restoration (2)

- [ ] `GET /clans/{clanId}/restoration-uploads/{uploadId}` — đọc trạng thái upload.
- [ ] `GET /clans/{clanId}/restoration-requests/{id}` — đọc chi tiết yêu cầu phục hồi.

FE đã có create/finalize upload, tạo/danh sách/hủy request, tải ảnh gốc/kết quả và usage.

## P1 — Subscription / Manager (4)

- [ ] `GET /subscriptions/{code}` — chi tiết gói theo code.
- [ ] `POST /me/subscription-orders/{orderId}/cancel` — người dùng hủy đơn của chính mình.
- [ ] `GET /admin/subscription-plans/{id}` — manager đọc chi tiết plan.
- [ ] `GET /admin/subscription-orders/{id}` — manager đọc chi tiết order.

## P2 — Auth (1)

- [ ] `POST /auth/google` — đăng nhập/đăng ký bằng Google ID token.

## P2 — Geocoding (2)

- [ ] `GET /maps/geocode` — đổi địa chỉ thành tọa độ.
- [ ] `GET /maps/reverse-geocode` — đổi tọa độ thành địa chỉ.

FE đã dùng places autocomplete và place detail.

## Không giao cho FE

Các endpoint sau là callback/webhook server-to-server, không tính là FE thiếu:

- `POST /integrations/sepay/ipn`
- `POST /integrations/sepay/bank-events`
- `GET /subscriptions/payments/ipn`
- `POST /subscriptions/payments/sepay/ipn`

Donation đã đủ endpoint dành cho trình duyệt tại commit đối chiếu; phần chưa nghiệm thu là provider/live flow, không phải thiếu API client FE.

## Điều kiện đánh dấu hoàn thành

Chỉ tick endpoint khi đã có đủ:

1. API repository/client và TypeScript types.
2. UI hoặc workflow thực sự gọi endpoint.
3. Xử lý loading, empty state, lỗi quyền, validation và version conflict nếu endpoint có optimistic locking.
4. Unit test tối thiểu cho mapping request/response; thêm E2E cho luồng P0.

Sau mỗi lần BE hoặc FE đổi route, cập nhật lại commit đối chiếu ở đầu file và chạy kiểm tra chéo trước khi giảm tổng số endpoint còn thiếu.

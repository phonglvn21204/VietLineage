# 11 — Donation: quỹ, chiến dịch, sổ cái, hoàn tiền, chứng từ & thông báo

> Nguồn: `DonationConfigurationController`, `DonationFinancialController`, `DonationProofController`, `DonationNotificationController`; `FundAccountServiceImpl`, `DonationCampaignServiceImpl`, `DonationFinancialServiceImpl`, `DonationProofServiceImpl`, `DonationNotificationServiceImpl`; DTO/enum/mapper/support/repository.
> Ngày: 2026-11-11. Bổ sung SePay Bank Hub theo source; kết quả build/test/provider của đợt bổ sung này chưa được cập nhật verified ở tài liệu này. Xem [hướng dẫn backend SePay](../sepay-bank-hub-backend.md).

## Tổng quan

**49 endpoint**:

Ngày14/11 bổ sung hoàn tiền Sandbox: snapshot tài khoản nhận hoàn/lý do trên yêu cầu, lý do duyệt hoặc từ chối, và2 endpoint attempt tiền ra. Xem [contract hoàn tiền Sandbox](../donation-sandbox-refunds.md). Nguồn `SEPAY_SANDBOX` chỉ ghi sổ thử nghiệm sau đối soát, không chuyển tiền thật đến tài khoản khai báo.

| Nhóm | Số endpoint | Tiền tố |
|------|-------------|---------|
| Quỹ nhận tiền | 3 | `/api/v1/clans/{clanId}/fund-accounts` |
| Chiến dịch gây quỹ | 7 | `/api/v1/clans/{clanId}/donation-campaigns` |
| Lệnh tài chính (ghi sổ) | 12 | `/api/v1/donations...` |
| Truy vấn donation/hoàn tiền | 8 | `/api/v1/donations...`, `/api/v1/clans/{clanId}/donations...` |
| Chứng từ | 6 | `/api/v1/donations/{id}/...` |
| Thông báo donation | 3 | `/api/v1/donations/notifications` |
| Owner liên kết Bank Hub | 4 | `/api/v1/clans/{clanId}/bank-hub` |
| Callback SePay | 2 | `/api/v1/integrations/sepay` |
| Owner xem/review giao dịch SePay | 2 | `/api/v1/clans/{clanId}/donation-bank-transactions` |
| Mô phỏng và theo dõi hoàn tiền Sandbox | 2 | `/api/v1/donations/{donationId}/refund-requests/{requestId}/sandbox-transfers` |

- Endpoint người dùng **yêu cầu JWT**; hai callback SePay dùng khóa provider riêng, không dùng JWT và không dành cho FE gọi.
- Tiền tệ duy nhất `VND`; mọi số tiền là **số nguyên** (không phần lẻ), lớn nhất `999999999999`.
- Quyền clan: `owner` (chủ clan) hoặc member `ACTIVE`; xem bảng quyền bên dưới.
- Các controller donation trả `Cache-Control: no-store` cho mọi response (kể cả lỗi).

> **Hiện trạng và cấu hình nguồn tiền**
> - SePay mặc định tắt (`DONATION_SEPAY_ENABLED=false`). Khi tắt, tạo donation/instructions và các thao tác manual cần bank policy vẫn trả **409 `DONATION_BANK_POLICY_UNAPPROVED`**.
> - Khi bật và có linked account ACTIVE được owner hiện tại cấp quyền, tạo donation đồng thời tạo payment intent; instructions có mã chuyển khoản/QR/hạn; IPN hoặc polling SePay có thể xác nhận receipt bằng provider provenance. Thiếu liên kết hợp lệ trả **409 `DONATION_BANK_LINK_REQUIRED`**. Không mở policy giả cho production.
> - Mặc định `UnavailableDonationProofStore` vẫn trả **503 `DONATION_PROOF_UNAVAILABLE`**. Đã có adapter S3 private opt-in bằng `DONATION_PROOF_PROVIDER=s3` cùng bucket/credentials riêng tư hợp lệ; local chưa cấu hình, user chọn bổ sung sau.
> - Receipt SePay không cần owner upload proof để giả lập xác nhận. Luồng review/refund-transfer/adjustment manual vẫn cần policy/proof riêng và chưa được mở chỉ bằng cờ SePay. Implementation không đồng nghĩa đã nghiệm thu sandbox/live; xem [quy trình và cấu hình](../sepay-bank-hub-backend.md).

## Quy ước chung

### Xác thực và quyền

| Nhóm thao tác | Ai được phép |
|---------------|--------------|
| Quản lý fund account (tạo/sửa/list) | Owner clan |
| Tạo/sửa/đổi trạng thái chiến dịch | Owner clan |
| Xem danh sách/chi tiết chiến dịch | Owner clan hoặc member `ACTIVE` |
| Tạo donation | Owner clan hoặc member `ACTIVE` (campaign phải `OPEN`) |
| Xem donation (detail/history/issues/refunds) | **Chỉ donor hoặc owner clan** (member khác không xem được) |
| `GET /donations/me` | Chính user (mọi donation của mình) |
| `GET /clans/{clanId}/donations` | Owner clan |
| Tổng hợp chiến dịch | Owner clan hoặc member `ACTIVE` |
| `REQUEST_REFUND`, `WITHDRAW_REFUND`, `AMOUNT_CONSENT`, `DISPOSITION` | **Chỉ donor** |
| `REVIEW`, `APPROVE_REFUND`, `RELEASE_REFUND`, `RECORD_REFUND`, `REVIEW_ISSUE`, `ADJUST` | Owner clan |
| `OPEN_ISSUE` | Donor hoặc owner clan |
| Chứng từ `receipt-*` | Chỉ donor |
| Chứng từ `proof-*` | Chỉ owner clan |
| Inbox/đánh dấu đọc donation notice | Chính user |
| Bank Hub status/link/list/refresh; queue/review SePay | Owner clan |
| SePay IPN / lifecycle events | Khóa provider riêng; FE không gọi |

- Không có quyền truy cập → **403 `ACCESS_DENIED`**; tài nguyên không tồn tại **hoặc cố tình không cho thấy** → **404 `RESOURCE_NOT_FOUND`**.
- Với donation, người không phải donor/owner sẽ nhận 403 khi thao tác (do lock query không khớp principal), còn khi đọc thường nhận 404.

### JSON, header, body

- `Content-Type: application/json` (có charset vẫn được) cho mọi POST/PATCH có body.
- Body tối đa **16.384 ký tự**; **không cho field lạ**, **không cho key trùng**, không cho token thừa sau JSON.
- Chuỗi được `trim`; rỗng sau trim hoặc chứa ký tự điều khiển (ISO control) → 400.
- Path/query ID phải là số nguyên dương (trừ `expectedVersion` được phép `0`).
- `Latitude/Longitude` không áp dụng ở module này.

### Thời gian

- Mọi `LocalDateTime` nhận theo đúng định dạng **`yyyy-MM-dd'T'HH:mm:ss`**, không có `Z`/offset/mili-giây.
- Giờ được hiểu theo múi giờ nghiệp vụ **`Asia/Ho_Chi_Minh`**.
- `bankOccurredAt` không được ở tương lai.
- Response trả `LocalDateTime` dạng ISO không offset (ví dụ `2026-10-19T10:00:00`).

### Tiền

- `amount` phải là JSON **integer** (không nhận chuỗi, không nhận số thực).
- `CREATE_DONATION`, `REQUEST_REFUND`, `APPROVE` amount: `1..999999999999`.
- `AMOUNT_CONSENT`/`ADJUST correctedAmount`: cho phép `0..999999999999`.

### Phân trang

Các endpoint list dùng chung parser:

| Tên | Kiểu | Bắt buộc | Mặc định | Ràng buộc |
|-----|------|----------|----------|-----------|
| `page` | int | Không | `0` | chỉ chữ số; `page*size <= Integer.MAX_VALUE` |
| `size` | int | Không | `20` | 1–100 |
| `status` | string | Chỉ campaign list | — | enum `DonationCampaignStatus`, phân biệt hoa/thường |

- Query lạ, lặp key, giá trị rỗng → **400 `INVALID_DONATION_REQUEST`**.
- Các endpoint "không query" sẽ từ chối **mọi** query param.
- Response: `PageResponse<T>` với `content`, `pageNumber`, `pageSize`, `totalElements`, `totalPages`, `last`.

### Idempotency (12 lệnh tài chính)

Mọi POST ghi sổ tài chính đều bắt buộc header:

```http
Idempotency-Key: 7f3c2a1e-...
```

- Định dạng: `[A-Za-z0-9._:-]{1,128}`.
- Phạm vi: **principal + operation + key** (operation là loại lệnh, ví dụ `REVIEW`), **không phải theo donation**.
- Cùng key + cùng digest body → trả lại response cũ (replay).
- Cùng key + body khác digest → **409 `DONATION_COMMAND_CONFLICT`**.
- Khuyến nghị FE sinh key mới cho **mỗi lần bấm gửi**, không tái dùng giữa các donation khác nhau dù cùng operation.

### Lỗi chung của module

| HTTP | errorCode | Khi nào |
|------|-----------|---------|
| 400 | `INVALID_DONATION_REQUEST` | Body/query/header sai, field lạ, sai kiểu, version âm, amount sai |
| 400 | `INVALID_DONATION_REFERENCE` | ID tham chiếu không thuộc donation/clan/campaign, proof sai mục đích/đã dùng |
| 401 | `UNAUTHORIZED` | Thiếu/hết hạn JWT, user không `ACTIVE` khi ghi |
| 403 | `ACCESS_DENIED` | Không đúng vai trò hoặc thao tác không khả dụng cho tài khoản |
| 404 | `RESOURCE_NOT_FOUND` | Không tồn tại hoặc không được phép thấy |
| 409 | `DONATION_VERSION_CONFLICT` | `expectedVersion`/`expectedRequestVersion`/optimistic lock lệch |
| 409 | `DONATION_STATE_CONFLICT` | Trạng thái không cho phép thao tác |
| 409 | `DONATION_REFUND_LIMIT` | Vượt số dư khả dụng/approved/outstanding |
| 409 | `DONATION_COMMAND_CONFLICT` | Idempotency key xung đột, hoặc bank reference đã dùng |
| 409 | `DONATION_BANK_POLICY_UNAPPROVED` | Nhánh manual cần bank policy; gồm create/instructions khi SePay tắt |
| 409 | `DONATION_BANK_LINK_REQUIRED` | Linked account không đủ điều kiện hoặc cần owner hiện tại xác thực lại |
| 409 | `DONATION_BANK_LINK_CONFLICT` | Phiên link đang pending, account đã đổi hoặc environment không khớp |
| 503 | `DONATION_BANK_UNAVAILABLE` | Bank Hub chưa bật hoặc không khả dụng |
| 503 | `DONATION_SEPAY_UNAVAILABLE` | SePay HTTP/config không khả dụng; lỗi đã được làm sạch |
| 415 | `INVALID_DONATION_CONTENT_TYPE` | Content-Type không phải JSON |
| 503 | `DONATION_PROOF_UNAVAILABLE` | Kho chứng từ chưa sẵn sàng (hiện luôn xảy ra) |
| 500 | — | Lỗi không xử lý (fallback, không có errorCode) |

- Với lỗi 415 do Spring chặn trước controller, body có thể **không có `errorCode`**.
- `ApiResponse.error` luôn có `status`, `message`, `timestamp`; `errorCode` chỉ có với `BusinessException`.

### Enum

- `DonationCampaignStatus`: `DRAFT`, `OPEN`, `CLOSED`, `CANCELLED`
- `DonationStatus`: `PENDING`, `SUCCESS`, `FAILED`, `REFUNDED`
- `DonationRefundState`: `NONE`, `PARTIAL`, `FULL`
- `RefundRequestStatus`: `REQUESTED`, `APPROVED`, `PARTIALLY_COMPLETED`, `COMPLETED`, `REJECTED`, `WITHDRAWN`, `RELEASED`, `PARTIALLY_RELEASED`
- `DonationProofPurpose`: `DONOR_RECEIPT`, `REVIEW`, `REFUND_TRANSFER`, `ADJUSTMENT`
- `DonationRecordOrigin`: `LEGACY_UNRECONCILED`, `MVP_RECORDED`
- `DonationFinancialAction` (nội bộ, tương ứng operation): `CREATE_DONATION`, `REVIEW`, `REQUEST_REFUND`, `APPROVE_REFUND`, `WITHDRAW_REFUND`, `RELEASE_REFUND`, `RECORD_REFUND`, `OPEN_ISSUE`, `REVIEW_ISSUE`, `AMOUNT_CONSENT`, `ADJUST`, `DISPOSITION`

---

## A. Quỹ nhận tiền (3 endpoint)

### 1. POST `/api/v1/clans/{clanId}/fund-accounts` — Tạo quỹ nhận tiền

- Tạo fund account + snapshot holder name đầu tiên (`configVersion=0`).
- Xác thực/quyền: JWT; **owner clan**.
- Path: `clanId` > 0. Query: không được gửi.
- Body **chính xác 4 field**:

| Field | Kiểu | Bắt buộc | Ràng buộc |
|-------|------|----------|-----------|
| `bankSource` | string | Có | 1–64; **không có khoảng trắng đầu/cuối**; giữ nguyên giá trị |
| `accountNumber` | string | Có | 1–64; **không có khoảng trắng đầu/cuối**; giữ nguyên giá trị |
| `holderName` | string | Có | 1–255 sau trim |
| `enabled` | boolean | Không | mặc định `false` |

```json
{
  "bankSource": "VIETCOMBANK",
  "accountNumber": "0071000123456",
  "holderName": "Nguyen Van A",
  "enabled": true
}
```

- Response thành công: **HTTP 201**, body.status = 201, `ApiResponse<FundAccountResponse>`:

```json
{
  "status": 201,
  "message": "Created",
  "data": {
    "id": 31,
    "clanId": 12,
    "version": 0,
    "enabled": true,
    "snapshotId": 41,
    "bankSource": "VIETCOMBANK",
    "accountNumber": "0071000123456",
    "holderName": "Nguyen Van A",
    "verificationBasis": "OWNER_DECLARED_NOT_BANK_VERIFIED",
    "createdAt": "2026-10-19T09:00:00"
  },
  "timestamp": "2026-10-19T10:00:00"
}
```

- Lỗi: 400 (`INVALID_DONATION_REQUEST`); 401; 403; 404 (clan không tồn tại).
- Lưu ý: cặp `bankSource` + `accountNumber` là identity dùng chung; tạo trùng cặp này sẽ tái sử dụng identity, không báo lỗi. `holderName` chỉ là **owner khai báo**, chưa xác minh với ngân hàng.

### 2. PATCH `/api/v1/clans/{clanId}/fund-accounts/{id}` — Cập nhật quỹ

- Chỉ đổi `holderName` và/hoặc `enabled`; **không đổi được** `bankSource`/`accountNumber`.
- Xác thực/quyền: owner clan.
- Path: `clanId`, `id` > 0. Query: không được gửi.
- Body **chỉ 3 field**, phải có ít nhất 2 field (bắt buộc có `expectedVersion`):

| Field | Kiểu | Bắt buộc | Ràng buộc |
|-------|------|----------|-----------|
| `expectedVersion` | number | Có | ≥0; khớp `version` hiện tại |
| `holderName` | string | Không | 1–255 sau trim; bỏ trống/`null` → giữ holder mới nhất |
| `enabled` | boolean | Không | |

```json
{ "expectedVersion": 0, "holderName": "Nguyen Van B", "enabled": false }
```

- Response thành công: **HTTP 200**, `ApiResponse<FundAccountResponse>`; `version` tăng 1; `snapshotId` là snapshot mới.
- Lỗi: 400; 401; 403; 404 (account không thuộc clan); 409 `DONATION_VERSION_CONFLICT`.
- Lưu ý: mỗi lần update luôn tạo snapshot holder mới kể cả khi chỉ đổi `enabled`.

### 3. GET `/api/v1/clans/{clanId}/fund-accounts` — Danh sách quỹ

- Xác thực/quyền: owner clan.
- Query: `page`, `size` (không nhận `status`).
- Sort: `createdAt DESC`, `id DESC`.
- Response: **HTTP 200**, `ApiResponse<PageResponse<FundAccountResponse>>`.
- Lỗi: 400; 401; 403; 404 (clan).

---

## B. Chiến dịch gây quỹ (7 endpoint)

### 4. POST `/api/v1/clans/{clanId}/donation-campaigns` — Tạo chiến dịch

- Luôn tạo ở trạng thái `DRAFT`, `version=0`, `currency="VND"`.
- Xác thực/quyền: owner clan.
- Query: không được gửi.
- Body cho phép tối đa 11 field:

| Field | Kiểu | Bắt buộc | Ràng buộc |
|-------|------|----------|-----------|
| `name` | string | Có | 1–255 sau trim |
| `purpose` | string | Không | 1–2000 |
| `cancellationRules` | string | Không | 1–2000 |
| `supportContact` | string | Không | 1–500 |
| `eventId` | number | Không | ID > 0, event thuộc clan |
| `fundAccountId` | number | Không | ID > 0, fund thuộc clan |
| `expectedFundAccountVersion` | number | Chỉ khi có `fundAccountId` | ≥0; khớp version fund hiện tại |
| `currency` | string | Không | nếu gửi phải đúng `"VND"` |
| `targetAmount` | number | Không | integer > 0 |
| `opensAt` | datetime | Không | đúng format |
| `closesAt` | datetime | Không | nếu có thì phải có `opensAt` và **sau** `opensAt` |

```json
{
  "name": "Quỹ hỗ trợ dòng họ 2026",
  "purpose": "Hỗ trợ học bổng và việc hiếu hỷ",
  "cancellationRules": "Hoàn theo yêu cầu của donor khi chiến dịch bị hủy",
  "supportContact": "hotro@vietlineage.vn",
  "fundAccountId": 31,
  "expectedFundAccountVersion": 0,
  "targetAmount": 100000000,
  "opensAt": "2026-11-01T00:00:00",
  "closesAt": "2026-12-31T23:59:59"
}
```

- Response thành công: **HTTP 201**, body.status = 201, `ApiResponse<DonationCampaignResponse>`:

```json
{
  "status": 201,
  "message": "Created",
  "data": {
    "id": 88,
    "clanId": 12,
    "version": 0,
    "status": "DRAFT",
    "name": "Quỹ hỗ trợ dòng họ 2026",
    "purpose": "Hỗ trợ học bổng và việc hiếu hỷ",
    "cancellationRules": "Hoàn theo yêu cầu của donor khi chiến dịch bị hủy",
    "supportContact": "hotro@vietlineage.vn",
    "currency": "VND",
    "targetAmount": 100000000,
    "eventId": null,
    "fundAccountVersionId": 41,
    "fundAccountVersion": 0,
    "opensAt": "2026-11-01T00:00:00",
    "closesAt": "2026-12-31T23:59:59",
    "openedAt": null,
    "closedAt": null,
    "cancelledAt": null,
    "cancelReason": null
  },
  "timestamp": "2026-10-19T10:00:00"
}
```

- Lỗi: 400; 401; 403; 404 (clan); 409 `DONATION_VERSION_CONFLICT` (fund version lệch); 400 `INVALID_DONATION_REFERENCE`/409 (event/fund không hợp lệ, event bị privacy hold...).
- Lưu ý: có thể tạo DRAFT **không cần** fund account/event; nhưng muốn `open` phải bổ sung đủ `purpose`, `cancellationRules`, `supportContact`, `opensAt` và fund account.

### 5. PATCH `/api/v1/clans/{clanId}/donation-campaigns/{id}` — Sửa chiến dịch

- PATCH từng phần; body phải có `expectedVersion` + ít nhất 1 field khác.
- Xác thực/quyền: owner clan.
- Path: `clanId`, `id`. Query: không được gửi.
- Field cho phép: như tạo + `expectedVersion`.
- Quy tắc theo trạng thái:
  - `DRAFT`: sửa mọi field được phép.
  - `OPEN`/`CLOSED`: **chỉ được sửa `supportContact`** (kèm `expectedVersion`); giá trị phải khác `null`.
  - `CANCELLED`: không được sửa bất kỳ field nào → 409.
- Đổi fund: nếu gửi `fundAccountId` phải kèm `expectedFundAccountVersion`; gửi `fundAccountId: null` để bỏ fund (chỉ khi DRAFT).
- Response: **HTTP 200**, `ApiResponse<DonationCampaignResponse>`, `version` tăng.
- Lỗi: 400; 401; 403; 404; 409 `DONATION_STATE_CONFLICT`/`DONATION_VERSION_CONFLICT`.

### 6. GET `/api/v1/clans/{clanId}/donation-campaigns` — Danh sách chiến dịch

- Xác thực/quyền: owner clan hoặc member `ACTIVE`.
- Query: `page`, `size`, `status` (tuỳ chọn).
- Visibility:
  - Owner thấy **tất cả** trạng thái và mọi event/member/location thuộc clan.
  - Member chỉ thấy `OPEN`/`CLOSED`/`CANCELLED`; nếu gắn event thì event phải `PUBLISHED`/`CANCELLED`, member liên quan không bị xóa định danh/archive/merged và phải `MEMBERS_ONLY`, location `PUBLIC`/`MEMBERS_ONLY`.
- Sort: `createdAt DESC`, `id DESC`.
- Response: **HTTP 200**, `ApiResponse<PageResponse<DonationCampaignResponse>>`.
- Lỗi: 400; 401; 403; 404 (clan).

### 7. GET `/api/v1/clans/{clanId}/donation-campaigns/{id}` — Chi tiết chiến dịch

- Cùng quy tắc visibility như list; campaign `DRAFT` chỉ owner xem được (member nhận 404).
- Query: không được gửi.
- Response: **HTTP 200**, `ApiResponse<DonationCampaignResponse>`.
- Lỗi: 400; 401; 403; 404.

### 8. POST `/api/v1/clans/{clanId}/donation-campaigns/{id}/open` — Mở chiến dịch

- Chuyển `DRAFT → OPEN`.
- Xác thực/quyền: owner clan.
- Body **chính xác 1 field**: `expectedVersion` (≥0, khớp version hiện tại).
- Điều kiện mở:
  - đã có `purpose`, `cancellationRules`, `supportContact`, `opensAt`;
  - `closesAt` (nếu có) phải sau `opensAt`;
  - đã gắn fund snapshot; fund còn `enabled` và version fund hiện tại bằng version snapshot;
  - event gắn kèm (nếu có) phải `PUBLISHED`;
  - thời điểm hiện tại phải **trước** `closesAt` (được mở trước `opensAt`).
- Response: **HTTP 200**, `ApiResponse<DonationCampaignResponse>` đầy đủ; `openedAt` được set.
- Lỗi: 400; 401; 403; 404; 409 `DONATION_STATE_CONFLICT`; 409 `DONATION_VERSION_CONFLICT`.

### 9. POST `/api/v1/clans/{clanId}/donation-campaigns/{id}/close` — Đóng chiến dịch

- Chuyển `OPEN → CLOSED` (từ `DRAFT`/`CLOSED`/`CANCELLED` → 409).
- Xác thực/quyền: owner clan.
- Body **chính xác 1 field**: `expectedVersion`.
- Response: **HTTP 200** nhưng **đã bị redacted** (mapper `stopped`):

```json
{
  "status": 200,
  "message": "Success",
  "data": {
    "id": 88,
    "clanId": 12,
    "version": 4,
    "status": "CLOSED",
    "name": null,
    "purpose": null,
    "cancellationRules": null,
    "supportContact": null,
    "currency": null,
    "targetAmount": null,
    "eventId": null,
    "fundAccountVersionId": null,
    "fundAccountVersion": null,
    "opensAt": null,
    "closesAt": null,
    "openedAt": null,
    "closedAt": "2026-10-19T10:00:00",
    "cancelledAt": null,
    "cancelReason": null
  },
  "timestamp": "2026-10-19T10:00:00"
}
```

- FE phải gọi lại `GET detail` nếu cần nội dung campaign.
- Lỗi: 400; 401; 403; 404; 409 `DONATION_STATE_CONFLICT`/`DONATION_VERSION_CONFLICT`.

### 10. POST `/api/v1/clans/{clanId}/donation-campaigns/{id}/cancel` — Hủy chiến dịch

- Chuyển `DRAFT`/`OPEN`/`CLOSED → CANCELLED`.
- Xác thực/quyền: owner clan.
- Body **chính xác 2 field**:

| Field | Kiểu | Bắt buộc | Ràng buộc |
|-------|------|----------|-----------|
| `expectedVersion` | number | Có | ≥0 |
| `reason` | string | Có | 1–2000 sau trim |

- Hệ quả: sinh **1 donation notice cho mỗi donor** có donation `MVP_RECORDED` trong campaign (kind `CAMPAIGN_CANCELLED`), trong cùng transaction.
- Response: **HTTP 200** redacted như `close`; `status="CANCELLED"`, `cancelledAt` có giá trị, **`cancelReason=null`** (không trả lý do dù đã lưu).
- Lỗi: 400; 401; 403; 404; 409 `DONATION_STATE_CONFLICT`/`DONATION_VERSION_CONFLICT`.
- Lưu ý: hủy campaign **không tự động hoàn tiền**; donor phải dùng luồng refund/disposition.

---

## C. Lệnh tài chính (12 endpoint)

### Response chung cho 12 lệnh

Trừ `CREATE_DONATION` trả **HTTP 201**, 11 lệnh còn lại trả **HTTP 200**. Tất cả trả `ApiResponse<DonationCommandResponse>`:

```json
{
  "status": 200,
  "message": "Success",
  "data": {
    "donation": {
      "id": 501,
      "clanId": 12,
      "campaignId": 88,
      "version": 3,
      "origin": "MVP_RECORDED",
      "status": "SUCCESS",
      "declaredAmount": 500000,
      "confirmedAmount": 500000,
      "refundedAmount": 0,
      "reservedRefundAmount": 0,
      "allocatedAmount": 0,
      "refundState": "NONE",
      "refundDue": false,
      "createdAt": "2026-10-19T09:00:00"
    },
    "entry": {
      "id": 9001,
      "kind": "CONFIRM_RECEIPT",
      "resultVersion": 3,
      "selfReviewed": false,
      "amount": 500000,
      "previousAmount": null,
      "refundRequestId": null,
      "targetCampaignId": null,
      "issueState": null,
      "parentEntryId": null,
      "reason": "Đã đối chiếu sao kê",
      "recordedAt": "2026-10-19T10:00:00"
    }
  },
  "timestamp": "2026-10-19T10:00:00"
}
```

- `donation.version` tăng sau mỗi lệnh; `entry.resultVersion` bằng version sau lệnh.
- `entry.kind` thường bằng tên action, trừ:
  - `REVIEW` → `CONFIRM_RECEIPT` hoặc `REJECT_CLAIM`;
  - `APPROVE_REFUND` reject → `REJECT_REFUND`;
  - `RECORD_REFUND` → `REFUND_TRANSFER`;
  - `DISPOSITION` chọn hoàn tiền → `REFUND_CHOICE`.
- `entry.amount`, `previousAmount`, `refundRequestId`, `targetCampaignId`, `issueState`, `parentEntryId`, `reason` có thể `null`.

### 11. POST `/api/v1/clans/{clanId}/donation-campaigns/{campaignId}/donations` — Tạo donation

- Người gọi trở thành donor; donation mới `PENDING`, `version=0`.
- Xác thực/quyền: JWT; owner clan hoặc member `ACTIVE`.
- Path: `clanId`, `campaignId` > 0. Query: không được gửi.
- Header: `Idempotency-Key` **bắt buộc**.
- Body **chính xác 5 field**:

| Field | Kiểu | Bắt buộc | Ràng buộc |
|-------|------|----------|-----------|
| `amount` | number | Có | integer 1–999999999999 |
| `currency` | string | Có | đúng `"VND"` |
| `message` | string | Không | ≤255 sau trim; rỗng → `null` |
| `expectedCampaignVersion` | number | Có | ≥0; khớp `campaign.version` |
| `expectedFundAccountVersion` | number | Có | ≥0; khớp config version fund của campaign |

```json
{
  "amount": 500000,
  "currency": "VND",
  "message": "Ủng hộ quỹ học bổng",
  "expectedCampaignVersion": 2,
  "expectedFundAccountVersion": 0
}
```

- Điều kiện: campaign `OPEN`; hiện tại nằm trong `[opensAt, closesAt)`; fund `enabled` và version còn khớp snapshot; event (nếu có) `PUBLISHED`. Khi SePay bật, fund cần linked account ACTIVE và authorization của owner hiện tại; khi tắt dùng bank policy manual.
- Response: **HTTP 201**, body.status = 201, `DonationCommandResponse`; `entry.kind="CREATE_DONATION"`, `entry.amount=amount`.
- Khi SePay bật, payment intent `PENDING` và mã chuyển khoản được tạo cùng transaction với donation. FE lấy thông tin tại `transfer-instructions`; không tự tạo mã hoặc số tài khoản.
- Lỗi riêng: 409 `DONATION_VERSION_CONFLICT`; 409 `DONATION_STATE_CONFLICT` (campaign đóng/chưa tới giờ/hết hạn/fund tắt); 409 `DONATION_BANK_LINK_REQUIRED` hoặc `DONATION_BANK_POLICY_UNAPPROVED` theo nhánh; 400; 401; 403; 404.
- Lưu ý: `message` **không** có trong `DonationResponse` trả về.

### 12. POST `/api/v1/donations/{id}/reviews` — Owner xác nhận/từ chối donation

- Xác thực/quyền: **owner clan** của donation.
- Path: `id` > 0. Query: không được gửi. Header: `Idempotency-Key`.
- Body cho phép 8 field; `expectedVersion` và `reason` luôn bắt buộc:

| Field | Kiểu | Bắt buộc | Ghi chú |
|-------|------|----------|---------|
| `expectedVersion` | number | Có | version donation hiện tại |
| `decision` | string | Có | `CONFIRM_RECEIPT` hoặc `REJECT_CLAIM` |
| `reason` | string | Có | 1–2000 |
| `amount` | number | Chỉ `CONFIRM_RECEIPT` | integer 1–999999999999; số tiền thực nhận |
| `proofId` | number | Chỉ `CONFIRM_RECEIPT` | proof purpose `REVIEW`, do chính owner upload, chưa dùng |
| `bankReference` | string | Chỉ `CONFIRM_RECEIPT` | 1–128; **không khoảng trắng đầu/cuối**; không được tái sử dụng |
| `bankOccurredAt` | datetime | Chỉ `CONFIRM_RECEIPT` | không được ở tương lai |
| `mismatchConsentId` | number | Không | bắt buộc khi `amount != declared amount`; là entry `AMOUNT_CONSENT` của donor |

- `REJECT_CLAIM`: **không được gửi** `amount`, `proofId`, `bankReference`, `bankOccurredAt`, `mismatchConsentId`; donation `PENDING → FAILED`.
- `CONFIRM_RECEIPT`:
  - donation phải `PENDING`;
  - nếu `amount` khác `declaredAmount` phải có `mismatchConsentId` khớp amount + fingerprint ngân hàng + version hiện tại;
  - donation `PENDING → SUCCESS`, `confirmedAmount=amount`;
  - `selfReviewed=true` nếu owner cũng là donor.
- Response: **HTTP 200**, `DonationCommandResponse`.
- Lỗi: 400 `INVALID_DONATION_REFERENCE` (proof sai/đã dùng); 409 `DONATION_STATE_CONFLICT` (donation không PENDING, consent sai); 409 `DONATION_REFUND_LIMIT` nếu arithmetic vượt; 409 `DONATION_COMMAND_CONFLICT` (bank reference trùng); 409 `DONATION_BANK_POLICY_UNAPPROVED`; 409 version; 403.

### 13. POST `/api/v1/donations/{id}/refund-requests` — Donor yêu cầu hoàn tiền

- Xác thực/quyền: **chỉ donor**.
- Path: `id`; Query: không; Header: `Idempotency-Key`.
- Body **chính xác 3 field**:

| Field | Kiểu | Bắt buộc | Ràng buộc |
|-------|------|----------|-----------|
| `expectedVersion` | number | Có | version donation |
| `amount` | number | Có | integer 1–999999999999; ≤ số dư khả dụng chưa cam kết |
| `reason` | string | Có | 1–2000 |

- Số dư khả dụng = `confirmed - refunded - reservedRefund - allocated`.
- Tạo refund request `REQUESTED`; **chưa** trừ `reservedRefundAmount`.
- Response: HTTP 200; `entry.kind="REQUEST_REFUND"`, `entry.refundRequestId` là ID request mới.
- Lỗi: 409 `DONATION_REFUND_LIMIT`; 409 `DONATION_STATE_CONFLICT` (donation legacy); 409 version; 403; 404.
- Lưu ý: nhiều request `REQUESTED` cùng lúc **không** bị trừ vào nhau; chỉ khi approve mới giữ chỗ. Có thể approve request sau bị 409 nếu vượt số dư.

### 14. POST `/api/v1/donations/{id}/refund-requests/{child}/review` — Duyệt/từ chối yêu cầu hoàn

- Xác thực/quyền: owner clan.
- Path: `id` (donation), `child` (refund request). Query: không; Header: `Idempotency-Key`.
- Body **chính xác 5 field**:

| Field | Kiểu | Bắt buộc | Ghi chú |
|-------|------|----------|---------|
| `expectedVersion` | number | Có | version donation |
| `expectedRequestVersion` | number | Có | version refund request |
| `decision` | string | Có | `APPROVE` hoặc `REJECT` |
| `amount` | number | Chỉ `APPROVE` | ≤ `requestedAmount`, ≤ số dư khả dụng |
| `reason` | string | Có | 1–2000 |

- `APPROVE`: request `REQUESTED → APPROVED`; giữ chỗ `reservedRefundAmount += amount`.
- `REJECT`: request `REQUESTED → REJECTED`; không giữ chỗ; **không gửi** `amount`.
- Response: HTTP 200; `entry.kind="APPROVE_REFUND"` hoặc `"REJECT_REFUND"`; `entry.amount` chỉ có khi approve.
- Lỗi: 409 `DONATION_STATE_CONFLICT` (request không `REQUESTED`); 409 `DONATION_REFUND_LIMIT`; 409 version; 400; 403; 404.

### 15. POST `/api/v1/donations/{id}/refund-requests/{child}/withdraw` — Donor rút yêu cầu

- Xác thực/quyền: **chỉ donor**.
- Body **chính xác 3 field**:

| Field | Kiểu | Bắt buộc |
|-------|------|----------|
| `expectedVersion` | number | Có |
| `expectedRequestVersion` | number | Có |
| `reason` | string | Có (1–2000) |

- Chỉ request `REQUESTED → WITHDRAWN`; không thay đổi tiền.
- Response: HTTP 200; `entry.kind="WITHDRAW_REFUND"`, `entry.refundRequestId`.
- Lỗi: 409 `DONATION_STATE_CONFLICT`; 409 version; 403; 404.

### 16. POST `/api/v1/donations/{id}/refund-requests/{child}/release` — Owner giải phóng phần chưa chuyển

- Xác thực/quyền: owner clan.
- Body **chính xác 4 field**:

| Field | Kiểu | Bắt buộc | Ràng buộc |
|-------|------|----------|-----------|
| `expectedVersion` | number | Có | |
| `expectedRequestVersion` | number | Có | |
| `noOutstandingTransfer` | boolean | Có | **phải là `true`** (cam kết không còn chuyển khoản ngoài hệ thống) |
| `reason` | string | Có | 1–2000 |

- Request phải `APPROVED` hoặc `PARTIALLY_COMPLETED`; giải phóng `outstanding = approved - completed - released`; status thành `RELEASED`/`PARTIALLY_RELEASED`; giảm `reservedRefundAmount`.
- Response: HTTP 200; `entry.kind="RELEASE_REFUND"`, `entry.amount = outstanding`.
- Lỗi: 400 (flag thiếu/false); 409 `DONATION_STATE_CONFLICT` (không còn outstanding); 409 `DONATION_REFUND_LIMIT`; 409 version; 403; 404.

### 17. POST `/api/v1/donations/{id}/refund-requests/{child}/transfers` — Ghi nhận chuyển tiền hoàn

- Xác thực/quyền: owner clan.
- Body **chính xác 7 field**:

| Field | Kiểu | Bắt buộc | Ràng buộc |
|-------|------|----------|-----------|
| `expectedVersion` | number | Có | |
| `expectedRequestVersion` | number | Có | |
| `amount` | number | Có | ≤ outstanding của request |
| `proofId` | number | Có | proof purpose `REFUND_TRANSFER`, gắn đúng refund request, do owner upload, chưa dùng |
| `bankReference` | string | Có | 1–128; không khoảng trắng đầu/cuối; không trùng |
| `bankOccurredAt` | datetime | Có | không tương lai |
| `reason` | string | Có | 1–2000 |

- Request phải `APPROVED`/`PARTIALLY_COMPLETED`; cộng `refundedAmount`; giảm `reservedRefundAmount`; request thành `COMPLETED`/`PARTIALLY_COMPLETED`.
- Response: HTTP 200; `entry.kind="REFUND_TRANSFER"`, `entry.amount`.
- Lỗi: 400 `INVALID_DONATION_REFERENCE`; 409 `DONATION_REFUND_LIMIT`; 409 `DONATION_STATE_CONFLICT`; 409 `DONATION_COMMAND_CONFLICT` (bank ref trùng); 409 `DONATION_BANK_POLICY_UNAPPROVED`; 409 version; 403.

### 18. POST `/api/v1/donations/{id}/issues` — Mở issue trên donation

- Xác thực/quyền: donor hoặc owner clan.
- Body **chính xác 2 field**: `expectedVersion`, `reason` (1–2000; bắt buộc).
- Tạo entry gốc `kind="OPEN_ISSUE"`, `issueState="OPEN"`; không đổi tiền/trạng thái donation.
- Response: HTTP 200; `entry.kind="OPEN_ISSUE"`, `entry.issueState="OPEN"`; `entry.id` dùng làm `{child}` khi review issue.
- Lỗi: 409 version; 400; 403; 404.

### 19. POST `/api/v1/donations/{id}/issues/{child}/review` — Cập nhật trạng thái issue

- Xác thực/quyền: owner clan.
- Path: `child` là **ID entry gốc `OPEN_ISSUE`** (không phải entry review).
- Body **chính xác 3 field**:

| Field | Kiểu | Bắt buộc | Ràng buộc |
|-------|------|----------|-----------|
| `expectedVersion` | number | Có | version donation |
| `state` | string | Có | `UNDER_REVIEW` hoặc `RESOLVED` |
| `reason` | string | Có | 1–2000 |

- Luồng trạng thái: `OPEN → UNDER_REVIEW → RESOLVED`; không được lặp lại trạng thái hiện tại, không nhảy `OPEN → RESOLVED`, không đổi sau `RESOLVED`.
- Response: HTTP 200; entry mới `kind="REVIEW_ISSUE"`, `parentEntryId=child`, `issueState` là trạng thái mới.
- Lỗi: 400 `INVALID_DONATION_REFERENCE` (child không phải `OPEN_ISSUE`); 409 `DONATION_STATE_CONFLICT`; 409 version; 403; 404.

### 20. POST `/api/v1/donations/{id}/amount-consents` — Donor xác nhận số tiền thực chuyển

- Xác thực/quyền: **chỉ donor**.
- Body **chính xác 5 field**:

| Field | Kiểu | Bắt buộc | Ràng buộc |
|-------|------|----------|-----------|
| `expectedVersion` | number | Có | |
| `amount` | number | Có | integer 0–999999999999 |
| `bankReference` | string | Có | 1–128; không khoảng trắng đầu/cuối |
| `bankOccurredAt` | datetime | Có | không tương lai |
| `reason` | string | Có | 1–2000 |

- Tạo entry `AMOUNT_CONSENT` lưu `referenceDigest` của account + direction `IN` + reference namespace/scope + `bankReference` + `bankOccurredAt`; **không** đổi amount/status donation.
- Dùng cho owner `REVIEW` khi amount lệch và cho `ADJUST`.
- Response: HTTP 200; `entry.kind="AMOUNT_CONSENT"`, `entry.amount`.
- Lỗi: 409 `DONATION_BANK_POLICY_UNAPPROVED` (hiện luôn xảy ra); 409 version; 400; 403; 404.

### 21. POST `/api/v1/donations/{id}/adjustments` — Owner điều chỉnh số tiền đã xác nhận

- Xác thực/quyền: owner clan.
- Body **chính xác 5 field**:

| Field | Kiểu | Bắt buộc | Ràng buộc |
|-------|------|----------|-----------|
| `expectedVersion` | number | Có | |
| `correctedAmount` | number | Có | integer 0–999999999999 |
| `proofId` | number | Có | proof purpose `ADJUSTMENT`, do owner upload, chưa dùng |
| `mismatchConsentId` | number | Có | entry `AMOUNT_CONSENT` của donor |
| `reason` | string | Có | 1–2000 |

- Yêu cầu donation đã có entry `CONFIRM_RECEIPT` đầu tiên; consent phải khớp donor, đúng amount, đúng fingerprint ngân hàng gốc và `resultVersion == donation.version`.
- Cập nhật `confirmedAmount=correctedAmount`; nếu 0 và donation không `PENDING` → `FAILED`; nếu >0 → `SUCCESS`/`REFUNDED` theo refunded.
- Entry `kind="ADJUST"`, `parentEntryId` = entry `CONFIRM_RECEIPT` gốc, `previousAmount` = confirmed cũ, dùng lại bank transaction gốc, **không tạo bank transaction mới**.
- Response: HTTP 200.
- Lỗi: 409 `DONATION_STATE_CONFLICT` (không có confirm/consent sai); 400 `INVALID_DONATION_REFERENCE`; 409 `DONATION_REFUND_LIMIT` (giảm confirmed xuống dưới refunded+reserved+allocated); 409 version; 403.
- Lưu ý: proof `ADJUSTMENT` chỉ reserve được khi donation đã có `confirmedAmount > 0`.

### 22. POST `/api/v1/donations/{id}/disposition-consents` — Donor chọn xử lý khi campaign bị hủy

- Xác thực/quyền: **chỉ donor**.
- Điều kiện: campaign của donation đang `CANCELLED` và `confirmedAmount > 0`.
- Body cho phép 7 field; `expectedVersion`, `choice`, `reason` bắt buộc:

| Field | Kiểu | Bắt buộc | Ghi chú |
|-------|------|----------|---------|
| `expectedVersion` | number | Có | |
| `choice` | string | Có | `CHANGE_PURPOSE` hoặc `REFUND` |
| `reason` | string | Có | 1–2000 |
| `amount` | number | Chỉ `CHANGE_PURPOSE` | integer >0; ≤ số dư khả dụng chưa cam kết |
| `targetCampaignId` | number | Chỉ `CHANGE_PURPOSE` | campaign đích, khác campaign nguồn, cùng clan |
| `expectedCampaignVersion` | number | Chỉ `CHANGE_PURPOSE` | version campaign nguồn |
| `expectedTargetCampaignVersion` | number | Chỉ `CHANGE_PURPOSE` | version campaign đích |

- `CHANGE_PURPOSE`:
  - campaign đích phải `OPEN`, trong thời gian nhận, fund `enabled`/current;
  - fund identity của campaign đích phải **trùng** fund identity của donation;
  - donor phải đọc được campaign đích;
  - tăng `allocatedAmount` của donation, entry `kind="DISPOSITION"`, `targetCampaignId`, `amount`.
- `REFUND`: **không gửi** 4 field `amount/targetCampaignId/expectedCampaignVersion/expectedTargetCampaignVersion`; chỉ ghi entry `kind="REFUND_CHOICE"`; sau đó donor đi tiếp luồng `refund-requests`.
- Response: HTTP 200.
- Lỗi: 409 `DONATION_STATE_CONFLICT` (campaign chưa hủy/confirmed=0); 400 `INVALID_DONATION_REFERENCE` (target trùng/khác clan/fund identity lệch); 409 `DONATION_REFUND_LIMIT` (amount vượt số dư); 409 version; 409 `DONATION_BANK_POLICY_UNAPPROVED` (CHANGE_PURPOSE, hiện luôn xảy ra); 403.

---

## D. Truy vấn donation (8 endpoint)

### 23. GET `/api/v1/donations/me` — Donation của tôi

- Xác thực/quyền: JWT; trả mọi donation có `donor_id = caller` (gồm cả legacy).
- Query: `page`, `size`.
- Sort: `createdAt DESC`, `id DESC`.
- Response: **HTTP 200**, `ApiResponse<PageResponse<DonationResponse>>`.
- Lỗi: 400; 401.

### 24. GET `/api/v1/clans/{clanId}/donations` — Sổ cái donation của clan

- Xác thực/quyền: **owner clan**.
- Query: `page`, `size`.
- Trả tất cả donation của clan, gồm `LEGACY_UNRECONCILED`.
- Response: **HTTP 200**, `ApiResponse<PageResponse<DonationResponse>>`.
- Lỗi: 400; 401; 403; 404 (clan).

### 25. GET `/api/v1/donations/{id}` — Chi tiết donation

- Xác thực/quyền: **donor hoặc owner clan**.
- Query: không được gửi.
- Response: **HTTP 200**, `ApiResponse<DonationResponse>`.
- Lỗi: 400; 401; 403; 404.

`DonationResponse`:

| Field | Kiểu | Ghi chú |
|-------|------|---------|
| `id`, `clanId` | number | |
| `campaignId` | number/null | `null` với legacy |
| `version` | number | |
| `origin` | string | `MVP_RECORDED` hoặc `LEGACY_UNRECONCILED` |
| `status` | string/null | legacy có thể `null` |
| `declaredAmount` | number | legacy trả amount gốc |
| `confirmedAmount`, `refundedAmount`, `reservedRefundAmount`, `allocatedAmount` | number/null | legacy có thể `null` |
| `refundState` | string/null | `NONE`/`PARTIAL`/`FULL`; `null` nếu confirmed `null` |
| `refundDue` | boolean | campaign `CANCELLED` và `confirmed - refunded - allocated > 0` |
| `createdAt` | datetime | |

### 26. GET `/api/v1/donations/{id}/transfer-instructions` — Thông tin chuyển khoản

- Xác thực/quyền: **chỉ donor**.
- Điều kiện: donation `PENDING`; campaign còn `OPEN`, trong thời gian nhận; fund snapshot của donation trùng snapshot campaign; fund `enabled`/current. SePay bật: account được owner hiện tại cấp quyền, intent `PENDING` chưa hết hạn và khớp account/environment/snapshot. SePay tắt: bank policy manual phải được duyệt.
- Query: không được gửi.
- Response: **HTTP 200**, `ApiResponse<DonationInstructionsResponse>`:

```json
{
  "status": 200,
  "message": "Success",
  "data": {
    "snapshotId": 41,
    "bankSource": "VIETCOMBANK",
    "accountNumber": "0071000123456",
    "holderName": "Nguyen Van A",
    "verificationBasis": "OWNER_DECLARED_NOT_BANK_VERIFIED"
  },
  "timestamp": "2026-10-19T10:00:00"
}
```

- Lỗi: 409 `DONATION_STATE_CONFLICT` (donation không PENDING/campaign đóng/ngoài thời gian/fund hoặc intent lệch/hết hạn); 409 `DONATION_BANK_LINK_REQUIRED`; 409 `DONATION_BANK_POLICY_UNAPPROVED` khi nhánh manual chưa được duyệt; 403 (không phải donor); 404.
- Khi `verificationBasis=OWNER_DECLARED_NOT_BANK_VERIFIED`, holder là owner tự khai. Khi `SEPAY_LINKED_ACCOUNT`, dùng dữ liệu và routing tài khoản do BE đã đối chiếu provider. FE giữ nguyên routing VA/prefix và không suy tài khoản đích từ số đã mask.

SePay bật bổ sung các field optional sau vào `data` (field null được bỏ khỏi JSON):

| Field | Kiểu | Ghi chú |
|---|---|---|
| `verificationBasis` | string | `SEPAY_LINKED_ACCOUNT` |
| `paymentCode` | string | `VL` + 16 ký tự; mã riêng của intent |
| `transferContent` | string | Nội dung chuyển khoản phải giữ nguyên |
| `amount` | number | VND nguyên, bằng intent |
| `qrUrl` | string | URL ảnh QR do BE tạo, không chứa merchant credential |
| `expiresAt` | datetime | Giờ UTC+7 không offset; mặc định 30 phút |

QR/redirect không phải dấu hiệu đã nhận tiền. FE đọc lại donation/history; receipt đã được đối soát có `entry.kind=SEPAY_RECEIPT`, donation `SUCCESS`. Hết hạn hoặc mismatch cần owner review; không tự retry tạo donation bằng một Idempotency-Key khác để coi receipt cũ thành payment mới. Chi tiết [nguồn SePay và đối soát](../sepay-bank-hub-backend.md).

### 27. GET `/api/v1/donations/{id}/history` — Lịch sử ghi sổ

- Xác thực/quyền: donor hoặc owner clan.
- Query: `page`, `size`.
- Trả mọi `DonationFinancialEntry` của donation (gồm cả issue/review issue/adjust).
- Sort: `createdAt DESC`, `id DESC`.
- Response: **HTTP 200**, `ApiResponse<PageResponse<DonationEntryResponse>>`.
- Lỗi: 400; 401; 403; 404.

### 28. GET `/api/v1/donations/{id}/issues` — Danh sách issue gốc

- Xác thực/quyền: donor hoặc owner clan.
- Query: `page`, `size`.
- Chỉ trả entry `kind="OPEN_ISSUE"`; field `issueState` là trạng thái của entry con mới nhất (`OPEN` nếu chưa review).
- Sort: `createdAt DESC`, `id DESC`.
- Response: **HTTP 200**, `ApiResponse<PageResponse<DonationEntryResponse>>`; dùng `entry.id` cho endpoint review issue.
- Lỗi: 400; 401; 403; 404.

### 29. GET `/api/v1/donations/{id}/refund-requests` — Danh sách yêu cầu hoàn

- Xác thực/quyền: donor hoặc owner clan.
- Query: `page`, `size`.
- Sort: `createdAt DESC`, `id DESC`.
- Response: **HTTP 200**, `ApiResponse<PageResponse<DonationRefundResponse>>`:

```json
{
  "status": 200,
  "message": "Success",
  "data": {
    "content": [
      {
        "id": 77,
        "version": 2,
        "status": "APPROVED",
        "requestedAmount": 300000,
        "approvedAmount": 200000,
        "completedAmount": 0,
        "releasedAmount": 0,
        "outstandingAmount": 200000
      }
    ],
    "pageNumber": 0,
    "pageSize": 20,
    "totalElements": 1,
    "totalPages": 1,
    "last": true
  },
  "timestamp": "2026-10-19T10:00:00"
}
```

- `outstandingAmount = approvedAmount - completedAmount - releasedAmount`.
- Lỗi: 400; 401; 403; 404.

### 30. GET `/api/v1/clans/{clanId}/donation-campaigns/{id}/summary` — Tổng hợp chiến dịch

- Xác thực/quyền: owner clan hoặc member `ACTIVE`; campaign phải visible với caller.
- Query: không được gửi.
- Chỉ tính donation `MVP_RECORDED`.
- Response: **HTTP 200**, `ApiResponse<DonationSummaryResponse>`:

```json
{
  "status": 200,
  "message": "Success",
  "data": {
    "originalReceived": 5000000,
    "completedRefund": 300000,
    "refundReserved": 200000,
    "allocationOut": 500000,
    "allocationIn": 1000000,
    "netRecordedReceived": 4700000,
    "purposeRecordedAmount": 5200000,
    "basis": "OWNER_RECONCILED_NOT_BANK_BALANCE"
  },
  "timestamp": "2026-10-19T10:00:00"
}
```

Công thức:
- `originalReceived = Σ confirmedAmount`
- `completedRefund = Σ refundedAmount`
- `refundReserved = Σ reservedRefundAmount`
- `allocationOut = Σ allocatedAmount`
- `allocationIn = Σ entry DISPOSITION.amount` nhắm vào campaign này
- `netRecordedReceived = originalReceived - completedRefund`
- `purposeRecordedAmount = netRecordedReceived + allocationIn - allocationOut`

- Lỗi: 400; 401; 403; 404.
- Lưu ý: đây là số liệu **ghi sổ nội bộ**, không phải số dư ngân hàng thực tế.
- `basis=RECORDED_RECEIPTS_NOT_BANK_BALANCE` khi SePay đang bật hoặc campaign có receipt nguồn SePay; nhánh manual còn `OWNER_RECONCILED_NOT_BANK_BALANCE`.

---

## E. Chứng từ (6 endpoint)

Quy ước chung:

- File chỉ nhận **ảnh**: `image/jpeg`, `image/png`, `image/webp`; dung lượng `1..5.242.880` byte (5 MiB).
- Quy trình: `POST .../reserve` → nhận `ticketId` + URL upload + headers → PUT file trực tiếp lên storage → `POST .../{ticket}/finalize` → nhận proof.
- Vé upload có hạn **300 giây**; URL trả về có `expiresAt`; phải gửi đúng `httpMethod` và `requiredHeaders`.
- Finalize là idempotent khi ticket đã `VERIFIED`: gọi lại trả proof cũ.
- **Hiện toàn bộ nhóm này trả 503 `DONATION_PROOF_UNAVAILABLE`** vì chưa có implementation `DonationProofStore`.

### 31. POST `/api/v1/donations/{id}/receipt-uploads` — Xin vé upload biên nhận (donor)

- Xác thực/quyền: **chỉ donor**.
- Query: không.
- Body **chính xác 3 field**:

| Field | Kiểu | Bắt buộc | Ràng buộc |
|-------|------|----------|-----------|
| `expectedVersion` | number | Có | version donation |
| `mime` | string | Có | `image/jpeg`/`image/png`/`image/webp` |
| `sizeBytes` | number | Có | 1–5.242.880 |

- Donation phải `PENDING`; purpose luôn là `DONOR_RECEIPT`.
- Response: **HTTP 201**, body.status = 201, `ApiResponse<DonationProofTicketResponse>`:

```json
{
  "status": 201,
  "message": "Created",
  "data": {
    "ticketId": 301,
    "url": "https://storage.example/upload?...",
    "httpMethod": "PUT",
    "expiresAt": "2026-10-19T10:05:00Z",
    "requiredHeaders": { "Content-Type": "image/jpeg" }
  },
  "timestamp": "2026-10-19T10:00:00"
}
```

- Lỗi: 400; 401; 403; 404; 409 `DONATION_STATE_CONFLICT` (donation không PENDING); 409 version; 503 `DONATION_PROOF_UNAVAILABLE`.

### 32. POST `/api/v1/donations/{id}/receipt-uploads/{ticket}/finalize` — Xác nhận upload biên nhận

- Xác thực/quyền: **chỉ donor**; ticket phải do caller tạo.
- Body **chính xác 1 field**: `expectedVersion` — phải bằng version donation lúc reserve (nếu ticket chưa `VERIFIED`).
- Query: không.
- Response: **HTTP 200**, `ApiResponse<DonationProofResponse>`:

```json
{
  "status": 200,
  "message": "Success",
  "data": {
    "id": 401,
    "purpose": "DONOR_RECEIPT",
    "refundRequestId": null,
    "mime": "image/jpeg",
    "sizeBytes": 345678,
    "recordedAt": "2026-10-19T10:03:00"
  },
  "timestamp": "2026-10-19T10:03:00"
}
```

- Lỗi: 400; 401; 403; 404 (ticket không tồn tại/không thuộc caller); 409 `DONATION_STATE_CONFLICT` (hết hạn, `FAILED`, đang verify); 409 version; 503.

### 33. GET `/api/v1/donations/{id}/receipts/{proof}/download` — Link tải biên nhận

- Xác thực/quyền: người gọi phải là donor hoặc owner clan (donor thường dùng); proof purpose phải `DONOR_RECEIPT`.
- Query: không.
- Response: **HTTP 200**, `ApiResponse<DonationProofTicketResponse>`; URL chỉ sống **≤60 giây**, `ticketId` chính là `proofId`.
- Lỗi: 400; 401; 403; 404; 503.

### 34. POST `/api/v1/donations/{id}/proof-uploads` — Xin vé upload chứng từ (owner)

- Xác thực/quyền: **owner clan**.
- Query: không.
- Body **chính xác 5 field**:

| Field | Kiểu | Bắt buộc | Ràng buộc |
|-------|------|----------|-----------|
| `expectedVersion` | number | Có | |
| `purpose` | string | Có | `REVIEW`, `REFUND_TRANSFER`, `ADJUSTMENT` (không nhận `DONOR_RECEIPT`) |
| `refundRequestId` | number | Chỉ `REFUND_TRANSFER` | phải có; các purpose khác **không được gửi** |
| `mime` | string | Có | ảnh jpeg/png/webp |
| `sizeBytes` | number | Có | 1–5.242.880 |

- Điều kiện theo purpose:
  - `REVIEW`: donation `PENDING`;
  - `ADJUSTMENT`: `confirmedAmount > 0`;
  - `REFUND_TRANSFER`: refund request thuộc donation và đang `APPROVED`/`PARTIALLY_COMPLETED`.
- Response: **HTTP 201**, `DonationProofTicketResponse` (như endpoint 31).
- Lỗi: 400; 401; 403; 404; 409 `DONATION_STATE_CONFLICT`; 409 version; 503.

### 35. POST `/api/v1/donations/{id}/proof-uploads/{ticket}/finalize` — Xác nhận upload chứng từ

- Xác thực/quyền: **owner clan**; ticket phải do caller tạo.
- Body **chính xác 1 field**: `expectedVersion` (như endpoint 32).
- Response: **HTTP 200**, `DonationProofResponse` với purpose tương ứng; `refundRequestId` có giá trị nếu `REFUND_TRANSFER`.
- Lỗi: 400; 401; 403; 404; 409; 503.

### 36. GET `/api/v1/donations/{id}/proofs/{proof}/download` — Link tải chứng từ

- Xác thực/quyền: **owner clan**; proof purpose phải khác `DONOR_RECEIPT` (`REVIEW`/`REFUND_TRANSFER`/`ADJUSTMENT`).
- Query: không.
- Response: **HTTP 200**, `DonationProofTicketResponse`, URL ≤60 giây.
- Lỗi: 400; 401; 403; 404; 503.

> Khi reserve, nếu storage trả URL có `expiresAt` muộn hơn hạn cho phép, service coi như không khả dụng (503).
> `finalize` kiểm tra lại trạng thái donation và refund request; nếu donation thay đổi giữa chừng (version khác ticket) → 409.

---

## F. Thông báo donation (3 endpoint)

### 37. GET `/api/v1/donations/notifications` — Hộp thư donation

- Xác thực/quyền: JWT; chỉ notice mà caller là recipient và visible theo `ownerOnly`.
- Query: `page`, `size`.
- Sort: `notification.createdAt DESC`, `notice.id DESC`.
- Response: **HTTP 200**, `ApiResponse<PageResponse<DonationNoticeResponse>>`:

```json
{
  "status": 200,
  "message": "Success",
  "data": {
    "content": [
      {
        "id": 1700,
        "donationId": 501,
        "kind": "CONFIRM_RECEIPT",
        "title": "Donation update",
        "status": "SENT",
        "createdAt": "2026-10-19T10:00:00"
      }
    ],
    "pageNumber": 0,
    "pageSize": 20,
    "totalElements": 1,
    "totalPages": 1,
    "last": true
  },
  "timestamp": "2026-10-19T10:00:00"
}
```

- `id` là **notificationId** (dùng cho endpoint read), không phải notice id.
- `title` luôn cố định `"Donation update"`; `kind` là loại entry hoặc `CAMPAIGN_CANCELLED`; `status` là `SENT`/`READ`.
- Ai nhận notice:
  - owner nhận khi donor tạo donation, yêu cầu/rút hoàn, amount consent, disposition/refund choice, mở issue (nếu owner không phải actor);
  - donor nhận khi owner review, duyệt/từ chối/giải phóng/chuyển tiền hoàn, review issue, adjust;
  - campaign cancel → mỗi donor 1 notice.
- Lỗi: 400; 401.

### 38. GET `/api/v1/donations/notifications/unread-count` — Số notice chưa đọc

- Xác thực/quyền: JWT.
- Query: không được gửi.
- Response: **HTTP 200**, `ApiResponse<Long>` — chỉ đếm notification `SENT` trong phạm vi visible:

```json
{ "status": 200, "message": "Success", "data": 3, "timestamp": "2026-10-19T10:00:00" }
```

- Lỗi: 400; 401.

### 39. POST `/api/v1/donations/notifications/{id}/read` — Đánh dấu đã đọc

- Xác thực/quyền: JWT; `id` là notificationId từ inbox.
- Query: không. Body: **không được gửi**.
- Response: **HTTP 204 No Content**.
- Lỗi: 400 (có body/query); 401; 404 (không visible/không tồn tại).
- Lưu ý: gọi lại vẫn 204; không có endpoint "đánh dấu tất cả đã đọc".

---

## G. SePay Bank Hub và giao dịch chờ đối soát (8 endpoint mới)

Toàn bộ route dưới đây đã có source; **chưa có kết quả build/test/sandbox/live được xác minh trong tài liệu này**. Hợp đồng đầy đủ, env và bước nghiệm thu: [sepay-bank-hub-backend.md](../sepay-bank-hub-backend.md).

| # | Method / route | Quyền / request chính | Response |
|---|---|---|---|
| 40 | `GET /api/v1/clans/{clanId}/bank-hub` | Owner; không query | `enabled`, `environment`, `version`, `state`, `authorizationRequired`, `pendingUntil` |
| 41 | `GET /api/v1/clans/{clanId}/bank-hub/accounts` | Owner; `page`, `size` | Page: `id`, `version`, `fundAccountId`, `bankCode`, `maskedAccountNumber`, `holderName`, `state`, `authorizedByCurrentOwner`, `verifiedAt` |
| 42 | `POST /api/v1/clans/{clanId}/bank-hub/link-tokens` | Owner; `expectedVersion`, `purpose`, optional `accountId` | `connectionVersion`, `purpose`, `hostedLinkUrl`, `expiresAt` |
| 43 | `POST /api/v1/clans/{clanId}/bank-hub/accounts/{id}/refresh` | Owner; `expectedVersion` của account | Account như list |
| 44 | `POST /api/v1/integrations/sepay/bank-events` | Provider `X-Secret-Key`, không JWT | ApiResponse success sau inbox admission |
| 45 | `POST /api/v1/integrations/sepay/ipn` | Provider `Authorization: Apikey …`, không JWT | `{ "success": true }` sau inbox admission |
| 46 | `GET /api/v1/clans/{clanId}/donation-bank-transactions` | Owner; `page`, `size` | Page giao dịch SePay |
| 47 | `POST /api/v1/clans/{clanId}/donation-bank-transactions/{id}/review` | Owner; `expectedVersion`, `decision`, `reason`, optional `donationId` | Giao dịch sau review |

Onboarding FE: đọc status → POST link-tokens purpose `LINK_BANK_ACCOUNT` → mở hosted URL → chờ provider event → đọc lại status/accounts → dùng `fundAccountId` cho campaign. Company được BE tạo dưới nhãn `VietLineage Clan {clanId}`. Không gửi credential, company XID, bank-account XID hoặc thông tin ngân hàng nhập tay để cấp quyền.

`UNLINK_BANK_ACCOUNT`/`REACTIVATE_BANK_ACCOUNT` bắt buộc `accountId` local. LINK không được gửi `accountId`. Phiên local kéo dài tối đa 30 phút; refresh/version có thể thay đổi qua callback, cần GET lại trước command mới. UNLINK dừng intake local ngay; bỏ dở hosted flow không tự bật lại. Sau chuyển owner, authorization cũ không cho nhận donation mới; owner mới phải thực hiện hosted flow phù hợp. GET/refresh không tự cấp lại quyền.

Queue item: `id`, `version`, `status`, `reason`, `transactionId`, `bankAccountXid`, `direction`, `amount`, `content`, `bankOccurredAt`, `donationId`, `reviewReason`, `processedAt`. Status: `RECEIVED`, `CONFIRMED`, `REVIEW_REQUIRED`, `IGNORED`. `RECEIVED` có thể đang chờ retry từ inbox sau lỗi xử lý, không phải đã nhận tiền vào donation.

Review `MATCH` cần `donationId`; ví dụ:

```json
{ "expectedVersion": 1, "decision": "MATCH", "donationId": 501, "reason": "Đối chiếu mã bị thiếu" }
```

MATCH vẫn kiểm đúng account, số tiền và thời gian của intent; không sửa dữ liệu ngân hàng hoặc bỏ qua mismatch. `IGNORE` chỉ bỏ qua đối soát giao dịch, không hoàn tiền và không đổi ledger đã ghi. Các giao dịch thiếu/nhiều mã, sai amount/account, late hoặc campaign không hợp lệ được giữ review; debit không cộng tiền. Hai callback dùng schema và khóa khác nhau; FE không gọi hoặc lưu khóa. Official [IPN](https://developer.sepay.vn/vi/bankhub/thong-bao-bien-dong-so-du), [lifecycle events](https://developer.sepay.vn/vi/bankhub/webhook-event).

## Điểm cần xác nhận / giới hạn vận hành

- **SePay mặc định tắt, chưa nghiệm thu provider:** enable cần merchant credentials/callbacks và linked account hợp lệ; nhánh create/instructions SePay có implementation. Manual review/refund/consent/adjustment vẫn giữ policy/proof gate riêng; không mở fake policy để chạy thật.
- `[CẦN XÁC NHẬN]` **Kho chứng từ chưa được triển khai**: chỉ có `UnavailableDonationProofStore`, nên cả 6 endpoint chứng từ trả 503; kéo theo review/refund transfer/adjust không thể hoàn tất vì thiếu `proofId`.
- `[CẦN XÁC NHẬN]` Response `close`/`cancel` campaign bị **redacted toàn bộ nội dung** (`name`, `purpose`, `supportContact`, `cancelReason`... đều `null`) và `cancelReason` không được trả; FE phải gọi lại detail. Cần xác nhận đây là contract mong muốn.
- `[CẦN XÁC NHẬN]` `Idempotency-Key` có phạm vi **principal + operation + key**, không theo donation; tái dùng key cho donation khác cùng operation có thể replay nhầm hoặc 409. Cần thống nhất FE luôn sinh key mới mỗi request.
- `[CẦN XÁC NHẬN]` Member `ACTIVE` được tạo donation nhưng **không xem được** donation của người khác (chỉ donor/owner xem detail/history/refund); chỉ owner xem ledger. Cần xác nhận yêu cầu sản phẩm.
- `[CẦN XÁC NHẬN]` Nhiều refund request `REQUESTED` không giữ chỗ khi tạo (chỉ giữ khi approve), nên tổng request có thể vượt số dư; approve sau sẽ 409. Cần xác nhận có muốn chặn sớm theo tổng pending hay không.
- `[CẦN XÁC NHẬN]` Fund account không cho đổi `bankSource`/`accountNumber`; muốn đổi phải tạo fund account mới và cập nhật campaign. Cần xác nhận UX.
- `[CẦN XÁC NHẬN]` Campaign `OPEN`/`CLOSED` chỉ sửa được `supportContact` và không thể xóa về `null`; `CANCELLED` không sửa được gì. Cần xác nhận.
- `[CẦN XÁC NHẬN]` Campaign có thể `open` trước `opensAt` (miễn trước `closesAt`); donation chỉ tạo được khi đã tới `opensAt`. Cần xác nhận luồng UX.
- `[CẦN XÁC NHẬN]` `DonationStatus` của legacy có thể `null` và `campaignId`/các amount có thể `null`; FE cần render an toàn cho bản ghi `LEGACY_UNRECONCILED`.

## Chuyển khoản thử từ màn QR — 16/11/2026

Thêm GET/POST `/api/v1/donations/{donationId}/sandbox-payments`, donor-only, không nhận thông tin tài khoản nhận/số tiền/mã từ FE. Xem [contract chuyển khoản thử](../donation-sandbox-payments.md). `SUBMITTED`/`UNKNOWN` không là donation thành công; FE tiếp tục đọc donation cho tới receipt qua IPN/đối soát. Chỉ Sandbox, tài khoản nhận chính, một attempt/donation, không chuyển tiền thật.

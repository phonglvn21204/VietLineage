# 13 — Moderation: gửi báo cáo & kiểm duyệt báo cáo

> Nguồn: `ReportController`, `ReportPrivacyHeaders`, `ReportServiceImpl`, DTO request/response, enum, `ReportTargetAccess`, `ReportPolicy`, `ReportQuota*`, `ReportMapper`, `ReportExceptionHandler`.
> Ngày: 2026-10-19.

## Tổng quan

**8 endpoint**:

| Nhóm | Số endpoint | Tiền tố |
|------|-------------|---------|
| Gửi báo cáo | 1 | `POST /api/v1/clans/{clanId}/reports` |
| Báo cáo của tôi | 2 | `/api/v1/reports/me...` |
| Hàng đợi kiểm duyệt (owner clan) | 3 | `/api/v1/clans/{clanId}/reports...` |
| Lệnh kiểm duyệt (owner clan) | 2 | `/api/v1/clans/{clanId}/reports/{reportId}/start-review`, `/conclusion` |

- Toàn bộ endpoint **yêu cầu JWT**; không có endpoint moderation công khai.
- Nhóm "hàng đợi" và "lệnh kiểm duyệt" **chỉ owner clan**; member `ACTIVE` dù xem được target cũng không truy cập được (403 `REPORT_REVIEW_FORBIDDEN`).
- Mọi response thuộc `/api/v1/reports/me*` và `/api/v1/clans/*/reports*` được filter `ReportPrivacyHeaders` gắn thêm:
  - `Cache-Control: no-store`
  - `Referrer-Policy: no-referrer`
- Dữ liệu trả về chỉ gồm report `recordOrigin=MVP`; report `LEGACY_UNTRUSTED` bị ẩn hoàn toàn (coi như không tồn tại).

> **Cảnh báo hiện trạng mã nguồn**
> - Bean `ReportPolicy` duy nhất là `UnapprovedReportPolicy` (`support/UnapprovedReportPolicy.java:15`):
>   - `requireIntake` ném **503 `REPORT_POLICY_UNAVAILABLE`** → `POST /api/v1/clans/{clanId}/reports` **luôn thất bại** trên cấu hình hiện tại (sau khi target đã được resolve hợp lệ).
>   - `assess()` trả `ReportAssessment.unknown()` (provenance `UNKNOWN`, `policyVersion=null`) → mọi report đều có `reviewAvailability != AVAILABLE`, nên `start-review`/`conclusion` không thể chạy (403/409) và `.../history` trả 404.
>   - `supportsAction()` trả `false`, `verifyAction()` trả `Optional.empty()` → kết luận `RESOLVED` + `ACTION_VERIFIED` không thể thành công.
> - Bean `ReportQuotaPolicy` duy nhất là `UnapprovedReportQuotaPolicy` trả `Optional.empty()` → `ReportQuotaAdmission.active()=false` → mọi quota/rate limit (429) **chưa được kích hoạt**; 2 filter `ReportQuotaRequestFilter`/`ReportQuotaPrincipalFilter` tự bỏ qua request.
> - Vì vậy trên cấu hình hiện tại chỉ có nhóm GET trả dữ liệu cũ (nếu có report MVP từ test harness); toàn bộ luồng ghi/duyệt chưa chạy end-to-end. FE nên dựng UI theo contract bên dưới và xử lý 503/403 như trạng thái "tính năng chưa sẵn sàng".

## Quy ước chung

### Xác thực và quyền

| Thao tác | Ai được phép |
|----------|--------------|
| Gửi báo cáo | Owner clan hoặc member `ACTIVE` của clan; target phải truy cập được theo quy tắc target |
| `GET /reports/me`, `GET /reports/me/{reportId}` | Chính người gửi (reporter) |
| `GET /clans/{clanId}/reports`, `GET /clans/{clanId}/reports/{reportId}`, `.../history` | Owner clan |
| `POST .../start-review`, `POST .../conclusion` | Owner clan; kết luận chỉ người đã `start-review` |

- JWT thiếu/hết hạn, user không `ACTIVE` → **401 `UNAUTHORIZED`**.
- Không phải owner clan (kể cả member `ACTIVE`) → **403 `REPORT_REVIEW_FORBIDDEN`**.
- Clan không tồn tại hoặc clan `owner_id = NULL` ở endpoint owner → **403 `REPORT_REVIEW_FORBIDDEN`** (không phải 404).
- Report/target không tồn tại hoặc không được phép thấy → **404 `RESOURCE_NOT_FOUND`**.
- Điều kiện truy cập target khi gửi report:
  - `CLAN_WEBSITE`/`POST`: website/post phải đọc được bởi caller (website đã publish theo visibility; post không `DELETED`).
  - `FAMILY_MEMBER`: member không archive/merge, không erasure-pending, chưa xóa định danh; non-owner chỉ thấy member `visibility=MEMBERS_ONLY`.
  - `FAMILY_RELATIONSHIP`: non-owner chỉ thấy quan hệ `visibility=MEMBERS_ONLY` và `status=ACCEPTED`.

### JSON, body, query

- `Content-Type: application/json` bắt buộc cho 3 endpoint POST (charset vẫn chấp nhận); thiếu/sai → **415 `REPORT_INVALID_CONTENT_TYPE`**.
- Body POST là **raw JSON string**, tối đa **8.192 ký tự**; parser strict:
  - phải là JSON object không rỗng;
  - **không cho field lạ** (allow-list theo từng endpoint), **không cho duplicate key**, không cho token thừa sau JSON;
  - chuỗi được `trim`; rỗng/độ dài ngoài khoảng; ký tự `\0`, surrogate lỗi → 400.
- Các endpoint GET khai báo `@RequestBody(required=false)` nhưng **nếu có body → 400** (parser từ chối mọi body ở GET).
- Query:
  - `GET /reports/me` và `GET /clans/{clanId}/reports` chỉ cho `page`, `size`, `status`.
  - Các GET còn lại **không cho bất kỳ query param nào**.
  - Query lạ, key lặp, giá trị không khớp kiểu → **400 `REPORT_INVALID_INPUT`**.
- Path ID (`clanId`, `reportId`) phải là số nguyên dương.
- Không có endpoint nào nhận `Idempotency-Key` header; cơ chế chống trùng của module dùng `requestId` trong body (xem endpoint 1).

### Phân trang

| Tên | Kiểu | Bắt buộc | Mặc định | Ràng buộc |
|-----|------|----------|----------|-----------|
| `page` | int | Không | `0` | chỉ chữ số; `page*size <= 100000` |
| `size` | int | Không | `20` | 1–100 |
| `status` | string | Không | — | `PENDING` \| `REVIEWING` \| `RESOLVED` \| `REJECTED` (phân biệt hoa/thường) |

- Sắp xếp cố định: `submittedAt` giảm dần, sau đó `id` giảm dần.
- Response `PageResponse<T>`: `content`, `pageNumber`, `pageSize`, `totalElements`, `totalPages`, `last`.

### Thời gian

- Response dùng `Instant`, serialize ISO-8601 UTC có `Z` (ví dụ `2026-10-19T03:00:00Z`), độ chính xác micro-giây.
- `submittedAt` = thời điểm tạo; `updatedAt` = thời điểm thay đổi gần nhất (map từ `changedAt`).

### Enum

| Enum | Giá trị |
|------|---------|
| `ReportTargetType` | `CLAN_WEBSITE`, `POST`, `FAMILY_MEMBER`, `FAMILY_RELATIONSHIP` |
| `ReportStatus` | `PENDING`, `REVIEWING`, `RESOLVED`, `REJECTED` |
| `ReportOutcome` | `ACTION_VERIFIED`, `NOT_SUBSTANTIATED`, `NO_VIOLATION`, `INSUFFICIENT_INFORMATION` |
| `ReportReviewAvailability` | `AVAILABLE`, `INDEPENDENT_REVIEW_REQUIRED`, `TARGET_UNAVAILABLE`, `REVIEW_UNAVAILABLE` |
| `ReportHistoryEvent` | `SUBMITTED`, `REVIEW_STARTED`, `CONCLUDED`, `CONTENT_SCRUBBED` |
| `ReportActorKind` | `REPORTER`, `CONCERNED_OWNER`, `CREATOR`, `EDITOR`, `PUBLISHER`, `CONFIRMED_SUBJECT`, `REMEDIAL_ACTOR` |

`reasonCode` hợp lệ theo target:

| Target | reasonCode cho phép |
|--------|---------------------|
| `CLAN_WEBSITE`, `POST` | `CONTENT_INACCURACY`, `PRIVACY_CONCERN`, `INAPPROPRIATE_CONTENT`, `OTHER` |
| `FAMILY_MEMBER` | `PROFILE_INACCURACY`, `DUPLICATE_PROFILE`, `PRIVACY_CONCERN`, `OTHER` |
| `FAMILY_RELATIONSHIP` | `RELATIONSHIP_INACCURACY`, `INVALID_RELATIONSHIP`, `PRIVACY_CONCERN`, `OTHER` |

### Ý nghĩa `reviewAvailability`

| Giá trị | Ý nghĩa |
|---------|---------|
| `AVAILABLE` | Owner được xem nội dung report và có thể start/conclude |
| `INDEPENDENT_REVIEW_REQUIRED` | Cần người kiểm duyệt độc lập (context chứa actor xung đột hoặc provenance chưa đủ tin cậy) |
| `TARGET_UNAVAILABLE` | Target đã mất hoặc mô tả đã bị scrub |
| `REVIEW_UNAVAILABLE` | Owner clan hiện không `ACTIVE` |

### Quota & rate limit (hiện chưa kích hoạt)

Khi `ReportQuotaPolicy.scope()` có giá trị (test harness), các giới hạn sau được áp dụng; hiện `UnapprovedReportQuotaPolicy` trả rỗng nên **không bao giờ trả 429**:

- HTTP: 600 request/phút toàn cục + 300 request/phút theo peer; chỉ nhận peer loopback (`127.0.0.1`, `::1`, `0:0:0:0:0:0:0:1`), tối đa 16 permit đồng thời; per-user 20/5 phút cho write, 60/10 phút cho read, tối đa 4 permit/user.
- Gửi report: tối đa 3 report MVP đang mở (`PENDING`/`REVIEWING`) theo (reporter, clan); 5/giờ và 10/24 giờ theo (reporter, clan); 20/24 giờ theo reporter; 100/24 giờ theo clan; 1000/24 giờ toàn hệ thống.
- Vượt → **429 `REPORT_QUOTA_EXCEEDED`**; lỗi hạ tầng quota → **503 `REPORT_STORE_UNAVAILABLE`**.

### Lỗi chung của module

`ReportExceptionHandler` được scoped `basePackages=...moderation.controller`, `@Order(0)`, nên mọi lỗi trong controller moderation được map như sau:

| HTTP | errorCode | Khi nào |
|------|-----------|---------|
| 400 | `REPORT_INVALID_INPUT` | Body/query/path sai, field lạ, duplicate key, sai kiểu, version âm |
| 400 | `REPORT_UNSUPPORTED_TARGET` | `target.type` không thuộc 4 loại |
| 400 | `REPORT_UNSUPPORTED_ACTION` | Kết luận `RESOLVED` khi policy không hỗ trợ action (hiện luôn xảy ra), `actionReference.type` sai định dạng `[A-Z_]+`, hoặc `RESOLVED` nhưng `outcomeCode != ACTION_VERIFIED` |
| 401 | `UNAUTHORIZED` | Thiếu/hết hạn JWT, user không `ACTIVE` |
| 403 | `REPORT_REVIEW_FORBIDDEN` | Không phải owner; reviewer không phải người start; reviewer trùng actor trong context; review chưa khả dụng |
| 404 | `RESOURCE_NOT_FOUND` | Report/target không tồn tại hoặc không được phép thấy; history khi report chưa `AVAILABLE` |
| 409 | `REPORT_VERSION_CONFLICT` | `expectedVersion` lệch (optimistic lock / expected sai) |
| 409 | `REPORT_TARGET_CHANGED` | `expectedTargetVersion` lệch (target đã đổi) |
| 409 | `REPORT_STATE_CONFLICT` | Trạng thái không cho phép (start khi không `PENDING`, conclude khi không `REVIEWING`, `expectedVersion=Long.MAX_VALUE`) |
| 409 | `REPORT_ALREADY_OPEN` | Reporter đã có report đang mở cho cùng target |
| 409 | `REPORT_REQUEST_REUSED` | Cùng `requestId` nhưng nội dung khác |
| 409 | `REPORT_TARGET_UNAVAILABLE` | Target biến mất/không truy cập được ở bước ghi |
| 409 | `REPORT_ACTION_UNVERIFIABLE` | Action reference không xác minh được (sai actor/version/target) |
| 415 | `REPORT_INVALID_CONTENT_TYPE` | Content-Type không phải JSON |
| 429 | `REPORT_QUOTA_EXCEEDED` | Vượt quota (hiện chưa kích hoạt) |
| 503 | `REPORT_POLICY_UNAVAILABLE` | `ReportPolicy` chưa được duyệt (hiện luôn xảy ra ở bước gửi report) |
| 503 | `REPORT_STORE_UNAVAILABLE` | Hạ tầng quota/store lỗi |
| 500 | `REPORT_INTERNAL_ERROR` | Lỗi không xử lý (fallback) |

## A. Gửi báo cáo (1 endpoint)

### 1. POST `/api/v1/clans/{clanId}/reports` — Gửi báo cáo

- **Quyền**: JWT; owner clan hoặc member `ACTIVE` của clan; target phải truy cập được (xem quy tắc target ở trên).
- **Query**: không cho phép bất kỳ query param nào.
- **Header**: `Content-Type: application/json`.
- **Body** (raw JSON, allow-list đúng các field sau):

| Field | Kiểu | Bắt buộc | Ràng buộc |
|-------|------|----------|-----------|
| `requestId` | string (UUID) | Có | 36 ký tự; parse được `UUID`; so khớp canonical (không phân biệt hoa/thường khi so) |
| `target` | object | Có | xem bảng target bên dưới |
| `reasonCode` | string | Có | 1–64; thuộc bộ theo `target.type` |
| `description` | string | Có | 10–4000 ký tự sau trim |
| `concernsOwner` | boolean | Có | phải là JSON boolean thật |

**`target`** (allow-list theo `type`):

| `type` | Field bắt buộc | Ghi chú |
|--------|----------------|---------|
| `CLAN_WEBSITE` | chỉ `type` | báo cáo website của clan |
| `POST` | `type`, `postSlug` | `postSlug` 3–100, pattern `[a-z0-9]+(?:-[a-z0-9]+)*` |
| `FAMILY_MEMBER` | `type`, `treeId`, `memberId` | hai ID nguyên > 0 |
| `FAMILY_RELATIONSHIP` | `type`, `treeId`, `relationshipId` | hai ID nguyên > 0 |

- **Chống trùng / idempotency**:
  - Cùng `(reporter, requestId)` + cùng nội dung chuẩn hóa → trả lại receipt cũ (không tạo mới).
  - Cùng `(reporter, requestId)` + nội dung khác → **409 `REPORT_REQUEST_REUSED`**.
  - Reporter đã có report đang mở cho cùng `(target.type, target.id)` → **409 `REPORT_ALREADY_OPEN`** (unique constraint `uk_report_open`).
- **Response**:
  - Tạo mới: **HTTP 201**, body `ApiResponse<ReportReceiptResponse>` với `status=201`, `message="Created"`.
  - Replay: **HTTP 200**, body `status=200`, `message="Success"`.
- **`ReportReceiptResponse`**:

| Field | Kiểu | Ghi chú |
|-------|------|---------|
| `id` | number | ID report |
| `version` | number | version optimistic lock |
| `status` | string | `PENDING` khi tạo mới |
| `submittedAt` | string (ISO Instant) | |
| `updatedAt` | string (ISO Instant) | |
| `reviewAvailability` | string | tính lại tại thời điểm trả response |
| `outcomeCode` | string\|null | `null` khi chưa kết luận (field bị bỏ khi null) |

- **Lỗi**: 400 (body sai, reason sai target, UUID sai), 401, 403 (`UNAUTHORIZED` nếu user không `ACTIVE`), 404 (clan/target không thấy), 409, 415, 503 (policy hiện tại).
- **Hiện trạng**: sau khi resolve target hợp lệ, `requireIntake` ném **503 `REPORT_POLICY_UNAVAILABLE`** → endpoint chưa tạo được report.

## B. Báo cáo của tôi (2 endpoint)

### 2. GET `/api/v1/reports/me` — Danh sách report tôi đã gửi

- **Quyền**: JWT; chỉ trả report có `reporter = user hiện tại`.
- **Query**: `page`, `size`, `status` (tùy chọn).
- **Body**: không được gửi.
- **Response**: `ApiResponse<PageResponse<ReportReceiptResponse>>`, mỗi phần tử có `reviewAvailability` tính riêng.
- **Lỗi**: 400 query sai; 401.

### 3. GET `/api/v1/reports/me/{reportId}` — Chi tiết report của tôi

- **Quyền**: JWT; chỉ reporter của report.
- **Query**: không cho phép.
- **Response**: `ApiResponse<ReportDetailResponse>` — receipt được "unwrapped" nên các field của receipt nằm ở cấp cao nhất, kèm:

| Field | Kiểu | Ghi chú |
|-------|------|---------|
| `submittedContent` | object\|null | chỉ có khi target còn resolve được và `description` chưa bị scrub |
| `submittedContent.target` | object | selector target (field `null` bị bỏ) |
| `submittedContent.reasonCode` | string | |
| `submittedContent.description` | string | |
| `submittedContent.concernsOwner` | boolean | |
| `review` | object\|null | **luôn `null` với reporter** (chỉ owner thấy) |

- **Lỗi**: 400, 401, 404 (không phải report của mình hoặc không tồn tại).

## C. Hàng đợi kiểm duyệt — owner clan (3 endpoint)

### 4. GET `/api/v1/clans/{clanId}/reports` — Hàng đợi report của clan

- **Quyền**: owner clan (member `ACTIVE` → 403).
- **Query**: `page`, `size`, `status` (tùy chọn).
- **Response**: `ApiResponse<PageResponse<ReportQueueResponse>>`, mỗi phần tử gồm receipt (unwrapped) +:

| Field | Kiểu | Ghi chú |
|-------|------|---------|
| `contentAvailable` | boolean | `true` chỉ khi `reviewAvailability=AVAILABLE` |
| `target` | object\|null | chỉ có khi `contentAvailable=true` |
| `reasonCode` | string\|null | chỉ có khi `contentAvailable=true` |

- **Hiện trạng**: `UnapprovedReportPolicy` khiến `contentAvailable` luôn `false` → `target`/`reasonCode` luôn vắng.
- **Lỗi**: 400, 401, 403 (không phải owner, clan không tồn tại/owner null).

### 5. GET `/api/v1/clans/{clanId}/reports/{reportId}` — Chi tiết report (owner)

- **Quyền**: owner clan.
- **Query**: không cho phép.
- **Response**: `ApiResponse<ReportDetailResponse>` (receipt unwrapped) + `submittedContent` + `review`; cả hai field con chỉ có khi `reviewAvailability=AVAILABLE`:

| `review` | Kiểu | Ghi chú |
|----------|------|---------|
| `reviewerId` | number\|null | người bắt đầu review |
| `startedAt` | string\|null | |
| `submittedTargetVersion` | number\|null | target version tại thời điểm gửi |
| `reviewedTargetVersion` | number\|null | target version tại thời điểm start-review |
| `currentTargetVersion` | number | target version hiện tại |
| `note` | string\|null | note kết luận |

- **Hiện trạng**: `submittedContent`/`review` luôn `null`; phần receipt vẫn trả 200.
- **Lỗi**: 400, 401, 403, 404.

### 6. GET `/api/v1/clans/{clanId}/reports/{reportId}/history` — Lịch sử report

- **Quyền**: owner clan; yêu cầu `reviewAvailability=AVAILABLE`, nếu không → **404 `RESOURCE_NOT_FOUND`** (không phải 403).
- **Query**: không cho phép.
- **Response**: `ApiResponse<List<ReportHistoryResponse>>`, sắp xếp theo ID tăng dần:

| Field | Kiểu | Ghi chú |
|-------|------|---------|
| `id` | number | |
| `eventType` | string | `SUBMITTED`, `REVIEW_STARTED`, `CONCLUDED` (và `CONTENT_SCRUBBED` nếu có) |
| `reportVersion` | number | version report tại thời điểm ghi |
| `actorId` | number | người thực hiện |
| `occurredAt` | string (ISO Instant) | |
| `fromStatus` | string\|null | |
| `toStatus` | string | |
| `observedTargetVersion` | number | target version quan sát khi gửi/start |
| `outcomeCode` | string\|null | chỉ ở event `CONCLUDED` |
| `reviewedTargetVersion` | number\|null | |
| `currentTargetVersion` | number\|null | |
| `actionKind` | string\|null | chỉ khi kết luận có action |
| `actionId` | number\|null | |

- **Hiện trạng**: luôn 404 do availability không bao giờ `AVAILABLE`.
- **Lỗi**: 400, 401, 403, 404.

## D. Lệnh kiểm duyệt — owner clan (2 endpoint)

### 7. POST `/api/v1/clans/{clanId}/reports/{reportId}/start-review` — Bắt đầu review

- **Quyền**: owner clan; điều kiện `reviewAvailability=AVAILABLE`.
- **Query**: không cho phép.
- **Body** (allow-list đúng 2 field, cả hai **bắt buộc**):

| Field | Kiểu | Ràng buộc |
|-------|------|-----------|
| `expectedVersion` | integer | >= 0; version report hiện tại |
| `expectedTargetVersion` | integer | >= 0; version target hiện tại |

- **Kiểm tra**:
  - Target mất → **409 `REPORT_TARGET_UNAVAILABLE`**.
  - Không `AVAILABLE` (vd `INDEPENDENT_REVIEW_REQUIRED`, `REVIEW_UNAVAILABLE`) → **403**.
  - `expectedVersion` lệch → **409 `REPORT_VERSION_CONFLICT`**; `expectedTargetVersion` lệch → **409 `REPORT_TARGET_CHANGED`**.
  - `expectedVersion = Long.MAX_VALUE` → **409 `REPORT_STATE_CONFLICT`**.
  - Report không ở `PENDING` → **409 `REPORT_STATE_CONFLICT`**.
- **Kết quả**: report chuyển `REVIEWING`, gán `reviewerId = user`, `reviewStartedAt = now`; ghi audit + history `REVIEW_STARTED`.
- **Response**: `ApiResponse<ReportReceiptResponse>` (HTTP 200).

### 8. POST `/api/v1/clans/{clanId}/reports/{reportId}/conclusion` — Kết luận report

- **Quyền**: owner clan; **chỉ người đã start-review** (nếu `reviewerId` khác user → 403).
- **Query**: không cho phép.
- **Body**:

| Field | Kiểu | Bắt buộc | Ràng buộc |
|-------|------|----------|-----------|
| `expectedVersion` | integer | Có | >= 0 |
| `expectedTargetVersion` | integer | Có | >= 0 |
| `decision` | string | Có | parse theo `ReportStatus`; thực tế chỉ nên `RESOLVED`/`REJECTED` |
| `outcomeCode` | string | Có | `ACTION_VERIFIED` \| `NOT_SUBSTANTIATED` \| `NO_VIOLATION` \| `INSUFFICIENT_INFORMATION` |
| `note` | string | Có | 10–2000 ký tự sau trim |
| `actionReference` | object | Có điều kiện | bắt buộc khi `decision=RESOLVED` và `outcomeCode=ACTION_VERIFIED` |
| `actionReference.type` | string | Có | pattern `[A-Z_]+`, 1–64 |
| `actionReference.id` | integer | Có | > 0 |

- **Quy tắc parse**:
  - `decision=RESOLVED` + `outcomeCode=ACTION_VERIFIED` → bắt buộc `actionReference`.
  - `decision=RESOLVED` + outcome khác → `actionReference` không được gửi, nhưng service gọi `supportsAction(null)` → **400 `REPORT_UNSUPPORTED_ACTION`** (hiện luôn).
  - `decision != RESOLVED` + `outcomeCode=ACTION_VERIFIED` → **400**.
  - `decision` khác `RESOLVED`/`REJECTED` (vd `PENDING`, `REVIEWING`) hiện **không bị chặn ở parse** (xem điểm cần xác nhận).
- **Kiểm tra nghiệp vụ**:
  - Version lệch → 409 `REPORT_VERSION_CONFLICT` / `REPORT_TARGET_CHANGED`.
  - Report không ở `REVIEWING` → **409 `REPORT_STATE_CONFLICT`**.
  - Reviewer trong context actor (reporter, owner nếu `concernsOwner=true`, creator/publisher, confirmed subject, remedial actor) → **403 `REPORT_REVIEW_FORBIDDEN`**.
  - `RESOLVED`: action phải verify (đúng actor khác owner, `beforeVersion = reviewedTargetVersion`, `afterVersion = target version hiện tại`, `afterVersion > beforeVersion`, đúng target) → nếu không **409 `REPORT_ACTION_UNVERIFIABLE`**; policy hiện tại không hỗ trợ action → 400 hoặc 409.
  - Không `RESOLVED` (thường là `REJECTED`): target version phải bằng version đã review → lệch → **409 `REPORT_TARGET_CHANGED`**.
- **Kết quả**: report chuyển `decision`, ghi `outcomeCode`, xóa open target (cho phép gửi report mới cùng target), ghi audit + history `CONCLUDED`.
- **Response**: `ApiResponse<ReportReceiptResponse>` (HTTP 200).

## Hiện trạng theo endpoint

| Endpoint | Hành vi trên cấu hình hiện tại |
|----------|-------------------------------|
| `POST /clans/{clanId}/reports` | 503 `REPORT_POLICY_UNAVAILABLE` sau khi target hợp lệ (400/401/403/404/409 vẫn xảy ra trước đó) |
| `GET /reports/me` | 200; nếu có report MVP cũ, `reviewAvailability` là `INDEPENDENT_REVIEW_REQUIRED` hoặc `TARGET_UNAVAILABLE` |
| `GET /reports/me/{reportId}` | 200; `submittedContent` có thể có (reporter vẫn thấy nội dung mình gửi), `review=null` |
| `GET /clans/{clanId}/reports` | 200; `contentAvailable=false`, `target`/`reasonCode` vắng |
| `GET /clans/{clanId}/reports/{reportId}` | 200; `submittedContent=null`, `review=null` |
| `GET .../history` | 404 `RESOURCE_NOT_FOUND` (availability chưa bao giờ `AVAILABLE`) |
| `POST .../start-review` | 403 `REPORT_REVIEW_FORBIDDEN` (hoặc 409 `REPORT_TARGET_UNAVAILABLE` nếu target mất) |
| `POST .../conclusion` | 403 `REPORT_REVIEW_FORBIDDEN` (hoặc 409 nếu target mất) |

## Điểm cần xác nhận

- `[CẦN XÁC NHẬN]` **`ReportPolicy` chưa được duyệt** (`UnapprovedReportPolicy`): gửi report luôn 503, review không bao giờ `AVAILABLE` (start/conclusion 403, history 404), action `RESOLVED` không thể xác minh. Cần bean production hoặc xác nhận tạm dừng luồng này.
- `[CẦN XÁC NHẬN]` **Quota/rate limit chưa kích hoạt** (`UnapprovedReportQuotaPolicy`): các ngưỡng trong mục "Quota & rate limit" chỉ là latent contract; cần xác nhận có bật không để FE xử lý 429.
- `[CẦN XÁC NHẬN]` `decision` ở `conclusion` parse theo `ReportStatus` nhưng service không chặn `PENDING`/`REVIEWING`; cần xác nhận chỉ cho `RESOLVED`/`REJECTED` (nên siết ở parse).
- `[CẦN XÁC NHẬN]` Owner chỉ thấy `submittedContent`/`review`/history khi `reviewAvailability=AVAILABLE`; khi `INDEPENDENT_REVIEW_REQUIRED` owner **không xem được mô tả** và history trả 404 — cần xác nhận đây là chủ đích.
- `[CẦN XÁC NHẬN]` Mỗi reporter chỉ có **một report đang mở cho mỗi target**; gửi lại khi đang mở → 409 `REPORT_ALREADY_OPEN`; sau khi kết luận mới gửi lại được.
- `[CẦN XÁC NHẬN]` `concernsOwner=true` thêm owner vào context actor của report; vì owner cũng là người review (reviewer phải là owner clan), report như vậy **luôn không thể kết luận** (403) — cần xác nhận mục đích field.
- `[CẦN XÁC NHẬN]` `reasonCode` bị giới hạn theo bộ cố định của từng target type (xem bảng); cần xác nhận danh sách này đủ cho sản phẩm.
- `[CẦN XÁC NHẬN]` Non-owner chỉ có thể báo cáo `FAMILY_MEMBER`/`FAMILY_RELATIONSHIP` khi visibility `MEMBERS_ONLY` (member `PUBLIC`/quan hệ `PUBLIC` không báo cáo được) — cần xác nhận có chủ đích.
- `[CẦN XÁC NHẬN]` `requestId` chấp nhận UUID viết hoa (so khớp case-insensitive) và không có header `Idempotency-Key`; FE cần tự sinh UUID mới cho mỗi report.

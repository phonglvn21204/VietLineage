# API cho FE — Dự toán, thu tiền mặt, chi và quyết toán sự kiện

Đối chiếu source ngày **21/11/2026**, BE base commit `b698241`. Ví dụ dùng ID giả; FE phải lấy ID/version thật từ GET. Đây là tài liệu contract của code hiện tại, không xác nhận cloud/production đã sẵn sàng.

Nguồn chuẩn: [controller](../../src/main/java/com/company/project/module/eventfinance/controller/EventFinanceController.java), [validator](../../src/main/java/com/company/project/module/eventfinance/validator/EventFinanceInput.java), [service](../../src/main/java/com/company/project/module/eventfinance/service/impl/EventFinanceServiceImpl.java), [proof service](../../src/main/java/com/company/project/module/eventfinance/service/impl/EventFinanceProofServiceImpl.java), [response DTO](../../src/main/java/com/company/project/module/eventfinance/dto/response/EventFinanceResponses.java). Xem thêm [báo cáo BE](../event-finance-backend.md).

## 1. Quy ước request/response

Base path viết tắt `F` trong tài liệu:

```text
http://localhost:8080/api/v1/clans/{clanId}/events/{eventId}/finance
```

- Tất cả endpoint yêu cầu `Authorization: Bearer <access-token>` qua cơ chế đăng nhập hiện có.
- Request ghi dùng `Content-Type: application/json`. Các command nghiệp vụ yêu cầu đúng một `Idempotency-Key`, regex `[A-Za-z0-9._:-]{1,128}`; dùng `crypto.randomUUID()` được. Reserve/finalize proof không yêu cầu key và không có cam kết replay như command.
- Thao tác mới dùng key mới. Retry timeout giữ nguyên key/body/user. Key được kiểm theo actor trên toàn bộ command tài chính sự kiện; đổi operation/body mà dùng lại key trả409. Replay là acknowledgement gốc, không phải trạng thái hiện tại.
- Không gửi field ngoài allowlist. JSON key trùng, trailing JSON, số dạng string đều không hợp lệ. Raw body tối đa32768 ký tự. Chuỗi trim, không rỗng, không chứa control character kể cả xuống dòng.
- ID nguyên dương; version nguyên không âm. Tiền là JSON number nguyên VND ≤999999999999. amount>0; unitCost cho phép0 nếu tổng dự toán>0. Không gửi currency vào body finance.
- receivedAt/occurredAt: giờ Việt Nam, `yyyy-MM-dd'T'HH:mm:ss`, không Z/offset/millisecond, không ở tương lai. Không dùng trực tiếp toISOString(). approvedAt/confirmedAt/settledAt/paidAt/reportedAt là LocalDateTime nghiệp vụ Việt Nam; expiresAt là Instant có múi giờ. recordedAt audit/entry lấy BaseEntity theo giờ runtime (cấu hình local hiện dùng JVM UTC), không chứa offset; FE cần thống nhất múi giờ runtime với BE. Envelope timestamp không dùng làm ngày nghiệp vụ.
- GET Page chỉ nhận page/size một lần, page≥0 mặc định0, size1–100 mặc định20; offset≤Integer.MAX_VALUE. Không có search/filter/sort tùy chọn. GET chi tiết và mọi request ghi không nhận query.

Envelope tạo mới:

```json
{"status":201,"message":"Created","data":{"resourceType":"PLAN","resourceId":501,"resultVersion":0,"state":"DRAFT"},"timestamp":"2026-11-21T02:00:00"}
```

GET/lệnh khác HTTP200, message Success. Command chỉ trả resourceType/resourceId/resultVersion/state, **không trả detail**. Version thuộc resourceType đó, không luôn là plan. GET lại detail/report sau command.

Page nằm trong data:

```json
{"content":[],"pageNumber":0,"pageSize":20,"totalElements":0,"totalPages":0,"last":true}
```

Field nullable có thể null hoặc vắng tùy serialize; FE parse nullish. Error envelope có status/message/errorCode/timestamp, data có thể vắng.

## 2. Quyền và điều hướng UI

| Đối tượng | Quyền |
|---|---|
| Owner hiện tại của clan | Toàn bộ write, thông tin đầy đủ, danh sách người đóng, entries/history |
| Thành viên ACTIVE | Plan không còn DRAFT, report, expense APPROVED/PAID bị ẩn thông tin riêng tư; event phải được phép xem |
| Donor cash | cash-contributions/me, detail và proof phiếu của mình, kể cả sau rời clan; user vẫn phải ACTIVE |
| Collector/người được giao công việc/giỗ | Không tự có quyền tài chính hoặc xem phiếu người khác |

Owner kiểm theo clan.ownerId, không theo nhãn Quản trị viên/CLAN_HEAD/chức danh nhiệm kỳ. Member không gọi cash list/contributions/entries/history. Non-owner không xem event DRAFT/plan DRAFT. Expense với member ẩn payee/paymentReference/decisionReason, proofIds rỗng. Không có API public cho khách.

## 3. Đủ 22 endpoint

Path nối sau F. Page<T> được bọc trong ApiResponse.data. GET Page nhận `?page=0&size=20`, GET khác không có query.

| # | Method | Path | Quyền | HTTP / data |
|---|---|---|---|---|
| 1 | POST | /plan | Owner | 201 Command |
| 2 | PUT | /plan | Owner | 200 Command |
| 3 | GET | /plan | Owner/member được xem | 200 Plan |
| 4 | POST | /plan/actions | Owner | 200 Command |
| 5 | PATCH | /plan/items/{itemId}/progress | Owner | 200 Command |
| 6 | POST | /cash-contributions | Owner | 201 Command |
| 7 | GET | /cash-contributions | Owner | 200 Page<Cash> |
| 8 | GET | /cash-contributions/me | Donor | 200 Page<Cash> |
| 9 | GET | /cash-contributions/{cashId} | Owner/đúng donor | 200 Cash |
| 10 | POST | /cash-contributions/{cashId}/actions | Owner | 200 Command |
| 11 | POST | /expenses | Owner | 201 Command |
| 12 | PUT | /expenses/{expenseId} | Owner | 200 Command |
| 13 | GET | /expenses | Owner/member được xem | 200 Page<Expense> |
| 14 | GET | /expenses/{expenseId} | Owner/member được xem | 200 Expense |
| 15 | POST | /expenses/{expenseId}/actions | Owner | 200 Command |
| 16 | GET | /entries | Owner | 200 Page<Entry> |
| 17 | GET | /history | Owner | 200 Page<Audit> |
| 18 | GET | /report | Owner/member được xem | 200 Report |
| 19 | GET | /contributions | Owner | 200 Page<Contribution> |
| 20 | POST | /proof-uploads | Owner | 201 Upload |
| 21 | POST | /proof-uploads/{ticketId}/finalize | Owner, uploader khi chưa READY | 200 Proof |
| 22 | GET | /proofs/{proofId}/download | Owner; donor với proof cash của mình | 200 PrivateMediaFile |

## 4. Dự toán và chiến dịch ngân hàng

### Tạo POST F/plan

Mỗi event tối đa1 plan; event không CANCELLED. Event DRAFT/PUBLISHED có thể tạo. Không cần liên kết ngân hàng để tạo plan/thu tiền mặt.

```json
{"name":"Kế hoạch giỗ cụ A","purpose":"Tổ chức giỗ dòng họ","environment":"SANDBOX","items":[{"name":"Mâm cỗ","description":"Chuẩn bị bữa ăn","quantity":2,"unitCost":500000,"assigneeId":702},{"name":"Hương hoa","quantity":1,"unitCost":200000}]}
```

name1–255, purpose1–2000; environment bắt buộc SANDBOX/LIVE; items1–100. Mỗi item name1–255, description tùy chọn1–2000, quantity1–1000000, unitCost0..MAX; assigneeId tùy chọn/null, là User ACTIVE Owner hoặc member ACTIVE cùng clan, không phải FamilyMember ID. Tổng quantity*unitCost do BE tính, >0 và ≤MAX. Ví dụ tổng1200000. Không gửi id/state/budgetTotal/budgetRevision trong request.

### Sửa PUT F/plan

Cùng body tạo kèm expectedVersion của **plan**. Chỉ DRAFT. PUT thay toàn bộ items, item ID/version/workState cũ không được giữ; GET lại sau lưu. budgetRevision bắt đầu1, tăng khi sửa. Không có sửa dự toán sau APPROVED, không xóa plan.

### Actions POST F/plan/actions

```json
{"expectedVersion":0,"action":"APPROVE","reason":"Thống nhất dự toán"}
```

Chỉ ba field trên; reason1–2000 luôn bắt buộc.

| Action | Trước → sau | Điều kiện |
|---|---|---|
| APPROVE | DRAFT → APPROVED | Có items, tổng>0, event không CANCELLED; khóa dự toán |
| OPEN | APPROVED → FUNDRAISING | Event phải PUBLISHED; thu tiền mặt không cần ngân hàng |
| CLOSE | FUNDRAISING → CLOSED | Không còn campaign OPEN của event; đóng campaign trước |
| SETTLE | CLOSED → SETTLED | Checklist mục9 |

Không có SUBMIT/REJECT/REOPEN/CANCEL cho plan. Cùng Owner có thể tạo và duyệt, không yêu cầu hai người độc lập.

### Tiến độ PATCH F/plan/items/{itemId}/progress

```json
{"expectedVersion":0,"workState":"IN_PROGRESS"}
```

Version của **BudgetItem**, không phải plan. workState TODO/IN_PROGRESS/DONE; Owner cập nhật khi chưa SETTLED. Không bắt buộc đi tuần tự; assignee không tự có quyền PATCH.

### Nối luồng donation hiện có

Tạo/publish event theo [09-event.md](09-event.md). Campaign ngân hàng tạo với eventId theo [11-donation.md](11-donation.md) và [SePay](../sepay-bank-hub-backend.md); không tạo campaign trong F.

- Event mới cần plan APPROVED trước mở campaign. Mở campaign chấp nhận plan APPROVED/FUNDRAISING, tự chuyển plan FUNDRAISING và gắn financePlanId/financeBudgetRevision. Không gọi plan OPEN thêm nếu campaign đã chuyển trạng thái; GET lại plan.
- Khi SePay bật, environment plan phải khớp cấu hình BE. targetAmount campaign≤budgetTotal; nếu bỏ trống BE điền budgetTotal. Không tự gửi financePlanId/financeBudgetRevision từ FE.
- Tạo donation chỉ khi plan FUNDRAISING và đúng environment. Event lịch sử chưa bắt buộc plan được giữ tương thích, không suy event mới cũng được bỏ qua plan.
- QR/IPN ghi donation ngân hàng; không tạo cash cho cùng giao dịch. Nút Đóng góp hiện tại đứng tên user đang đăng nhập; dùng mục5 để Owner ghi tiền mặt thay người khác.

## 5. Owner ghi nhận tiền mặt thay thành viên

### Picker tài khoản

Cần User ID, không phải membership.id hoặc hồ sơ gia phả. Có thể dùng GET `/api/v1/clans/{clanId}/events/responsible-candidates?page=0&size=20` (Owner, phần tử userId/fullName): tiêu chí hiện khớp User ACTIVE Owner/member ACTIVE cùng clan; BE finance vẫn kiểm lại. Dùng danh sách này không thay phân công giỗ. API này thuộc module event, ngoài22 endpoint finance.

API `/api/v1/clans/{clanId}/members?status=ACTIVE&page=0&size=20` cũng trả userId nhưng MembershipResponse không có fullName; id là membership ID. Hiện chưa hỗ trợ người chỉ có FamilyMember/chưa có tài khoản hoặc nhập tên donor tự do.

### Tạo POST F/cash-contributions

Plan FUNDRAISING, event PUBLISHED. expectedVersion của **plan**.

```json
{"expectedVersion":2,"donorId":701,"collectedById":702,"receiptNumber":"PT-20261120-001","amount":500000,"receivedAt":"2026-11-20T09:00:00","note":"Thành viên 701 nộp trực tiếp cho người thu 702"}
```

Tất cả field bắt buộc. donorId/collectedById đủ điều kiện như picker, có thể cùng tài khoản. receiptNumber1–128, duy nhất trong clan; note1–2000. Không gửi recordedById/confirmedById/source/state: actor do JWT BE ghi. Result Command resourceType=CASH_CONTRIBUTION, resourceId=cashId, state=PENDING. GET detail để render.

**PENDING chưa tăng tổng thu.** UI tách Người đóng góp / Người thu / Người ghi nhận. Owner có thể nhập cho chính mình hoặc thành viên khác, không gán tất cả cho tài khoản đang thao tác.

### CONFIRM/REJECT: POST F/cash-contributions/{cashId}/actions

expectedVersion của **Cash**. CONFIRM chỉ PENDING, plan FUNDRAISING/CLOSED; cần proof CASH_RECEIPT READY, đúng cashId/version.

```json
{"expectedVersion":0,"action":"CONFIRM","reason":"Đã đối chiếu phiếu thu","proofId":901}
```

Thành công CONFIRMED mới tăng thu, ghi entry CASH_RECEIPT. Plan CLOSED có thể xử lý phiếu tồn, không tạo mới. REJECT chỉ PENDING, plan chưa SETTLED:

```json
{"expectedVersion":0,"action":"REJECT","reason":"Phiếu nhập nhầm"}
```

Không có PUT/xóa phiếu cash. Nhập sai: REJECT rồi tạo phiếu mới với số phiếu mới trong trạng thái cho phép.

### REFUND tiền mặt: cùng endpoint actions

```json
{"expectedVersion":1,"action":"REFUND","reason":"Ghi nhận tiền đã trả lại người đóng","proofId":902,"amount":100000,"reference":"PH-20261120-001","occurredAt":"2026-11-20T10:00:00"}
```

Cash CONFIRMED, plan chưa SETTLED. Proof CASH_REFUND mới/READY/đúng cash/version/chưa dùng. amount≤amount-refundedAmount, đủ available nguồn CASH; occurredAt≥receivedAt và không tương lai; reference1–128, reason1–2000. Cho phép hoàn từng phần/nhiều lần; key/reference/proof phù hợp mới cho mỗi lần. State vẫn CONFIRMED kể cả hoàn hết, xem refundedAmount. Đây là **ghi nhận tiền đã trả ngoài hệ thống**, không đặt lệnh chuyển tiền và không dùng refund request của donation ngân hàng.

## 6. Khoản chi theo dự toán

### POST F/expenses

Plan FUNDRAISING/CLOSED; expectedVersion của **plan**.

```json
{"expectedVersion":3,"budgetItemId":601,"description":"Thanh toán hương hoa","payee":"Cửa hàng hoa A","method":"CASH","amount":150000}
```

Tất cả bắt buộc. budgetItemId cùng plan, description1–2000, payee1–255, method CASH/BANK_TRANSFER. Result EXPENSE/DRAFT, chưa trừ/giữ tiền.

PUT F/expenses/{expenseId}: cùng body nhưng expectedVersion của **Expense**; chỉ DRAFT/REJECTED, plan chưa SETTLED. Gửi đầy đủ; lưu trở lại DRAFT. Không gửi amount trong action RECORD_PAYMENT.

### POST F/expenses/{expenseId}/actions

Version của **Expense**; reason bắt buộc. Mẫu action cơ bản:

```json
{"expectedVersion":0,"action":"SUBMIT","reason":"Trình chi theo dự toán"}
```

| Action | Trước → sau | Tác động |
|---|---|---|
| SUBMIT | DRAFT → SUBMITTED | Chưa giữ tiền |
| APPROVE | SUBMITTED → APPROVED | Đủ dự toán hạng mục và available đúng method; giữ tiền, chưa tính đã chi |
| REJECT | SUBMITTED → REJECTED | PUT sửa rồi SUBMIT lại |
| CANCEL | DRAFT/SUBMITTED/APPROVED/REJECTED → CANCELLED | Giải phóng giữ tiền nếu đã duyệt |
| RECORD_PAYMENT | APPROVED → PAID | Proof EXPENSE_PAYMENT; ghi toàn bộ amount, không trả từng phần |
| RECORD_RETURN | PAID → PAID | Proof EXPENSE_RETURN; tăng returnedAmount |

Tất cả chặn sau SETTLED. Ghi đã chi:

```json
{"expectedVersion":2,"action":"RECORD_PAYMENT","reason":"Đã thanh toán theo hóa đơn","proofId":903,"reference":"PC-20261120-001","occurredAt":"2026-11-20T11:00:00"}
```

Thu hồi chi:

```json
{"expectedVersion":3,"action":"RECORD_RETURN","reason":"Nhận lại tiền hàng thừa","proofId":904,"amount":50000,"reference":"TH-20261120-001","occurredAt":"2026-11-20T12:00:00"}
```

RECORD_RETURN amount≤amount-returnedAmount, occurredAt≥paidAt và không tương lai. reference1–128/reason1–2000. Dùng proof mới đúng version cho mỗi lần; reference trùng có thể409, không dùng lại debit reference đã dùng hoàn donation. **Không chuyển tiền thật qua các API này**; chỉ OWNER_ATTESTED. Không dùng tổng available cash+bank để duyệt một khoản, hai nguồn tách riêng.

## 7. Minh chứng: reserve → PUT → finalize → command

MIME: image/jpeg, image/png, image/webp, application/pdf. sizeBytes1–5242880 (5MiB). Không gửi Base64/multipart vào BE.

| purpose | Liên kết (chỉ một) | Trạng thái target |
|---|---|---|
| CASH_RECEIPT | cashContributionId | PENDING |
| CASH_REFUND | cashContributionId | CONFIRMED |
| EXPENSE_PAYMENT | expenseId | APPROVED |
| EXPENSE_RETURN | expenseId | PAID |

1. GET target lấy version. POST F/proof-uploads, expectedVersion của **cash/expense**, không phải plan/ticket:

```json
{"expectedVersion":0,"purpose":"CASH_RECEIPT","cashContributionId":801,"mime":"image/png","sizeBytes":12345}
```

2. HTTP201, data dạng sau (URL chỉ minh họa):

```json
{"proof":{"id":901,"version":0,"planId":501,"purpose":"CASH_RECEIPT","cashContributionId":801,"mime":"image/png","sizeBytes":12345,"state":"PENDING","expiresAt":"2026-11-21T02:05:00Z"},"upload":{"url":"https://storage.example.invalid/presigned","httpMethod":"PUT","expiresAt":"2026-11-21T02:05:00Z","requiredHeaders":{"content-type":"image/png"}}}
```

3. PUT raw file đến upload.url theo httpMethod/requiredHeaders. Không gửi JWT/cookie BE đến storage, không JSON.stringify(file). Browser tự đặt header do browser quản lý như host/content-length; dùng raw file đúng size, không cố tự set các header đó. Storage cần CORS đúng origin/method/headers. Kiểm upload HTTP thành công mới finalize.
4. POST F/proof-uploads/901/finalize; expectedVersion vẫn là target ở bước1:

```json
{"expectedVersion":0}
```

5. Response data=Proof. Chỉ state READY mới gọi CONFIRM/REFUND/RECORD_PAYMENT/RECORD_RETURN với proofId và cùng target version. Proof phải đúng purpose/resource, chưa dùng trong entry; không tái dùng cho hai giao dịch.

Ticket5phút; PENDING/VERIFYING/READY/FAILED. Finalize READY trả proof hiện có nhưng command vẫn kiểm target version. Ticket.version chỉ metadata, không dùng thay version cash/expense. Target đã đổi thì refetch và tạo proof mới cho thao tác đã xem lại, không ép version để dùng proof cũ. Không có GET ticket hoặc endpoint tự phục hồi FAILED; không retry reserve vô hạn.

GET F/proofs/901/download trả PrivateMediaFile (url/httpMethod/expiresAt/requiredHeaders); dùng URL ngắn hạn, không lưu vào DB/Web Storage/log/analytics.

**Local chưa cấu hình kho file private theo lựa chọn trước của user.** Reserve có thể503 EVENT_FINANCE_STORAGE_UNAVAILABLE; chưa nghiệm thu file thật. FE hiển thị chưa sẵn sàng và giữ form; không bỏ proof, dựng URL thay thế, hoặc tự đánh dấu xác nhận. Bucket phải private, public bucket không phải minh chứng thay thế.

## 8. Report, sổ và tổng hợp

GET F/report là số authoritative. bank/cash cùng kiểu SourceTotals:

```text
balance = received - refunded - spent + returned + allocationIn - allocationOut
available = balance - refundReserved - expenseReserved
```

Report.balance/available là tổng hai nguồn. budgetItems.remainingBudget=plannedAmount-(net đã chi+phần đã duyệt giữ tiền). Không cộng PENDING cash vào thu; APPROVED expense chỉ giữ tiền, không tính đã chi. Thu hồi tăng returned, không xóa spent. Không lấy declaredAmount làm confirmedAmount.

- contributions: Owner thấy BANK_DONATION/CASH_CONTRIBUTION; khóa UI dùng resourceType+id. Hai namespace độc lập, không dùng cash.id gọi /donations/{id}; campaignId có thể null với cash.
- source đóng góp: SEPAY_SANDBOX/SEPAY/OWNER_ATTESTED. method BANK_TRANSFER/CASH. recordedById/Name có thể null với provider hoặc khoản chưa có entry xác nhận; không giả tên Owner.
- cash-contributions/me: tiền mặt của donor; /donations/me hiện có không thay endpoint này.
- entries chỉ entry module finance: CASH_RECEIPT/CASH_REFUND/EXPENSE_PAYMENT/EXPENSE_RETURN, không phải toàn bộ ledger ngân hàng. history là audit command gồm actor/result, không phải danh sách dòng tiền.
- basis=RECORDED_EVENT_FINANCE_NOT_BANK_BALANCE: sổ sự kiện, không phải số dư tài khoản ngân hàng. SANDBOX/LIVE tách theo plan; khoản ngân hàng có intent lọc theo environment, manual không intent thuộc LIVE.

## 9. Đóng và quyết toán

Đóng campaign OPEN bằng API donation → plan CLOSE → xử lý tồn → plan SETTLE (expectedVersion/reason). BE kiểm:

- Plan CLOSED; event đã tới endTime hoặc startTime nếu endTime null, theo giờ Việt Nam.
- Không cash PENDING; không expense DRAFT/SUBMITTED/APPROVED.
- Không campaign OPEN, donation PENDING, refund request REQUESTED/APPROVED/PARTIALLY_COMPLETED hoặc tiền ngân hàng còn giữ hoàn.

SETTLED trả report snapshot đã lưu; không reopen/amendment/ghi thêm tài chính. **Không bắt buộc balance=0 và không tự chuyển tiền dư**. Không có trường chọn phân bổ quỹ dư trong SETTLE; không tự dựng action đó trên FE.

## 10. Version, cache và lỗi

| Thao tác | expectedVersion lấy từ |
|---|---|
| POST plan | Không gửi |
| PUT plan, plan actions, POST cash, POST expense | GET plan.version |
| PATCH item progress | GET plan.items[].version |
| Cash actions | GET cash.version |
| PUT expense, expense actions | GET expense.version |
| Reserve/finalize proof | GET target cash/expense.version |

Sau command refetch plan/resource/report và invalidate list/contributions/entries/history liên quan. Thao tác con có thể đổi plan.version dù Command trả version con. Không tự cộng version hoặc coi replay là live. Cache scope gồm user/session/clan/event/resource; clear khi đổi tài khoản, refetch khi mở lại modal.

| HTTP / errorCode | Xử lý FE |
|---|---|
| 400 INVALID_EVENT_FINANCE_REQUEST | Sửa field/format/query, giữ input |
| 401 | Theo cơ chế hết phiên hiện có, không lặp mutation |
| 403 ACCESS_DENIED | Chỉ Owner; không dựa role label để gọi lại |
| 404 RESOURCE_NOT_FOUND | Không tồn tại/không được nhìn; Owner GET plan404 có thể chưa tạo plan |
| 409 EVENT_FINANCE_VERSION_CONFLICT | Refetch, người dùng xem lại; không tự đổi version retry |
| 409 EVENT_FINANCE_STATE_CONFLICT | Sai trạng thái/chưa publish/chưa đủ điều kiện đóng hoặc đã chốt |
| 409 EVENT_FINANCE_COMMAND_CONFLICT | Key/body không khớp, số phiếu/reference trùng, plan đã tồn tại |
| 409 EVENT_FINANCE_INSUFFICIENT_FUNDS | Thiếu available đúng nguồn hoặc vượt khoản được hoàn/thu hồi |
| 409 EVENT_FINANCE_BUDGET_EXCEEDED | Duyệt chi vượt hạng mục |
| 409 EVENT_FINANCE_PROOF_REQUIRED | Sai purpose/resource/version, chưa READY hoặc proof đã dùng |
| 503 EVENT_FINANCE_STORAGE_UNAVAILABLE | Storage chưa sẵn sàng, không bỏ qua proof |
| 415 | Content-Type không hỗ trợ; errorCode có thể vắng |
| 500 | Lỗi chung, không dựng thành công |

```json
{"status":409,"message":"Event finance changed; reload before retrying","errorCode":"EVENT_FINANCE_VERSION_CONFLICT","timestamp":"2026-11-21T02:00:00"}
```

## 11. Thứ tự tích hợp/ca nghiệm thu

1. Tab Kế hoạch & dự toán ở detail event: Owner tạo/sửa/duyệt, member đọc. Publish trước OPEN/cash. Plan404 hiển thị chưa có kế hoạch, không fake data.
2. Tab Thu tiền mặt: chọn donor/collector, tạo phiếu; PENDING chưa tăng thu. Upload→CONFIRM mới tăng thu; donor thấy ở me, người khác không xem detail.
3. Tab Khoản chi: DRAFT→SUBMITTED→APPROVED tăng giữ tiền→upload→PAID mới tăng đã chi. REJECT sửa, CANCEL giải phóng giữ tiền; kiểm đúng nguồn/dự toán.
4. Tab Báo cáo: report authoritative; contributions/entries/history chỉ Owner. Cash refund/expense return dùng proof mới, xem số lũy kế, không gọi là chuyển tiền tự động.
5. Đóng campaign→CLOSE→xử lý tồn→SETTLE. Test stale version, key trùng/body khác, double-click, member403/404, đổi tài khoản, storage503, upload lỗi, proof sai purpose, sandbox/live không khớp.

Chỉ bổ sung tài liệu, không đổi runtime/DB/code nghiệp vụ. Các kiểu response đầy đủ dưới đây được đối chiếu từ Java record. Nullable/reference có thể null/vắng; số nguyên IDs cần kiểm an toàn trước khi thao tác bằng JavaScript.

## 12. Response DTO TypeScript

```ts
// ID/money/version = JSON number; LocalDateTime/Instant = ISO string.
// Field ? cho phép server lược bỏ null. Đây là kiểu DTO response, không phải request.
export interface ApiResponse<T> { status: number; message: string; errorCode?: string; data?: T; timestamp: string }
export interface Page<T> { content: T[]; pageNumber: number; pageSize: number; totalElements: number; totalPages: number; last: boolean }
export interface PrivateMediaFile { url: string; httpMethod: string; expiresAt: string; requiredHeaders: Record<string, string> }
export interface Command {
  resourceType: string;
  resourceId: number;
  resultVersion: number;
  state: string;
}
export interface BudgetItem {
  id: number;
  version: number;
  position: number;
  name: string;
  description?: string | null;
  quantity: number;
  unitCost: number;
  plannedAmount: number;
  assigneeId?: number | null;
  assigneeName?: string | null;
  workState: string;
}
export interface Plan {
  id: number;
  clanId: number;
  eventId: number;
  version: number;
  name: string;
  purpose: string;
  environment: string;
  state: string;
  budgetRevision: number;
  budgetTotal: number;
  createdById: number;
  approvedById?: number | null;
  approvedAt?: string | null;
  settledById?: number | null;
  settledAt?: string | null;
  items: BudgetItem[];
}
export interface Cash {
  id: number;
  version: number;
  planId: number;
  method: string;
  source: string;
  state: string;
  donorId: number;
  donorName: string;
  collectedById: number;
  collectedByName: string;
  recordedById: number;
  recordedByName: string;
  confirmedById?: number | null;
  receiptNumber: string;
  amount: number;
  refundedAmount: number;
  receivedAt: string;
  confirmedAt?: string | null;
  note: string;
  decisionReason?: string | null;
  proofIds: number[];
}
export interface Expense {
  id: number;
  version: number;
  planId: number;
  budgetItemId: number;
  description: string;
  payee?: string | null;
  method: string;
  source: string;
  state: string;
  amount: number;
  returnedAmount: number;
  createdById: number;
  approvedById?: number | null;
  paidById?: number | null;
  approvedAt?: string | null;
  paidAt?: string | null;
  paymentReference?: string | null;
  decisionReason?: string | null;
  proofIds: number[];
}
export interface Proof {
  id: number;
  version: number;
  planId: number;
  purpose: string;
  cashContributionId?: number | null;
  expenseId?: number | null;
  mime: string;
  sizeBytes: number;
  state: string;
  expiresAt: string;
}
export interface Upload {
  proof: Proof;
  upload: PrivateMediaFile;
}
export interface Entry {
  id: number;
  planId: number;
  kind: string;
  method: string;
  source: string;
  amount: number;
  cashContributionId?: number | null;
  expenseId?: number | null;
  proofId: number;
  actorId: number;
  actorName: string;
  reference: string;
  reason: string;
  occurredAt: string;
  recordedAt: string;
}
export interface Audit {
  id: number;
  actorId: number;
  actorName: string;
  operation: string;
  reason: string;
  result: Command;
  recordedAt: string;
}
export interface Contribution {
  resourceType: string;
  id: number;
  campaignId?: number | null;
  donorId: number;
  donorName: string;
  method: string;
  source: string;
  state: string;
  declaredAmount: number;
  confirmedAmount: number;
  refundedAmount: number;
  recordedById?: number | null;
  recordedByName?: string | null;
  recordedAt: string;
}
export interface SourceTotals {
  received: number;
  refunded: number;
  refundReserved: number;
  spent: number;
  returned: number;
  expenseReserved: number;
  allocationIn: number;
  allocationOut: number;
  balance: number;
  available: number;
}
export interface BudgetResult {
  id: number;
  name: string;
  workState: string;
  plannedAmount: number;
  actualExpense: number;
  reservedExpense: number;
  remainingBudget: number;
}
export interface Report {
  planId: number;
  eventId: number;
  eventName: string;
  environment: string;
  state: string;
  budgetRevision: number;
  budgetTotal: number;
  bank: SourceTotals;
  cash: SourceTotals;
  totalReceived: number;
  totalRefunded: number;
  totalSpent: number;
  totalReturned: number;
  balance: number;
  available: number;
  budgetItems: BudgetResult[];
  reportedAt: string;
  basis: string;
}
```

## 13. Kiểm tra tài liệu ngày21/11/2026

Đã đối chiếu đủ22 method/path trong controller,13 response record;17 ví dụ JSON parse hợp lệ,9 liên kết file nội bộ tồn tại. DTO TypeScript trích ra đã qua tsc --noEmit --strict. Đây là kiểm tra tài liệu/static, không phải gọi22 API hoặc upload cloud thật; không chạy lại Maven vì không sửa code nghiệp vụ.

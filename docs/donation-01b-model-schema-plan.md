# DONATION-01B - Model nghiệp vụ và schema gate

Ngày: 11/10/2026. Baseline: `dc59abeea929bc4a958d7f6337552a738d505c6c`.
Contract: [01A](donation-01a-business-api-contract.md).

**Nhóm đã duyệt migration mới sau V1, giữ V1 bất biến.** Đã thêm JPA foundation và `V2__donation_foundation.sql`: 5 bảng fund identity/account/version/campaign/applied command, mở rộng Donation. Chỉ thử trên PostgreSQL 16 mới trong TEMP; không áp DB đang dùng, sửa configuration/ERD hoặc thêm controller/repository/endpoint. Kết quả kiểm thử ghi riêng ở [báo cáo 01B](donation-01b-implementation-report.md). Các bảng review/proof/refund/issue/consent bên dưới vẫn là thiết kế cho 01D, không được coi là đã triển khai.

## 1. Quyết định tách bước để giữ backend hiện tại

DB test đã explicit baseline V1 ngày 11/10; profile postgres dùng Flyway và Hibernate validate. Lượt core ban đầu giữ nguyên mapped schema để chờ quyết định. Sau khi người dùng duyệt, JPA và migration mới được bổ sung cùng nhau; DB mới chạy V1 rồi V2, DB đã baseline1 chạy V2 mà không replay V1. Không tự áp vào DB hiện tại: lần startup postgres tiếp theo từ source mới có thể tự chạy V2, cần review rollout/backup và yêu cầu riêng trước restart/deploy.

Inventory **từ source**, không phải truy vấn DB trong phiên này:

| Hiện có | Dữ liệu/constraint |
|---|---|
| `donations` | 11 cột: id, created_at, updated_at, amount, currency, donated_at, message, status, clan_id, donor_id, event_id |
| Số tiền | `numeric(38,2) NOT NULL`; không CHECK whole VND/positive/max |
| Lifecycle | `donations_status_check`: PENDING/SUCCESS/FAILED/REFUNDED; status nullable |
| Tham chiếu | Donor/clan bắt buộc, Event nullable; giữ ba FK hiện có |
| Thiếu | Version, campaign/account snapshot, confirmation/refund/reservation/allocation, evidence/audit/idempotency |

Không coi amount legacy là actual received hay tự xác nhận dữ liệu chỉ từ status SUCCESS/REFUNDED. `message` hiện varchar(255), nên request mới giới hạn 255 ký tự sau trim. V2 **widen** amount từ `numeric(38,2)` sang `numeric` không ép scale, không truncate/round/backfill giá trị cũ. Probe PG16.15 xác nhận 1.001 bị làm tròn thành 1.00 trước CHECK ở kiểu cũ; kiểu mới giữ nguyên input để CHECK whole-VND reject. Projection/target mới cũng không ép scale; target phải hữu hạn/positive/whole, không dùng cap một Donation cho aggregate/soft goal.

## 2. Model Java đã có và giới hạn

| Class | Trách nhiệm đã implement | Không làm |
|---|---|---|
| `CreateDonationRequest` | Allowlist JsonNode; amount integer 1..999999999999, currency chính xác VND, hai version bắt buộc long không âm, message optional | Chưa được nối endpoint; không kiểm JWT, campaign, idempotency hoặc insert |
| `DonationValidation` | BigDecimal exact, không rounding; amount mỗi khoản có cap, aggregate không cap; lỗi generic không echo input | Không sửa giá trị legacy hoặc chứng minh tiền ngân hàng |
| `DonationAmounts` | Snapshot bất biến declared/confirmed/refunded/reserved/allocated; reserve/complete/release/correction arithmetic | Không authorize, xác nhận bằng chứng, gửi lệnh ngân hàng hay ghi history |
| `DonationTotals` | Original receipt/gross, completed refund, reservation, allocation in/out tách biệt | Không tự SUM DB, cấp ACL, xác nhận bank balance hoặc tổng clan chính xác khi thiếu scope |
| `DonationWindow` | Opens bắt buộc, closes nullable không hết hạn; đóng phải sau mở; khoảng nửa mở; civil time UTC+7 rõ ràng | DRAFT chưa đủ ngày không tạo receiving window; chứa ngày không đồng nghĩa đủ quyền nhận |
| `DonationCampaignLifecycle` | DRAFT→OPEN/CANCELLED, OPEN→CLOSED/CANCELLED, CLOSED→CANCELLED; không reopen | Không kiểm account enabled/Event/quy chế/reason/version/idempotency; service phải kiểm đủ |

`DonationStatus` legacy giữ nguyên. `DonationRefundState.NONE/PARTIAL/FULL` là model tính từ tiền đã hoàn, không đổi enum DB. Partial vẫn cần service lưu SUCCESS, full REFUNDED khi thực sự có record bank refund.

Các record không phải aggregate có thể tự dùng để tạo PASS tài chính: `adjustConfirmed` chỉ tạo candidate số học; service tương lai phải kiểm review/correction, consent amount mismatch, evidence, version, khóa và commit history. `completeRefund` yêu cầu đủ reservation toàn Donation nhưng **chưa chứng minh reservation của refund request cụ thể**; service phải kiểm thêm request-scoped amounts và unique transfer trong cùng TX.

JSON 1.0/1e3/string không được coi là integer. BigDecimal đã hydrate từ DB có scale 2 nhưng giá trị whole (10.00) được chuyển scale 0 chính xác; 10.25 bị reject, không làm tròn. Direct constructor không giữ nguyên hình thức lexical JSON; endpoint tương lai phải gọi parser JsonNode theo pattern Event.

Duplicate JSON field là việc của raw JSON reader trước JsonNode; chưa thêm reader/endpoint Donation hoặc thay ObjectMapper chung. Khi nối API phải có strict duplicate-field detection và test payload thô, không tuyên bố `fromJson` phát hiện dữ liệu đã bị tree parser ghi đè.

### Invariant số học

```text
declaredAmount > 0, immutable
0 <= refunded + refundReserved + allocated <= confirmed <= maxPerDonation
netRecordedReceived = confirmed - refunded
availableUncommitted = confirmed - refunded - refundReserved - allocated

campaign netRecordedReceived = originalReceived - completedRefund
campaign purposeRecordedAmount = netRecordedReceived + allocationIn - allocationOut
```

Reservation chưa chuyển không giảm net. Allocation không tăng gross, không là bank transfer; allocated ở Donation là phần ròng còn được phân bổ, không sum lịch sử đã reverse. Không hoàn cùng số tiền đã allocate; cần consent/điều chỉnh allocation riêng trước khi approve refund. Hoàn luôn gắn Donation/giao dịch gốc và được hạch toán ở campaign nhận gốc, không tạo refund giả từ allocationIn của campaign đích. Không dùng totals để bỏ qua per-Donation/per-request invariants.

`confirmedAmount`/`originalReceived` là số nhận đang được ghi nhận sau các correction hợp lệ; original bank transaction/review vẫn bất biến. Service tổng hợp phải áp delta correction đúng một lần, không SUM chỉ receipt ban đầu hoặc cộng correction thành một receipt mới. Model totals nhận số đã tổng hợp, chưa thực hiện truy vấn này.

Ngày nhận mới: opensAt bắt buộc khi OPEN, closesAt null = không giới hạn; đầu vào năm 0001..9999, chính xác tới giây. Thời điểm server kiểm có thể có phần nano để xác minh boundary, lấy Clock/Instant chuyển rõ qua BUSINESS_ZONE, không `LocalDateTime.now()` phụ thuộc JVM. DRAFT có thể chưa có receiving window; không tự đặt opensAt từ createdAt.

## 3. Physical model: foundation và phần 01D còn đề xuất

V2 đã tạo foundation gồm năm bảng đầu/idempotency và mở rộng donations. Các bảng bank/review/proof/refund/issue/adjustment/disposition **chưa tạo**, thuộc 01D. Không thêm payment gateway, ví hoặc quyền treasurer. Lưu reference LAZY, không serialize entity/collection vào API; FK NO ACTION, không cascade mất dữ liệu từ User/Clan/Event.

| Bảng đề xuất | Trường/invariant quan trọng |
|---|---|
| `fund_account_identities` | Bank source được hỗ trợ + account number exact; identity ổn định qua config versions/clans; leading zero giữ nguyên, không public lookup |
| `fund_accounts` | Clan/identity, enabled, version; owner quản lý theo persisted clan.owner_id; không suy receiver thành User/owner |
| `fund_account_versions` | Đã có immutable holder khai báo, account/clan/configVersion và actor/time; bank/source qua identity, purpose/rules/support ở campaign, không gọi là bank verified; unique account/version |
| `donation_campaigns` | Clan, Event nullable cùng clan, fund account version, purpose/rules/support snapshot; status/version/window/target soft goal; freeze khi OPEN |
| `donations` mở rộng | Nullable campaign/snapshot với legacy; version, declared legacy amount, confirmed/refunded/reserved/allocated projections cho row đã migrate đúng; provenance mode LEGACY_UNRECONCILED/MVP_RECORDED |
| `donation_bank_transactions` | Registry real receipt/refund identity, direction, exact amount, bankOccurredAt, source evidence; không sửa đè; tách khỏi ảnh và idempotency |
| `donation_reviews` | Donation, reviewer/time, CONFIRM_RECEIPT/REJECT_CLAIM, reason, selfReviewed server-set, confirmation transaction nếu có; expected/result version |
| `donation_proof_uploads`, `donation_proofs` | Ticket/lease token/purpose/actor/Donation; sealed key/size/MIME/ETag/provenance riêng, append-only; không adopt public URL/asset |
| `donation_refund_requests` | Donation/donor, requested/approved/completed/released amounts, status/version, owner review/reason; reservation outstanding = approved-completed-released |
| `donation_refund_transfers` | Request + Donation cùng scope, bank transaction OUT duy nhất, owner/time/proof; từng chuyển phần là một immutable row |
| `donation_issues` | Donor/owner private issue với lifecycle/reason/version; resolve không tự thay số tiền |
| `donation_adjustments` | Record gốc, signed delta hoặc corrected amount, actor/reason/proof; không rewrite original receipt; projection update atomic |
| `donation_dispositions` | Consent donor + source/destination campaign/purpose versions/amount + allocation actor/time, cùng clan/account identity; refund choice không fake bank transfer |
| `donation_commands` | Principal + operation + key unique, canonical request digest/result resource ID; không lưu JWT hoặc raw PII response để replay |

Không thêm table audit chung thứ hai chỉ vì có audit: review/request/transfer/adjustment/disposition records phải đủ actor/time/reason/version; reuse audit chung chỉ khi đã có retention/ACL phù hợp. Upload purpose phải bind vào đúng operation trước khi proof được consume, không chỉ check cùng Donation.

Refund request cần định nghĩa rõ release sau approve: proposed terminal RELEASED (không hoàn) / PARTIALLY_RELEASED (đã hoàn một phần), giữ completed transfers; không gán WITHDRAWN cho owner hoặc COMPLETED khi chưa chuyển toàn approved. Enum/schema này **chưa implement**, phải review cùng 01D contract. Requests REQUESTED/REJECTED/WITHDRAWN không được có reservation/completed transfer.

### Constraint/index: đã có ở foundation và đề xuất cho 01D

| Tên ổn định đề xuất | Phạm vi |
|---|---|
| `uk_fund_account_identity` | Bank source ID + exact account number; case/collation/normalization phải theo nguồn, không gộp chỉ vì cùng holder |
| `uk_fund_account_version` | fundAccountId + configVersion |
| `uk_donation_command` | principalId + operation + idempotencyKey; body khác cùng key conflict |
| `uk_donation_bank_transaction` | accountIdentityId + direction + referenceNamespace + referenceScopeKey + exact bankReference; không campaign/configVersion/donor |
| `uk_donation_refund_transaction` | bankTransactionId trên transfer, tránh consume cùng OUT registry nhiều lần |
| `uk_donation_confirmation_transaction` | bankTransactionId trên confirmation review, không count cùng IN nhiều lần |
| `ck_donations_mvp_amounts` | Conditional MVP: VND, amount dương/whole/cap; projections không âm/whole, sum(refunded,reserved,allocated)<=confirmed<=cap; version>=0 |
| `ck_donation_refund_amounts` | requested/approved/completed/released bounds; completed+released<=approved; trạng thái/actor/time phù hợp |
| `fk_donation_campaign_scope` | Đã có (campaignId,clanId,fundAccountVersionId)→campaign(id,clanId,fundAccountVersionId); không gắn sai snapshot hoặc clan |
| `fk_campaign_fund_scope`, `fk_campaign_event_scope` | Fund account/Event cùng clan; không thay các legacy FKs đang apply |
| `fk_refund_request_donation`, `fk_proof_operation_scope` | Request/transfer/proof không đổi Donation/purpose/actor; composite binding hoặc service+named FK theo shape cuối được review |

`NOT NULL` và CHECK phải đi cùng nhau: CHECK với NULL có thể không reject. Legacy không dùng default confirmed=amount hoặc fake bank reference để đạt check. Các bảng mới dùng NOT NULL thật cho scope/amount/version/actor bắt buộc; donations legacy dùng migration mode có inventory và guard fail closed.

Index dự kiến cho donor-history `(donor_id,created_at DESC,id DESC)`, owner ledger `(clan_id,created_at DESC,id DESC)`, campaign/status, request Donation/status; chọn plan sau khi có truy vấn/EXPLAIN thật. Không claim hiệu năng từ tên index.

Row CHECK không bảo vệ tổng của nhiều child rows: lock Donation/request, so tổng dưới lock rồi atomic append + projection/version/idempotency. Counter projections phải đối chiếu với immutable records; không mở setter HTTP hoặc coi SQL permission của DBA bị CHECK bảo vệ toàn bộ ledger. Dedup receipt registry và operation binding không được dùng FK nullable thiếu CHECK để attach IN vào refund OUT.

Foundation có `@Version` cho FundAccount/Campaign/Donation. Snapshot/identity/applied command dùng `@Immutable` và trigger PG chặn UPDATE/DELETE; fund scope, Donation declaration/origin/reference không được retarget bằng UPDATE. Campaign guard chặn reopen/skip transition và freeze terms đã mở, audit đóng/hủy không sửa đè. CHECK audit bổ sung metadata bắt buộc theo trạng thái, không chứng minh actor được authorize hoặc account/Event đủ điều kiện nhận mới. H2 Hibernate tạo row checks/raw FKs nhưng **không tạo các trigger/composite scope FKs PG**; không suy schema tương đương từ H2 PASS.

`DonationCommand` chỉ là record **APPLIED** sau insert Donation/mutation trong cùng transaction tương lai; chưa có service canonical digest/replay/ACL hoặc endpoint nhận Idempotency-Key. Unique key và DB append-only đã có, không đồng nghĩa HTTP idempotency đã nghiệm thu. Legacy mặc định LEGACY_UNRECONCILED, projections/snapshot null; trigger không cho tự chuyển row cũ thành MVP_RECORDED. Reconcile cần quy trình riêng có căn cứ, không bypass trigger để làm xanh test.

Shape composite cụ thể để review DDL: candidate key campaign/Event/fund account `(id,clan_id)`, refund request `(id,donation_id)`, bank transaction `(id,direction)`. Transfer giữ Donation/request pair + direction CHECK OUT và composite FK tới registry; confirmation CHECK IN tương tự. Nếu cần thêm candidate key Event thì phải nằm trong migration mới được duyệt, không sửa applied V1. Proof binding phải gồm operation/request identity, không chỉ trỏ một `donation_id` chung rồi suy purpose đúng.

## 4. Transaction identity: không tự đoán ngân hàng

Chưa có bank source/reference contract đã được nghiệm thu trong repo. Vì vậy **chưa bật confirm/refund bank identity cho môi trường thật**. Không chọn một regex áp cho mọi ngân hàng hoặc dùng UUID của app làm mã giao dịch ngân hàng.

- Stable account identity dùng bank source nội bộ đã khai báo + account number nguyên chuỗi; config version/holder đổi không tạo identity mới cho cùng tài khoản. Không trim dấu/zero hoặc casefold reference theo phỏng đoán.
- `referenceNamespace` và `referenceScopeKey` được server derive theo quy tắc nguồn đã công bố và kiểm chứng, không client tự chọn để né unique. Nếu nguồn bảo đảm mã unique toàn đời account thì scope constant; nếu chỉ unique theo ngày thì cần bank posting day theo múi giờ nguồn; không tự áp quy ước này khi chưa có tài liệu nguồn.
- Source không có trường đủ phân biệt hoặc hai bằng chứng mâu thuẫn: giữ PENDING/issue/manual review, không điền random scope/UUID hay timestamp client để xanh test.
- Registry giữ key kể cả receipt đã điều chỉnh xuống zero/full refund, tránh same transaction được submit lại thành tiền mới. Outgoing refund reference cũng dedup theo account nguồn thực chuyển.
- Test dùng **FAKE bank policy được khai báo tường minh**, không suy đó là chính sách ngân hàng VN; release gate phải có fixture/nguồn thực đã sanitize.

Điểm chưa chốt trước 01D/bank registry: ngân hàng/nguồn statement MVP, bằng chứng uniqueness reference và normalization, release refund state, retention/backup-access của proof/free text; không ghi rằng schema foundation hoặc Java arithmetic đã giải quyết các vấn đề này. Foundation không tự chọn policy ngân hàng thật hoặc tạo mã giao dịch giả.

## 5. Private proof route bổ sung để review 01D

Donor routes theo 01A; owner proof tách namespace/actor/purpose, proposal cụ thể:

- POST `/api/v1/donations/{id}/owner-proof-uploads`: owner, expectedVersion, purpose REVIEW/REFUND_TRANSFER/ADJUSTMENT; requestId của refund bắt buộc chỉ purpose REFUND_TRANSFER.
- POST `/api/v1/donations/{id}/owner-proof-uploads/{ticketId}/finalize`.
- GET `/api/v1/donations/{id}/owner-proofs/{proofId}/download`: owner; donor chỉ phần được policy share rõ, mặc định không raw statement có người khác.

Client không đặt actor/sealed key/public URL, không dùng owner ticket ghi đè donor receipt. Transfer/review phải consume đúng purpose/request/Donation và fresh ACL/version; sealed proof không chứng minh tài khoản ngân hàng. Routes/DTO/StorageService tích hợp **NOT IMPLEMENTED**, chưa thêm endpoint mới.

## 6. Migration đã duyệt và gate rollout còn lại

Quyết định mới của người dùng cho phép migration sau V1. Có SQL executable V2 cho foundation; không callback/repeatable/history repair hoặc rewrite V1. V1 SHA256 trước task: `9ED9335A674ED9F684F5F0F6792BE395ED76A745252F51D8A55F86A6B9B0BFD2`. Các bước sau là gate áp DB đích, **chưa được phép thực hiện trong lượt này**:

1. Inventory read-only đúng DB đích: Flyway history/checksum, schema/catalog constraints, legacy Donation counts và phân loại null/fraction/currency/status/missing evidence; chỉ xuất aggregates, không PII. Phiên này chưa kết nối DB để inventory.
2. Backup custom + restore vào DB test mới/owned, kiểm fingerprint/table/sequence/history trước thử nâng; không dùng DB đang chạy để fixture.
3. Chính sách migration mới sau baseline đã duyệt; áp DB hiện tại vẫn cần yêu cầu riêng. Không rewrite/repair V1 hoặc replay baseline SQL trong schema có dữ liệu.
4. Expand tables/cột nullable/provenance legacy; không thay declared amount/status/evidence của row cũ. Legacy giữ UNRECONCILED và không cộng vào verified summary; không tự sinh consent/transaction/reference/money projection.
5. Reconcile legacy theo căn cứ thật riêng; add/backfill/validate named checks/FKs trong transaction có preflight. No rounding/delete/disable FK để qua gate; inventory bất tương thích thì dừng/báo.
6. Trên DB restore/new PG16: Hibernate validate, SQL bypass Java các CHECK/unique/composite FK + rollback, races independent TX/connection, startup/curl/mock provider. Test checksum/replay/fingerprint/restore cả ledger partial/full/refund reservation.
7. Chỉ sau rehearsal review mới áp schema được phê duyệt vào DB đích và triển khai JPA tương ứng. Gate startup có Flyway true/ddl-auto validate; không đổi runtime config sang update để giải quyết thiếu cột.

Rehearsal mới kiểm V1→V2, baseline1→V2, legacy fingerprint/sequence/checksum, direct SQL constraints, replay và rollback khi schema drift; xem số test thực tế trong report. Backup/restore chỉ dữ liệu giả của foundation, không lịch sử bank/refund/proof đang vận hành. H2 fast không chứng minh PostgreSQL constraints/locks/migrations. API tài chính/race/HTTP và onboarding permissions chưa nghiệm thu, không mở Donation nhận tiền thật.

# SePay Bank Hub — backend donation

> **Migration sau hợp nhất Git 15/11/2026:** bản mặc định của nhóm dùng legacy V21/fresh V17 cho Bank Hub; lịch sử local đã áp V18/fresh V15 được giữ nguyên trong profile `postgres-donation-local`. Xem [hướng dẫn hợp nhất](git-sync-2026-11-15.md). Kết quả triển khai ngày 14/11 trong memory là lịch sử, không chứng minh bản hợp nhất đã rollout.

Ngày cập nhật: 2026-11-12. BE đã được kiểm thử với provider giả: full H2 2545/2545 và PostgreSQL 18.1 30/30 PASS. Đã xác thực SePay Sandbox thật (token 201, company list 200), đăng ký/đọc lại webhook lifecycle và kiểm định tuyến/xác thực hai callback qua ngrok trên runtime H2 riêng. Chưa nghiệm thu liên kết tài khoản/giao dịch từ SePay, LIVE hoặc rollout DB đang dùng.

## Luồng nghiệp vụ

Tiền đi trực tiếp từ donor tới tài khoản ngân hàng đã liên kết của clan. BE tạo mã chuyển khoản, nhận dữ liệu SePay, đối chiếu và ghi sổ; BE không giữ tiền, không ra lệnh chuyển tiền hoặc hoàn tiền.

1. Owner lấy trạng thái Bank Hub và tạo hosted link. Khi clan chưa lưu provider company, BE tìm theo nhãn `VietLineage Clan {clanId}` rồi chỉ tạo mới khi lookup đầy đủ xác nhận chưa tồn tại. Đây là nhãn kỹ thuật theo ID, không lấy tên hay thông tin riêng của clan gửi sang provider. Lookup dùng `q`, lọc exact name và kiểm tra toàn bộ các trang trong giới hạn 10 trang × 50 dòng; ambiguous/inactive/truncated không được tạo mới hoặc cấp quyền. Nếu CREATE mất phản hồi hoặc lỗi, BE lookup lại một lần để khôi phục company đã được tạo upstream, không gửi CREATE lần hai. [Company list API](https://developer.sepay.vn/vi/bankhub/api/cong-ty/danh-sach-cong-ty).
2. Owner thực hiện liên kết/OTP trên giao diện SePay. Frontend chỉ mở `hostedLinkUrl`; redirect hoặc callback JavaScript không cấp quyền nhận tiền trong BE. API tạo link/token và dữ liệu đăng nhập merchant nằm ở server. Tham khảo [Hosted Link](https://developer.sepay.vn/vi/bankhub/api/link-token/tao-link-token) và [Company API](https://developer.sepay.vn/vi/bankhub/api/cong-ty/tao-cong-ty).
3. SePay gửi lifecycle event đã xác thực. BE đối chiếu `link_token_xid`, actor là owner ACTIVE hiện tại, mục đích và khoảng thời gian phiên; sau đó gọi API bank-account để lấy identity từ provider. Khi hợp lệ, BE tạo fund account và snapshot holder từ dữ liệu provider. Không lấy tài khoản/chủ tài khoản trong payload FE hoặc webhook làm nguồn identity. [Bank-account API](https://developer.sepay.vn/vi/bankhub/api/tai-khoan-ngan-hang/chi-tiet-tai-khoan).
4. Owner dùng `fundAccountId` đã liên kết để cấu hình và mở campaign. Donor tạo donation qua API hiện có; khi SePay được bật, BE đồng thời tạo payment intent `PENDING`, mã `VL` + 16 ký tự ngẫu nhiên, snapshot tài khoản đích, số tiền và hạn thanh toán.
5. Donor lấy transfer instructions và quét QR. Frontend giữ nguyên số tiền, nội dung, tài khoản và URL do BE trả; không tự tạo mã thanh toán.
6. IPN hoặc API polling đưa giao dịch vào inbox bền vững. Giao dịch khớp duy nhất intent, tài khoản, số tiền và thời gian được ghi receipt `SEPAY_RECEIPT`, chuyển donation sang `SUCCESS`, intent sang `PAID`, ghi bank provenance và thông báo donor trong cùng transaction.
7. Giao dịch không đủ điều kiện được giữ để owner xem xét. Chọn `MATCH` vẫn chạy lại các kiểm tra tài chính; chọn `IGNORE` chỉ bỏ qua việc đối soát bản ghi đó.

## API cho owner

Tất cả route trong bảng yêu cầu JWT, user ACTIVE và persisted clan owner. Role label hoặc người đứng tên tài khoản không tự có quyền. Response dùng `ApiResponse`; list dùng `PageResponse`. Các request ghi yêu cầu JSON, không nhận query lạ.

| Method và route | Request | Dữ liệu trả về |
|---|---|---|
| `GET /api/v1/clans/{clanId}/bank-hub` | Không query | `enabled`, `environment`, `version`, `state`, `authorizationRequired`, `pendingUntil` |
| `GET /api/v1/clans/{clanId}/bank-hub/accounts` | `page`, `size` | `id`, `version`, `fundAccountId`, `bankCode`, `maskedAccountNumber`, `holderName`, `state`, `authorizedByCurrentOwner`, `verifiedAt` |
| `POST /api/v1/clans/{clanId}/bank-hub/link-tokens` | `expectedVersion`, `purpose`; `accountId` chỉ cho UNLINK/REACTIVATE | `connectionVersion`, `purpose`, `hostedLinkUrl`, `expiresAt` |
| `POST /api/v1/clans/{clanId}/bank-hub/accounts/{id}/refresh` | `expectedVersion` của account | Account response như list |

`purpose`: `LINK_BANK_ACCOUNT`, `UNLINK_BANK_ACCOUNT`, `REACTIVATE_BANK_ACCOUNT`. `accountId` là ID local từ danh sách accounts; FE không gửi provider company ID hay bank account XID. LINK không nhận `accountId`; hai purpose còn lại bắt buộc có.

Ví dụ lần liên kết đầu tiên:

```json
{ "expectedVersion": 0, "purpose": "LINK_BANK_ACCOUNT" }
```

Trạng thái connection: `DISCONNECTED`, `PENDING`, `CONNECTED`, `REAUTHORIZATION_REQUIRED`. Khi chưa có row, status trả version `0`. Mỗi command mới lấy version hiện tại từ status/account; không suy version từ số lần bấm.

Account local có `ACTIVE`, `INACTIVE`, `UNLINKED`, `SUSPENDED`. Bắt đầu UNLINK chuyển local account sang `SUSPENDED` ngay, dừng tạo donation mới và cấp instructions kể cả người dùng bỏ dở hosted flow. `refresh` cập nhật quan sát provider và có thể đánh dấu inactive; nó không phục hồi quyền đã mất hoặc tự xác nhận owner mới.

Chuyển quyền clan làm mất điều kiện authorization của owner cũ đối với nhận tiền mới. Owner mới cần hosted LINK/REACTIVATE phù hợp và lifecycle event tương quan với phiên của chính họ; gọi GET/refresh không thay thế bước này. Intent và lịch sử cũ giữ snapshot, không tự chuyển sang tài khoản mới. Nếu provider không cho REACTIVATE một account ACTIVE, phải thực hiện luồng provider phù hợp; không sửa cờ local để bỏ qua. SePay chỉ cho [reactivate các account thuộc diện khôi phục](https://developer.sepay.vn/vi/bankhub/api/link-token/tao-link-token).

## Transfer instructions cho donor

Route cũ: `GET /api/v1/donations/{id}/transfer-instructions`; chỉ donor, phải còn quyền reader hiện tại, campaign nhận tiền hợp lệ, fund còn khớp snapshot và linked account được owner hiện tại cấp quyền. Intent phải `PENDING`, chưa hết hạn và khớp environment/account.

Khi SePay bật, response mở rộng:

```json
{
  "snapshotId": 41,
  "bankSource": "MB",
  "accountNumber": "00123456789",
  "holderName": "SYNTHETIC HOLDER",
  "verificationBasis": "SEPAY_LINKED_ACCOUNT",
  "paymentCode": "VL0123456789ABCDEF",
  "transferContent": "VL0123456789ABCDEF",
  "amount": 100000,
  "qrUrl": "https://vietqr.app/img?acc=00123456789&bank=MB&amount=100000&des=VL0123456789ABCDEF",
  "expiresAt": "2026-11-11T16:30:00"
}
```

Các field mới là optional theo DTO để giữ response của luồng manual cũ; FE kiểm tra `verificationBasis`. `expiresAt` là giờ nghiệp vụ UTC+7 không offset; hạn mặc định 30 phút. Dùng [cấu trúc QR được SePay công bố](https://developer.sepay.vn/vi/tien-ich-khac/tao-qr-code); không gọi QR generator từ BE hoặc tải binary qua BE.

Routing QR dùng dữ liệu provider: OCB/BIDV/KienLongBank/MSB cần đúng một VA ACTIVE, nhiều/không có VA làm intake không đủ điều kiện; VietinBank dùng tiền tố `SEVQR ` trong **nội dung chuyển khoản**, giữ nguyên số tài khoản; ngân hàng còn lại dùng số tài khoản phù hợp. Quy tắc theo [tổng quan Bank Hub](https://developer.sepay.vn/vi/bankhub/tong-quan); cần kiểm tra lại tài khoản đích thực tế khi nghiệm thu từng ngân hàng. Không chọn ngẫu nhiên một VA khi có nhiều lựa chọn.

## Hai callback khác nhau

Hai route miễn JWT chỉ để provider gọi. Frontend không gọi hai route này và không nhận các khóa xác thực.

| Route | Xác thực | Payload và acknowledgement |
|---|---|---|
| `POST /api/v1/integrations/sepay/bank-events` | `X-Secret-Key` bằng events secret | `timestamp`, `xid`, `version=1.0`, `event`, `metadata`; trả `ApiResponse` success sau durable admission |
| `POST /api/v1/integrations/sepay/ipn` | `Authorization: Apikey {IPN_API_KEY}` | IPN snake_case; trả JSON `{ "success": true }` sau durable admission, dù processing được hoãn để retry |

Events chỉ chấp nhận `BANK_ACCOUNT_LINKED`, `BANK_ACCOUNT_REACTIVATED`, `BANK_ACCOUNT_UNLINKED`, `BANK_ACCOUNT_INACTIVATED`. Cấu hình provider `allow_events` đúng bốn loại này; hiện không đăng ký `*` vì các LINK_TOKEN/LINK_SESSION event khác không thuộc input contract. Events cần metadata `bank_account_xid`; activation cần tương quan `link_token_xid`. Tham khảo [events schema](https://developer.sepay.vn/vi/bankhub/webhook-event) và [events secret header](https://developer.sepay.vn/vi/bankhub/api/api-webhook/cap-nhat-webhook).

IPN nhận: `gateway`, `transaction_date`, `account_number`, `bank_account_xid`, `va`, `payment_code`, `content`, `transfer_type`, `amount`, `reference_code`, `accumulated`, `transaction_id`. Direction chỉ `credit`/`debit`. Amount là số VND không âm, nguyên về giá trị; `100000.0` được chuẩn hóa, giá trị có phần lẻ bị từ chối. Ngày nhận local `yyyy-MM-dd HH:mm:ss`, ISO local/offset hoặc epoch giây; normalize sang giờ nghiệp vụ UTC+7, không nhận subsecond. JSON trùng key, field lạ, control characters, trailing token bị từ chối. [IPN contract và authentication](https://developer.sepay.vn/vi/bankhub/thong-bao-bien-dong-so-du).

Dedup dùng `(environment, bank_account_xid, transaction_id)`. Cùng identity và immutable core giống nhau trả receipt cũ; thay amount/account/content/direction/date gây conflict `409`. Provider metadata không phải nguồn tự cấp quyền cho một donation. Sandbox và live không dùng chung identity giao dịch.

## Đối soát và hàng chờ

API danh sách giao dịch Sandbox thực tế ngày14/11 trả `amount` dạng chuỗi thập phân (`"20000.00"`), khác ví dụ JSON số trong tài liệu. Client nhận cả JSON number và chuỗi decimal hữu hạn; vẫn chỉ chấp nhận VND nguyên, không âm, tối đa999999999999. Chuỗi có khoảng trắng, dấu phân nhóm, số mũ hoặc phần lẻ bị từ chối. Không chuyển số tiền qua `double`.

Khi nghiệm thu IPN, kiểm tra riêng `configuration.transaction_amount` của công ty SePay: phải lớn hơn0 hoặc `Unlimited`, ngoài trạng thái hoạt động. Công ty Sandbox dùng trong lượt test14/11 ban đầu có quota0, sau đó được đặt10 bằng API cấu hình provider. Đây là thiết lập của công ty Sandbox, không phải chính sách tự cấp quota cho công ty LIVE. Xem [điều kiện gửi IPN](https://developer.sepay.vn/vi/bankhub/thong-bao-bien-dong-so-du) và [API sửa công ty](https://developer.sepay.vn/vi/bankhub/api/cong-ty/chinh-sua-cong-ty).

Tự xác nhận chỉ khi credit dương, có đúng một mã `VL…` từ `payment_code`/nội dung, intent tồn tại, account snapshot khớp, số tiền bằng chính xác intent, donation/intent còn pending, thời gian giao dịch trong `[issuedAt, expiresAt)` và không tương lai, campaign OPEN và trong khoảng nhận tiền. Trùng mã được nhắc lại trong cùng nội dung tính một mã; hai mã khác nhau cần review.

Thiếu/sai/nhiều mã, lệch account/amount, giao dịch muộn, campaign đóng/hủy hoặc intent không còn pending không được tự cộng tiền. Inbox giữ `REVIEW_REQUIRED` và reason; debit/amount zero thành `IGNORED`. Việc giữ bản ghi late/mismatch không khẳng định đã hoàn tiền hoặc đã xác nhận donation.

| Owner API | Contract |
|---|---|
| `GET /api/v1/clans/{clanId}/donation-bank-transactions?page=0&size=20` | List scoped qua linked accounts của clan; fields `id`, `version`, `status`, `reason`, `transactionId`, `bankAccountXid`, `direction`, `amount`, `content`, `bankOccurredAt`, `donationId`, `reviewReason`, `processedAt` |
| `POST /api/v1/clans/{clanId}/donation-bank-transactions/{id}/review` | `expectedVersion`, `decision=MATCH/IGNORE`, `reason`; `donationId` cần khi MATCH |

MATCH không cho sửa amount, account, provider transaction ID hay thời gian. Nó chỉ chọn donation để áp lại đầy đủ kiểm tra receipt; sai điều kiện vẫn `REVIEW_REQUIRED`. IGNORE đánh dấu `IGNORED/OWNER_DISMISSED`, không đổi ledger, không gọi ngân hàng hoàn tiền. Review lưu owner và lý do. Queue không mở cho member khác hoặc donor chỉ vì đã đóng góp.

Nguồn SEPAY có `provider_event_id`, không giả actor/proof của owner và không chạy qua lệnh manual `CONFIRM_RECEIPT`. Journal `SEPAY_RECEIPT`, bank receipt, donation amount/status/version, intent `PAID` và IN_APP notice phải cùng commit/rollback. Tổng hợp vẫn là sổ ghi nhận, không phải số dư ngân hàng; basis mới `RECORDED_RECEIPTS_NOT_BANK_BALANCE` khi dùng nguồn SePay.

## Bền vững và polling

IPN admission commit riêng trước xử lý receipt. Lỗi xử lý rollback phần receipt; inbox `RECEIVED` còn trong DB để `retryPending` tìm lại sau restart. Lifecycle bank events cũng có inbox và retry backoff riêng. Không dùng hàng đợi chỉ tồn tại trong RAM.

Polling dùng API [transaction list](https://developer.sepay.vn/vi/bankhub/api/api-giao-dich/danh-sach-giao-dich) với company/account, cửa sổ ngày và page 1-based. LIST dùng `reference_number`, `transaction_content`, `brand_name`, khác tên field IPN; adapter normalize về cùng nguồn admission. Không gọi provider HTTP trong financial transaction.

Cursor lưu environment/account/company, cửa sổ ngày, trang tiếp theo và lease có token/expiry. Chỉ checkpoint sau khi cả page đã durable-admitted; trang dở replay an toàn qua unique transaction. Chạm giới hạn số page tiếp tục trang sau ở lượt kế; lỗi HTTP giữ vị trí để thử lại. Cửa sổ đầu bắt đầu từ intent sớm nhất (không có intent thì hôm qua), lượt hoàn thành tiếp theo overlap một ngày. Đây không phải cam kết provider backfill mọi lịch sử hay phát hiện bank reversal; SePay nêu rõ một số giao dịch lúc account inactive không được đồng bộ bù khi [reactivate](https://developer.sepay.vn/vi/bankhub/webhook-event).

`SePayBankWorker` dùng `SmartLifecycle` với hai scheduled executor threads riêng, chỉ được tạo khi cả integration và worker bật; không bật scheduler toàn ứng dụng. Lượt retry mặc định mỗi 5 giây xử lý tối đa 100 IPN inbox entries rồi 50 lifecycle events; lượt polling mỗi 60 giây gọi `sweep(10, 5)`, tối đa 10 account được claim và 5 page/account, 100 giao dịch/page. Lease cursor 120 giây; mỗi page được checkpoint gia hạn lease. Worker tắt thì IPN admission/xử lý ngay vẫn hoạt động nếu integration bật; lifecycle events chỉ được admission và chờ retry worker. Shutdown dừng executor và chờ tối đa 15 giây.

## Cấu hình

`app.donation.sepay.enabled=false` mặc định. Chỉ bật sau khi có merchant credentials đúng môi trường và cấu hình hai callback tại SePay. Không có fake-enabled production flag; mock chỉ thuộc test. Các biến môi trường thực tế trong `application.yml`:

| Biến | Ý nghĩa / mặc định |
|---|---|
| `DONATION_SEPAY_ENABLED` | `false` |
| `DONATION_SEPAY_BASE_URL` | `https://bankhub-api-sandbox.sepay.vn`; chỉ cho thêm giá trị live `https://bankhub-api.sepay.vn` |
| `DONATION_SEPAY_CLIENT_ID`, `DONATION_SEPAY_CLIENT_SECRET` | Server-only, rỗng mặc định |
| `DONATION_SEPAY_IPN_API_KEY` | Khóa IPN riêng, rỗng mặc định |
| `DONATION_SEPAY_EVENTS_SECRET_KEY` | Khóa events riêng, rỗng mặc định |
| `DONATION_SEPAY_COMPLETION_REDIRECT_URI` | Callback FE tùy chọn; nếu cấu hình phải HTTPS |
| `DONATION_SEPAY_PAYMENT_EXPIRY_MINUTES` | `30`, giới hạn 5–1440 |
| `DONATION_SEPAY_WORKER_ENABLED` | `true`; có hiệu lực xử lý khi integration enabled |
| `DONATION_SEPAY_WORKER_DELAY_MS` | `5000` |
| `DONATION_SEPAY_RECONCILIATION_DELAY_MS` | `60000` |

HTTP timeout cấu hình property `connect-timeout=3s`, `read-timeout=5s`, bị giới hạn tối đa 10s/20s. API base origin allowlist chính xác, không theo redirect. Auth token chỉ server-side, TTL giây và refresh tối đa một lần khi API trả 401; lỗi network/body provider được đổi thành message generic. [Token API](https://developer.sepay.vn/vi/bankhub/api/tao-token), [sandbox/live origins](https://developer.sepay.vn/vi/bankhub/api/tong-quan-api).

Hosted link chỉ chấp nhận HTTPS host khớp API origin: Sandbox dùng `bankhub-sandbox.sepay.vn`, LIVE dùng `bankhub.sepay.vn`. Đã xác minh host Sandbox từ phản hồi API thật ngày12/11; từ chối link khác môi trường, userinfo, port hoặc host giả. FE nhúng URL đó trong modal iframe theo [Bank Hub demo](https://developer.sepay.vn/vi/bankhub-demo), sự kiện iframe chỉ kích hoạt refetch BE. FE kiểm cả origin và nguồn cửa sổ iframe; chỉ trạng thái tài khoản BE đã xác minh mới hoàn tất liên kết. Cấu hình environment được suy từ base URL đã kiểm, không nhận environment do FE/webhook tự khai.

Khi integration tắt, nhánh manual vẫn giữ `UnapprovedDonationBankPolicy`; thao tác cần policy tiếp tục `409 DONATION_BANK_POLICY_UNAPPROVED`. Kho proof thật vẫn unavailable (`503 DONATION_PROOF_UNAVAILABLE`). Bật SePay mở luồng receipt có provider provenance, không mở kho proof hoặc tự triển khai ngân hàng hoàn tiền/adjustment manual.

Mã lỗi mới: `DONATION_BANK_LINK_REQUIRED` (409), `DONATION_BANK_LINK_CONFLICT` (409), `DONATION_BANK_UNAVAILABLE` (503), `DONATION_SEPAY_UNAVAILABLE` (503); lỗi version/state/idempotency cũ vẫn áp dụng. Secrets không ghi code, docs, log hoặc memory.

## Kiểm chứng trước sandbox/live

Checklist nghiệm thu môi trường thật còn lại; kết quả kiểm thử cục bộ được ghi riêng bên dưới:

1. Áp migration trên DB test đúng history, kiểm Hibernate validate, rollback/backup-restore với bảng inbox/intent/provenance/cursor. Không sửa applied migration hay tự rollout DB đang dùng.
2. Cấp sandbox credentials qua env; kiểm token/create-company/hosted-link, event đúng secret, account detail/VA và số tài khoản QR thực tế. Dùng [tài khoản sandbox SePay công bố](https://developer.sepay.vn/vi/bankhub/thong-tin-sandbox), không dùng tài khoản ngân hàng thật cho bước này.
3. Cấu hình event webhook SECRET_KEY và đúng bốn event; IPN URL HTTPS và API key riêng. Kiểm company `status=Active`, `active=1` và `transaction_amount` dương hoặc `Unlimited` theo [điều kiện IPN](https://developer.sepay.vn/vi/bankhub/thong-bao-bien-dong-so-du). Event config API không tự cấu hình IPN thay merchant.
4. Chạy receipt đúng mã, duplicate, conflict payload, thiếu/nhiều mã, sai tiền/tài khoản, debit, late, close/cancel, owner transfer/unlink. Kiểm không có ledger/notice trùng; restart/retry/polling nhiều trang không mất inbox hoặc tự sửa tiền.
5. Sandbox pass không thay live verification. Trước live kiểm host/credentials, merchant contract, data retention/access, backup, monitoring, nguồn statement/finality và quy trình giao dịch cần review. Không ghi credential vào báo cáo.

## Trạng thái verification của lượt triển khai

Bổ sung14/11: sửa parser số tiền chuỗi từ API Sandbox thật; regression client56/56 PASS. Full clean install JDK21/UTC/halt-DDL-error/excludedGroups=postgres-concurrency **2572/2572 PASS**, donation424,0fail/error/skip (log target/sepay-decimal-clean-install.log). Native UI hai vai trò trên FE5173→BE8080/PostgreSQL: Owner tạo event34/campaign34/fund2, member299 tạo donation1/20000đ và QR. Simulator provider tạo đúng1 giao dịch201; worker polling xác nhận SUCCESS/20000đ, đúng1 SEPAY_RECEIPT sau nhiều sweep, cả hai UI hiệnĐã xác nhận, member bank management403. Không SQL ghi hoặc IPN giả. Provider webhook_success vẫn0: chưa nghiệm thu IPN trực tiếp/Notify config hoặc LIVE. Native PG tests không chạy lại trong lượt này. Các kết quả lỗi build/không receipt dưới đây là lịch sử12/11.

Bổ sung ngày12/11 theo demo: sửa host Sandbox từ phản hồi provider thật; client37/37 PASS, full clean install2553 có1 lỗi ReportQuotaHttpIntegrationTest:97 (429/400), 2552 đạt/0error/0skip. Chạy lại riêng38 test vẫn1 lỗi Report, client37 đạt. Đóng gói riêng bằng `mvn -DskipTests install` thành công và deploy helper H2 riêng BE18081/FE5176, không báo full build xanh. Hai live browser test PASS: tạo DRAFT và mở form SePay thật trong iframe; kiểm ảnh1280×720 sau fonts/paint. Không chấp nhận điều khoản hoặc nhập tài khoản; chưa nghiệm thu bank linked/receipt. Bốn callback probes sau restart đạt404/401/400/400 (route ngoài allowlist dùng POST). Chi tiết log ở memory.md. Các kết quả2545/native30 dưới đây là lịch sử lượt trước sửa host.

- Full `mvn clean install` trên JDK21, UTC, halt-on-DDL-error, `-DexcludedGroups=postgres-concurrency`: **2545/2545 PASS**, 0 failures/errors/skips, BUILD SUCCESS; XML và log cùng số liệu. Trong đó donation **397/397**. Đây là selection H2; native tests được chạy riêng, không cộng lặp vào tổng.
- PostgreSQL **18.1**, cluster mới loopback riêng, dữ liệu giả và mock provider: **30/30 PASS** (13 BankHub, 12 IPN/owner review, 5 native migration/provenance/concurrency). Legacy V18 và fresh V15 đã chạy; fresh SQL dùng database mới vì baseline cố định schema public. Không thay thế guard nghiệm thu PostgreSQL16 của profile postgres-fresh-upgrade.
- Hai race dùng kết nối PostgreSQL vật lý kiểm tra trùng IPN và hai giao dịch cùng donation. Đã sửa vòng khóa do autoflush FK bằng thứ tự event → clan → campaign → donation; liên kết event vào donation chỉ sau khi khóa tài chính.
- Regression frozen-clock đã tái hiện lỗi làm tròn timestamp trước sửa; lịch retry hiện truncate microsecond. Các fixture quan hệ cũ được cập nhật đúng contract hiện tại; test queue email dùng latch xác định và quota H2 dùng chung clock microsecond. Không đổi production genealogy/mail/report.
- Build dùng `-Dvietlineage.build.directory=E:/SEP_490/target/sepay-build` để giữ output cũ chỉ đọc. Giá trị mặc định của project vẫn là target.
- Evidence: `target/sepay-clean-install-verified.log`, `target/sepay-native-final.log`, XML trong `target/sepay-build/surefire-reports` và `target/sepay-native`. Cluster riêng không còn hoạt động; không thay DB đang dùng.
- Người dùng chọn **hoàn thiện và kiểm thử giả lập trước**. Không có credentials SePay; chưa kiểm chứng sandbox/live callbacks, private proof storage, binary backup/restore hoặc vận hành tiền thật. Integration mặc định tắt; không commit/push.

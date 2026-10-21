# Kế hoạch triển khai backend Subscription

Ngày: 21/10/2026. Đối chiếu source tại `4b93cab` trên nhánh `codex/familytree-refactor-clan-roles-20261017`.

Trạng thái: đã triển khai backend sandbox theo các quy tắc MVP bên dưới. Người dùng đã chọn **gói theo từng dòng họ, chủ dòng họ mua; VNPay sandbox; dùng giá trị thử nghiệm cho catalog**. Giá thương mại, hạn mức chính thức và nghiệm thu với credential VNPay thật chưa được chốt. Xem [hướng dẫn backend](subscription-backend-2026-10-21.md) để biết hợp đồng API và trạng thái kiểm thử.

## 1. Hiện trạng đã kiểm tra

| Thành phần | Hiện có | Cần bổ sung |
|---|---|---|
| `Subscription` | Danh mục gói: code, tên, giá, tiền tệ, số ngày | Trạng thái được bán, version, kiểm tra giá/thời hạn và quyền lợi hợp lệ |
| `SubscriptionProperty` | Key/value theo gói | Danh sách key được hỗ trợ, kiểu dữ liệu, tính duy nhất theo gói |
| `SubscriptionOrder` | Buyer, gói, orderCode, amount/currency, status, startedAt/expiredAt | Clan hưởng gói, điều khoản tại lúc mua, trạng thái thanh toán riêng, idempotency, version, liên kết giao dịch |
| `SubscriptionStatus` | `TRIAL/ACTIVE/EXPIRED/CANCELLED/PENDING` | Không dùng chung enum này cho cả đơn thanh toán và thời hạn sử dụng mới |
| Vertical slice | Chỉ 3 entity và 1 enum; chưa có controller/service/repository/test riêng | API, DTO, mapper, validation, service, repository và test |
| Tích hợp hạn mức | Tạo cây/hồ sơ chưa gọi Subscription | Kiểm tra hạn mức trong transaction ghi của module gia phả |

Tên bảng hiện tại đã là `subscription_orders`; nhận xét tên bảng số ít trong báo cáo 16/09 đã cũ. `User.orders` là liên kết có sẵn cần giữ tương thích.

Quyền quản lý hiện dựa trên `clan.owner_id`. Không có quyền platform administrator để tự mở API quản lý bảng giá. Donation đang ghi nhận đóng góp trực tiếp cho dòng họ, không phải bộ xử lý thanh toán Subscription.

Nguồn: [Subscription](../src/main/java/com/company/project/module/subscription/entity/Subscription.java), [SubscriptionOrder](../src/main/java/com/company/project/module/subscription/entity/SubscriptionOrder.java), [SubscriptionProperty](../src/main/java/com/company/project/module/subscription/entity/SubscriptionProperty.java), [ClanAuthorization](../src/main/java/com/company/project/module/clan/service/ClanAuthorization.java), [inventory frontend](frontend/_progress.md).

## 2. Phạm vi MVP đề xuất

- Có một mức miễn phí mặc định và danh mục gói trả phí có thời hạn. Tên gói, giá, tiền tệ, số ngày và hạn mức phải được chốt trước khi tạo catalog sử dụng thật; fixture sandbox không phải bảng giá thương mại.
- Chủ dòng họ đang ACTIVE được tạo đơn cho dòng họ mình sở hữu. `buyerId`, số tiền, tiền tệ, thời hạn và quyền lợi lấy từ server.
- Thanh toán được xác minh qua tích hợp sandbox; chỉ xác nhận hợp lệ từ phía provider mới cấp kỳ sử dụng. Trang chuyển hướng về frontend không xác nhận thanh toán.
- Quyền lợi gắn với clan, lịch sử mua gắn với buyer. Mua gói không cấp quyền quản trị hay quyền đọc dữ liệu ngoài ACL hiện có.
- Đề xuất gia hạn thủ công cùng loại gói. Kỳ mới bắt đầu sau kỳ đã mua cuối cùng hoặc ngay khi thanh toán nếu không còn kỳ nào hiệu lực/tương lai. Thay đổi giá/quyền lợi catalog chỉ áp dụng vào kỳ mua mới.
- Đề xuất chưa đổi loại gói khi còn kỳ đã mua chưa kết thúc; chưa tính bù tiền giữa kỳ, tự động trừ tiền, voucher, trial, refund tự động hoặc API sửa bảng giá.
- Hết hạn: tính quyền theo mức miễn phí; giữ dữ liệu và ACL đọc/sửa/xóa hiện có. Nếu vượt hạn mức thì chặn thao tác làm tăng số lượng, không tự xóa hay ẩn gia phả.
- Đề xuất hai hạn mức đầu tiên: số cây trên clan và tổng số hồ sơ gia phả trên clan. `FamilyMember` khác tài khoản thành viên `ClanMembership`.
- Chưa thu phí dung lượng/media hoặc mở Website PUBLIC/PROTECTED bằng gói. Các giới hạn kỹ thuật chống quá tải và policy chia sẻ hiện có vẫn độc lập với gói trả phí.

## 3. Quy tắc nghiệp vụ cần ghi thành contract

### Đơn hàng và thanh toán

1. Tạo đơn nhận `planCode` và phiên bản catalog người mua đã xem; backend đọc lại gói đang bán và chụp giá, tiền tệ, thời hạn, quyền lợi. Catalog thay đổi trước khi tạo đơn thì trả conflict để xem lại, không âm thầm đổi giá.
2. `Idempotency-Key` theo buyer và thao tác: cùng key/cùng nội dung trả cùng đơn; cùng key/khác nội dung trả 409. Có unique constraint ở DB, không chỉ kiểm tra bằng Java.
3. Đề xuất mỗi clan chỉ có một đơn đang chờ thanh toán. Đơn có thời hạn thanh toán riêng, không dùng `expiredAt` của quyền sử dụng để thay thế.
4. Trạng thái đơn mới: `PENDING -> PAID | CANCELLED | EXPIRED`. `PAID` không trở thành `EXPIRED` khi hết thời hạn hưởng gói. Thất bại thử thanh toán ghi ở kết quả giao dịch theo contract provider, không tự coi mọi lần thất bại là đơn đã hủy.
5. Callback phải khớp chữ ký/xác thực provider, môi trường sandbox, mã đơn, giao dịch, số tiền và tiền tệ. Unique event ID chống callback lặp; transaction identity được ràng buộc duy nhất với đơn đã ghi nhận thanh toán, theo provider/merchant/môi trường, chống dùng một thanh toán cho hai đơn. Nhiều event hợp lệ của cùng transaction vẫn được ghi nhận. Thứ tự callback không được làm đơn PAID quay lại PENDING/FAILED.
6. Ghi receipt đã xác minh, đánh dấu đơn PAID, cấp kỳ sử dụng và audit trong cùng transaction. Callback lặp không cộng thêm thời hạn.
7. Thanh toán đến sau khi hủy/hết hạn, thanh toán thừa/lệch tiền hoặc clan không còn sử dụng được phải có kết quả `PAYMENT_REVIEW` và evidence tối thiểu; không tự cấp gói, không bỏ mất việc đã nhận tiền. Giữ lại trạng thái/kết quả trước đó trong receipt/history. Đơn đã PAID không bị hạ trạng thái bởi callback lỗi hoặc khoản thanh toán đến thêm; receipt bất thường được đánh dấu cần review riêng. Luồng xử lý tiền thật cần chốt trước production.
8. Tạo checkout/gọi provider ngoài transaction khóa DB. Dùng cùng mã tham chiếu cho retry; timeout là kết quả chưa rõ, không tạo thêm đơn hoặc thanh toán mới. Đơn đã lưu phải đủ để tiếp tục/đối chiếu checkout sau restart.
9. Buyer mất quyền owner sau khi đã tạo đơn không được đổi clan đích hoặc điều khoản. Đề xuất thanh toán hợp lệ vẫn cấp cho clan gốc còn tồn tại; ownership mới không chuyển quyền lợi sang clan khác. Cần chốt quy tắc này trong contract.

### Kỳ sử dụng và hạn mức

- Một kỳ sử dụng ứng với một đơn đã thanh toán; unique `order_id`. Thời gian dùng `Instant`, khoảng hiệu lực `[startsAt, endsAt)`; không suy timezone cho ngày legacy đang lưu `LocalDateTime`.
- Các kỳ trả phí của cùng clan không chồng nhau. Tính thời điểm gia hạn dưới lock ổn định theo clan. API phân biệt kỳ đang dùng và kỳ đã mua sắp tới.
- Đọc trạng thái hiệu lực theo thời gian hiện tại, không chờ cron đổi enum. Job cập nhật trạng thái/nhắc hạn nếu bổ sung sau không quyết định quyền truy cập.
- Quyền lợi của kỳ lấy từ snapshot đã mua; sửa giá hoặc property của catalog không đổi quyền lợi giữa kỳ.
- Đề xuất đếm mọi bản ghi cây/hồ sơ còn lưu, kể cả hồ sơ archived/merged, để tránh archive/restore lách hạn mức. Xóa vật lý thành công mới giảm số lượng. Đây là lựa chọn sản phẩm cần xác nhận; nếu chỉ đếm hồ sơ hoạt động phải tích hợp thêm restore/merge và các thao tác làm tăng lại số lượng.
- Không có kỳ trả phí thì dùng chính sách FREE hợp lệ. Lỗi DB, snapshot hỏng hoặc property không hợp lệ không được hiểu thành unlimited hoặc tự hạ gói người đang trả phí.
- Các clan cũ vượt FREE vẫn giữ dữ liệu; chính sách áp hạn mức cho họ phải được thông báo/chốt trước khi rollout.

## 4. Mô hình dữ liệu đề xuất

Tận dụng ba bảng hiện có; bổ sung đúng dữ liệu phục vụ đơn hàng và quyền lợi.

| Bảng | Thay đổi dự kiến |
|---|---|
| `subscriptions` | Thêm version và trạng thái được bán; kiểm tra giá không âm, currency hợp lệ, duration dương đối với gói trả phí |
| `subscription_properties` | Unique `(subscription_id, property_key)` cho catalog hợp lệ; parse hai key hạn mức vào kiểu dữ liệu rõ ràng, không nhận key tùy ý từ client |
| `subscription_orders` | Thêm clan đích, version, order status mới, nguồn legacy/luồng mới, request idempotency/digest, catalog version, snapshot điều khoản, hạn thanh toán và provider reference/transaction identity duy nhất khi thanh toán được ghi nhận |
| `clan_subscription_periods` mới | Clan, order duy nhất, startsAt/endsAt, thông tin cần tra cứu kỳ hiện tại/sắp tới; đọc quyền lợi từ snapshot đơn tương ứng |
| `subscription_payment_events` mới | Receipt tối thiểu của callback/kết quả đối chiếu, provider event/transaction identity, trạng thái xử lý và lý do cần review; không lưu bí mật hoặc toàn bộ payload tùy tiện |

Không tạo bảng quota counter trong bước đầu: dùng `COUNT` có index và khóa theo clan, tránh phải đồng bộ thêm bộ đếm. Chỉ thay đổi sau khi có đo đạc chứng minh cần thiết.

Constraints phải bảo vệ scope clan/order, identity giao dịch, một lần cấp kỳ cho đơn, khoảng thời gian hợp lệ và tính duy nhất của đơn chờ. Kiểm tra không chồng kỳ dưới lock clan và test native PostgreSQL; cân nhắc constraint khoảng thời gian nếu môi trường hỗ trợ, không mặc định thêm extension.

**Legacy:** không thể suy clan hưởng gói chỉ từ buyer vì một user có thể thuộc/sở hữu nhiều clan. Giữ nguyên dữ liệu cũ, đánh dấu chưa đối chiếu, không tự tạo entitlement từ status ACTIVE/TRIAL hoặc chuyển ngày giờ bằng timezone đoán. Property trùng/giá-null cần báo preflight để xử lý rõ ràng, không tự xóa/chọn một bản ghi.

**Migration:** source đang có legacy V1–V11 và fresh V1–V8. Nếu không có migration mới chen vào, lượt Subscription dự kiến là legacy V12 và fresh V9; xác nhận lại số phiên bản ngay trước implementation. Giữ migration đã apply bất biến, cập nhật fresh guard/profile/tests tương ứng. Thử trên PostgreSQL 16 mới trước; rollout DB đang dùng là bước có inventory và backup/restore riêng. Không sửa ERD.

## 5. API dự kiến

Các route dưới đây là đề xuất, chưa có trong source.

| Method / route | Quyền và mục đích |
|---|---|
| `GET /api/v1/subscriptions` | User ACTIVE xem các gói được bán và version/điều khoản |
| `GET /api/v1/subscriptions/{code}` | User ACTIVE xem một gói |
| `POST /api/v1/clans/{clanId}/subscription-orders` | Current ACTIVE owner tạo đơn; bắt buộc Idempotency-Key |
| `GET /api/v1/me/subscription-orders` | Buyer xem lịch sử của mình, có phân trang |
| `GET /api/v1/me/subscription-orders/{orderId}` | Buyer xem đơn/checkout và kết quả thanh toán của mình |
| `POST /api/v1/me/subscription-orders/{orderId}/cancel` | Buyer đồng thời là current owner; chỉ hủy đơn PENDING, kiểm version |
| `GET /api/v1/clans/{clanId}/subscription` | Owner/member ACTIVE xem gói hiệu lực và thời hạn, không lộ thông tin thanh toán của buyer |
| `GET /api/v1/clans/{clanId}/subscription/usage` | Owner xem usage/limit/remaining/exceeded theo từng quota |
| `GET /api/v1/subscriptions/payments/ipn` | VNPay IPN server-to-server, mở duy nhất route cố định; xác thực HMAC-SHA512, không dùng JWT người mua làm bằng chứng thanh toán |

Không tạo endpoint client tự chuyển đơn sang PAID hoặc tự cấp gói. Adapter hiện dùng VNPay Pay 2.1.0 sandbox; ReturnUrl chỉ điều hướng frontend, IPN có chữ ký mới cấp quyền. Test adapter nội bộ chứng minh logic; nghiệm thu end-to-end với credential và callback từ VNPay thật vẫn cần thực hiện riêng.

Mã lỗi dự kiến: `SUBSCRIPTION_PLAN_UNAVAILABLE`, `SUBSCRIPTION_VERSION_CONFLICT`, `SUBSCRIPTION_ORDER_STATE_CONFLICT`, `SUBSCRIPTION_IDEMPOTENCY_CONFLICT`, `SUBSCRIPTION_QUOTA_EXCEEDED`, `SUBSCRIPTION_PAYMENT_UNAVAILABLE`. Phân biệt 401/403, 404 cho tài nguyên không được thấy, 400 payload sai, 409 xung đột/hạn mức, 503 provider không khả dụng; ACK webhook theo contract provider. DTO không trả entity hoặc raw payment payload.

## 6. Các chặng triển khai

| Chặng | Công việc cụ thể | Kết quả cần đạt trước khi tiếp tục |
|---|---|---|
| SUB-01 — Contract | Chốt FREE/gói bán, cách đếm quota, ngày hết hạn, gia hạn, đơn chờ, callback muộn, ACL và provider sandbox | Một contract nghiệp vụ/API và bảng case có expected result; quyết định chưa chốt được đánh dấu rõ |
| SUB-02 — Model và catalog | Migration hai lineage, entity/repository/DTO/mapper; catalog read-only; snapshot và parser property; xử lý legacy | DB mới migrate/validate được; dữ liệu legacy được giữ; API danh mục chỉ trả gói hợp lệ |
| SUB-03 — Đơn hàng | Owner authorization, tạo đơn idempotent, lịch sử buyer, versioned cancel, một đơn chờ/clan | Không sửa giá từ client, không đọc đơn người khác, retry không sinh đơn trùng, chưa có thanh toán thì chưa cấp quyền |
| SUB-04 — Sandbox và cấp kỳ | Adapter checkout/callback/đối chiếu; xử lý duplicate/out-of-order/timeout/late payment; cấp kỳ nguyên tử | Thanh toán sandbox thành công cấp đúng một kỳ; failed/cancel/mismatch không cấp; cùng gói gia hạn nối kỳ chính xác |
| SUB-05 — Entitlement và quota | API gói/usage; tích hợp tạo cây và hồ sơ; hết hạn về FREE; kiểm cạnh tranh giữa nhiều cây cùng clan | Gói thực sự ảnh hưởng hạn mức backend, không chỉ hiện trạng thái; hết hạn không mất dữ liệu |
| SUB-06 — Nghiệm thu và bàn giao | Full regression, native race, HTTP sandbox, restart, migration/restore, tài liệu FE và memory | Báo kết quả thực chạy; phương án rollout/rollback rõ; package sandbox không vô tình thu tiền thật |

Thứ tự phụ thuộc: SUB-01 → SUB-02 → SUB-03 → SUB-04 → SUB-05 → SUB-06. Không xem xong SUB-04 là hoàn tất module nếu chưa có enforcement ở SUB-05.

Giữ cấu trúc `module/subscription/controller → dto → service → service/impl → repository → entity/enums → mapper`. Input thuần ở `validator/`; helper phân quyền/tính kỳ ở `support/`; invariant thanh toán/quota nằm trong service dưới transaction/lock. Chỉ cần interface adapter thanh toán tại ranh giới provider và service entitlement cho caller liên module; chưa cần framework billing, event bus hoặc microservice.

## 7. Các điểm tích hợp phải sửa cùng nhau

- [FamilyTreeServiceImpl.createFamilyTree](../src/main/java/com/company/project/module/familytree/service/impl/FamilyTreeServiceImpl.java): kiểm quota cây trước insert, cùng transaction.
- [FamilyMemberServiceImpl.createMember](../src/main/java/com/company/project/module/familytree/service/impl/FamilyMemberServiceImpl.java): kiểm tổng hồ sơ của clan trước insert. Lock cây hiện tại không đủ để serialize hai lần tạo ở hai cây khác nhau cùng clan.
- Thêm lock ổn định theo clan trước các lock cây ở những luồng tăng usage; re-read scope và quyền sau lock. Lập bảng thứ tự lock với luồng owner/user/clan hiện có, không thêm đoạn lấy clan lock sau tree lock gây vòng khóa.
- Rà mọi caller tạo/chuyển/khôi phục hồ sơ khi chốt cách đếm, gồm [MemberLifecycleServiceImpl](../src/main/java/com/company/project/module/familytree/service/impl/MemberLifecycleServiceImpl.java). Cùng một thao tác nghiệp vụ phải kiểm quota ở service, không chỉ ở controller.
- Clan deletion phải giữ integrity của lịch sử đơn/thanh toán; FK không cascade mất receipt. Luồng owner/user đổi trạng thái phải giữ ACL mới và lịch sử buyer theo contract.
- [SecurityConfig](../src/main/java/com/company/project/common/config/SecurityConfig.java): chỉ mở đúng method/path callback; kiểm xác thực provider riêng, không permit toàn namespace Subscription.
- Dùng AuditLog cho action/ID/version tối thiểu; không dùng audit thay receipt thanh toán. Không sửa Donation để nhận tiền Subscription.
- Cập nhật migration guard, fixtures/test counts, tài liệu frontend mới cho Subscription, inventory/overview và `memory.md` sau mỗi chặng có code đã verify.

## 8. Kiểm thử và điều kiện hoàn tất

| Nhóm | Case bắt buộc |
|---|---|
| ACL | Owner/member/outsider/owner-null/inactive; cùng user ở nhiều clan; buyer mất ownership vẫn chỉ đọc receipt của mình; paid không tạo quyền quản trị |
| Catalog/snapshot | Gói disabled, property sai/trùng/thiếu, giá/thời hạn sai; catalog đổi sau tạo đơn không đổi đơn/kỳ đã mua |
| Idempotency | Retry cùng key/cùng payload; key trùng khác payload; hai request đồng thời; response mất sau commit |
| Payment | Chữ ký sai, sai môi trường, tiền tệ/số tiền lệch, callback lặp/sai thứ tự; cùng transaction cho hai đơn; thanh toán sau cancel/expiry; timeout checkout rồi restart |
| Atomicity | Lỗi lúc cấp kỳ rollback cả PAID/receipt-applied/kỳ/audit; retry xử lý đúng một lần |
| Thời hạn | Trước/đúng/sau thời điểm hết hạn; UTC và Asia/Ho_Chi_Minh; gia hạn đang active/đã expired; hai thanh toán không tạo kỳ chồng nhau |
| Quota | Đúng limit, limit+1; hai request cùng cây và khác cây khi chỉ còn một slot; FREE sau expiry; dữ liệu cũ vượt limit vẫn đọc được; thao tác rollback không tiêu slot |
| Native DB | Unique/FK/CHECK, lock/race nhiều connection và process; legacy/fresh cho schema và hành vi tương đương |
| HTTP/sandbox | Register/verify/login bằng fixture an toàn, mua → callback → gói/usage → tạo dữ liệu; không bypass auth bằng SQL; callback provider sandbox thật được ghi riêng với mock/unit |
| Restore | Khôi phục fixture có đơn/kỳ/receipt vào DB test mới; không cấp lại kỳ khi replay callback, không mất idempotency |

Sau mỗi chặng sửa code chạy focused tests phù hợp và `mvn clean install`, báo số pass/fail/error/skip thực tế trước chặng tiếp. H2 fast với `postgres-concurrency` bị loại phải ghi rõ; không thay cho PostgreSQL 16. Trước bàn giao chạy đầy đủ trên cả legacy/fresh lineage và đối chiếu HTTP sandbox riêng, không cộng request HTTP vào số JUnit.

Kết quả test thực chạy và giới hạn môi trường được ghi trong hướng dẫn backend sau khi hoàn tất kiểm chứng.

## 9. Những đầu vào còn thiếu

1. Giá thương mại, duration, mức FREE và hai hạn mức chính thức. Backend hiện dùng FREE thử nghiệm 100 cây/100.000 hồ sơ và catalog local `SANDBOX_30D` 12.000 VND/30 ngày/200 cây/200.000 hồ sơ.
2. Xác nhận cách đếm hồ sơ retained hay active, cách đối xử clan cũ vượt FREE, gia hạn cùng gói và quy tắc owner thay đổi trong lúc thanh toán.
3. Credential VNPay sandbox qua môi trường riêng và xác minh callback thật từ VNPay tới IPN public HTTPS.

Các mục này cần hoàn tất trong SUB-01; không cần dựng thêm module quản trị hoặc provider giả trong production để lập kế hoạch. Tích hợp tiền thật, đổi gói giữa kỳ, trial, refund, media quota và frontend là phạm vi tiếp theo khi có yêu cầu.

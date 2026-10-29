# Kế hoạch Platform Admin — quản lý gói đăng ký và cấu hình Subscription

Ngày: 28/10/2026. Đối chiếu working tree trên `codex/subscription-backend-20261021`, HEAD `a0d90c4`.

**Trạng thái: kế hoạch, chưa triển khai.** Người dùng đã xác nhận chỉ làm backend/API; “config” là cấu hình liên quan đến gói trả phí đăng ký, không phải cấu hình chung của hệ thống. Các lựa chọn thiết kế dưới đây là đề xuất triển khai, không phải tính năng đã có hoặc bảng giá thương mại đã chốt.

**Bổ sung 28/10 theo phản hồi:** gói phải có quota gọi API Retro phục hồi ảnh. Người dùng đã chọn **cấp lượt theo từng kỳ mua gói**, dùng chung cho clan; gói 30/365 ngày có tổng lượt riêng, không reset hàng tháng trong cùng kỳ.

## 1. Mục tiêu và phạm vi

Platform Admin có thể:

- Tạo và chỉnh gói: mã, tên, mô tả, giá VND, số ngày sử dụng, số cây, số hồ sơ, **số lượt phục hồi ảnh Retro mỗi kỳ**; mở hoặc ngừng bán.
- Chỉnh chính sách Subscription: hạn mức FREE, nhận đơn mới, cho phép gia hạn cùng gói, thời hạn chờ thanh toán và nhận yêu cầu Retro mới.
- Xem tác động trước khi thay đổi, lịch sử phiên bản, người sửa và lý do; lấy giá trị từ phiên bản cũ để áp dụng lại bằng phiên bản mới.
- Tra cứu đơn, kết quả thanh toán, các receipt cần đối soát, kỳ sử dụng và usage của clan trong phạm vi hỗ trợ Subscription.
- Thay đổi có hiệu lực ở backend thật: catalog, tạo đơn, URL VNPay, quota cây/hồ sơ và admission trước khi gọi Retro đều dùng chính sách/quyền lợi đúng phiên bản.

Giữ mô hình hiện tại: gói thuộc **clan**, chủ clan mua; gia hạn thủ công cùng mã gói; VNPay sandbox. Bổ sung quyền lợi thứ ba là lượt Retro, khác hai quota sức chứa cây/hồ sơ: lượt Retro bị tiêu hao và có phạm vi từng kỳ đã mua.

Không đưa SMTP/JWT/OTP/storage, quản lý user/clan tổng quát, nội dung gia phả, kiểm duyệt hoặc frontend vào kế hoạch này. Credential VNPay tiếp tục nằm ở môi trường triển khai; admin chỉ thấy trạng thái sẵn sàng. Voucher, thu phí tự động, trial, bù tiền đổi gói giữa kỳ, cấp gói thủ công và hoàn tiền cần nghiệp vụ riêng; không đưa thành các công tắc chưa có implementation.

## 2. Hiện trạng và phần còn thiếu

| Thành phần | Hiện trạng đã đọc từ source | Việc cần bổ sung |
|---|---|---|
| Quyền hệ thống | `User` chưa có platform role; JWT filter tạo principal với danh sách authority rỗng | Phân quyền Platform Admin độc lập clan role |
| Catalog | `Subscription` có `saleEnabled`, `@Version`, giá, tiền tệ, số ngày; property có unique theo gói/key | API ghi, validation, history và đọc gói ngừng bán cho admin |
| Quyền lợi | Chỉ có `MAX_TREES`, `MAX_MEMBERS`; parser hiện đồng thời kiểm gói đang bán | Tách kiểm dữ liệu hợp lệ khỏi điều kiện được bán; thêm `MAX_RETRO_RESTORATIONS` vào catalog, snapshot và enforcement |
| Đơn/kỳ sử dụng | Đã snapshot giá, mã gói, duration, quota, planVersion; receipt/kỳ sử dụng riêng | Bảo vệ snapshot khi admin sửa; bổ sung snapshot tên gói/thời điểm checkout/chính sách cho đơn mới |
| FREE | Hai `@Value` mặc định 100 cây/100.000 hồ sơ, đọc lúc khởi tạo | Chính sách lưu DB, có version và lịch sử |
| Checkout | Cố định 900 giây; gateway suy CreateDate bằng ExpireDate trừ 900 giây | Dùng thời điểm bắt đầu/hết hạn đã chụp trên đơn khi cho chỉnh TTL |
| VNPay | `requireAvailable()` dùng chung tạo checkout và IPN | Công tắc nhận đơn mới độc lập việc xác minh IPN/đọc đơn cũ |
| Quota | Writer tạo cây/hồ sơ gọi entitlement dưới khóa clan | Dùng chính sách FREE mới, giữ khóa và cách đếm hiện tại |
| Retro/phục hồi ảnh | `module/restoration` mới có `RestorationRequest`, `RestorationStatus`; chưa có controller/service, adapter Retro hoặc sổ lượt | Thêm vertical slice phục hồi và giữ/chốt/hoàn lượt bền vững trước/sau provider call |
| Audit | Đã có `AuditLogService.append`, bắt buộc cùng transaction; metadata scalar bị giới hạn | Tái sử dụng audit và thêm lịch sử điều khoản có cấu trúc |
| Migration | Legacy đến V12, fresh đến V9 | Migration mới cho cả hai lineage; không sửa file đã apply |

Các điểm nối chính:

- [SubscriptionServiceImpl](../src/main/java/com/company/project/module/subscription/service/impl/SubscriptionServiceImpl.java)
- [SubscriptionCatalog](../src/main/java/com/company/project/module/subscription/support/SubscriptionCatalog.java)
- [VnpayGateway](../src/main/java/com/company/project/module/subscription/support/VnpayGateway.java)
- [SubscriptionAccess](../src/main/java/com/company/project/module/subscription/support/SubscriptionAccess.java)
- [SecurityConfig](../src/main/java/com/company/project/common/config/SecurityConfig.java) và [JwtAuthenticationFilter](../src/main/java/com/company/project/common/security/JwtAuthenticationFilter.java)
- [AuditEntryValidator](../src/main/java/com/company/project/module/audit/validator/AuditEntryValidator.java)
- [FamilyTreeServiceImpl](../src/main/java/com/company/project/module/familytree/service/impl/FamilyTreeServiceImpl.java) và [FamilyMemberServiceImpl](../src/main/java/com/company/project/module/familytree/service/impl/FamilyMemberServiceImpl.java)
- [RestorationRequest](../src/main/java/com/company/project/module/restoration/entity/RestorationRequest.java), [RestorationStatus](../src/main/java/com/company/project/module/restoration/enums/RestorationStatus.java) và [MediaAsset](../src/main/java/com/company/project/module/media/entity/MediaAsset.java)

Không có `.codegraph/` và không có MCP graph tools được cung cấp trong phiên này, nên discovery dùng source search. Báo cáo 16/09 chỉ là nền lịch sử; thiết kế dựa trên source hiện tại và tài liệu Subscription ngày 21/10.

## 3. Contract quản lý gói

### 3.1. Dữ liệu và vòng đời

| Field | Quy tắc đề xuất |
|---|---|
| `code` | 2–100 ký tự `[A-Za-z0-9_-]`, duy nhất theo semantics DB hiện tại; bất biến sau tạo; giữ nguyên mã legacy; dành riêng `FREE` không phân biệt hoa thường |
| `name` | Bắt buộc, trim, tối đa 255 ký tự; plain text |
| `description` | Plain text, nullable, giới hạn đề xuất 4.000 ký tự |
| `price` | Số nguyên VND dương; dùng BigDecimal, không float/double; giới hạn parser hiện tại 9.999.999.999 VND |
| `currency` | Chỉ `VND`; không mở enum nhiều tiền tệ khi gateway chưa hỗ trợ |
| `durationDays` | Số nguyên 1–3.650 theo validator hiện tại; ngày là 86.400 giây như logic hiện có |
| `maxTrees`, `maxMembers` | Số nguyên 0–1.000.000 theo parser hiện tại; 0 nghĩa không tạo thêm, không phải vô hạn |
| `maxRetroRestorations` | Số lượt Retro trên mỗi kỳ mua gói; integer 0–1.000.000 là biên kỹ thuật đề xuất; 0 nghĩa không được dùng Retro; mức bán thực tế cần chọn riêng |
| `saleEnabled` | Tạo mặc định false; chỉ bật bán khi toàn bộ điều khoản và ngưỡng giá của adapter hợp lệ |
| `version` | Server quản lý; bắt buộc expected version cho mọi lần sửa |

Giới hạn biểu diễn giá trong source không phải hạn mức giao dịch thực tế của ngân hàng. Trước mở bán, validation adapter phải kiểm ngưỡng được merchant/provider chấp nhận. [FAQ chính thức VNPay](https://sandbox.vnpayment.vn/apis/docs/faqs/) công bố mức tối thiểu 5.000 VND; dùng làm căn cứ kiểm tra ngưỡng bật bán và xác minh lại với môi trường sandbox thực tế. Không tự sửa giá của gói legacy khi migrate.

Một gói có hai trạng thái đủ cho phạm vi này: ngừng bán và đang bán. Không cần thêm workflow DRAFT/PUBLISHED/ARCHIVED. Gói mới phải đầy đủ dữ liệu dù chưa bán; gói legacy lỗi vẫn xem được ở API admin kèm lỗi dữ liệu và không được bật bán trước khi sửa.

Không xóa vật lý gói. Ngừng bán giữ đơn, receipt, kỳ đã mua và lịch sử. Tạo gói tương tự bằng POST với mã mới; chưa cần endpoint clone riêng.

Gói 30 ngày và 365 ngày là hai mã riêng nếu cần hai lựa chọn mua. Không gọi 30 ngày là tháng theo lịch hoặc 365 ngày là năm theo lịch trong contract.

### 3.2. Sửa gói ảnh hưởng ai?

1. Đơn đã tạo giữ nguyên giá, duration, cả ba quota và hạn checkout, kể cả đang PENDING. Quota Retro được chụp vào `maxRetroRestorationsSnapshot`.
2. Kỳ đang hiệu lực và kỳ đã mua cho tương lai dùng snapshot trên đơn, không join catalog để lấy quyền lợi mới.
3. Lần mua/gia hạn mới dùng version và điều khoản hiện tại. Gia hạn cùng mã nhưng quota mới có thể khác; hiển thị ranh giới kỳ và hai bộ quyền lợi rõ ràng.
4. Khách đã xem version cũ rồi tạo đơn sau khi admin sửa nhận 409 để tải lại điều khoản.
5. Ngừng bán chặn đơn mới/gia hạn mới cho mã đó; không hủy đơn PENDING đã phát hành, không chặn IPN hay thu hồi kỳ đã mua.
6. Mua gói không tạo quyền đọc/ghi clan; Platform Admin cũng không tự trở thành owner/member.

### 3.3. Version và cạnh tranh cập nhật

- Cập nhật parent và cả ba property trong một transaction, lấy khóa parent trước khi đọc/sửa property. `PlanBenefits`, parser allowlist, DTO, mapper, seed và test phải cập nhật cùng nhau.
- Tạo đơn phải dùng cùng cơ chế khóa parent khi đọc catalog và snapshot; kiểm version dưới khóa. Không được ghép giá của version A với quota của version B.
- Thay riêng property cũng phải tăng `subscriptions.version`; `@Version` của parent không tự đủ cho một bản ghi child thay đổi. Chọn cách force-increment tương thích JPA hiện có, flush và kiểm chính xác version cuối trước ghi history/response; tránh tăng hai lần.
- Hai admin sửa cùng version: đúng một lệnh thành công, lệnh còn lại 409. PATCH không có thay đổi thực tế trả version hiện tại, không sinh history giả.
- Lịch sử cũ được áp dụng lại qua PATCH với expected version hiện tại và `sourceRevisionId`; tạo revision mới, không giảm version hoặc sửa lịch sử.

## 4. Cấu hình Subscription được chỉnh qua API

Dùng một cấu hình có field rõ ràng, không tạo kho key/value tùy ý hoặc endpoint chỉnh `application.yml`.

| Field | Giá trị khởi đầu đề xuất | Phạm vi tác động |
|---|---|---|
| `freeMaxTrees` | Import giá trị đang triển khai; default source 100 | Clan không có kỳ trả phí đang hiệu lực |
| `freeMaxMembers` | Import giá trị đang triển khai; default source 100.000 | Tổng hồ sơ còn lưu trên clan FREE |
| `newOrdersEnabled` | true để giữ hành vi hiện tại; vẫn cần gateway sẵn sàng | Cho phép tạo đơn mới; false không chặn IPN hoặc retry đơn đã tạo |
| `renewalsEnabled` | true | Đơn mới nối tiếp kỳ còn hiệu lực/tương lai cùng mã; hết toàn bộ kỳ thì tính là mua mới |
| `checkoutTtlMinutes` | 15 | Chỉ đơn được tạo sau thay đổi; khoảng sản phẩm đề xuất 5–15 phút, cần test các biên với sandbox |
| `retroRequestsEnabled` | false đến khi adapter và đường xử lý ảnh đã sẵn sàng | Cho nhận yêu cầu phục hồi mới; tắt không bỏ kết quả hoặc xóa lượt của job đã nhận |
| `version` | Server quản lý | Khóa lạc quan cho PATCH toàn bộ nhóm cấu hình |

FREE dùng cùng giới hạn số lượng 0–1.000.000. Khoảng TTL 5–15 là lựa chọn sản phẩm đề xuất, không khẳng định đó là giới hạn VNPay. Có thể triển khai và kiểm logic với fixture trước khi nghiệm thu merchant sandbox.

Các quy tắc được trả về như metadata chỉ đọc: `currency=VND`, `provider=VNPAY_SANDBOX`, một đơn PENDING/clan, gia hạn thủ công cùng mã, không đổi gói giữa kỳ, đếm cả hồ sơ archived/merged còn lưu, `retroQuotaPeriod=SUBSCRIPTION_PERIOD`. Đề xuất FREE không có lượt Retro (`0`) trong phạm vi này; muốn cấp lượt miễn phí cần bổ sung quy tắc chu kỳ FREE riêng, không mặc định reset theo mỗi lần truy cập hoặc mỗi lần hết gói. Chỉ bật công tắc Retro khi có consumer và kiểm chứng tương ứng.

### 4.1. Cách áp dụng và giảm FREE

- DB là nguồn chính sau chuyển đổi. Đọc một snapshot cấu hình cho mỗi command; không đọc lại từng field tại nhiều thời điểm.
- Không thêm cache trong bước đầu. Các instance cùng đọc DB, tránh cấu hình mỗi JVM một giá trị.
- Điểm áp dụng là lúc command đọc snapshot. Command đã đọc version cũ được hoàn tất theo version đó; command đọc sau commit dùng version mới. Đây phải là contract được test, không tuyên bố thay đổi hủy tất cả request đang chạy.
- Giảm FREE không xóa/ẩn dữ liệu hoặc chặn sửa/xóa theo ACL hiện có; chỉ chặn thao tác làm tăng usage khi đã đạt quota.
- Preview trả số clan FREE bị vượt hạn mức, bao nhiêu đã vượt từ trước và bao nhiêu mới bị ảnh hưởng. Kết quả gắn `evaluatedAt` và version; không phải reservation vì usage có thể tiếp tục thay đổi.
- PATCH giảm FREE yêu cầu trường xác nhận ảnh hưởng, expected version và lý do. Validation/lưu/audit phải cùng transaction. Không khóa tất cả clan chỉ để sửa policy; thống kê preview không có quyền sửa dữ liệu.
- Không reset bộ đếm hoặc chỉnh kỳ trả phí khi đổi FREE. Nếu cấu hình thiếu/hỏng hoặc DB lỗi, trả lỗi rõ ràng, không hiểu là unlimited hoặc âm thầm fallback về default.

### 4.2. Ngừng nhận đơn và TTL

- `newOrdersEnabled=false`: chặn tạo đơn mới; cùng buyer/key/payload của đơn đã lưu vẫn đọc/replay được sau kiểm ACL và digest; khác payload vẫn 409.
- Giữ khả năng lấy lại payment URL của PENDING chưa hết hạn khi gateway còn sẵn sàng. IPN hợp lệ tiếp tục xử lý theo snapshot cũ.
- Tách `requireNewOrderAllowed` ở nghiệp vụ khỏi khả năng ký/xác minh gateway. Không dùng công tắc quản trị này để tắt `vnpay.requireAvailable()` cho IPN.
- Thêm `checkoutCreatedAt` dạng Instant và giữ `paymentExpiresAt` trên đơn. `vnp_CreateDate` lấy từ snapshot mới, không còn suy bằng trừ cố định 900 giây cho đơn mới.
- Retry hoặc sửa TTL không kéo dài đơn cũ. Khi tạo đơn, chỉ lấy một thời điểm bắt đầu rồi tính expiry từ TTL đã đọc.
- Callback thành công, callback trùng, PAYMENT_REVIEW, receipt và cấp kỳ tiếp tục theo contract hiện tại; ReturnUrl không xác nhận thanh toán. [Tài liệu tích hợp VNPay](https://sandbox.vnpayment.vn/apis/docs/thanh-toan-pay/pay.html).

### 4.3. Quota API Retro phục hồi ảnh

**Chu kỳ đã được người dùng chọn:** mỗi kỳ mua gói có một quỹ lượt riêng. Một kỳ 30 ngày hoặc 365 ngày đều dùng đúng tổng `maxRetroRestorationsSnapshot` của đơn tạo kỳ đó. Không chia gói năm thành 12 lần cấp lượt; không cộng quota của các kỳ tương lai vào kỳ đang dùng.

**Đơn vị tính đề xuất:** một lượt là một yêu cầu phục hồi một ảnh đầu vào cho ra kết quả hợp lệ. Lần đầu chỉ hỗ trợ một ảnh/request; polling, tải lại kết quả, callback lặp và retry kỹ thuật của cùng job không tính lượt mới. Chủ động phục hồi lại với yêu cầu mới có thể tiêu thêm một lượt, kể cả cùng ảnh nguồn. Chưa áp trọng số khác nhau cho các model/chế độ nếu chưa có contract Retro.

Quy tắc kỳ và sửa gói:

- Xác định kỳ đang hiệu lực tại thời điểm giữ lượt, lưu cố định `clanId` và `periodId` trên request; client không tự chọn kỳ để trừ lượt.
- Gia hạn tạo quỹ mới khi kỳ tiếp theo **bắt đầu**, không reset quỹ hiện tại lúc mua hoặc nhận IPN. Lượt dư không chuyển kỳ theo đề xuất này.
- Hết kỳ không nhận yêu cầu mới vào quỹ cũ. Job đã giữ lượt hợp lệ trước khi hết kỳ được hoàn tất vào quỹ cũ, không trừ vào kỳ mới hoặc bị gọi lại chỉ vì kỳ đã đổi.
- Sửa catalog không tăng/giảm lượt của kỳ đã mua. Paid plan có quota Retro bằng 0 không được rơi về một mức FREE ưu đãi hơn để lách quyền lợi.
- Không tự cấp Retro cho đơn legacy chưa từng có snapshot quyền lợi này; xử lý compatibility ở mục 6.3.

Luồng giữ/chốt/hoàn lượt, dùng DB làm nguồn số liệu:

1. Nhận request với `Idempotency-Key`, kiểm user ACTIVE và quyền sử dụng ảnh trong đúng clan. Đề xuất chủ clan được tạo job trong lượt đầu; việc mở cho member dùng quỹ chung cần quyền cụ thể, không suy từ việc đã mua gói.
2. Dưới khóa user/clan và transaction, đọc snapshot kỳ, kiểm công tắc nhận mới, adapter readiness và `remaining = max(0, limit - consumed - reserved)`. Nếu còn lượt, tạo request bền vững với quota state `RESERVED`, số lượng 1 và audit trong cùng transaction. Hết lượt trả `409 RETRO_QUOTA_EXCEEDED` **trước khi gọi provider**. Readiness là kiểm cấu hình cục bộ, không gọi HTTP trong transaction.
3. Dùng chính row request làm hàng việc bền vững; worker chỉ nhận việc sau commit, claim bằng DB để nhiều instance không cùng dispatch. Không dùng queue RAM làm nguồn duy nhất, không giữ transaction/khóa clan trong lúc gọi HTTP Retro hoặc lưu file.
4. Provider thành công, kết quả được xác minh và lưu thành media kết quả hợp lệ: transaction chốt `RESERVED → CONSUMED`, gắn kết quả và DONE đúng một lần. Lưu file lỗi sau provider thành công thì giữ RESERVED để lấy/lưu lại kết quả của cùng job; không gọi tạo job mới để xử lý lỗi storage.
5. Input/ACL không hợp lệ trước admission không giữ lượt. Hủy trước dispatch hoặc lỗi provider xác nhận cuối cùng không tạo kết quả thì `RESERVED → RELEASED` đúng một lần; lượt trở lại **quỹ gốc**, không thành lượt kỳ mới. Tất cả lệnh phải kiểm trạng thái trước để callback muộn không vừa hoàn vừa trừ.
6. Timeout/mất kết nối/crash sau dispatch có thể đã tạo job ở Retro: giữ RESERVED và đánh dấu cần đối chiếu. Không tự hoàn lượt hoặc gọi lại tạo job chỉ vì hết timeout/lease. Chỉ retry submit khi contract Retro có idempotency đáng tin cậy; dùng reference ổn định và status lookup nếu provider hỗ trợ. Nếu không có, dừng auto retry ở trạng thái chưa rõ.
7. Technical attempts/timeouts, giới hạn request và concurrency bảo vệ chi phí provider độc lập quota thương mại. Việc hoàn lượt sau lỗi không cho phép gọi Retro thất bại vô hạn. Các giới hạn vận hành phải có biên, không giả đã có trong source.

Idempotency unique theo `(clan_id, requester_id, idempotency_key)` cho request mới, digest gồm ảnh nguồn/version và tham số phục hồi đã chuẩn hóa. Cùng key/cùng payload trả job cũ sau kiểm ACL, kể cả đã hết kỳ hoặc công tắc đang tắt; khác payload trả 409. Provider reference ổn định theo request, có ràng buộc duy nhất cho job của adapter. Callback/status processing chỉ chuyển quota state một lần, không dựa vào số HTTP request.

Không cần bộ đếm cache hoặc quota service tổng quát: bước đầu đếm `RESERVED`/`CONSUMED` từ request có index theo `(clan_id, period_id, quota_state)` dưới khóa clan; tất cả writer đổi quota dùng cùng khóa. Request/usage và lịch sử phải được giữ, xóa ảnh không hoàn lượt đã dùng. Chỉ thêm counter khi có đo đạc cho thấy COUNT này chậm.

Response usage có `retro: { periodId, limit, consumed, reserved, remaining, startsAt, endsAt }`. Không có kỳ trả phí thì limit/remaining bằng 0 theo đề xuất FREE trên; job cũ vẫn tra cứu theo quỹ/kỳ gốc. Admin xem metadata sử dụng, trạng thái job/lỗi đã chuẩn hóa, không tự có quyền xem ảnh hoặc URL riêng tư.

**Ranh giới tích hợp ảnh:** source chỉ có `MediaAsset` và liên kết domain, chưa có API Retro. Phải xác minh ảnh thuộc đúng clan và caller có quyền trên nguồn cụ thể; không tin `uploaderId`, `clanId` hoặc URL tùy ý từ client. Nếu nguồn chưa đủ provenance/ACL thì từ chối. Adapter chỉ lấy ảnh từ nguồn được server xác nhận, kiểm MIME/kích thước và quyền hiện tại trước dispatch, lưu kết quả riêng tư, không thay ảnh gốc hoặc tự publish. Mất quyền/nguồn bị hold khi job đang chạy phải chặn đọc/publish kết quả theo ACL mới; quyết toán job vẫn về quỹ đã giữ. Chính sách gửi ảnh cho Retro và cách nhận/lưu kết quả phải được ghi trong contract adapter.

Tên gọi Retro chưa đủ xác định contract provider: cần tài liệu endpoint, xác thực, kiểu input/output, async/callback hay polling, status lookup/idempotency, giới hạn ảnh và error semantics trước khi làm adapter thật. Có thể kiểm toàn bộ quota bằng adapter mock; chưa được gọi đó là đã tích hợp Retro end-to-end.

## 5. Phân quyền Platform Admin

Đề xuất tối thiểu: `users.platform_role` với enum `USER`, `PLATFORM_ADMIN`, NOT NULL/default USER và DB CHECK. Không đưa role hệ thống vào `ClanRoleType` hoặc suy từ `clan.owner_id`.

- JWT filter đọc role từ user ACTIVE hiện có trong DB và tạo authority `ROLE_PLATFORM_ADMIN`; không tin role do client gửi hoặc chỉ dựa claim token cũ.
- `/api/v1/admin/**` yêu cầu authority tại SecurityConfig; service quản trị kiểm lại user ACTIVE, email verified và platform role. Command ghi giữ khóa user trong transaction để đồng bộ với thu hồi quyền/trạng thái tài khoản.
- Đăng ký, Google provisioning và profile update không cho gán/sửa platform role. Mapper phải giữ mặc định USER và test payload tự gán quyền.
- Bootstrap admin đầu tiên bằng command vận hành chạy chủ động, trỏ đến user ID đã đăng ký/xác minh; có transaction và audit. Không hardcode email/password, không tự nâng quyền người đăng ký đầu tiên hoặc cấp lại role ở mọi lần restart.
- Cấp/thu hồi role qua cùng command vận hành trong phạm vi này; không thêm CRUD user/role UI. Grant/revoke idempotent, dùng khóa user tương thích với command admin. Runbook chuẩn bị tài khoản quản trị thay thế trước khi thu hồi tài khoản cuối; quyền truy cập vận hành là đường phục hồi khi không còn admin.
- Role bị thu hồi làm request tiếp theo bị từ chối dù token còn hạn. Request đang giữ khóa và đã được cấp quyền có thể hoàn tất; thu hồi phải chờ transaction đó kết thúc. Luồng đổi status cũng phải dùng khóa tương ứng, không chỉ thay enum qua một writer không đồng bộ.
- Không mở rộng các API user/clan/familytree hiện tại để Platform Admin đọc nội dung riêng tư. API hỗ trợ Subscription trả ID, quota, kỳ và dữ liệu thanh toán tối thiểu.

## 6. Thiết kế module và dữ liệu

### 6.1. Cấu trúc

- `module/platformadmin`: service/access helper cho xác thực quyền quản trị, API `/admin/me`, command provisioning. Dùng đủ slice cần thiết, không tạo layer rỗng.
- `module/user`: field/enum platform role, mapper và repository/lock liên quan.
- `module/subscription`: `AdminSubscriptionController`, admin DTO/mapper/input validator, service quản lý gói, service cấu hình và repository/history.
- `module/restoration`: API tạo/đọc job, service giữ/chốt/hoàn lượt, repository request, worker và adapter Retro; lấy entitlement từ service Subscription. Không đưa HTTP provider vào `SubscriptionServiceImpl`.
- `module/audit`: dùng service append hiện có; thêm truy vấn có scope nếu cần API xem audit Subscription. Không đặt toàn bộ billing vào module platformadmin.
- `common/security` và `common/config`: chỉ wiring authority/security chung.

HTTP DTO không tham chiếu service implementation. Input thuần ở validator; version, snapshot, quota, quyền dưới khóa và atomicity ở service. Không thêm microservice, Redis, framework RBAC hay config server.

### 6.2. Schema đề xuất

| Bảng | Thay đổi |
|---|---|
| `users` | `platform_role` default USER, allowlist DB |
| `subscriptions` / `subscription_properties` | Tái sử dụng; bổ sung constraint cần thiết sau preflight, không đổi key model hoặc cascade delete |
| `subscription_settings` mới | Một row cố định id=1; 6 field cấu hình ở mục 4, version, updatedBy, updatedAt |
| `subscription_plan_revisions` mới | Snapshot điều khoản gồm đủ ba quota sau mỗi thay đổi, planId, catalogVersion, actorId, reasonCode, note giới hạn, sourceRevisionId tùy chọn, changedAt; unique(planId, catalogVersion) |
| `subscription_settings_revisions` mới | Snapshot đủ 6 field, settingsVersion, actorId/reason/sourceRevisionId/time; unique(settingsVersion) |
| `subscription_orders` | `checkout_created_at`, `settings_version`, `plan_name_snapshot`, `max_retro_restorations_snapshot` cho đơn mới; dữ liệu lịch sử được xử lý rõ như bên dưới |
| `restoration_requests` hiện có | Bổ sung clan/kỳ hưởng quota, version, quota state, idempotency key/digest, provider reference/job ID, thời điểm Instant và metadata worker/đối chiếu cần thiết; mở rộng trạng thái job cho thất bại/chưa rõ kết quả, giữ các giá trị legacy |

Ràng buộc Restoration: FK kỳ thuộc đúng clan (composite key/FK nếu cần), quota state allowlist, unique idempotency/provider identity cho row mới, lượng tiêu thụ cố định 1 trong phiên bản đầu. Job state và quota state có invariant cụ thể (DONE phải CONSUMED; chưa rõ phải RESERVED); không xóa request/history khi xóa media. Migration thêm constraint cho trạng thái mới, không sửa CHECK trong V1 đã apply. Worker state phải phân biệt chưa dispatch, có thể đã gửi và kết quả xác định để restart không tự nhân job.

History lưu dữ liệu có schema tương ứng DTO, không lưu raw HTTP request. Có index theo plan/version và thời gian; FK không cascade mất history. Bổ sung CHECK giá/duration/quota phải tính đến row legacy hiện có; không áp một constraint phá dữ liệu mà chưa có preflight/remediation cụ thể.

Audit chỉ ghi ID/version/revisionId/action/reasonCode, tương thích `AuditEntryValidator` (scalar, tối đa 4 KiB); không nhét tên/mô tả/giá thập phân hoặc JSON lồng vào metadata để nới validator chung. `note` nếu cần nằm ở revision, bounded/plain text, không đưa secret hoặc thông tin người mua vào đó.

Mỗi command thành công ghi state + revision + audit cùng transaction. Audit/history thất bại phải rollback cả thay đổi. API không có update/delete revision. Đây là lịch sử bất biến ở cấp ứng dụng, không khẳng định chống được DBA chỉnh trực tiếp.

### 6.3. Dữ liệu cũ và khởi tạo policy

- Snapshot giá/quota/duration trên đơn hiện có giữ nguyên. Không chép catalog mới vào đơn đã mua.
- Gói/đơn trước khi có Retro được import rõ quota Retro bằng 0 với provenance legacy; không suy từ giá hoặc mã gói để tặng lượt. Catalog mới và lần sửa mới bắt buộc có `MAX_RETRO_RESTORATIONS`; parser có đường tương thích rõ ràng cho record legacy, không coi mọi field thiếu trong dữ liệu mới là 0. Việc tặng quyền Retro cho kỳ đã mua là nghiệp vụ điều chỉnh riêng nếu được yêu cầu sau.
- Restoration legacy không có clan/kỳ/idempotency giữ nguyên, không auto dispatch hay suy quỹ từ requester; trạng thái DONE cũ không tự trừ vào kỳ mới.
- Không thể biết tên gói lúc mua nếu trước đây chưa lưu; để snapshot tên null và hiển thị mã gói cho lịch sử đó, không gán tên hiện tại làm tên lịch sử.
- Với modern order được tạo bởi code 900 giây hiện tại, có thể backfill `checkout_created_at = payment_expires_at - 15 phút` sau kiểm nguồn/invariant. Legacy `order_state IS NULL` không suy thời điểm hoặc clan từ buyer. Nếu không chứng minh được nguồn của row thì giữ đường đọc tương thích riêng, không đoán.
- `settings_version` của đơn cũ được đánh dấu chưa có version cấu hình, không gán giả version mới. Đơn mới bắt buộc đầy đủ snapshot bằng validation và constraint theo cơ chế phân biệt dữ liệu mới đã chốt trong schema contract.
- Revision đầu của gói là snapshot tại thời điểm tiếp nhận quản trị, có reason `INITIAL_IMPORT`; không giả đó là lịch sử từ ngày tạo gói.
- Preflight xuất hai giá trị FREE hiệu lực đang triển khai (không secret). Command khởi tạo settings một lần import đúng hai giá trị này, đặt các field còn lại theo hành vi hiện tại. Không để migration hardcode 100/100.000 ghi đè môi trường đã tùy chỉnh.
- Migration tạo bảng; bước provisioning có kiểm tra/idempotency seed singleton và revision/audit trước khi chạy bản app dùng policy DB. Sau chuyển đổi, thiếu row là lỗi cấu hình; không silently lấy env làm nguồn cạnh tranh. Test/fresh setup có bước seed rõ ràng.

### 6.4. Khóa và tính nhất quán

- Admin sửa gói: khóa user quản trị → khóa plan → property/history/audit.
- Khách tạo đơn: giữ thứ tự user → clan hiện có, thêm khóa plan trước đọc điều khoản/property; không lấy clan sau plan ở một writer ngược chiều.
- Admin sửa policy: khóa user → settings; không giữ khóa settings rồi duyệt/khóa mọi clan.
- Quota và IPN giữ khóa clan → tree/order như hiện có. Policy được đọc thành snapshot nguyên khối với semantics mục 4.1, không mở transaction riêng làm mất atomicity của writer.
- Retro admission khóa user → clan → các khóa nguồn ảnh theo thứ tự domain → request; settlement khóa clan → request. Resolve scope bằng ID trước, kiểm lại quyền và liên kết sau khóa; không lấy tree/media lock trước rồi mới lấy clan lock. Callback/worker tìm ID trước rồi khóa/re-read, không khóa request trước clan. Mọi commit/reserve/release đều dùng cùng điểm serialize clan; không giữ khóa khi gọi provider. Chốt thứ tự đầy đủ với writer nguồn ảnh trước implementation để không thêm vòng khóa ngược.
- Grant/revoke role và thay user status dùng khóa user tương thích; phải kiểm tất cả caller có thể đổi authority. Không dùng `synchronized` làm bảo vệ duy nhất giữa nhiều process.
- Read admin chỉ query, không làm hết hạn đơn hoặc tăng version. Hiển thị `storedState` và `effectiveState` khi PENDING đã hết hạn để tránh giả GET đã ghi EXPIRED vào DB.

## 7. API đề xuất

Prefix `/api/v1/admin`. Toàn bộ route dưới đây là mới, yêu cầu Platform Admin; giữ nguyên 9 route Subscription cho khách hàng.

| Method/path | Mục đích |
|---|---|
| `GET /me` | Role/capability hiện tại để client biết quyền |
| `GET /subscription-plans` | Tìm theo code/name, saleEnabled, phân trang; gồm cả gói ngừng bán/lỗi dữ liệu |
| `POST /subscription-plans` | Tạo gói đầy đủ, mặc định ngừng bán |
| `GET /subscription-plans/{id}` | Chi tiết, version, quyền lợi, tình trạng hợp lệ |
| `PATCH /subscription-plans/{id}` | Sửa điều khoản/bật tắt bán với expected version và lý do |
| `POST /subscription-plans/{id}/preview` | Validate bản dự kiến và mô tả tác động lên đơn mới/kỳ đã mua, không ghi DB |
| `GET /subscription-plans/{id}/revisions` | Lịch sử phiên bản có phân trang |
| `GET /subscription-settings` | Cấu hình, version, quy tắc chỉ đọc, gatewayReady; không secret |
| `PATCH /subscription-settings` | Cập nhật nhóm field nguyên tử với expected version, lý do, xác nhận nếu giảm FREE |
| `POST /subscription-settings/preview` | Validate, số clan FREE bị ảnh hưởng, evaluatedAt/version |
| `GET /subscription-settings/revisions` | Lịch sử cấu hình |
| `GET /subscription-orders` | Lọc theo orderCode/clanId/buyerId/state/thời gian, phân trang |
| `GET /subscription-orders/{id}` | Điều khoản đã mua, receipt và kỳ sử dụng tối thiểu; không trả payment URL của buyer |
| `GET /subscription-payment-events` | Lọc result=REVIEW và orderId/thời gian; tìm cả bất thường của đơn đã PAID |
| `GET /clans/{clanId}/subscription` | Gói/kỳ đang dùng và đã mua tương lai, usage/limits; không nội dung gia phả |
| `GET /clans/{clanId}/retro-usage` | Quota Retro theo periodId, consumed/reserved/remaining; mặc định kỳ đang dùng, có thể tra lịch sử |
| `GET /restoration-requests` | Tra metadata job theo clan/kỳ/status/quotaState, gồm job cần đối chiếu; không ảnh/URL riêng tư |
| `GET /subscription-audit-logs` | Audit giới hạn action/entity thuộc quản trị Subscription, có phân trang |

API phía người dùng bổ sung ở module Restoration (không mang prefix admin):

| Method/path | Quyền và hành vi |
|---|---|
| `POST /api/v1/clans/{clanId}/restoration-requests` | Owner ACTIVE có quyền nguồn ảnh; `Idempotency-Key`, body media ID/version + lựa chọn allowlist; giữ lượt, trả 202 và requestId/status, không đợi provider xong |
| `GET /api/v1/clans/{clanId}/restoration-requests` | Owner hiện tại xem job thuộc clan, phân trang; dữ liệu ảnh kiểm ACL riêng |
| `GET /api/v1/clans/{clanId}/restoration-requests/{id}` | Kiểm cùng clan/quyền hiện tại; trạng thái và kết quả được phép xem; GET không tiêu lượt |
| `GET /api/v1/clans/{clanId}/subscription/usage` hiện có | Thêm object Retro với kỳ, limit/consumed/reserved/remaining; giữ ACL owner và các field cây/hồ sơ cũ |

Catalog/order/subscription DTO bổ sung quota Retro đã chụp. Nếu contract Retro cần callback thì bổ sung đúng route xác minh provider sau khi biết đặc tả; không `permitAll` toàn module. Lỗi quota thương mại dùng `RETRO_QUOTA_EXCEEDED` 409, công tắc/provider chưa sẵn sàng 503, giới hạn tốc độ kỹ thuật 429. Chưa tạo API admin ép CONSUMED/RELEASED cho job chưa rõ kết quả.

Tra cứu receipt cần review phải dựa `PaymentEventResult.REVIEW`, không chỉ lọc `orderState=PAYMENT_REVIEW`: một đơn đã PAID có thể có receipt bất thường mới nhưng vẫn giữ PAID. Đây là API quan sát phục vụ hỗ trợ; không thêm nút tự đổi đơn sang PAID hoặc sửa tiền. Nếu cần giải quyết đối soát/hoàn tiền thực tế, lập contract riêng với bằng chứng provider và transition rõ ràng.

Ví dụ PATCH gói (số liệu minh họa cho fixture, không phải giá thương mại):

```json
{
  "version": 3,
  "price": 12000,
  "durationDays": 30,
  "maxTrees": 200,
  "maxMembers": 200000,
  "maxRetroRestorations": 20,
  "saleEnabled": true,
  "reasonCode": "CATALOG_UPDATE"
}
```

Ví dụ tạm dừng đơn mới:

```json
{
  "version": 2,
  "newOrdersEnabled": false,
  "reasonCode": "SALES_PAUSED"
}
```

Contract chung:

- Dùng `ApiResponse`/`PageResponse`; JSON allowlist, từ chối key lạ/trùng, kiểu sai và trailing content theo pattern `SubscriptionInput`.
- `version` và `reasonCode` bắt buộc cho mutation; PATCH bỏ field nghĩa giữ nguyên, null chỉ hợp lệ với description/note. Code không thuộc allowlist PATCH.
- Body bound đề xuất 16 KiB cho admin DTO; note tối đa 500 ký tự; page mặc định 20, tối đa 100, sort/filter allowlist. Không endpoint export không giới hạn.
- POST tạo gói dùng code unique: retry sau mất response có thể GET theo code; trùng code trả 409. PATCH retry version cũ sau commit trả 409 và client đọc lại, không tự áp lại trên phiên bản mới.
- 401 không xác thực/không ACTIVE; 403 thiếu platform role hoặc email chưa verified; 404 tài nguyên không tồn tại; 400 payload sai; 409 stale version/duplicate code/điều kiện chuyển trạng thái; 503 cấu hình hoặc payment adapter không sẵn sàng.
- Chuẩn hóa mã lỗi: `PLATFORM_ADMIN_REQUIRED`, `SUBSCRIPTION_PLAN_CODE_EXISTS`, `SUBSCRIPTION_VERSION_CONFLICT`, `SUBSCRIPTION_CONFIG_INVALID`, `SUBSCRIPTION_NEW_ORDERS_DISABLED`, `SUBSCRIPTION_RENEWAL_DISABLED`. Tái sử dụng lỗi hiện có nếu cùng ý nghĩa.
- Admin response có `Cache-Control: no-store`; không trả raw IPN, credential, email/số điện thoại người mua hoặc dữ liệu riêng tư ngoài việc hỗ trợ đơn.
- Hoàn nguyên dùng PATCH đầy đủ giá trị đã chọn từ lịch sử, kèm sourceRevisionId thuộc đúng tài nguyên và expected version hiện tại. Validation hiện hành và bước xác nhận giảm FREE vẫn áp dụng; không cần thêm endpoint rollback riêng.

## 8. Các chặng triển khai và tiêu chí hoàn tất

| Chặng | Công việc | Điều kiện hoàn tất |
|---|---|---|
| PA-01 — Contract | Chốt DTO/error, policy, tác động sửa gói/FREE, bootstrap; quota Retro theo kỳ, đơn vị lượt, ACL ảnh và contract provider | Contract có expected outcome; không biến giá/quota fixture thành bảng bán chính thức |
| PA-02 — Quyền và schema | Role, security/access, provisioning, settings/revisions/order snapshots gồm Retro; request/reservation schema, migration hai lineage | User cũ đều USER; bootstrap/revoke test được; DB migrate/validate, không cấp Retro giả cho legacy |
| PA-03 — Quản lý gói | List/detail/create/PATCH/preview/history, validation gói ngừng bán, atomic property/version, catalog lock khi tạo đơn | Admin sửa được; user thường bị chặn; snapshot mua nhất quán; revision/audit rollback nguyên tử |
| PA-04 — Cấu hình và enforcement | Policy DB, FREE, công tắc bán/gia hạn, TTL snapshot và gateway, migration env → DB | Thay đổi thực sự điều khiển mua/quota; đơn cũ/IPN vẫn hoạt động; preview giảm FREE đúng phạm vi |
| PA-05 — Retro và quota tiêu hao | API restoration, source ACL, reservation DB, worker/adapter, chốt/hoàn lượt, idempotency và đối chiếu | Hết lượt không gọi Retro; không overspend/double-charge; timeout không tự hoàn/gọi lặp; kỳ mới độc lập kỳ cũ |
| PA-06 — Tra cứu hỗ trợ | Đơn, receipt REVIEW, kỳ/usage clan, usage Retro/job chưa rõ, audit có scope | Có filter/page; không lộ PII/ảnh; không GET có side effect, tự PAID hoặc tự hoàn quota |
| PA-07 — Nghiệm thu và bàn giao | Native race/migration/restore, HTTP, VNPay sandbox và Retro, docs/OpenAPI và memory | Báo riêng mock/provider thật; runbook rollout/khôi phục gồm pending job và quỹ lượt |

Thứ tự PA-01 → PA-02 → PA-03 → PA-04 → PA-05 → PA-06 → PA-07. Sau **mỗi chặng đổi code**, chạy focused test thích hợp rồi `mvn clean install`, báo số pass/fail/error/skip trước chặng tiếp theo theo AGENTS.md. Không viết xong API rồi coi hoàn tất nếu consumer vẫn dùng `@Value`/900 giây cũ hoặc Retro chưa giữ lượt trước external call.

## 9. Ma trận kiểm thử bắt buộc

| Nhóm | Case cần chứng minh |
|---|---|
| Quyền | Anonymous 401; USER, clan owner, CLAN_ADMINISTRATOR đều không có platform authority; admin ACTIVE+verified được phép; mất role/status bị chặn ở request sau; không truy cập nội dung gia phả ngoài ACL |
| Cấp quyền | Payload đăng ký/Google/profile không gán role; bootstrap đúng user đã verified; retry không thêm audit giả; grant/revoke đua với command admin và writer đổi status |
| Validation gói | Mã trùng/FREE reserved, field lạ/trùng, giá âm/lẻ/vượt khả năng parse/không hợp lệ với provider, duration/quota ngoài biên, code bị sửa, gói disabled vẫn đọc/sửa được |
| Catalog race | Hai admin sửa một version; chỉ sửa property vẫn tăng parent version; buyer tạo đơn đua với sửa giá/quota/ngừng bán; không có snapshot trộn hai version |
| Snapshot | Sửa giá/tên/duration/quota không đổi PENDING/PAID hoặc kỳ tương lai; gia hạn mới dùng terms mới; gói đã dừng bán vẫn nhận IPN cho đơn cũ |
| Policy | PATCH nhiều field tất cả thành công hoặc rollback; stale version 409; no-op không tạo revision; restore tạo version mới; settings thiếu/hỏng không unlimited/fallback ngầm |
| FREE | Preview đúng clan FREE và tách đã vượt/mới vượt; hạ limit không mất dữ liệu; boundary limit và limit+1; hai cây cùng clan chỉ còn một slot; cutover command đang chạy theo snapshot đã công bố |
| Checkout | newOrders off chặn đơn mới nhưng idempotent replay/URL cũ/IPN còn hoạt động; renewals off chỉ chặn gia hạn theo định nghĩa; TTL đổi không thay expiry đơn cũ; CreateDate/ExpireDate chính xác khi URL được tạo lại |
| Payment | Chữ ký sai, callback lặp/sai thứ tự/lệch tiền/đến muộn, IPN đua cancel; receipt REVIEW trên PAID xuất hiện trong admin search; không cấp kỳ hai lần |
| Retro quyền lợi | FREE/legacy/paid quota 0 không được gọi; snapshot đúng mỗi kỳ; sửa gói không đổi quỹ cũ; gia hạn chưa bắt đầu không được dùng lượt; không reset theo tháng trong gói năm |
| Retro race | Hai request tranh lượt cuối ở nhiều connection/process chỉ một được reserve/dispatch; cùng idempotency key chỉ một job; key trùng khác input 409; client không chọn period của clan khác |
| Retro settlement | Thành công chốt một lần; failed xác định hoàn một lần; callback trùng/sai thứ tự không double-charge; timeout/HTTP 5xx chưa rõ không tự release; store-result fail giữ reservation và không tạo provider job mới |
| Retro thời gian/restart | Job kết thúc sau hết kỳ quyết toán vào kỳ cũ; pending request sống qua restart; crash trước/sau provider submit không tự gọi lặp; nguồn quota không mất khi xóa ảnh, sửa gói hoặc backup/restore |
| Retro ACL/transport | Cross-clan/source không đủ provenance bị từ chối trước provider; URL tùy ý không được fetch; input sai không tốn lượt; mất quyền/hold chặn xem kết quả; polling/tải lại không tốn thêm lượt; technical rate limit độc lập hạn mức gói |
| History/audit | Version cuối khớp state/revision; history hoặc audit fail rollback mutation; metadata không chứa raw payload; không API sửa/xóa lịch sử |
| Query | Filter/sort/page bounds, total không lộ dữ liệu ngoài scope, GET không ghi EXPIRED, no-store, không payment URL/secret/email/phone trong admin payload |
| Migration | Legacy/fresh tương đương; role mặc định USER; giá trị FREE tùy chỉnh được import; dữ liệu legacy không được suy clan/time/name giả; restore đủ policy/history/receipt/order |
| Runtime | Nhiều connection/process nhìn policy đã commit; restart giữ settings; rollback binary không làm TTL mới bị ký lại theo -900 cũ |

H2 fast là phản hồi nhanh, không thay native PostgreSQL 16 cho khóa/constraint/race. Nếu dùng `-DexcludedGroups=postgres-concurrency`, ghi rõ các test bị loại. Nghiệm thu PostgreSQL chạy cả legacy/fresh; VNPay sandbox và Retro thực có bằng chứng riêng so với adapter mock, không cộng HTTP requests vào tổng JUnit.

## 10. Migration, rollout và khôi phục

1. Recheck migration head ngay trước implementation. Nếu không có thay đổi chen vào, migration mới kế tiếp là **legacy V13 / fresh V10**. Chốt file theo từng chặng schema, không chỉnh V1/V12/V9 đã apply; cập nhật fresh guard/profile/provenance tests.
2. Preflight catalog: mã dành riêng/trùng, property thiếu/sai, dữ liệu ngoài constraint, đơn chưa đối chiếu, settings FREE hiệu lực từng instance. Báo lỗi cụ thể, không tự xóa/sửa giá hoặc chọn property thắng.
3. Kiểm migration và restore trên DB PostgreSQL 16 mới với fixture đủ catalog/đơn/kỳ/receipt/history. Không dùng kết quả H2 hoặc lịch sử build làm bằng chứng native đã pass.
4. Rollout có cửa sổ phối hợp để tránh node cũ còn dùng FREE env và node mới dùng DB cùng ghi quota. Backup, migrate, init policy từ giá trị đã inventory, provision admin, chạy tất cả instance tương thích rồi smoke test trước mở thao tác mua/tăng usage.
5. Chỉ bật bán catalog được người phụ trách chọn giá/hạn mức; gói `SANDBOX_30D` hiện có vẫn là fixture. Gateway readiness không thay kết quả sandbox end-to-end.
6. Khôi phục cấu hình thông thường bằng revision mới; tạm ngừng đơn mới khi cần, vẫn xử lý IPN cho đơn đã phát hành. Không rollback bằng xóa receipt/kỳ/history hoặc sửa schema đã apply.
7. Sau khi phát hành đơn TTL khác 15 phút, binary cũ suy CreateDate bằng -900 giây không còn an toàn để rollback tùy ý. Dùng bản tương thích snapshot hoặc xử lý hết các đơn liên quan trước rollback có kiểm soát; ưu tiên sửa tiếp trên schema hiện tại.
8. Bàn giao OpenAPI, tài liệu admin API và ví dụ fixture, cập nhật tài liệu Subscription/frontend API inventory nếu có route mới. Cập nhật `memory.md` sau chặng có code bằng kết quả thực chạy; không sửa ERD.
9. Retro chỉ bật khi catalog/snapshot/enforcement cùng hỗ trợ key mới và adapter/ảnh được kiểm chứng; node parser cũ sẽ từ chối key lạ nên rollout phải phối hợp. Restore bắt đầu với nhận Retro và dispatch mới tắt; đối chiếu provider job có thể được tạo sau backup trước khi cho chạy tiếp, không reset reservation hoặc replay mọi request PENDING. Ngừng nhận mới vẫn cho đối chiếu/settlement job đã gửi. Không rollback về binary không hiểu quota/state mới khi còn job đang xử lý.

## 11. Các điểm đã rõ và còn cần quyết định khi triển khai

Đã rõ từ người dùng: backend/API; quản lý gói và cấu hình Subscription **bao gồm quota Retro phục hồi ảnh**; lượt dùng chung clan và cấp **mỗi kỳ mua gói**, không theo tháng trong kỳ. Không cần hỏi lại các lựa chọn này.

Đề xuất mặc định để triển khai: một platform role quản trị; hai quota sức chứa và một quota Retro tiêu hao; giữ lượt trước khi gọi, chỉ chốt khi có kết quả hợp lệ; FREE Retro 0; lượt dư không chuyển kỳ; ngừng bán thay xóa; sửa chỉ áp đơn mới; gia hạn cùng mã; version/history; không manual PAID.

Đầu vào chưa có nhưng không cản dựng API bằng fixture:

- Danh sách gói/giá/duration/quota cây/hồ sơ và số lượt Retro mỗi kỳ; FREE chính thức. Giá trị 20 lượt trong JSON là minh họa, không tự chốt mức thương mại.
- Tài khoản đã xác minh được chỉ định bootstrap admin ở môi trường triển khai.
- Xác nhận khoảng TTL sản phẩm và test merchant sandbox tại biên; credential qua môi trường riêng khi chạy nghiệm thu.
- Tài liệu/API cụ thể của Retro, provider idempotency/status contract, quyền xử lý ảnh và credential qua môi trường riêng để nghiệm thu thật. Trước đó có thể hoàn tất contract/quota/worker với adapter mock, nhưng chưa claim tích hợp provider.

Phiên lập kế hoạch này chỉ thêm tài liệu; không đổi Java/config/migration, không chạy build hoặc thay DB, không commit/push. Mốc 2.037 test H2 trong memory là kết quả phiên 26/10, không phải kết quả kiểm chứng cho chức năng admin này.

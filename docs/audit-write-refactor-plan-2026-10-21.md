# Kế hoạch chuẩn hóa ghi audit

Ngày: 21/10/2026. Đối chiếu HEAD `4b93cab` và working tree hiện tại, gồm backend Subscription chưa commit.

Trạng thái: **kế hoạch sau khi đọc source; chưa sửa Java, schema hoặc chạy test trong lượt lập kế hoạch này**. Phạm vi chính là tập trung ghi `AuditLog` trên toàn backend, sửa coverage còn thiếu của Subscription trước, rồi bổ sung các thao tác quan trọng chưa có audit. Đây không phải kế hoạch mở API đọc toàn bộ nhật ký.

## 1. Hiện trạng và vấn đề đã xác định

| Vị trí | Hiện có | Vấn đề / điều cần giữ |
|---|---|---|
| `module/audit` | `AuditLog`, `SecurityLog`, `AuditLogRepository` | Chưa có service ghi chung. `SecurityLog` chưa có repository/service/caller ghi trong production source |
| `SubscriptionServiceImpl.audit` | Tự dựng entity, nối chuỗi JSON và `saveAndFlush` | Trộn persistence audit vào use case; chỉ gọi cho tạo đơn, hủy đơn và payment applied |
| Subscription IPN | Gán PAID rồi gọi audit; order flush nằm sau đó | Metadata được dựng từ `order.getVersion()` trước khi flush thay đổi PAID, có nguy cơ ghi version cũ. Cần test tái hiện trước khi sửa |
| Subscription EXPIRED / REVIEW | Đổi trạng thái và có receipt payment khi nhận IPN | Chưa ghi AuditLog cho chuyển EXPIRED, PAYMENT_REVIEW; các receipt FAILED/REVIEW/DUPLICATE cũng chưa có audit tương ứng |
| Website / Post / Sharing | Ba private method `record` gần giống nhau | Đều tự dựng AuditLog, resolve actor và nối JSON version |
| Report `append` | Ghi AuditLog rồi liên kết `ReportHistory.audit` | Phải giữ audit ID, actor, action và transaction cùng lịch sử. PostgreSQL kiểm **đúng chuỗi** `{"version":N}`, không chỉ JSON tương đương |
| `GenealogyAudit` | Ghi `ModificationHistory` theo cây, có old/new version và metadata review trùng | Đã là helper tập trung cho lịch sử gia phả; khác contract và bảng với AuditLog chung |
| Donation | Có `DonationFinancialEntry`, command và lịch sử tài chính riêng | Không được thay bằng AuditLog hoặc ghi hai lần cùng một bằng chứng tài chính |
| Clan / Invitation / Location | Có các use case ghi dữ liệu, không có caller AuditLog trong các module này | Cần lập ma trận sự kiện và bổ sung theo thao tác; không đánh đồng mọi thao tác chưa có AuditLog với chưa có lịch sử ở toàn bộ hệ thống |
| Test | Website/Post/Sharing/Report có test audit failure rollback | Subscription hiện kiểm đơn/receipt/period/quota nhưng chưa kiểm nội dung audit, version và rollback khi audit lỗi |

Có **5 class production trực tiếp dựng AuditLog**: SubscriptionServiceImpl, WebsiteServiceImpl, PostServiceImpl, WebsiteSharingServiceImpl, ReportServiceImpl. Vì vậy công việc gồm hoàn thiện phần ghi chung và các sự kiện thiếu, không phải viết audit hoàn toàn từ đầu.

Nguồn đối chiếu:

- [SubscriptionServiceImpl](../src/main/java/com/company/project/module/subscription/service/impl/SubscriptionServiceImpl.java)
- [WebsiteServiceImpl](../src/main/java/com/company/project/module/website/service/impl/WebsiteServiceImpl.java), [PostServiceImpl](../src/main/java/com/company/project/module/website/service/impl/PostServiceImpl.java), [WebsiteSharingServiceImpl](../src/main/java/com/company/project/module/website/service/impl/WebsiteSharingServiceImpl.java)
- [ReportServiceImpl](../src/main/java/com/company/project/module/moderation/service/impl/ReportServiceImpl.java), [ràng buộc Report trong V8](../src/main/resources/db/migration/V8__report_foundation.sql)
- [GenealogyAudit](../src/main/java/com/company/project/module/familytree/support/GenealogyAudit.java), [AuditLog](../src/main/java/com/company/project/module/audit/entity/AuditLog.java), [SecurityLog](../src/main/java/com/company/project/module/audit/entity/SecurityLog.java)

## 2. Thiết kế đích

### Một đầu mối ghi AuditLog

Thêm trong module hiện có, theo quy ước service interface / implementation:

```text
module/audit/
  service/AuditLogService.java
  service/impl/AuditLogServiceImpl.java
  model/AuditEntry.java
  validator/AuditEntryValidator.java
  repository/AuditLogRepository.java  (tận dụng)
  entity/AuditLog.java                (tận dụng)
```

Use case nội bộ dự kiến: `AuditLog append(AuditEntry entry)`. Entry chứa actor ID, action, entity type, entity ID và metadata có cấu trúc. Trả AuditLog đã persist để Report tiếp tục gắn `ReportHistory.audit`; các caller khác không cần dùng giá trị trả về. Đây không phải response HTTP.

- Service chung chịu trách nhiệm validate entry, resolve actor reference, serialize metadata bằng ObjectMapper và persist. Chỉ implementation này trực tiếp dựng/lưu AuditLog trong production.
- Domain chịu trách nhiệm chọn sự kiện, thời điểm ghi, entity/version, metadata và quyền thực hiện thao tác. Service audit không đọc request body, không tự suy actor từ SecurityContext và không gọi authorization của clan.
- Actor lấy từ ngữ cảnh đã được server xác thực. Callback VNPay và website guest giữ actor null có chủ đích; không lấy buyer hoặc owner để giả làm người thực hiện callback. Action/source phân biệt nguồn máy và người dùng khi cần.
- `@Transactional(propagation = MANDATORY)` yêu cầu tham gia transaction ghi của caller. Lỗi serialize/persist phải lan ra để rollback nghiệp vụ. Không async, after-commit hoặc REQUIRES_NEW cho audit thay đổi nghiệp vụ.
- Domain flush thay đổi cần lấy version **trước khi tạo entry**. `saveAndFlush` audit không thể sửa metadata đã lấy từ version cũ; nó còn có thể flush các entity khác trong persistence context.
- Giữ cách flush audit hiện có khi di chuyển để không vô tình đổi thời điểm bắt lỗi. Tối ưu số lần flush là công việc sau khi có test và số đo.

### Metadata và chuẩn code

- Dùng JSON được serialize tập trung, bỏ nối chuỗi JSON trong các helper nghiệp vụ. Giữ action/entity type hiện hữu để không phá consumer và dữ liệu lịch sử.
- Các field mới ưu tiên ID, version, trạng thái, mã lý do và nguồn hệ thống. Domain khai báo tập field hợp lệ; writer kiểm root object, kiểu dữ liệu và giới hạn kích thước. Đề xuất metadata mới tối đa 4 KiB UTF-8; không cắt cụt nội dung khi vượt giới hạn.
- Không đưa entity graph, payload thanh toán, chữ ký/secret, checkout URL, access code/token, tên, liên hệ, ghi chú hoặc nội dung riêng tư vào metadata. Receipt và lịch sử domain giữ thông tin thuộc contract của chúng.
- **Tương thích Report:** output phải tiếp tục đúng `{"version":N}` dạng gọn. Không thêm source/schemaVersion/field khác hoặc pretty-print vào entry Report khi constraint PostgreSQL hiện tại chưa đổi.
- Không đổi tên action cũ chỉ để thống nhất hình thức. Event mới có tên rõ và đặt constant trong domain nếu được dùng lặp; chưa cần một enum toàn hệ thống phụ thuộc mọi module.
- Chuẩn hóa import tường minh và format tại các file được sửa. Không tạo controller, DTO HTTP, mapper hay folder rỗng cho use case chỉ ghi nội bộ.
- Service chỉ cung cấp append. Đây là quy tắc ở tầng ứng dụng; chưa thể gọi toàn bộ bảng AuditLog là bất biến ở DB vì trigger hiện tại chỉ bảo vệ audit đã gắn Report.

### Lịch sử domain giữ đúng vai trò

`GenealogyAudit` tiếp tục ghi ModificationHistory; Report tiếp tục ghi ReportHistory và context; Donation tiếp tục ghi journal tài chính. Có thể làm gọn cách serialize hoặc tên hàm trong từng helper khi phát hiện lỗi, nhưng không chuyển toàn bộ các bảng này sang AuditLog và không tự nhân đôi bản ghi.

## 3. Ma trận cần hoàn thiện ngay ở Subscription

Các tên mới bên dưới là đề xuất; ba action đang có được giữ nguyên.

| Tình huống | Audit dự kiến | Metadata / quy tắc |
|---|---|---|
| Tạo đơn mới | `SUBSCRIPTION_ORDER_CREATE` | Actor buyer; ID/version sau persist |
| Hủy đơn | `SUBSCRIPTION_ORDER_CANCEL` | Actor buyer còn quyền owner; version sau flush |
| Create mới làm đơn PENDING cũ chuyển EXPIRED | `SUBSCRIPTION_ORDER_EXPIRED` | Ghi cho đơn cũ sau flush; source chỉ rõ tác vụ kiểm hạn của server |
| IPN tạo receipt APPLIED và cấp kỳ | `SUBSCRIPTION_PAYMENT_APPLIED` | Actor null; source VNPay; receipt/period ID và version cuối đã flush |
| IPN tạo receipt REVIEW | `SUBSCRIPTION_PAYMENT_REVIEW` | Receipt ID, mã lý do, trạng thái trước/sau; PAID/CANCELLED đã có phải giữ nguyên |
| IPN tạo receipt FAILED | `SUBSCRIPTION_PAYMENT_FAILED` | Liên kết receipt; không giả đơn đã chuyển trạng thái hoặc đã được cấp kỳ |
| IPN tạo receipt DUPLICATE do thông báo khác digest | `SUBSCRIPTION_PAYMENT_DUPLICATE` | Một audit cho receipt mới; không cấp thêm kỳ |
| Replay đúng event digest đã xử lý | Không thêm audit nghiệp vụ | Trả ACK hiện có; không nhân receipt/kỳ/audit |
| Chữ ký sai / không tìm thấy đơn | Không tạo audit thành công cho đơn | Không sao chép dữ liệu chưa xác minh. Log chẩn đoán bảo mật tối thiểu thuộc phạm vi SecurityLog riêng |
| GET tính hiển thị EXPIRED hoặc tính FREE khi hết kỳ | Không thêm audit | Không biến API đọc thành thao tác ghi; chỉ audit khi có chuyển trạng thái được persist |

Trình tự IPN cần rõ: xác minh → khóa/kiểm điều kiện → mutate order/period/receipt → flush để chốt ID/version → append audit → commit. Mọi bước vẫn trong transaction hiện tại, giữ thứ tự khóa và cơ chế chống trùng đang có. Audit lỗi phải làm IPN trả ACK lỗi tạm thời hiện có, cho phép retry xử lý lại đúng một lần.

## 4. Các chặng triển khai

| Chặng | Công việc | Điều kiện hoàn tất |
|---|---|---|
| AUD-01 — Writer chung | Thêm AuditLogService, entry và validator; chuyển ba call tạo/hủy/applied của Subscription sang writer | Kiểm transaction, actor null/user, serializer và lỗi persist; không đổi API hoặc event count cũ |
| AUD-02 — Subscription đầy đủ | Tái hiện/sửa version IPN; bổ sung các sự kiện ở ma trận; ghi receipt/kỳ/audit cùng transaction | Audit phản ánh đúng trạng thái/version DB; retry và rollback đúng, không lặp thời hạn hoặc audit |
| AUD-03 — Bỏ persistence audit phân tán | Chuyển Website, Post, Sharing và phần AuditLog trong Report sang writer; xóa builder/repository injection dư | Giữ tên action, metadata và Report FK/chuỗi JSON; chạy các test rollback hiện có, kể cả native Report |
| AUD-04 — Bổ sung các writer chưa ghi | Lập danh sách use case và audit cho Clan create/update, add-member/assign-role/create-role; Invitation create/accept/decline; Location create/update/delete | Metadata chỉ ID/trạng thái; audit cùng transaction. Thao tác bị từ chối/no-op không tự có success audit; kiểm ảnh hưởng khi xóa vì audit dùng entity ID logic |
| AUD-05 — Kiểm kê phần còn lại và bàn giao | Đối chiếu mutation Event/User/Auth và lịch sử domain; ghi rõ mỗi use case đã có journal hay cần AuditLog/SecurityLog; cập nhật tài liệu/memory | Không còn caller production trực tiếp lưu AuditLog ngoài implementation; kết quả test và khoảng trống được báo theo thực chạy |

AUD-01 → AUD-02 là ưu tiên đầu tiên do Subscription vừa được thêm. AUD-03 hoàn tất việc tập trung 5 writer hiện có. AUD-04 bổ sung các nhóm mutation đã tìm thấy chưa gọi AuditLog; AUD-05 phải có ma trận coverage, không suy ra mọi CRUD toàn repo đã được audit từ việc writer chung đã xong.

Mỗi chặng có thay đổi code chạy focused tests liên quan và `mvn clean install` theo AGENTS.md, báo số pass/fail/error/skip thực tế trước khi sang chặng tiếp theo. Không dùng con số 2014 của lượt Subscription trước làm kết quả kiểm chứng cho refactor này.

## 5. Kiểm thử bắt buộc khi triển khai

| Nhóm | Kết quả phải chứng minh |
|---|---|
| Writer chung | Từ chối gọi ngoài transaction; actor user/null đúng; JSON hợp lệ/giới hạn đầu vào; lỗi serialize hoặc repository không bị nuốt |
| Version | APPLIED/CANCELLED/EXPIRED/REVIEW lưu metadata khớp version thực tế sau flush; FAILED không giả version tăng |
| Atomicity Subscription | Ép audit lỗi khi create/cancel/IPN: rollback đơn, receipt, period và audit; IPN không ACK thành công; bỏ lỗi rồi retry thành công đúng một lần |
| Idempotency | Retry create, replay cùng digest và IPN song song không nhân audit/receipt/period; không đặt unique theo action/entity vì một đơn có nhiều payment event hợp lệ |
| Privacy | Kiểm metadata đã lưu không có secret/token/raw callback/URL/PII bằng payload thử có dấu hiệu nhận diện rõ |
| Website / Report | Giữ các test audit failure rollback hiện có, actor null cho guest và FK ReportHistory.audit; raw JSON Report tương thích constraint thật |
| Gia phả / Donation | Regression không đổi bảng/đếm lịch sử, privacy scrub, journal tài chính hoặc liên kết nguồn bằng chứng |
| Bổ sung coverage | Mỗi nhóm Clan/Invitation/Location có success audit, không success audit khi từ chối, và rollback mutation khi ghi audit lỗi |
| PostgreSQL | Chạy legacy/fresh trên PostgreSQL16, nhất là deferred trigger Report, transaction rollback và race; H2 không thay các kiểm chứng này |

## 6. Giới hạn phạm vi

- Đợt tập trung writer dùng schema hiện có; chưa cần migration, sửa migration đã apply hoặc backfill nhật ký lịch sử bằng dữ liệu suy đoán.
- Chưa mở API xem/sửa/xóa audit. AuditLog hiện không có clan scope trực tiếp; quyền đọc toàn hệ thống/chủ clan phải có thiết kế riêng trước khi expose.
- `SecurityLog` cho đăng nhập thất bại, nghi giả mạo hoặc truy cập bị chặn là bước riêng: cần quyết định actor vô danh, dữ liệu IP/user-agent, retention và transaction khi nghiệp vụ thất bại. Không dùng writer MANDATORY của success audit để giả rằng đã giải quyết các trường hợp này.
- Chưa thêm AOP tự bắt mọi method, event bus, outbox, SIEM, background job hoặc global append-only trigger. Chỉ bổ sung nếu yêu cầu thực tế cần đến và đã có contract tương ứng.

Trong lượt này chỉ tạo tài liệu kế hoạch; không chạy Maven và không thay đổi code/DB. Kết quả 2014/2014 của ngày 21/10 là baseline lịch sử, không phải nghiệm thu cho kế hoạch sửa audit.

# REPORT-OPS-M01 - Tiếp nhận và xử lý xung đột lợi ích

Ngày 15/10/2026. Branch `feat/clan-member-onboarding`, HEAD `7043e8c`.

**HỒ SƠ QUY TRÌNH ĐỂ REVIEW, KHÔNG PHẢI DUYỆT MỞ REPORT THẬT.**

Người dùng xác nhận: **chưa có người/nhóm độc lập và kênh tiếp nhận sự cố;
lập quy trình, giữ Report đóng**. Không tự điền người phụ trách, địa chỉ liên hệ,
SLA hoặc quyền admin/reviewer. Một người được phân công trên giấy không tự có
quyền API hoặc quyền đọc nội dung riêng tư.

## 1. Phạm vi và căn cứ

M01 mô tả ai làm gì, cách nhận diện conflict, phân luồng, giảm thiểu rủi ro và
điều kiện bàn giao. Không sửa source, API, DTO, schema, ERD, database hoặc policy
bean. Không gửi thông báo/provider thật, commit/push hoặc tạo dữ liệu gia phả.

Nguồn đối chiếu hiện hành:
- [Contract 01A](report-01a-business-api-contract.md): phạm vi và nguyên tắc đã chốt;
  phần chưa triển khai ở đầu tài liệu là trạng thái lịch sử ngày 13/10.
- [API 01C](report-01c-api-verification.md), [HTTP 01D](report-01d-http-verification.md):
  implementation/verification thực tế, không phải operational approval.
- [ReportPolicy mặc định](../src/main/java/com/company/project/module/moderation/support/UnapprovedReportPolicy.java):
  intake/key trả 503, assessment UNKNOWN, không có verified action.
- [ReviewEligibility](../src/main/java/com/company/project/module/moderation/support/ReportReviewEligibility.java)
  và [ReportServiceImpl](../src/main/java/com/company/project/module/moderation/service/impl/ReportServiceImpl.java):
  current owner/ACTIVE, context cũ và mới, same-started reviewer/version/target guards.
- [ReportTargetAccess](../src/main/java/com/company/project/module/moderation/support/ReportTargetAccess.java):
  target hiện còn readable, không suy subject từ legacy user_id hoặc họ tên.

MVP chỉ có CLAN_WEBSITE, POST, FAMILY_MEMBER, FAMILY_RELATIONSHIP. Không Event,
Media, Donation, USER, attachment, notification Report hoặc platform dashboard.

## 2. Điều đã chốt và điều còn thiếu

| ID | Nội dung | Trạng thái |
|---|---|---|
| M01-D01 | Owner không tự review báo cáo mình gửi, nội dung/hành vi mình liên quan; UNKNOWN không là độc lập | NGUYÊN TẮC ĐÃ CHỐT, code đã có guard |
| M01-D02 | Chưa phân công người độc lập, đầu mối nhận sự cố và người thay thế | NGƯỜI DÙNG XÁC NHẬN CHƯA CÓ |
| M01-D03 | Chỉ lập quy trình, giữ intake thật đóng; không cấp quyền ngầm | NGƯỜI DÙNG ĐÃ CHỌN |
| M01-D04 | Danh tính/vai trò, phạm vi đọc và năng lực của người tiếp nhận/reviewer độc lập | CHỜ PHÂN CÔNG VÀ THIẾT KẾ QUYỀN RIÊNG |
| M01-D05 | Kênh riêng tư, xác thực người nhận/gửi, thời gian trực, dự phòng và cách xác nhận đã nhận | CHỜ CHỌN; CHƯA CÓ KÊNH THẬT |
| M01-D06 | Quy trình khẩn cấp khi owner vắng/inactive hoặc DB/quyền chặn containment | CHỜ DUYỆT, KHÔNG CÓ BREAK-GLASS API |
| M01-D07 | Bảo vệ người gửi, xử lý khiếu nại/trả đũa và bất đồng với kết luận | ĐỀ XUẤT QUY TRÌNH; CHƯA CÓ CƠ CHẾ/NGƯỜI NGHIỆM THU |
| M01-D08 | Người duyệt vận hành, diễn tập, thời gian phản hồi và sign-off | CHỜ DUYỆT; KHÔNG HỨA SLA |

M02 retention/key/scrub/backup, M03 quota/transport, M04 trusted provenance/action
và M05 staging/rollout vẫn độc lập, chưa được duyệt bởi tài liệu M01.

## 3. Trách nhiệm không thay quyền API

| Bên | Trách nhiệm nghiệp vụ | Quyền hiện có / giới hạn |
|---|---|---|
| Người báo cáo | Mô tả vấn đề đúng phạm vi, tối thiểu hóa dữ liệu cá nhân | ACTIVE owner/member chỉ gửi khi target hợp lệ và policy cho phép; hiện intake thật trả 503. Chỉ đọc own receipt/content theo current ACL |
| Owner hiện tại | Quản lý nội dung của clan; kiểm conflict trước review | Không có đặc quyền miễn conflict. Queue blocked chỉ metadata; không buộc mở description/history. Real policy UNKNOWN vẫn chặn review |
| Người khắc phục | Giảm rủi ro qua quyền của module nội dung đang có | Hide/unpublish/đề xuất sửa/privacy không tự RESOLVED. Người thực hiện khắc phục không được tự xác minh hành động của mình |
| Đầu mối tiếp nhận độc lập | Sau khi được duyệt: kiểm scope, nhận biết khẩn cấp, phân công và phản hồi tối thiểu | CHƯA CÓ NGƯỜI/KÊNH; không có Report read/assign permission chỉ vì được gọi là operator |
| Reviewer độc lập | Sau khi có thiết kế quyền hợp lệ: kiểm chứng nội dung và lý do kết luận | CHƯA CÓ AUTHORIZATION. Backend hiện chỉ current owner đủ điều kiện mới review được; người ngoài owner vẫn bị từ chối 403 |
| Người chịu trách nhiệm vận hành | Duyệt nhân sự/kênh/quy trình, phối hợp M02–M05 và diễn tập | CHƯA PHÂN CÔNG; không tự trở thành platform-admin hoặc có quyền SQL sửa case |

Trưởng họ, trưởng chi, LEADER/CO_LEADER, người đóng góp tiền, người được owner
nhờ hoặc platform-admin ghi trong sơ đồ đều không tự có quyền xử lý Report.
Không chia sẻ JWT/password/tài khoản owner để người khác review.

## 4. Luồng đề xuất, hiện chưa nhận dữ liệu thật

1. **Kiểm gate tiếp nhận.** Khi chưa có kênh/người/quyền và M02–M05, không mời
   người dùng gửi tố cáo thật. Request mới đủ auth/target ACL hiện trả 503, không tạo
   receipt. Không báo "đã tiếp nhận" nếu API thất bại; lỗi auth/validation trước
   gate có thể trả 401/403/400/404. Test fixture trả 201 không là intake vận hành.
2. **Kiểm scope sau khi gate được duyệt ở task riêng.** Target thuộc bốn loại,
   đúng clan/tree và readable; không dùng OTHER để tố cáo USER hoặc chuyển
   dispute tiền thành Report. Không thu password/JWT, ảnh sao kê hoặc DB dump.
3. **Kiểm conflict trước khi mở nội dung cho người xử lý.** Xét reporter,
   concernsOwner, creator/editor/publisher, confirmed subject và remedial actor
   trong context đã lưu lẫn hiện tại. Không suy độc lập từ audit vắng, chức danh,
   người cùng họ, đổi owner hoặc lời khai "không liên quan".
4. **Phân luồng theo bảng bên dưới.** Thiếu người/quyền/provenance không được
   chuyển case sang terminal cho gọn queue. Không tạo reviewer, enum hoặc
   trạng thái DB mới từ các nhãn quy trình trong tài liệu này.
5. **Containment tách khỏi phán quyết.** Actor có quyền sẵn có có thể hide Post,
   unpublish Website hoặc xử lý privacy/proposal hợp lệ. Không cần quyền review
   Report để giảm rủi ro qua module riêng, nhưng vẫn phải đủ current ACL/version.
   Không tự sửa/merge/delete target, ban user hoặc hoàn tiền bằng Report.
6. **Review/kết luận chỉ khi đủ mọi gate.** Current ACTIVE owner, không conflict,
   trusted provenance, target còn khả dụng, report/target version đúng; người
   kết luận phải là người đã start. RESOLVED cần action reference được server
   kiểm chứng. Free text "đã sửa", auditId tùy ý hoặc policy test không đủ.
7. **Phản hồi tối thiểu và theo dõi.** Own receipt là kênh API hiện có; không tự
   hứa email/SMS/push hoặc workflow appeal/reopen chưa tồn tại. Terminal không
   đồng nghĩa xóa mọi bản sao hoặc xử lý xong tranh chấp ngoài hệ thống.

| Tình huống | Cách xử lý đúng contract | Điều không được làm |
|---|---|---|
| Owner không conflict, đầy đủ bằng chứng | Chỉ được start/conclude nếu toàn bộ policy/ACL/version thật cho phép; hiện real policy vẫn đóng | Coi owner role là đủ độc lập |
| Owner gửi báo cáo hoặc là creator/editor/publisher/subject | INDEPENDENT_REVIEW_REQUIRED; giữ PENDING/REVIEWING đang có, nội dung owner management bị che | Tự kết luận, chuyển owner vòng hoặc xóa conflict context |
| Nguồn không đủ/UNKNOWN, kể cả owner mới | Chờ xác minh độc lập, không nâng trust bằng phân công giấy tờ | Dùng H2/PG/curl hoặc synthetic actor làm chứng cứ nghiệp vụ thật |
| Target đã hold/erased/merge/missing | TARGET_UNAVAILABLE; giữ receipt và state, không redirect member nguồn | Gỡ hold, restore nội dung hoặc dựng action RESOLVED từ privacy COMPLETED |
| Owner inactive, không có owner hoặc người start mất quyền | Không review; availability phụ thuộc target có còn resolve được, có thể TARGET_UNAVAILABLE/REVIEW_UNAVAILABLE | SQL đổi reviewer/status/version hoặc chia sẻ credential để tiếp tục |
| Report đang REVIEWING nhưng đổi owner/target revision | State giữ; stale trả 409, reviewer không tự reassigned. Recovery cần contract riêng | Blind retry bằng version mới để kết luận trên context cũ |
| Người ngoài clan/không có tài khoản báo sự cố | Report MVP không cung cấp intake này; kênh ngoài chưa có, phải ghi GAP/NO-GO | Khẳng định mọi chủ thể đều có kênh khiếu nại; mở public endpoint ngầm |
| Nội dung bị nghi rò dữ liệu khẩn cấp | Chỉ actor có quyền hiện tại dùng stop/privacy hợp lệ; thiếu owner/quyền thì gate khẩn cấp chưa đạt | Giả là luôn có thể hide, tự dùng DBA/SQL hoặc mở break-glass |

Đặc biệt, website/post và gia phả hiện chủ yếu owner ghi/công bố. Vì vậy việc
gán một người độc lập trong nhóm **không giải quyết được owner-only API**. Nếu
muốn người đó xử lý trong ứng dụng, cần task thiết kế authority đáng tin cậy,
phạm vi case/clan, kiểm quyền đọc, expiry/revocation, audit/lock và regression
riêng được duyệt. Không tự thêm platform-admin/delegation ở M01.

## 5. Bảo vệ người gửi và xử lý bất đồng

Đề xuất cần review, không phải tính năng đã triển khai:
- Không xem REJECTED hoặc báo cáo thiếu căn cứ là bằng chứng cố ý báo sai.
  Không tự hạ quyền/ban hoặc công bố danh tính người gửi từ một Report/outcome.
- Không đưa nội dung tố cáo vào chat nhóm, Git issue, log, ảnh chụp hay báo cáo
  Capstone. Chưa có kênh lưu trữ được duyệt thì không tạo sổ nhận tố cáo thật
  bằng spreadsheet, email cá nhân hoặc thư mục dùng chung để thay API đang trả 503.
- Không hứa ẩn danh tuyệt đối: owner eligible có thể đọc actorId của lịch sử;
  metadata, thời gian hoặc nhóm nhỏ cũng có thể cho phép suy đoán danh tính.
  DTO không có email/phone không tương đương anonymous.
- Khi reporter mất membership, receipt tối thiểu không phục hồi quyền target.
  Theo dõi trả đũa/appeal bên ngoài cần người và kênh độc lập được duyệt; chưa
  có endpoint appeal/reopen/withdraw hoặc notification Report trong MVP.
- PrivacyRequest hiện có chỉ dùng khi caller đáp ứng ACL/confirmed link của
  flow đó. Không khẳng định mọi outsider đều được gửi privacy request; không
  dùng privacy COMPLETED để xóa history/Report còn retained bằng SQL.

## 6. Phiếu phân công cần bổ sung

Đây là template để nhóm duyệt, không phải case ledger hay dữ liệu trong DB.
Chỉ điền mã nội bộ/vai trò, không tên thật, địa chỉ liên hệ, token hoặc nội dung
tố cáo vào repository. Chỉ diễn tập bằng CASE-A/ACTOR-A/TARGET-A giả.

| Mục | Hiện tại |
|---|---|
| Mã vai trò đầu mối và người thay thế | CHỜ PHÂN CÔNG |
| Mã reviewer độc lập và tiêu chí loại trừ conflict | CHỜ PHÂN CÔNG/REVIEW |
| Loại kênh, xác thực, phạm vi người được xem | CHƯA CHỌN; chưa có kênh nhận thật |
| Thời gian trực, cách báo khẩn cấp, phản hồi và dự phòng | CHỜ DUYỆT; không SLA mặc định |
| Cách xử lý owner vắng/inactive và phục hồi review bị stale | CHỜ THIẾT KẾ QUYỀN/RECOVERY |
| Người duyệt vận hành và reviewer diễn tập | CHỜ PHÂN CÔNG |
| Phụ thuộc M02–M05, tài liệu quyền và bằng chứng nghiệm thu | CHƯA DUYỆT |
| Cho phép mở intake | KHÔNG; giữ mặc định 503 |

## 7. Bàn giao và kiểm chứng

[Checklist M01](report-ops-m01-acceptance-checklist.md) tách kiểm chứng kỹ thuật
đã có và diễn tập/sign-off chưa làm. Tài liệu này không thay change request,
quyền truy cập, căn cứ pháp lý hoặc phê duyệt vận hành.

Phạm vi phiên này: hai docs mới và memory; không có Java/test/config/SQL mới.
H2 fast `mvn clean install` với JVM UTC, halt-on-DDL-error và provider mock trên
bản sao TEMP: **1782/1782 PASS, 129 suites, 0 failure/error/skipped, BUILD SUCCESS**,
thời gian 10:29, runner exit 0. Hash 799 đầu vào khớp trước/snapshot/sau; không
ghi nhận lỗi DDL. Có loại trừ rõ 20 file suite mang tag `postgres-concurrency`;
không coi đây là lượt H2 không lọc hoặc chứng minh concurrency PostgreSQL.

Không thêm test runtime M01, không chạy mới PostgreSQL hoặc curl standalone.
PG16/curl của 01D là bằng chứng lịch sử riêng, không được gán thành nghiệm thu
vận hành M01 hoặc lượt chạy mới. Tám gate và 16 ca diễn tập vẫn chưa nghiệm thu;
intake thật giữ đóng, không cấp quyền hoặc thay policy.

Bằng chứng riêng của lượt H2 tại
`%TEMP%\vietlineage-report-m01-1792055655103\summary.json` và `h2-fast.log`.
Không sao chép log vào Git, không tự áp hạn lưu/xóa của Sharing cho bộ này hoặc
tạo tác vụ purge; việc giữ dữ liệu thật của Report vẫn chờ M02.

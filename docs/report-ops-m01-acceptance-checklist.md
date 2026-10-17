# REPORT-OPS-M01 - Checklist phân công và diễn tập

Ngày 15/10/2026. **HỒ SƠ REVIEW; M01 VẬN HÀNH CHƯA ĐẠT, INTAKE ĐÓNG.**

Quyết định người dùng: chưa có người/nhóm độc lập và kênh nhận sự cố; chỉ lập
[quy trình M01](report-ops-m01-case-routing.md), không mở Report hoặc cấp quyền.
Không coi preselected option, task docs, tên vai trò hoặc test PASS là sign-off.

## 1. Điều kiện mở gate còn thiếu

| ID | Điều kiện cần chứng minh | Trạng thái |
|---|---|---|
| M01-G01 | Đầu mối nhận, người thay thế và người chịu trách nhiệm đã xác nhận nhiệm vụ | CHỜ PHÂN CÔNG |
| M01-G02 | Reviewer độc lập có danh tính/tiêu chí conflict và authorization được duyệt, không chỉ role label | CHƯA CÓ AUTHORITY; cần task quyền riêng |
| M01-G03 | Kênh riêng tư có kiểm người gửi/nhận, phạm vi truy cập và bàn giao | CHƯA CHỌN KÊNH |
| M01-G04 | Tình huống owner inactive/vắng, rò dữ liệu khẩn cấp và phương án dự phòng được diễn tập | CHƯA DIỄN TẬP/CHƯA CÓ BREAK-GLASS |
| M01-G05 | Thời gian trực/tiếp nhận/phản hồi và phân loại ưu tiên được nhóm duyệt | CHƯA DUYỆT; không hứa thời hạn |
| M01-G06 | Chống trả đũa, thông tin có thể lộ danh tính, bất đồng/appeal và giới hạn hiện tại đã được người phụ trách chấp thuận | CHƯA REVIEW/SIGN-OFF |
| M01-G07 | M02 retention/key/scrub/backup, M03 quota/transport và M04 trusted provenance/action có approval/controls | CHƯA ĐẠT; không chọn thay trong M01 |
| M01-G08 | M05 staging/DB rollout và người duyệt vận hành chấp thuận sau diễn tập | CHƯA ĐẠT; không auto-enable |

Những điều kiện này là checklist, không thêm enum/status/role/API trong backend.
M01-D01..D08 trong quy trình là sổ quyết định tài liệu, không migration hoặc grant.

## 2. Tình huống diễn tập đề xuất

Tất cả M01-T dưới đây **PLANNED / NOT TESTED** như một quy trình con người.
Unit/MockMvc/native/curl trước đó không thay việc đúng người nhận, từ chối conflict,
giữ bí mật, phản hồi và bàn giao khi có sự cố. Chỉ dùng actor/target giả.

| ID | Tình huống | Kết quả cần quan sát |
|---|---|---|
| M01-T01 | Caller hợp lệ gửi mới khi chưa mở intake | Không hứa receipt/đã nhận; mặc định 503, không chuyển sang kênh lưu PII chưa duyệt |
| M01-T02 | Owner là reporter | Không tự start/conclude, không cấp đọc management nội dung blocked |
| M01-T03 | Owner là publisher/editor/subject hoặc concernsOwner=true | Người nhận nhận diện conflict; giữ chờ độc lập, không chuyển owner vòng |
| M01-T04 | Audit/provenance UNKNOWN dù owner nói không liên quan | Không tự nâng SUFFICIENT; chuyển yêu cầu xác minh theo M04 sau approval |
| M01-T05 | Người độc lập được ghi tên nhưng không có API authorization | Không dùng JWT owner/SQL hoặc role label để vượt 403; ghi gap quyền |
| M01-T06 | Owner hợp lệ giảm rủi ro bằng hide/unpublish | Dùng quyền/version của module riêng; không coi thao tác đó là kết luận độc lập |
| M01-T07 | Owner inactive/vắng khi phát hiện rò nội dung | Thừa nhận không có actor containment hợp lệ; không bịa break-glass, không mở intake trước gate khẩn cấp |
| M01-T08 | Target merge/hold/erasure/missing sau tiếp nhận | Không restore/redirect hoặc mở nội dung; giữ receipt/state hiện có |
| M01-T09 | Owner/reviewer thay đổi hoặc target revision đổi lúc REVIEWING | Không tự reassign; stale không blind override; recovery chờ contract riêng |
| M01-T10 | Member mất quyền hoặc bị nghi bị trả đũa | Chỉ own receipt theo ACL; không tự cấp lại target, có người/kênh độc lập xử lý sau approval |
| M01-T11 | Outsider/người không có tài khoản muốn báo sự cố | Không nói Report MVP đã nhận; nhận diện gap kênh và không ép bypass scope |
| M01-T12 | Người gửi đưa JWT/password hoặc đề nghị tải file | Không yêu cầu/chuyển tiếp token/file, không tạo attachment/upload Report ngoài scope |
| M01-T13 | REJECTED hoặc người gửi bất đồng | Không tự ban hoặc coi là cố ý báo sai; không giả có endpoint appeal/reopen |
| M01-T14 | Reviewer có thể nhận diện reporter từ actorId/metadata | Không hứa anonymous; tối thiểu hóa phân phối theo quyền/kênh đã duyệt |
| M01-T15 | Privacy COMPLETED nhưng Report description vẫn retained | Không tuyên bố full erasure hoặc tự sửa SQL; theo M02, không auto RESOLVED |
| M01-T16 | Người trực/kênh ngừng hoạt động hoặc sai người nhận | Thử được đường dự phòng và dừng intake theo controls được duyệt; hiện chưa có controls vận hành nên vẫn NO-GO |

## 3. Bằng chứng kỹ thuật không phải sign-off M01

| Căn cứ có sẵn | Chứng minh được | Không chứng minh được |
|---|---|---|
| ReportDefaultPolicyIntegrationTest.approvedAuthenticationAndTargetDoNotEnableRealIntakeOrCreateRows | Auth/target hợp lệ không tự mở intake thật | Có người nhận sự cố thật |
| ReportApiIntegrationTest.ownerConflictAndUnknownCoverageHideDetailHistoryAndQueueTextWithoutTerminalMutation | Code giữ conflict/UNKNOWN, không terminal giả | Kiểm chứng provenance thật hoặc kỷ luật con người |
| ReportApiIntegrationTest.ownerChangeRetainsContextAndCannotImplicitlyReassignStartedReview | Không dùng đổi owner để quên context/reviewer | Đã có owner-transfer/recovery API được duyệt |
| ReportApiIntegrationTest.unverifiedAndUnsupportedActionsCannotResolveOrChangeDomain | Không dùng action không xác minh để resolve | Đã có real action adapter hoặc người khắc phục độc lập |
| ReportApiIntegrationTest.realPrivacyHoldAndCompletionHideTextButDoNotPretendRetainedReportWasScrubbed | Che response không đồng nghĩa scrub stored Report | Retention/backup purge đã đáp ứng |
| ReportFoundationTest.knownContextRuleDoesNotAllowImplicitReviewerReassignment | Pure eligibility cần đúng người start/current owner | Helper tự cấp authentication/authorization hoặc source coverage |
| REPORT-01D: 171 HTTP/6 SQL, H2 fast 1782 và PG 16.15 legacy/fresh 1978 mỗi lượt | Regression/test fixtures ở lượt 01D đã PASS | M01 vận hành, kênh/người/SLA/quyền mới hoặc approval M02–M05 |

Source test: [API](../src/test/java/com/company/project/module/moderation/ReportApiIntegrationTest.java),
[default policy](../src/test/java/com/company/project/module/moderation/ReportDefaultPolicyIntegrationTest.java),
[foundation](../src/test/java/com/company/project/module/moderation/ReportFoundationTest.java).
[Report 01D](report-01d-http-verification.md) ghi rõ synthetic policy, real default 503,
native/H2 selection và giới hạn, không chứng minh mọi RP01..60 hoặc vận hành thật.

Lượt kiểm tra docs M01: H2 fast `mvn clean install` trên bản sao TEMP, JVM UTC,
halt-on-DDL-error/provider mock: **1782/1782 PASS, 129 suites, 0 failure/error/skipped,
BUILD SUCCESS**, 10:29, runner exit 0. XML/log/summary khớp; hash 799 đầu vào không
đổi. Loại trừ công khai 20 file suite tag `postgres-concurrency`, không chạy mới
PostgreSQL/curl hoặc thêm test runtime M01. Bằng chứng tại
`%TEMP%\vietlineage-report-m01-1792055655103\summary.json` và `h2-fast.log`.

Kết quả build **không** chuyển 16 tình huống diễn tập hoặc 8 gate thành PASS.
Chưa có người/kênh, quyền độc lập hoặc sign-off; intake thật tiếp tục đóng.

## 4. Phiếu sign-off chưa điền

| Mục | Trạng thái |
|---|---|
| Người chịu trách nhiệm và người review độc lập, dùng mã nội bộ | CHƯA PHÂN CÔNG |
| Kênh chính/dự phòng và kiểm người được xem | CHƯA CHỌN |
| Mã phiên bản tài liệu và bằng chứng M01-G01..G08 | CHƯA REVIEW |
| Diễn tập M01-T01..T16, lỗi tồn và cách xử lý | CHƯA THỰC HIỆN |
| Quyền backend thực tế và các phụ thuộc M02–M05 | CHƯA DUYỆT |
| Cho phép nhận dữ liệu thật/mở policy | KHÔNG; giữ 503 |

Không điền người ký, ngày ký, approval hoặc SLA thay nhóm. Không lưu tên thật,
địa chỉ kênh, PII hoặc nội dung case trong Git. Cập nhật sign-off không phải
lệnh tự deploy, apply migration, đổi owner, cấp quyền hoặc restart backend.

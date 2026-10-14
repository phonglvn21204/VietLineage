# DONATION-01A - Báo cáo contract và baseline

Ngày: 11/10/2026. Source Java/SQL đối chiếu: `dc59abeea929bc4a958d7f6337552a738d505c6c`, branch `feat/clan-member-onboarding`.

## Phạm vi đã thực hiện

- Đọc memory/AGENTS/style và source Donation, Clan authorization, Event deletion/reference, private StorageService, Event notification inbox, genealogy proposal/review và schema policy hiện tại.
- Tạo [nghiệp vụ/API contract](donation-01a-business-api-contract.md) và [72 acceptance cases](donation-01a-acceptance-tests.md). Tất cả case là PLANNED, không phải Donation API/tests đã implement.
- Ghi rõ dòng tiền đi trực tiếp vào tài khoản nhận chỉ định, actor/trách nhiệm, manual confirmation, private evidence và không tự bank transfer/refund.
- Ghi nhận quyết định người dùng qua câu trả lời trực tiếp: partial/full refund với lịch sử từng transfer; cancel dừng nhận mới và đề nghị hoàn, change-purpose cần donor consent; owner self-review được nhưng không là xác minh độc lập.
- Tách request/refund reservation/completed transfer, declared/confirmed/refunded amounts, tổng gross/net và allocation; không gọi summary là số dư ngân hàng.
- Đối chiếu quyền gia phả thật: member ACTIVE proposal, owner review; Report độc lập/CREATE_MEMBER và Donation notification inbox chưa có, không suy từ entity hoặc Event inbox.

01A không triển khai Java/DTO/API/model/constraint mới. Không sửa ERD/V1/config/history/scripts bảo trì hoặc DB, không seed, không restart/kill IntelliJ, không gọi provider thật, không commit/push. `research/` giữ untracked.

## Kiểm tra tài liệu

72 ID duy nhất, 72 hàng PLANNED, 6 link local tồn tại, fence cân bằng, không conflict marker, trailing whitespace hoặc UTF-8 BOM. Whitelist chỉ ba docs/memory/research untracked, 0 staged/0 research tracked, scan secret patterns 0. Không coi các kiểm tra tài liệu là test nghiệp vụ Donation.

## Baseline regression

Baseline H2 fast chạy `mvn clean install` UTC, halt-on-DDL-error, cache context 8, scheduler off, groups rỗng, excludedGroups=postgres-concurrency, skipTests/maven.test.skip=false. Source lấy bằng git archive HEAD ở checkout TEMP riêng, không có .env/research/.git hoặc target IntelliJ; provider env được bỏ khỏi process, JWT/pepper test chỉ giữ RAM. H2 in-memory riêng, Flyway false/Hibernate update chỉ trong process test. Hai tài liệu contract/acceptance bản đầu được copy/hash đối chiếu; sửa tiếp chỉ ở tài liệu. Đối chiếu đủ 520 tracked source/resources/POM files: 412 byte hashes khớp, 108 chỉ khác CRLF/LF của working copy và archive; nội dung UTF-8 sau duy nhất normalization CRLF khớp toàn bộ. Không rewrite line endings/source để làm hash khớp; git không có thay đổi Java/resources/POM.

Kết quả thực: **1114/1114 PASS**, **91 suites**, 0 failures/errors/skipped, Maven exit **0**, **BUILD SUCCESS**, **03:03 min**, **0 DDL error markers**. Count XML đầy đủ khớp summary Maven; không dựa vào expected count hoặc XML partial.

Evidence: `%TEMP%\vietlineage-donation01a-4071f05b77` (source archive/checkout, h2-fast.log, Surefire XML). Command đã kết thúc; không còn Maven session của lượt này.

H2 fast loại công khai tag postgres-concurrency; không phải full unfiltered H2 hoặc nghiệm thu PostgreSQL locking/FK/refund races. Mọi regression đều thuộc feature hiện có, không có Donation tests mới trong 01A.

## Handoff Git

Chỉ ba file tài liệu Donation mới và memory được cập nhật; Java/test/resources/POM/ERD/config/migration không đổi. HEAD giữ `dc59abeea929bc4a958d7f6337552a738d505c6c`; không stage/commit/push. `research/` untracked, không có file research tracked/staged. Chi tiết kết quả/decisions trong memory là trạng thái 01A, không ghi 01B-D đã implement.

## Chưa kiểm và việc tiếp theo

- Donation model/schema/API/storage/review/refund/consent/concurrency: **NOT IMPLEMENTED / NOT TESTED**.
- PostgreSQL Donation SQL/locking/full regression và curl Donation standalone: **NOT TESTED trong 01A**; không dùng kết quả PG/Event lịch sử thay thế.
- Real banking, transfer/return, S3/R2 staging, scheduler production, FE, retention/legal acceptance: **NOT TESTED**; không chuyển tiền thật để verify contract.
- Trước 01B: review physical model/transaction identity/lock writers và kế hoạch migration. V1 đã baseline bất biến; cần đường migration được duyệt trên bản restore, không tự cộng V2/V3/repair/update hoặc dùng script legacy.
- Trước mở Donation writes: bổ sung Clan onboarding HTTP standalone permissions gap, giữ kết quả Event/media riêng. Sau đó 01C fund/campaign -> 01D receipt/review/refund/issue/consent -> 01E integration/race -> 01F PG16/curl.
- Production còn cần owner công bố quy chế/tài khoản/đầu mối xử lý, SLA phản hồi và retention có người phụ trách; không ghi các policy vận hành chưa nghiệm thu như đã verify.

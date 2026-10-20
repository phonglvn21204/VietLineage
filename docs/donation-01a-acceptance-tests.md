# DONATION-01A - Ma trận nghiệm thu đóng góp

Ngày: 11/10/2026. Contract: [nghiệp vụ/API](donation-01a-business-api-contract.md).

**Tất cả case bên dưới là PLANNED, chưa phải test Donation đã chạy/PASS.** Một case có thể cần nhiều parameter variants. Không cộng test baseline/Event/Media hoặc số hàng specification thành test Donation thành công.

Tổng: **72 case specification**, ID duy nhất; đây không phải số automated tests hoặc số PASS.

## Fixture và assertion chung

- Hai clan giả; owner ACTIVE, donor/member ACTIVE, receiver không phải owner, outsider, null-owner clan và membership PENDING/BANNED/REMOVED/INACTIVE. Owner có và không có membership ACTIVE.
- Fund account A/A-new-version/B/new-account, cùng account identity được cấu hình lại; campaign DRAFT/OPEN/CLOSED/CANCELLED, có/không Event PUBLISHED/DRAFT/CANCELLED/hold, different-clan và restricted reference.
- Amount/reference/bank account/PII hoàn toàn giả; receipt JPEG/PNG/WebP private, legacy public asset và upload purpose khác. Không dùng tiền, giao dịch, hồ sơ hoặc credential thật.
- HTTP đo actual status và ApiResponse.status; body allowlist, no-store, không marker PII/SQL/URL/token. Assert DB records/version/audit/balance sau commit/rollback; list/count/sum cùng ACL.
- Race có transaction/physical connection độc lập, latch/barrier/query lock với timeout; không sleep hoặc transaction bao cả test. PostgreSQL 16 nghiệm thu, H2 subset không chứng minh FK/race.
- Provider mock cho regression; private MinIO local live là gate opt-in riêng, không chứng minh S3/R2 production. Không gửi SMS/mail/thực hiện chuyển khoản hoặc hoàn tiền thật.
- Mỗi hàng có trạng thái riêng và evidence tương lai; giữ PLANNED đến khi test cụ thể/environment/assertion đã chạy, không bulk-mark từ một full build xanh.

## Quyền và dữ liệu

| ID | Task | Tình huống | Expected | Trạng thái |
|---|---|---|---|---|
| DN-A01 | 01C-F | Không JWT/sai/hết hạn/User INACTIVE | 401, không đọc/ghi finance/proof | PLANNED |
| DN-A02 | 01C-F | Owner ACTIVE, membership ACTIVE hoặc không có | Quản lý theo owner_id và scope, không cần role label | PLANNED |
| DN-A03 | 01C-F | Member ACTIVE cấu hình/quản lý/review/ledger cả clan | 403 trước lookup nhạy cảm; không mutation | PLANNED |
| DN-A04 | 01C-F | Receiver/treasurer text/LEADER/CO_LEADER/organizer không owner | Không có quyền review/gia phả/đổi tài khoản | PLANNED |
| DN-A05 | 01C-F | Clan null-owner/missing hoặc ID cross-clan | Fail closed 403 write/404 hidden read, không PII/count | PLANNED |
| DN-A06 | 01D-F | Giả donor/status/reviewer/confirmedAmount/account snapshot | 400, actor/status/đích luôn server-set | PLANNED |
| DN-A07 | 01D-F | Member đọc Donation/proof/message/bank ref người khác | 404, chỉ summary aggregate được phép | PLANNED |
| DN-A08 | 01D-F | Donor bị gỡ/BANNED membership nhưng User ACTIVE | Own history/issue/refund được; tạo mới/hướng dẫn mới/gia phả bị chặn | PLANNED |
| DN-A09 | 01D-F | Owner tự đóng góp rồi review/hoàn | selfReviewed server=true; không label verified independently, retry không mất cờ | PLANNED |
| DN-A10 | 01D-F | PII hidden xen paging/filter/sum/no-store | Content/count/aggregate cùng ACL, không lộ donor hoặc Event kín | PLANNED |

## Tài khoản và chiến dịch

| ID | Task | Tình huống | Expected | Trạng thái |
|---|---|---|---|---|
| DN-C01 | 01B/C/F | Tạo/cập nhật tài khoản hợp lệ, có leading zero | Version/audit đúng, không mất leading zero, operator-declared không bank-verified | PLANNED |
| DN-C02 | 01C/F | Đổi bank/account sau đã tạo Donation | Khoản cũ giữ snapshot; hướng dẫn mới không retarget cũ | PLANNED |
| DN-C03 | 01C-F | Disable tài khoản, role/header cố đổi đích | Chặn nhận mới, giữ ledger; không cấp quyền từ header/role | PLANNED |
| DN-C04 | 01C-F | DRAFT thiếu mục đích/quy chế/tài khoản enabled mà OPEN | 400/409 theo contract, không publish một phần | PLANNED |
| DN-C05 | 01C-F | OPEN/CLOSE/CANCEL với current/stale version | Transition hợp lệ; stale 409, không reopen hoặc hard-delete ledger | PLANNED |
| DN-C06 | 01C-F | Đổi mục đích/account/currency/Event sau OPEN | Reject, không bypass donor consent bằng PATCH text | PLANNED |
| DN-C07 | 01C-F | Nhận tại opensAt/closesAt và target đã đạt | Half-open boundary; target không tự cap/đóng; exact amount | PLANNED |
| DN-C08 | 01C-F | Event cùng clan PUBLISHED so với DRAFT/CANCELLED/hidden/cross-clan | Chỉ reference hợp lệ mở/nhận; không leak title/member/location | PLANNED |
| DN-C09 | 01D-F | CLOSE/CANCEL rồi bank receipt thực tế của claim cũ tới | Không tạo mới; vẫn xử lý tiền theo snapshot gốc/cancellation disposition | PLANNED |
| DN-C10 | 01D-F | Summary nhiều trạng thái/hoàn/đổi mục đích | Gross giữ receipt cả REFUNDED, reserved chưa giảm net, allocation in/out riêng; không phải bank balance/double count | PLANNED |

## Khoản đóng góp và đối soát

| ID | Task | Tình huống | Expected | Trạng thái |
|---|---|---|---|---|
| DN-D01 | 01B/D/F | VND integer bounds, string/fraction/exponent/âm/0/currency khác | Valid exact, invalid 400; không rounding/truncate hoặc insert | PLANNED |
| DN-D02 | 01D-F | Tạo khoản, lấy hướng dẫn, upload ảnh | PENDING; không bank call/SUCCESS/gross tăng | PLANNED |
| DN-D03 | 01D-F | Review đủ căn cứ thực nhận/current version | Atomic confirmation/audit/version/idempotency, amount thực nhận riêng | PLANNED |
| DN-D04 | 01D-F | Chỉ ảnh hoặc thiếu tham chiếu đủ phân biệt | Giữ pending/issue, không reference giả hoặc claim bank-verified | PLANNED |
| DN-D05 | 01D-F | Sai nội dung chuyển nhưng đối soát đúng | Không từ chối chỉ vì missing campaign code; giữ căn cứ mục đích | PLANNED |
| DN-D06 | 01D-F | Thiếu/thừa tiền chưa có/đã có consent xử lý | Chưa consent không silently confirm amount sai; amount khai báo bất biến | PLANNED |
| DN-D07 | 01D-F | REJECT_CLAIM có/thiếu reason, donor báo tiền đã trừ | Reason required; FAILED không bank rollback/hoàn, giữ proof/issue | PLANNED |
| DN-D08 | 01D-F | Cùng bank transaction nộp khác donor/campaign/account version | Một receipt financial record; đúng unique 409, không gross kép | PLANNED |
| DN-D09 | 01D-F | Hai bank transaction thật, cùng donor/amount/ảnh | Hai record riêng nếu đủ căn cứ; không gộp theo screenshot | PLANNED |
| DN-D10 | 01D-F | Idempotency cùng request/khác request/quyền đổi | Same retry không duplicate; khác body 409; không replay stale PII | PLANNED |
| DN-D11 | 01D-F | Điều chỉnh confirmation đã nhận | Record nối tiếp có căn cứ/reason, không overwrite hoặc tạo tiền nhận lần hai | PLANNED |
| DN-D12 | 01B/D/F | Legacy SUCCESS/REFUNDED thiếu record đối soát | Không tự coi verified/backfill bank/consent; inventory giữ giá trị gốc | PLANNED |

## Hoàn tiền, hủy và phản ánh

| ID | Task | Tình huống | Expected | Trạng thái |
|---|---|---|---|---|
| DN-R01 | 01D-F | Gửi request hoàn đủ/một phần trước approve | Request recorded, refunded/net không đổi, không bank call | PLANNED |
| DN-R02 | 01D-F | Approve trong available amount/thiếu quyền/stale | Reservation atomic; forbidden/stale không đổi balance | PLANNED |
| DN-R03 | 01D-F | Nhiều request pending, approve vượt remaining | 409 REFUND_LIMIT; không over-reserve | PLANNED |
| DN-R04 | 01D-F | Withdraw REQUESTED so với APPROVED/completed | Chỉ REQUESTED được; không tự hủy tiền có thể đã chuyển | PLANNED |
| DN-R05 | 01D-F | Một request được hoàn nhiều bank transfers | Lịch sử từng phần; PARTIAL tới FULL, chỉ completed transfers giảm net | PLANNED |
| DN-R06 | 01D-F | Partial refund với DonationStatus hiện có | status SUCCESS/refundState PARTIAL; full REFUNDED, không nói toàn bộ đã hoàn sớm | PLANNED |
| DN-R07 | 01D-F | Lặp bank refund reference/cùng idempotency | Một completed transfer, không giảm net lần hai | PLANNED |
| DN-R08 | 01D-F | Return account lạ/bank transfer thực tế vượt approval | Manual issue/căn cứ; không false success hoặc xóa chứng cứ | PLANNED |
| DN-R09 | 01D-F | Campaign cancel khi pending, confirmed, partial refund | Dừng nhận mới; chỉ số đã nhận còn lại REFUND_DUE, không transfer giả | PLANNED |
| DN-R10 | 01D-F | Donor im lặng/READ notification/owner đổi title | Không CHANGE_PURPOSE consent, không reallocate tiền | PLANNED |
| DN-R11 | 01D-F | Consent cụ thể nguồn/đích cùng clan, version/amount đúng | Allocation một lần, không bank move/gross tăng, giữ provenance | PLANNED |
| DN-R12 | 01D-F | Consent cross-clan/khác account identity/đích hidden hoặc đóng/stale/amount refunded hoặc reserved | 400/404/409 theo lỗi, không reallocate hoặc phục hồi tiền đã hoàn | PLANNED |
| DN-R13 | 01D-F | Wrong receiver/non-receipt/confirmed mistake issue | Private issue + actor/reason, resolution không tự sửa tiền/chứng minh hoàn | PLANNED |
| DN-R14 | 01D-F | Correction giảm received dưới refunded + reserved | Conflict/manual review, giữ ledger/căn cứ, không bank rollback giả | PLANNED |

## Storage, privacy và notification

| ID | Task | Tình huống | Expected | Trạng thái |
|---|---|---|---|---|
| DN-S01 | 01D-F | Private config thiếu/unconfirmed/public fallback | 503, không cấp public URL hoặc dùng Event/public uploader | PLANNED |
| DN-S02 | 01D-F | MIME/size boundary/legacy public key/purpose sai | Valid private image, invalid 400/404; không adopt URL/key/asset client | PLANNED |
| DN-S03 | 01D-F | Reservation/claim commit trước storage và ngoài TX | Independent DB observe committed state, provider entry không TX | PLANNED |
| DN-S04 | 01D-F | ETag/size/MIME thay, storage failure/stale claim | Không seal/finalize sai, rollback DB không restore claim mới | PLANNED |
| DN-S05 | 01D-F | Overwrite pending sau finalize hoặc đổi chứng từ | Sealed immutable/provenance; append new evidence, không overwrite lịch sử | PLANNED |
| DN-S06 | 01D-F | Owner thay donor receipt/member khác tải/actor giả | Reject; owner evidence namespace riêng; no-store/no PII | PLANNED |
| DN-S07 | 01D-F | Quyền đổi sau ký và hết GET TTL | Recheck ACL; URL cũ chỉ còn TTL, không hứa revoke tức thì | PLANNED |
| DN-S08 | 01D-F | Event hold/merge/erasure khi Donation đã có tiền | Chặn nhận mới; own finance tối thiểu, không Event/member PII hoặc ledger cascade | PLANNED |
| DN-S09 | follow-up | Notification outage/retry/IN_APP Event-only inbox | Finance giữ commit, không duplicate receipt/refund; không giả Donation có trong Event inbox | PLANNED |

## Concurrency và constraint DB

| ID | Task | Tình huống | Expected | Trạng thái |
|---|---|---|---|---|
| DN-X01 | 01E/F | Hai creates cùng principal/key hoặc cùng bank receipt reference | Một logical record, loser đúng retry/409; không 500 bất ngờ | PLANNED |
| DN-X02 | 01E/F | Hai CONFIRM hoặc CONFIRM/REJECT cùng version | Một mutation thắng, loser 409, không double count/lost update | PLANNED |
| DN-X03 | 01E/F | Hai partial approvals tổng vượt remaining | Không over-reserve; state DB sau commit đúng | PLANNED |
| DN-X04 | 01E/F | Hai refund transfer/transfer vs correction | Một reference một lần, không refunded > received hoặc lost amount | PLANNED |
| DN-X05 | 01E/F | Refund approval vs disposition consent/release reservation | Không cùng allocation/refund một amount, theo thứ tự commit hợp lệ | PLANNED |
| DN-X06 | 01E/F | Create/hướng dẫn vs CLOSE/CANCEL/disable/account version | Chạy cả hai thứ tự, không stale target hoặc nhận mới sau cutoff | PLANNED |
| DN-X07 | 01E/F | Create/proof vs Event hold/cancel/merge/privacy | Fresh checks/lock order; không stale reference hoặc bypass hold | PLANNED |
| DN-X08 | 01E/F | Membership removed vs create/refund/own-history | Quyền mới đúng; giữ quyền tài chính riêng nhưng không tạo khoản mới | PLANNED |
| DN-X09 | 01B/E/F | SQL bypass precheck: positive integer/unique/scope FK/refund balance | Named constraint/SQLSTATE thật, loser rollback; không dựa Java validation | PLANNED |
| DN-X10 | 01E/F | Delete Event/Clan/User/campaign vs insert finance dependency | Không orphan/cascade mất tiền/proof/audit; unknown DB error không giả 409 | PLANNED |

## Gia phả và release gate

| ID | Task | Tình huống | Expected | Trạng thái |
|---|---|---|---|---|
| DN-G01 | 01E/F | Donor nhiều tiền/receiver/treasurer muốn direct edit hoặc review gia phả | Không được thêm quyền; non-donor ACTIVE vẫn gửi proposal như cũ | PLANNED |
| DN-G02 | 01E/F | Member proposal PATCH_MEMBER/CREATE_RELATIONSHIP/PATCH_RELATIONSHIP | Giữ pending/review owner-only/version/cycle/rollback theo service thật | PLANNED |
| DN-G03 | follow-up | Báo sai chưa biết cách sửa/CREATE_MEMBER/member upload nguồn | Ghi NOT IMPLEMENTED, không suy từ Report entity hoặc Donation proof | PLANNED |
| DN-G04 | 01E/F | AUTH/security, Clan, Event/Location, merge/privacy, storage regression | Existing assertions giữ nguyên; không sửa feature unrelated cho xanh | PLANNED |
| DN-G05 | 01F | PG16 fresh schema + reviewed upgrade bản restore | Hibernate/Flyway validate, metadata/SQL checks và bảo toàn dữ liệu, không V1 repair | PLANNED |
| DN-G06 | 01F | Curl register/verify-email/login rồi Donation/proof/refund/ACL | Actual status + JSON + DB, tokens RAM, no real provider/bank calls | PLANNED |
| DN-G07 | 01F | Full Maven H2 fast/PG16, doc/spec và git handoff | Report counts thực riêng, excluded tagged công khai, research untracked/no commit/push | PLANNED |

## Điều kiện không được báo PASS

- Source model/entity tồn tại không chứng minh API, bank receipt, hoàn tiền hoặc notification đã hoạt động.
- Căn cứ owner/mock bank reference không chứng minh ngân hàng thật; curl trên backend test không chứng minh IntelliJ/production.
- H2 concurrency không thay PostgreSQL. Full build baseline không chạy Donation tests vì feature chưa implement.
- MinIO private local không nghiệm thu S3/R2 staging, scan/EXIF, retention/purge hoặc pháp lý/tài khoản nhận.
- Schema V1 đã baseline bất biến; không tự áp SQL/seed lên DB giữ dữ liệu để tạo kết quả xanh.

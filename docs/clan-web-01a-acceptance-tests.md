# CLAN-WEB-01A - Ma trận nghiệm thu đề xuất

Ngày: 12/10/2026. Contract: [nghiệp vụ và API](clan-web-01a-business-api-contract.md). Evidence: [báo cáo 01A](clan-web-01a-implementation-report.md).

**Ma trận 60 case dưới đây giữ trạng thái PLANNED lịch sử ở thời điểm 01A**, không phải registry kết quả hiện tại. Các phần đã triển khai/kiểm chứng ở 01B–01E được ghi riêng trong [báo cáo 01E](clan-web-01e-verification-report.md), kèm giới hạn phạm vi. Không đổi hàng loạt cả 60 hàng thành PASS từ tổng JUnit hoặc số request curl. Fixture chỉ dùng người/clan/bài giả; không nhập thông tin người thật hoặc dùng tài khoản thật.

## Ma trận

| ID | Tình huống | Expected theo contract | Trạng thái |
|---|---|---|---|
| CW-01 | Owner ACTIVE tạo website cho clan có trusted owner | 201; PRIVATE/unpublished/DEFAULT; author và scope server-set | PLANNED |
| CW-02 | User khác hoặc membership mang LEADER/CO_LEADER tự quản trị | 403; không mutation hoặc trả private fields | PLANNED |
| CW-03 | Null-owner hoặc caller INACTIVE, thiếu JWT/sai JWT | Management null-owner403; auth invalid401; reader null-owner404 | PLANNED |
| CW-04 | Tạo website thứ hai cùng clan, bypass Java precheck | Named DB unique chặn; API409; website cũ nguyên | PLANNED |
| CW-05 | Hai clan dùng cùng slug; slug uppercase/path/reserved/ngoài giới hạn | Duplicate named409; invalid400; không echo slug private | PLANNED |
| CW-06 | PATCH thiếu/sai version, unknown/duplicate field hoặc body không object | 400 atomic; metadata/version không đổi | PLANNED |
| CW-07 | PATCH omission/null/no-op và attempt đổi slug/owner/status/properties | Omission giữ; required null/no-op/forged field400; không write một phần | PLANNED |
| CW-08 | PATCH website đang published | 409; unpublish rồi PATCH mới được | PLANNED |
| CW-09 | Publish thiếu dữ liệu/attestation hoặc command sai state | Invalid400 hoặc state409; không mở reader | PLANNED |
| CW-10 | Unpublish website có nhiều bài/mã | Reader/list/count404 sau commit; bài/lịch sử giữ; grant cũ vô hiệu | PLANNED |
| CW-11 | Tạo bài với authorId/websiteId/clanId do client gán | 400; author hợp lệ chỉ lấy từ principal | PLANNED |
| CW-12 | Tạo bài hợp lệ, website unpublished | 201 DRAFT; guest/member không thấy | PLANNED |
| CW-13 | Post id thuộc website/clan khác trên management path | 404 sau owner scope; không nội dung hoặc mutation | PLANNED |
| CW-14 | Hai bài cùng slug trong website, kể cả bài DELETED | Named unique409; không reclaim slug | PLANNED |
| CW-15 | Hai website có post slug giống nhau | Cho phép nếu mỗi website unique riêng; không cross-scope detail | PLANNED |
| CW-16 | PATCH bài DRAFT/HIDDEN hợp lệ hoặc field/null/length sai | Đúng -> DRAFT/version+1; sai400 atomic | PLANNED |
| CW-17 | PATCH bài PUBLISHED | 409; hide trước sửa; không live-edit | PLANNED |
| CW-18 | Publish bài khi site unpublished, rồi publish site | Bài được chuẩn bị; chỉ đọc sau site published và approval đúng audience | PLANNED |
| CW-19 | Hide bài đang PUBLISHED | 200 HIDDEN; detail/list/count không còn bài | PLANNED |
| CW-20 | DELETE DRAFT/HIDDEN và DELETE PUBLISHED/DELETED | Draft/hidden204 soft-delete; published409; deleted404; không cascade | PLANNED |
| CW-21 | Owner/ACTIVE member đọc website PRIVATE đã publish | 200 minimal content, không author/user/member/account/raw metadata | PLANNED |
| CW-22 | Membership PENDING/INACTIVE/REMOVED/BANNED hoặc sai clan đọc R routes | 404; không count/title/excerpt private | PLANNED |
| CW-23 | Guest đọc PUBLIC site và bài PUBLISHED | 200 đúng projection; DRAFT/HIDDEN/DELETED404 | PLANNED |
| CW-24 | Guest đọc PRIVATE/unpublished/legacy-null publication | 404 uniform, không existence oracle theo content/count | PLANNED |
| CW-25 | Guest thiếu grant ở PROTECTED hoặc gửi sai Authorization | Thiếu grant404; JWT sai401, không anonymous fallback | PLANNED |
| CW-26 | page/size/query/status/sort sai hoặc gửi body cho GET | 400; không arbitrary query hoặc mất ACL | PLANNED |
| CW-27 | Nhiều bài cùng publishedAt và paging dataset tĩnh | publishedAt DESC,id DESC; không thiếu/lặp; total cùng predicate | PLANNED |
| CW-28 | Bài hidden/deleted/private-scope nằm xen giữa trang | Filter trước page/count; không lộ qua last/totalPages | PLANNED |
| CW-29 | Đổi PRIVATE/PUBLIC/PROTECTED khi website unpublished | Hide bài PUBLISHED, version tăng, invalidate approvals/grants atomic | PLANNED |
| CW-30 | Publish website audience mới khi bài chưa re-review | Không tự đưa bài cũ ra public; chỉ bài đã publish lại đúng epoch được đọc | PLANNED |
| CW-31 | Owner đổi/null/INACTIVE sau công bố | Reader/guest fail-closed; owner hợp lệ review/publish lại, không tự inherit approval | PLANNED |
| CW-32 | Nội dung JSON chứa markup hoặc URL legacy/private marker | Plain text được escape bởi client; không server render/fetch/emit cover key/URL; không tuyên bố tự lọc mọi PII | PLANNED |
| CW-33 | Owner tạo mã cho site PROTECTED/published | 201 random code một lần; DB digest; metadata GET/list không plaintext/hash | PLANNED |
| CW-34 | Non-owner tạo/revoke mã hoặc client chọn code/scope/note | 403 hoặc invalid400; không cấp authority | PLANNED |
| CW-35 | Create code site PRIVATE/PUBLIC/unpublished; expiry/maxUses sai | State409 hoặc invalid400; không tự publish/chuyển audience | PLANNED |
| CW-36 | Đổi mã hợp lệ lấy grant | 200 opaque token; scope/epoch/expiry đúng; usedCount+1 sau commit | PLANNED |
| CW-37 | Sai mã/expired/revoked/hết lượt/legacy/sai website | Generic404 như nhau; không tăng counter hoặc log secret | PLANNED |
| CW-38 | Grant dùng ở website khác hoặc management/gia phả/Event/Donation | Guest sai scope404; management thiếu JWT401; không nâng quyền | PLANNED |
| CW-39 | GET nhiều lần với cùng grant hợp lệ | Không tiêu thêm lượt; mỗi GET vẫn check live publication/code/epoch/expiry | PLANNED |
| CW-40 | Biên expiry code/grant với Clock UTC và UTC+7 | now>=expiresAt bị chặn; grant không sống lâu hơn code | PLANNED |
| CW-41 | Revoke code rồi dùng grant đã cấp | GET sau revoke commit404; không restore bằng retry/re-publish site | PLANNED |
| CW-42 | Unpublish/đổi audience rồi publish lại và dùng grant cũ | Grant cũ404; cần issuance mới | PLANNED |
| CW-43 | Rate limiter thiếu/outage/quá hạn mức hoặc proxy header giả | Exchange503/429 fail-closed, không public fallback/unbounded store/trust forged IP | PLANNED |
| CW-44 | Code/grant ở query/path/cookie, GET/list code metadata | Không chấp nhận secret ngoài nơi quy định; không token/hash/PII trong response/log | PLANNED |
| CW-45 | Hai PATCH website cùng version trên TX/connection độc lập | Một200/một409; version+1, không lost update | PLANNED |
| CW-46 | Hai PATCH bài hoặc publish/hide/delete cạnh tranh cùng version | Đúng một mutation commit; loser409/404 theo delete state; không unexpected500 | PLANNED |
| CW-47 | Post publish với audience change/unpublish, chạy cả thứ tự commit | Không public bài approval cũ; atomic versions/content/count, không deadlock | PLANNED |
| CW-48 | Hai exchange mã maxUses=1 | Một grant commit; một404; usedCount=1, không overspend | PLANNED |
| CW-49 | Exchange/GET với revoke/unpublish, hai thứ tự tranh chấp | Trước commit có thể hoàn tất; authorization sau commit bị chặn, không stale grant | PLANNED |
| CW-50 | Authority revocation/owner change với write | Quyền kiểm lại sau lock; trạng thái cuối theo commit, former owner không write sau revoke | PLANNED |
| CW-51 | Lỗi audit/constraint ở audience change nhiều bài | Rollback toàn website/post/epoch; không partially published hoặc mất bài | PLANNED |
| CW-52 | Lỗi FK/unique đã biết và unrelated integrity error | Chỉ named SQLSTATE đúng mới409; unrelated sanitized500 + rollback | PLANNED |
| CW-53 | DB bypass precheck: unique/check/invalid scope/version/counter | Native PG16 named constraints chặn; không lấy H2 compatibility làm PG proof | PLANNED |
| CW-54 | JWT chain: guest method/path đúng và route lạ/write cùng prefix | Chỉ exact GET/exchange permit; route lạ không wildcard mở; AUTH-01 giữ nguyên | PLANNED |
| CW-55 | Guest public/grant truy cập private tài nguyên gia phả/media/Event/Donation | Không đọc được; public site không thay ACL ở module khác | PLANNED |
| CW-56 | Request free-text privacy withdrawal | Hide/unpublish theo review; không claim đã purge User/binary/backup/bản sao | PLANNED |
| CW-57 | Headers và error sanitization trên tất cả response kể cả401/404/500 | no-store/no-referrer; code/grant chỉ ở issuance response đã quy định, không log; không JWT/email/phone/raw SQL/content private | PLANNED |
| CW-58 | Regression gia phả/proposal/Event/Location/Donation/storage | Contract và provider gates cũ giữ nguyên, không cascade/bật provider thật | PLANNED |
| CW-59 | Curl standalone PG16 DB mới, login qua register/email mock/HTTP | Status -w + parsed JSON/data assertions; secret RAM; đúng22 route sau implement | PLANNED |
| CW-60 | Legacy/fresh schema, backup/restore synthetic website/post/grant | Preserve old lineage; restored scope/revoke/epoch hợp lệ; không apply DB đang dùng | PLANNED |

## Cách chạy khi có implementation

- Tách model/parser, lifecycle/ACL/paging, sharing/security và native concurrency/schema suites. Các ID là tình huống nghiệp vụ, không ấn định phải có đúng60 JUnit methods.
- Mọi provider ngoài mock; không gửi email/SMS thật hoặc gọi Goong/cloud. Dữ liệu giả đánh dấu private/public rõ để assert không leak cả list/count/error/log.
- Native race dùng PostgreSQL16 test DB mới, transaction/connection vật lý riêng, barrier/latch có timeout, cả hai thứ tự; không sleep hoặc transaction bao toàn test. Kiểm response lẫn trạng thái sau commit.
- H2 fast loại tag postgres-concurrency công khai theo chiến lược hiện có; PG chạy đủ native cases. H2 PASS không chứng minh race PostgreSQL.
- UTC và Asia/Ho_Chi_Minh phải kiểm expiry/publication boundary bằng Clock cố định; không suy ngày từ JVM default.
- Standalone dùng curl.exe -o response-file -w "%{http_code}", JSON UTF-8 không BOM --data-binary; parse/status trước cleanup. Không SQL sửa passwordHash/emailVerified để login. Token/code/grant chỉ RAM/stdin, không in báo cáo.
- Full regression `mvn clean install "-Duser.timezone=UTC"` với halt-on-DDL-error; kiểm XML/log cùng count/zero fail-error-skip, ghi rõ suite selection và provider/native/curl nào NOT TESTED.
- Không stage research/, sửa applied migration, restart IntelliJ hoặc deploy bằng việc chạy acceptance. Chỉ cleanup dữ liệu/process do runner riêng tạo.

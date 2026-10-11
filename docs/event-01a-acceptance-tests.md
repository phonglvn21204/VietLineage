# EVENT-01A - Ma trận nghiệm thu Event MVP

Ngày: 10/10/2026. Contract: [nghiệp vụ/API](event-01a-business-api-contract.md).

**Đây là test specification, chưa phải automated tests hoặc báo cáo PASS.** Tất cả case bên dưới có trạng thái PLANNED. Chỉ thay trạng thái khi có test/result thực tế ở EVENT-01B/C/D/E.

**Bằng chứng implementation:** 01B và API 01C đã có automated tests; [báo cáo 01C](event-01c-implementation-report.md) ghi suite focused H2 **282/282 PASS**, gồm 101 HTTP Event cases qua MockMvc/JWT và ba DB FK cases. Các hàng bên dưới vẫn là specification đa môi trường, không đánh dấu toàn bộ PASS khi 01D/01E/race/PostgreSQL/curl chưa chạy đầy đủ.

**Bằng chứng H2 01D (lịch sử):** [01D](event-01d-implementation-report.md) thêm **64 tests**, gồm **26 case race giữa connection/transaction độc lập**, kiểm các biên range/merge/privacy/Location và FK thật; focused **350/350**, full **1043/1043 PASS**, range **16/16** ở UTC và Asia/Ho_Chi_Minh. Đây không phải kết quả PostgreSQL/curl; các hàng specification vẫn cần nghiệm thu môi trường 01E, không đổi đồng loạt thành PASS.

**Kết quả 01E (lịch sử):** [báo cáo 01E](event-01e-verification-report.md) có PG18.1 focused **350/350**, full **1043/1043**, range Asia **16/16**, concurrency recheck **31/31 PASS** sau scalar lock; curl thật **48/48 PASS / 77 requests** với register/verify/login qua mail mock. Đây là 48 case EV-HTTP riêng, không phải 48 hàng specification bên dưới. **H2 full cuối 1043/1043 PASS** nhưng lượt full trước có 1 FAIL; regression 01E và reproduction JDBC thuần đã phát hiện FK orphan ở concurrent dependency insert/delete trên H2 2.2.224. Thí nghiệm riêng 2.5.252 cũng tái hiện; một lượt xanh không giải quyết rủi ro concurrency này. PG16/PG17/IntelliJ standalone/migration triển khai chưa chạy ở lượt 01E gốc.

**Bằng chứng mới nhất 01E.1 (11/10):** [PG16/test strategy/schema gate](event-01e1-test-strategy-and-schema.md) ghi PostgreSQL **16.15** focused **350/350**, full clean install **1043/1043**, đủ **31 case concurrency** (26 race thật), range Asia **16/16**, upgrade mỗi lượt **1/1** và curl **48/48 PASS / 77 requests**. H2 fast **1012/1012** loại công khai 31 tagged cases, không phải full H2 hoặc sửa lỗi engine. Default Maven vẫn chạy suite đó; PG16 full/concurrency là gate bắt buộc. Không đổi assertion hoặc bulk-mark 48 hàng specification từ kết quả 48 case HTTP khác. PG16 chạy V1 nguyên bản + rehearsal trên DB giả riêng; baseline cold-start không rehearsal/rollout, PG17/IntelliJ/provider thật **NOT TESTED**.

## Fixture và assertion chung

- Hai clan riêng biệt, owner ACTIVE, member ACTIVE, outsider ACTIVE, các membership PENDING/BANNED/REMOVED/INACTIVE, clan null-owner; dữ liệu hoàn toàn giả trong test DB.
- Events DRAFT/PUBLISHED/CANCELLED; reference member/Location cùng clan, khác clan, PRIVATE/RESTRICTED/archived/merged/privacy hold/erased và legacy cross-clan. Không dùng tên/email/phone người thật.
- HTTP integration đi qua JWT filter thật; mock mail/Twilio/Goong/storage. Assert status HTTP và ApiResponse.status, field allowlist và body không chứa marker PII/reference bị cấm. Assert DB state/version sau mutation và lỗi.
- Với list, kiểm cả content, totalElements, totalPages, last; hidden record không ảnh hưởng count hoặc làm page rỗng do lọc sau paging. Không coi thiếu email/phone là đủ nếu còn title/description/ID riêng tư.
- Race dùng các transaction/connection độc lập, barrier có timeout và đối chiếu trạng thái cuối; không @Transactional bọc cả case rồi suy rằng production concurrency đã được kiểm chứng.
- PG chỉ dedicated test database, schema đúng Flyway/validate; H2 không thay cho PostgreSQL locking/constraints. Nếu PG chưa chạy ghi NOT TESTED, không suy từ H2.

## Cases dự kiến

| ID | Task | Tình huống | Expected HTTP/dữ liệu |
|---|---|---|---|
| EV-A01 | 01C/E | Không JWT, JWT sai/hết hạn, User INACTIVE | 401 từng biến thể; không Event data hoặc mutation |
| EV-A02 | 01C/E | Owner list/detail ba status | 200; chỉ đúng clan, schema allowlist |
| EV-A03 | 01C/E | ACTIVE member list/detail đã công bố/đã hủy | 200; status đúng, không User/member/location profile nhúng |
| EV-A04 | 01C/E | Member detail DRAFT và list status=DRAFT | Detail 404; list 200 rỗng, tổng 0 |
| EV-A05 | 01C/E | Outsider/inactive membership đọc | List/detail 404 cho từng trạng thái; không title/ID/count |
| EV-A06 | 01C/E | Member/outsider gọi mọi route ghi | 403; không thay Event; ID có/không tồn tại không làm đổi kết quả |
| EV-A07 | 01C/E | LEADER/CO_LEADER/organizer không phải owner | Không được ghi; label/organizer không mở quyền |
| EV-A08 | 01C/E | Owner không có membership ACTIVE | Owner vẫn quản lý được; không chuyển quyền cho người khác |
| EV-A09 | 01C/E | Clan null-owner; clan không tồn tại | Null-owner read 404/write 403; missing clan 404 |
| EV-A10 | 01C/E | Event ID clan B đưa vào path clan A | 404 với caller có quyền tương ứng; không lộ clan B |
| EV-A11 | 01C/E | Gỡ/BANNED membership sau cấp JWT | Request tiếp theo mất quyền đọc, không dùng quyền stale |
| EV-V01 | 01B/C | Create hợp lệ và bỏ optional fields | 201; DRAFT/OTHER, organizer=principal, đúng clan |
| EV-V02 | 01B/C | Name trắng/null/quá dài/control; description quá dài | 400; không insert/truncate; marker lỗi không bị echo |
| EV-V03 | 01B/C | Enum/ID/version coercion, array/body null/field lạ | 400 từng biến thể; reject organizerId/status/clanId/mediaAssetIds |
| EV-V04 | 01B/C | Draft chưa có ngày; publish chưa có start | Create 201; publish 400 INVALID_EVENT_REQUEST; draft giữ nguyên |
| EV-V05 | 01B/C | End thiếu start, end<=start, date/offset/Z/fraction sai | 400; không đổi DB |
| EV-V06 | 01C/E | PATCH omission khác null; optional clear | 200; omitted giữ, null clear; required null 400 |
| EV-V07 | 01C/E | PATCH có một field đúng và một field sai/{} | 400; toàn bộ giá trị/version giữ nguyên |
| EV-V08 | 01C/E | expectedVersion thiếu/null/âm/không integer; stale | Input sai 400; stale 409 EVENT_VERSION_CONFLICT |
| EV-V09 | 01C/E | Unicode tên/ngày quá khứ hợp lệ | 201/200; không tự biến thành lịch âm hoặc đổi timezone |
| EV-R01 | 01C/D | Link member/location cùng clan | 201/200; đúng IDs; không embed dữ liệu thừa |
| EV-R02 | 01C/D | Link không tồn tại/khác clan | 400 INVALID_EVENT_REFERENCE; không echo PII/reference khác clan |
| EV-R03 | 01C/D | Gắn mới archived/merged/privacy/erased member | 400 INVALID_EVENT_REFERENCE; không tự canonicalize ID |
| EV-R04 | 01C/D | Draft link RESTRICTED member/PRIVATE Location | Owner được draft; publish 409 EVENT_REFERENCE_NOT_SHAREABLE |
| EV-R05 | 01D/E | Reference bị hạn chế sau publish | Member list/count loại toàn Event; detail 404; owner vẫn thấy |
| EV-R06 | 01D/E | Legacy Event reference khác clan | Không hiện với mọi caller; không tự sửa DB |
| EV-R07 | 01D/E | Erasure hold/completed, gồm yêu cầu detach để vượt hold | List loại/detail 404; owner write 409 EVENT_PRIVACY_HOLD |
| EV-R08 | 01D/E | Privacy sanitizes Event, stale PATCH từ trước hold | Không phục hồi title/description/media hoặc visibility dữ liệu |
| EV-L01 | 01C/E | DRAFT publish hợp lệ | 200 PUBLISHED; version tăng; member được đọc |
| EV-L02 | 01C/E | Sửa PUBLISHED hợp lệ/clear start hoặc reference kín | Hợp lệ 200; clear start 400; reference kín 409; lỗi không ghi một phần |
| EV-L03 | 01C/E | PUBLISHED cancel | 200 CANCELLED; version tăng; ngày/references/ledger giữ nguyên |
| EV-L04 | 01C/E | Transition không hỗ trợ/repeated command | 409 EVENT_STATE_CONFLICT khi version hiện tại; stale version 409 VERSION trước |
| EV-L05 | 01C/E | Delete draft không phụ thuộc | 204 body rỗng; Event mất, member/location/organizer vẫn còn |
| EV-L06 | 01C/D | Draft có donation/rule/media; delete published/cancelled | 409 IN_USE hoặc STATE đúng ưu tiên; không cascade dữ liệu |
| EV-Q01 | 01D/E | Page/size/type/status/query lạ hoặc trùng/range sai | 400; không echo rejectedValue |
| EV-Q02 | 01D/E | Range [from,to), điểm đúng biên, kéo qua range | Start=to/end=from loại; điểm=from nhận; interval giao range nhận |
| EV-Q03 | 01D/E | Owner draft ngày null, trùng start và phân trang | NULLS LAST/id tie-break; không thiếu/lặp record, count đúng |
| EV-Q04 | 01D/E | Hidden reference/draft xen giữa dữ liệu được đọc | ACL trước paging/count; không lộ ID hoặc tổng dữ liệu kín |
| EV-Q05 | 01D/E | Chạy JVM UTC và timezone khác | start/end/range Việt Nam không đổi; không lệ thuộc timezone DB/JVM |
| EV-C01 | 01D/E | Hai PATCH cùng version | Một 200, một 409; không lost update, một trạng thái/version cuối |
| EV-C02 | 01D/E | Publish vs cancel/delete/update đồng thời | Trạng thái tuần tự hợp lệ theo winner; không delete sự kiện đã publish, không 500/deadlock |
| EV-C03 | 01D/E | Attach/update reference vs member merge | Reference cuối canonical target hoặc conflict, không stale source/overwrite |
| EV-C04 | 01D/E | PATCH vs privacy hold/erasure | Không bypass hold/phục hồi định danh; version/lock nhất quán |
| EV-C05 | 01D/E | Event attach Location vs Location delete/visibility change | Không FK orphan hoặc private leak; location-in-use guard vẫn đúng |
| EV-C06 | 01D/E | Delete draft vs insert dependency trong transaction khác | Không cascade/mất ledger; xử lý đúng named FK, DB lỗi khác không bị đổi thành 409 |
| EV-C07 | 01D/E | DB error không thuộc constraint Event đã nhận diện | Không trả EVENT_IN_USE/VERSION giả; lỗi sanitize, không raw SQL/PII |
| EV-G01 | 01E | Regression LocationSecurity/MemberLifecycle/MemberPrivacy/AUTH-01 | Test hiện có PASS; merge và erasure giữ intent |
| EV-G02 | 01E | Full H2 + real PG + standalone curl | Report riêng từng môi trường, actual HTTP+JSON+DB assertions, không ghi JWT/password |

Tổng: **48 case specification**, nhiều case cần tách thành các automated tests/parameter variants. Không lấy 48 làm test pass count.

## Ngoài MVP

EVENT-02A phải có fixtures lịch Việt/tháng nhuận/ngày 30 từ nguồn kiểm chứng, policy UNSPECIFIED không tự chọn, occurrence không trùng và không sửa deathDate. EVENT-02B phải có durable dedup/claim đa-instance, đổi ngày/hủy/mất membership/privacy hold không gửi nhắc stale; provider I/O sau reservation commit, retry không gửi trùng và external adapters mock. Các nội dung này chưa được EVENT-01A triển khai hay chạy test.

EVENT-01E dùng HTTP integration qua chain thật và curl.exe standalone trên backend test được cho phép, không coi MockMvc thay standalone. JSON curl dùng file UTF-8 không BOM, --data-binary @file, lưu HTTP status riêng; token chỉ giữ RAM, không log response login thành công. Không restart/kill backend IntelliJ. Chỉ cleanup fixture do lần test tạo.

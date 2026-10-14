# CLAN-WEB-01A - Nghiệp vụ và hợp đồng API website dòng họ

Ngày: 12/10/2026. HEAD đối chiếu: `dc59abeea929bc4a958d7f6337552a738d505c6c`, branch `feat/clan-member-onboarding`; checkout còn thay đổi Donation chưa commit.

**01A chỉ bàn giao tài liệu.** Các field, 22 route và cơ chế Website mới dưới đây là contract MVP đề xuất cho implementation, chưa tồn tại trong runtime và chưa được nghiệm thu. Yêu cầu người dùng là làm 01A, không phải cho phép sửa schema, mở guest endpoints hoặc triển khai DB. Các quyết định vận hành ghi CHỜ DUYỆT không được coi là đã được nhóm phê duyệt.

Ma trận: [60 acceptance cases PLANNED](clan-web-01a-acceptance-tests.md). Baseline đã chạy và giới hạn: [báo cáo 01A](clan-web-01a-implementation-report.md).

**Sau 01A:** người dùng đã duyệt schema01B trên DB test mới. Phạm vi 01B chỉ W01..W05 và R01 PRIVATE, xem [model/schema plan](clan-web-01b-model-schema-plan.md). Các bảng hiện trạng và kết quả01A bên dưới là snapshot ngày bàn giao contract, không dùng để phủ nhận implementation tiếp theo; Posts/sharing/guest/media vẫn chưa được mở trong01B. Implementation tái sử dụng `RESOURCE_NOT_FOUND` chung cho404 và bổ sung415 `WEBSITE_INVALID_CONTENT_TYPE`, không đổi error handler toàn hệ thống.

## 1. Căn cứ và hiện trạng

| Căn cứ đã đọc | Hiện trạng thật | Hệ quả cho contract |
|---|---|---|
| Bản đăng ký Capstone do người dùng gửi | Website dòng họ, tin/bài lịch sử, public/private/access code, bảo vệ người còn sống | Cần CMS và chia sẻ có phạm vi; không công bố toàn bộ dữ liệu của clan |
| [ClanWebsite](../src/main/java/com/company/project/module/website/entity/ClanWebsite.java) | 1 website/clan; slug, title, description, theme, isPublished; chưa có version/visibility | Không coi isPublished là quyền truy cập; thiếu model cho concurrency và audience |
| [Post](../src/main/java/com/company/project/module/website/entity/Post.java), [PostStatus](../src/main/java/com/company/project/module/website/enums/PostStatus.java) | DRAFT/PUBLISHED/HIDDEN/DELETED, author và website; chưa có version/publishedAt; coverImageUrl legacy | Giữ intent lifecycle; không serialize entity, author User hay URL legacy |
| [PostProperty](../src/main/java/com/company/project/module/website/entity/PostProperty.java) | Key/value tùy ý; chưa có nghiệp vụ | Không expose generic property bag làm đường bật HTML, quyền hoặc private reference |
| [AccessCode](../src/main/java/com/company/project/module/website/entity/AccessCode.java), [AccessLog](../src/main/java/com/company/project/module/website/entity/AccessLog.java) | code plaintext; expiry/maxUses/counter/active nullable; log IP/user-agent | Chưa có cơ chế mã an toàn, grant, revoke hoặc retention đã duyệt |
| [ClanAuthorization](../src/main/java/com/company/project/module/clan/service/ClanAuthorization.java) | Principal Long, caller ACTIVE; nguồn quyền là persisted clan.owner_id, không phải tên role | Gọi caller() rồi kiểm owner; requireOwner() riêng lẻ không thay kiểm ACTIVE |
| [EventAuthorization](../src/main/java/com/company/project/module/event/support/EventAuthorization.java) | Owner ghi; owner/ACTIVE member đọc; null-owner fail-closed | Dùng cùng nguyên tắc, không cấp thêm quyền cho LEADER/CO_LEADER/ELDER |
| [SecurityConfig](../src/main/java/com/company/project/common/config/SecurityConfig.java) | Chưa permit Website; anyRequest authenticated | Guest contract chỉ được mở bằng method/path tường minh ở 01D sau test |
| [V1 hiện có](../src/main/resources/db/migration/V1__baseline.sql) | Đã có 5 bảng website; chưa đủ version/audience/grant/publication fields | Không sửa applied V1, fresh V1, history, profile hoặc DB trong 01A |
| [memory](../memory.md), [quy ước](../.agent/rules/code-style-guide.md) | Modular monolith; BE gia phả/Event/Donation đã có; FE hoãn | Nối slice module/website; không viết lại module đã làm hoặc tạo FE |

Báo cáo codebase ngày 16/09 là snapshot lịch sử; không dùng số test, package hoặc tình trạng Security trong đó làm hiện trạng ngày 12/10.

## 2. Phạm vi MVP và ranh giới

- Website là trang giới thiệu và nơi đọc bài viết do owner chủ động công bố. Một clan tối đa một website; tạo website không tạo clan, membership, FamilyTree hay BRANCH.
- 01B làm website management và authenticated content; chỉ PRIVATE cho đến khi 01D nghiệm thu public/protected. 01C thêm bài viết; 01D mới mở chia sẻ, không mở sớm vì entity có sẵn.
- MVP nội dung plain text: giới thiệu, lịch sử dòng họ, tin tức và thông báo viết thủ công. Không HTML/Markdown rendering, script, iframe, embed, CSS tùy ý, rich-text editor hoặc tự fetch URL.
- Website không tự xuất bản FamilyMember, FamilyRelationship, Event, Location, Donation, notification, media album hoặc source evidence. Không endpoint nào trong contract gọi đường private của module khác rồi trả cho guest.
- Một bài thông báo lịch họp là văn bản riêng, không phải public projection của Event. Công bố bài không publish/cancel Event hoặc OPEN Donation.
- Không public directory/search toàn nền tảng, join-clan request, export gia phả, cross-clan content, CMS contributor proposal, bình luận, RSVP, SEO crawler hay subscription entitlement trong MVP này.
- Logo/banner/cover/gallery/file đính kèm là **DEFERRED**: cần media publication workflow và policy riêng. Không nhận/echo coverImageUrl, avatarUrl, publicUrl, signed URL, object key hoặc dùng public uploader để vượt private media ACL.
- Không thêm BRANCH hoặc quyền quản lý chi. Website không ảnh hưởng phép tính đời/xưng hô, merge/privacy hoặc quyền đề xuất gia phả.

| Yêu cầu Capstone | Phần được phủ trong contract | Giới hạn / task tiếp |
|---|---|---|
| Website giới thiệu dòng họ | Metadata, theme DEFAULT và publication | Logo/banner/màu tùy chỉnh chưa được phủ bởi MVP text-only |
| Tin tức, lịch sử, thông báo | Post plain text và lifecycle | Không Event projection, rich text hoặc moderation contributor mới |
| Public/private/access code | Audience riêng, content DTO và grant read-only | Chỉ mở guest ở01D; không cấp quyền cây gia phả |
| Bảo vệ dữ liệu người còn sống | Không serialize private entity; explicit publication review | Không tự chứng minh text sạch PII; withdrawal/retention cần policy |
| Lịch sử truy cập | Metadata tối thiểu và revoke/expiry checks | Dashboard access history, IP/user-agent và retention chưa nghiệm thu |
| Gia phả, ảnh/video, địa điểm trên portal | Giữ ACL/module hiện có, không tự nhúng | Public projections/media release phải có task được duyệt riêng |
| Contributor và clan administrator | Owner-only CMS phù hợp trust hiện có | Delegation/approval bài cần contract riêng, không suy từ role label |

## 3. Quyền truy cập và danh tính

Nguồn quản trị duy nhất: caller ACTIVE có principal do JWT filter xác minh và caller.id = persisted clan.owner_id hiện tại. Không tin ownerId/authorId/userId/role từ client. Owner không bắt buộc có membership để quản trị. Owner null thì management 403; reader/guest 404.

| Người gọi | Management website/bài/mã | Authenticated content | Guest content |
|---|---|---|---|
| Owner hiện tại ACTIVE | Được quản lý; xem nháp/hidden của đúng website | Chỉ nội dung đã công bố; muốn preview dùng management | Áp chính sách guest, không dùng route guest để preview |
| ACTIVE user + ACTIVE membership đúng clan | 403, kể cả role LEADER/CO_LEADER/ELDER | Đọc website và bài đã công bố, bất kể PRIVATE/PUBLIC/PROTECTED | Như guest nếu đi route guest |
| User không thuộc clan, membership PENDING/INACTIVE/REMOVED/BANNED | 403 | 404, không tự hạ thành public content | Có thể đọc PUBLIC hoặc có grant PROTECTED như mọi guest; grant không cấp membership |
| Không JWT | 401 ở mọi route authenticated | 401 | PUBLIC được đọc; PROTECTED cần grant; PRIVATE/unpublished 404 |
| JWT sai/hết hạn/refresh token/INACTIVE user | 401 khi gửi JWT | 401 | Nếu có gửi Authorization sai cũng 401, không bỏ qua rồi coi như anonymous |

- Guest response chỉ có dữ liệu website/bài được chủ động công bố; không có clan code/ownerId/authorId/memberId/user/contact/account/audit/properties hay trạng thái nháp.
- Website reader cần trusted owner tồn tại và ACTIVE. Publication phải ghi nhận owner phê duyệt; nếu owner thay đổi/không còn ACTIVE, reader/guest fail-closed đến khi owner hợp lệ review và publish lại. Management vẫn theo owner mới, không khôi phục nội dung tự động.
- Cross-clan resource không được đọc hoặc sửa qua parent path sai. Management thiếu quyền trả generic403; sau authorized clan scope, post/code không thuộc website trả generic404. Reader/guest không tìm thấy, private, hidden, bị chặn đều generic404.
- Content, count, totalPages và last phải dùng cùng predicate website/owner/publication/post status. Không lấy count toàn bảng rồi chỉ lọc DTO.
- Với PUBLIC, grant header không mở thêm trường hoặc bài; với PROTECTED, mọi route guest content dùng cùng grant predicate. PRIVATE không chấp nhận grant. Header thiếu/sai không được dùng để hạ xuống một projection khác chứa metadata private.
- Contributor gửi sửa gia phả qua ChangeProposal hiện có; owner duyệt theo flow gia phả. Không dùng donation, access code hoặc quyền đọc website để được sửa bài/gia phả. Delegation viết CMS cần contract và approval riêng.

## 4. Lifecycle và công bố có chủ ý

### 4.1 Website

- Website mới: isPublished=false, visibility=PRIVATE, theme=DEFAULT, version ban đầu do server cấp. Không suy trạng thái từ null/legacy.
- Slug là định danh công khai ổn định, bắt buộc khi tạo và bất biến trong MVP. Không tái sử dụng slug vì có thể có link/bookmark cũ.
- PATCH metadata chỉ khi website chưa công bố. Website đang publish trả409; owner unpublish -> PATCH -> publish lại. Không live-edit âm thầm dữ liệu đã công bố.
- Publish cần title/slug/description hợp lệ, owner hiện tại, version đúng và acknowledgeAudienceDisclosure=true. Flag này là attestation của owner, **không phải consent của mọi người được nhắc tới hoặc chứng nhận không PII**.
- Publish/unpublish dùng command riêng; publish khi đã published hoặc unpublish khi chưa published trả409 sau version check. Không có reopen/state assignment qua PATCH.
- Unpublish ẩn ngay các read/list/count sau commit, giữ bài và lịch sử; revoke grant cũ bằng publication/access epoch. Không xóa vật lý DB hoặc thu hồi bản sao đã tải.
- Visibility PRIVATE/PUBLIC/PROTECTED là **target model mới**, không phải hiện trạng. Đổi visibility chỉ khi unpublished, invalidate grant/approval cũ và chuyển các bài PUBLISHED về HIDDEN trong cùng transaction, tăng version bài bị đổi. Phải review/publish từng bài cho audience mới; không đem bài private cũ ra public tự động.
- Publish lại cùng audience giữ bài đã approved trong audience epoch đó, nhưng không phục hồi grant đã revoke khi unpublish. Không hard-delete website/clan trong MVP.

### 4.2 Bài viết

| Trạng thái trước | Thao tác | Trạng thái sau / điều kiện |
|---|---|---|
| Không có | CREATE | DRAFT; server set author từ principal |
| DRAFT | PATCH | DRAFT; validation toàn payload trước mutation |
| HIDDEN | PATCH | DRAFT; phải review/publish lại sau sửa |
| DRAFT hoặc HIDDEN | PUBLISH | PUBLISHED; đầy đủ nội dung + version + attestation audience hiện tại |
| PUBLISHED | PATCH | 409; phải hide trước khi sửa |
| PUBLISHED | HIDE | HIDDEN; không còn xuất hiện trong reader list/detail/count |
| DRAFT hoặc HIDDEN | DELETE | DELETED dạng soft-delete; không cascade media/access/history |
| PUBLISHED | DELETE | 409; hide trước |
| DELETED | Đọc/sửa/publish | 404, không restore trong MVP |

- Publish bài được phép khi website unpublished để chuẩn bị nội dung; guest/member vẫn không đọc đến khi website published.
- Mỗi publish lưu publishedAt theo clock server và approved audience epoch/content version/actor; không dùng createdAt làm thời điểm công bố. Slug bài bất biến, unique trong website kể cả bài soft-deleted.
- Legacy/null status/version/approval hoặc coverImageUrl không tự trở thành published-safe. Cần inventory và owner review, không backfill public/approved.
- Không giữ public cache trong MVP. Cache-Control: no-store cho management/content/code/error; Referrer-Policy: no-referrer. FE sau này phải escape plain text, không innerHTML.
- Không thể chứng minh free text không nhắc PII chỉ bằng DTO. Owner chịu trách nhiệm nội dung công bố; báo sai/withdrawal xử lý hide bài hoặc unpublish website và review thủ công. Privacy COMPLETED của gia phả không đồng nghĩa free text trên website hoặc bản sao bên ngoài đã bị xóa. Policy/retention/incident còn CHỜ DUYỆT.

## 5. Contract đầu vào và DTO

Các giới hạn dưới đây là lựa chọn kỹ thuật MVP, không phải quy tắc mọi dòng họ. Giá trị phải được test trước khi implementation được nghiệm thu.

- Website create: slug 3..63 ký tự ASCII lowercase theo `[a-z0-9]+(?:-[a-z0-9]+)*`; title 1..255; description 1..5000; theme chỉ DEFAULT. Các slug admin/api/access/content/me/posts bị giữ lại; không tự generate từ tên clan.
- Post create: slug cùng dạng, 3..100; title 1..255; content 1..50000; excerpt tùy chọn <=255. Trim phần đầu/cuối; plain text Unicode, không sửa dấu/tên hoặc suy quan hệ.
- PATCH: field bỏ qua giữ nguyên; null chỉ clear excerpt; title/description/content/theme/visibility/version null trả400. Không cho đổi slug, clanId, websiteId, authorId, status, isPublished, publishedAt, epoch hoặc raw properties. Empty/no-op update trả400, không tăng version.
- Mọi command sửa cần version integer không âm. Phân biệt invalid400 và stale409. Unknown/duplicate JSON fields, sai kiểu, body không object và query ngoài allowlist trả400 atomic; dùng pattern strict parser của Event, không đổi Jackson toàn nền tảng.
- List: page>=0, size 1..100, mặc định0/20; không body. Owner post list thêm status DRAFT/PUBLISHED/HIDDEN, không DELETED. Không nhận arbitrary sort/filter/path/raw SQL.
- Owner post list `id DESC`; reader post list `publishedAt DESC, id DESC`. Phân trang có thứ tự ổn định trên dữ liệu không đổi; không hứa snapshot xuyên nhiều request khi dữ liệu đang đổi.
- Timestamp nghiệp vụ HTTP: ISO-8601 UTC; không giả định timestamp-without-time-zone legacy đã là Instant. 01B phải chốt mapping/clock và test UTC/Asia riêng.

| DTO dự kiến | Allowlist |
|---|---|
| WebsiteManagementResponse | id, clanId, slug, title, description, theme, visibility, isPublished, version |
| PostManagementResponse | id, websiteId, authorId, slug, title, content, excerpt, status, version, publishedAt |
| WebsiteContentResponse | slug, title, description, theme |
| PostSummaryResponse | slug, title, excerpt, publishedAt |
| PostContentResponse | slug, title, content, excerpt, publishedAt |
| AccessCodeManagementResponse | id, version, expiresAt, maxUses, usedCount, isActive; không code/hash/grant/IP/user-agent |
| CreateAccessCodeResponse | management metadata và code **một lần**; không xuất lại qua GET/list/replay/log |
| WebsiteAccessResponse | opaque accessToken, expiresAt; không JWT, quyền ghi hoặc clan membership |

Không trả JPA entity/lazy collections. Dùng ApiResponse.created/success và PageResponse cho lists; HTTP status thật phải khớp body.status. Errors có errorCode generic, không raw SQL/slug-private/source text; mã dưới đây chưa có implementation.

## 6. Danh mục API dự kiến - 22 route

Đây là danh mục target, **không phải API đã chạy**. Prefix quản trị `M=/api/v1/clans/{clanId}/website`; prefix guest `G=/api/v1/public/clan-websites/{websiteSlug}`. AuthenticationPrincipal chỉ lấy từ JWT đã xác minh. Post id dùng cho management; post slug dùng cho content.

| ID | Method và path | Quyền | Input / success |
|---|---|---|---|
| W01 | POST M | Owner | CreateWebsiteRequest;201 management |
| W02 | GET M | Owner | Không query/body;200 management |
| W03 | PATCH M | Owner | version + metadata allowlist;200 management |
| W04 | POST M/publish | Owner | version, acknowledgeAudienceDisclosure=true;200 management |
| W05 | POST M/unpublish | Owner | version;200 management |
| P01 | POST M/posts | Owner | CreatePostRequest;201 management |
| P02 | GET M/posts | Owner | page,size,status?;200 page management summary không content |
| P03 | GET M/posts/{postId} | Owner | Không query/body;200 management |
| P04 | PATCH M/posts/{postId} | Owner | version + content fields;200 management |
| P05 | POST M/posts/{postId}/publish | Owner | version, acknowledgeAudienceDisclosure=true;200 management |
| P06 | POST M/posts/{postId}/hide | Owner | version;200 management |
| P07 | DELETE M/posts/{postId}?version=... | Owner | Không body;204 soft-delete |
| C01 | POST M/access-codes | Owner | expiresAt,maxUses;201 one-time code |
| C02 | GET M/access-codes | Owner | page,size;200 metadata page, id DESC |
| C03 | POST M/access-codes/{codeId}/revoke | Owner | version;200 metadata |
| R01 | GET M/content | Owner/ACTIVE member | Không query/body;200 content |
| R02 | GET M/content/posts | Owner/ACTIVE member | page,size;200 page summary |
| R03 | GET M/content/posts/{postSlug} | Owner/ACTIVE member | Không query/body;200 content |
| G01 | GET G | Guest policy | Không query/body;200 content |
| G02 | GET G/posts | Guest policy | page,size;200 page summary |
| G03 | GET G/posts/{postSlug} | Guest policy | Không query/body;200 content |
| G04 | POST G/access | Anonymous code exchange | JSON code;200 accessToken/expiresAt |

P02 dùng summary DTO chỉ id,slug,title,status,version,publishedAt; không content/author/User/properties. C01/C03 không tự publish website hoặc đổi visibility.

Ở 01D SecurityConfig chỉ allow đúng ba GET G patterns và POST G/access, không `/api/v1/public/**` wildcard. Bất kỳ authenticated management route vẫn cần JWT; grant header không được làm AuthenticationPrincipal. Không mở các route hiện có của gia phả/Event/Location/User/Donation/storage.

## 7. Mã truy cập và grant - chỉ triển khai ở 01D

- PROTECTED là chia sẻ nội dung website đã công bố qua bearer secret, không phải xác minh người nhận hay consent; ai được chuyển tiếp mã hợp lệ đều có khả năng đổi grant. Không dùng cho hồ sơ sống/private media trong MVP.
- Không expose AccessCode.code plaintext hiện tại. Mã mới do SecureRandom cấp ít nhất256 bit entropy, gửi một lần ở C01; DB chỉ digest để verify, tách khỏi JWT/OTP secrets. Mã legacy không đủ metadata mặc định disabled, không auto migrate thành hợp lệ.
- Đề xuất TTL mã 7 ngày, tối đa30 ngày; maxUses bắt buộc1..1000. TTL grant tối đa15 phút và không vượt expiresAt của mã. Những giá trị này là default contract kỹ thuật, không thay retention/operational approval.
- Chỉ owner của website PROTECTED và published mới tạo mã. C01 không nhận client code, note/free-text, unlimited uses, target/clanId hoặc role. Revoke vẫn được khi website unpublished để stop access.
- G04 JSON UTF-8 code, không query/path/form; response no-store. Sai mã/hết hạn/revoked/hết lượt/sai website/website chưa công bố hoặc PRIVATE/PUBLIC đều404 chung; schema sai400; rate limit429 trước lookup.
- Giới hạn thử mã cần shared bounded store hoặc DB policy cho đa-instance; nếu limiter chưa được triển khai/verified thì exchange fail-closed503, không in-memory-only production acceptance. Ngưỡng/fairness/proxy identity là gate vận hành 01D, không đoán IP từ header tùy ý.
- Exchange atomic: recheck website/owner/audience và khóa code rồi commit usage increment + grant trước response. maxUses đếm **grant issuance đã commit**, không đếm GET; failed exchange không tăng usedCount. Response mất sau commit vẫn tiêu tốn lượt, không hứa exactly-once issuance/network retry trong MVP.
- accessToken là opaque random secret, lưu digest và scope website/code/epoch/expiry trong store bền vững có expiry được thiết kế ở 01D; không reuse code làm session, không fallback token chỉ ký mà bỏ DB revoke check.
- Chỉ nhận qua header `X-Website-Access-Token` trên ba GET guest; không cookie/query/localStorage trong contract, không đưa vào URL/Referrer/log. FE tương lai giữ RAM; client có thể giữ bản sao nên không hứa thu hồi dữ liệu đã tải.
- Mỗi protected GET/list/count xác minh website published/current owner ACTIVE/current publication owner, visibility=PROTECTED, code active/unexpired, grant unexpired và epoch đúng. Grant sai scope/thiếu/sai trả404; không redirect login hoặc echo code.
- Revoke code làm grant gắn mã đó vô hiệu; unpublish, đổi audience hoặc publication owner thay đổi làm grant cũ vô hiệu. Trong race, request được authorize trước revoke commit có thể hoàn tất; mọi request bắt đầu authorize sau commit phải bị chặn. Không tuyên bố thu hồi response đang truyền/bản sao.
- Chỉ lưu security metadata tối thiểu; raw IP/user-agent, code, grant, JWT, request/response chứa secret và free text không vào access log/report. Retention/audience incident/backup access còn CHỜ DUYỆT, không bật logging legacy IP mặc định.

## 8. Transaction, concurrency và lỗi

- Thứ tự chung cho flow website: caller authority -> clan authority -> website -> post/code (ID tăng dần nếu nhiều row) -> grant/audit cần thiết. Không khóa tree/Event/Location/Donation trong CMS MVP vì không có private reference. Kiểm tương thích thứ tự với writer hiện có trước 01B/01D, không giả định đã chống mọi deadlock.
- Khóa scalar trước hydration, refresh và recheck ACTIVE/owner/membership/current version sau lock; không dùng persistence context đã load để quyết định quyền. Mọi writer đổi authority cần cùng protocol; chỉ kiểm quyền trước transaction chưa chống revocation race.
- Website lock serialize content publication/audience/unpublish với post publish/edit và code exchange. Hai PATCH cùng version: một200, một409, tăng version đúng một lần. Một mutation nội dung/lifecycle tăng version một lần; không double flush do validate sau mutate.
- Visibility change invalidate approvals/grants và hide PUBLISHED posts atomic; lỗi audit hoặc dependency rollback toàn command, không published một phần. Metadata-only PATCH không tự nâng audience.
- Post soft-delete giữ references; không cascade xóa User/media/clan/website/access log. Audit tối thiểu actor/action/resource/version/time/result, không copy content/description/code; full revision history/restore là task riêng.
- DB unique website/clan, website slug và post slug phải thực sự có constraint để chặn bypass precheck/race. Post slug cần named `(website_id,slug)` unique. Null/version/visibility/usage/expiry CHECK và grant scope cần schema plan/native test, không coi entity annotations là đủ.
- Chỉ named constraint + vendor SQLSTATE đã verify mới map409; lỗi DB khác sanitized500 và rollback. Không match mọi chuỗi chứa website/slug hoặc biến mọi DataIntegrityViolationException thành duplicate/conflict.

| HTTP | errorCode dự kiến | Trường hợp |
|---|---|---|
| 400 | WEBSITE_INVALID_REQUEST | JSON/query/slug/length/null/enum/version shape sai |
| 401 | Cơ chế auth hiện có | Thiếu/sai JWT hoặc user không ACTIVE ở route cần JWT |
| 403 | ACCESS_DENIED | Authenticated caller không là owner để quản trị |
| 404 | WEBSITE_RESOURCE_NOT_FOUND | Reader/cross-resource/private/code/grant không hợp lệ, không tiết lộ tồn tại |
| 409 | WEBSITE_ALREADY_EXISTS / WEBSITE_SLUG_CONFLICT / POST_SLUG_CONFLICT | Named unique đã xác minh, không raw conflicting value |
| 409 | WEBSITE_VERSION_CONFLICT / WEBSITE_STATE_CONFLICT | Stale version hoặc transition không được phép |
| 429 | WEBSITE_ACCESS_RATE_LIMITED | Thử mã vượt limiter đã nghiệm thu |
| 503 | WEBSITE_SHARING_UNAVAILABLE | Grant/limiter chưa sẵn sàng, không fallback public |
| 500 | WEBSITE_INTERNAL_ERROR | Lỗi không phân loại; sanitized, không giả conflict |

## 9. Khoảng trống schema và việc chưa được duyệt

01B phải lập model/schema plan trước Java: website version/visibility/publication owner/audience epoch; post version/publishedAt/approval và named slug unique; bảo toàn legacy nullable fields; policy deterministic cho legacy fail-closed. 01D cần code digest/version/strict usage, grant scope/epoch/expiry và log/audit tối thiểu. Reuse infrastructure khi phù hợp, không thêm bảng trùng hoặc dùng PostProperty làm lối vòng schema.

Không tự sửa V1..V4, one-V1 fresh baseline, snapshot archive, checksum hoặc apply DB. Chọn incremental lineage/schema path và rollout cần approval riêng, inventory/backup/restore trước DB đang dùng. Không baseline-on-migrate/update/repair/reset để ép runtime startup. Old-chain/fresh compatibility phải verify bằng PG16 test DB mới khi thực sự có migration.

CHỜ DUYỆT trước guest production: quyền công bố và xử lý báo sai/withdrawal; retention soft-deleted free text/grant/log và backup access; limiter policy/proxy trust/CORS/TLS; logo/banner/private media publication. Không gọi đây là chứng nhận pháp lý hoặc anonymous erasure.

## 10. Bàn giao và thứ tự

| Task | Deliverable / gate |
|---|---|
| 01A hiện tại | Contract +60 planned cases +baseline report; không Website code/schema/API mới |
| 01B | Chốt model/schema path được duyệt; website management +PRIVATE authenticated content; provider mock/PG16 schema gate |
| 01C | Post lifecycle/strict DTO/SQL paging/audit/concurrency; no guest permit chưa nghiệm thu |
| 01D | Protected exchange/grant/revoke/rate-limit và public-safe projections; narrow security matchers; privacy/retention policy gate |
| 01E | H2 fast và PG16 đủ native cases; curl real test process; mock provider/no real users; báo số thực tế |

Không tạo FE/repo mới, restart/kill IntelliJ, gọi provider thật, commit/push hoặc đưa research/ vào Git. Không dùng baseline test hiện tại để đánh dấu các acceptance Website là PASS.

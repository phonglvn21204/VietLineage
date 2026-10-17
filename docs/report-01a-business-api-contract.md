# REPORT-01A - Nghiệp vụ và contract API báo cáo nội dung

Ngày: 2026-10-13. Branch `feat/clan-member-onboarding`, HEAD đối chiếu
`dc59abeea929bc4a958d7f6337552a738d505c6c`.

**01A chỉ bàn giao tài liệu, không triển khai Report.** Tám route, DTO, cơ chế
concurrency và các trường mới bên dưới là contract đề xuất cho 01B; không tồn
tại trong runtime hiện tại. Người dùng đã duyệt làm 01A và hai quyết định:

- MVP gồm `CLAN_WEBSITE`, `POST`, `FAMILY_MEMBER`, `FAMILY_RELATIONSHIP` trong clan.
- Owner không tự kết luận báo cáo liên quan nội dung do mình tạo hoặc hành vi
  của mình; giữ chờ xử lý độc lập nếu chưa có người xử lý hợp lệ.

Những chi tiết còn lại cần review contract trước implementation. Duyệt 01A
không phải duyệt schema, delegation, platform-admin, vận hành hoặc rollout DB.
Không tự sửa quyền các module hiện có để làm báo cáo xử lý được.

Tham khảo: [60 case PLANNED](report-01a-acceptance-tests.md),
[báo cáo baseline thực chạy](report-01a-implementation-report.md).

## 1. Căn cứ source và khoảng trống thật

| Source đã đối chiếu | Hiện trạng | Hệ quả |
|---|---|---|
| [Report](../src/main/java/com/company/project/module/moderation/entity/Report.java) | reporter User, targetType String, targetId Long, reason String, description TEXT, status nullable; chỉ entity | Chưa có controller/service/repository/DTO, version, clan scope, reviewer, idempotency hoặc lịch sử kết luận. Không serialize entity. |
| [ReportStatus](../src/main/java/com/company/project/module/moderation/enums/ReportStatus.java) | PENDING, REVIEWING, RESOLVED, REJECTED | Giữ bốn trạng thái trong contract; trạng thái chờ xử lý độc lập không giả thành RESOLVED. |
| [Legacy V1](../src/main/resources/db/migration/V1__baseline.sql), [fresh V1](../src/main/resources/db/fresh-baseline/V1__vietlineage_fresh_baseline.sql) | reports có PK, FK reporter và status check; target string+id không có FK tới nội dung | Không coi polymorphic target là integrity đã được DB bảo đảm; giữ mọi migration cũ bất biến. |
| [ClanAuthorization](../src/main/java/com/company/project/module/clan/service/ClanAuthorization.java), [JWT filter](../src/main/java/com/company/project/common/security/JwtAuthenticationFilter.java) | Principal Long, caller ACTIVE; nguồn quản lý là persisted owner_id, không có platform-admin authority | JWT hoặc role label không đủ để duyệt Report. Kiểm caller ACTIVE và owner hiện tại ở service. |
| [SecurityConfig](../src/main/java/com/company/project/common/config/SecurityConfig.java) | Không có route Report public; authenticated mặc định không thay thế object ACL | Toàn bộ route đề xuất cần ACCESS JWT. Không mở anonymous hoặc wildcard public. |
| [FamilyTreeAuthorization](../src/main/java/com/company/project/module/familytree/support/FamilyTreeAuthorization.java), [relationship service](../src/main/java/com/company/project/module/familytree/service/impl/FamilyRelationshipServiceImpl.java) | Read owner/ACTIVE member; member visibility/archive và cả hai endpoint của relationship được kiểm tra; owner ghi | Resolve target trong clan/tree thật và áp ACL hiện tại, thêm guard Report cho hold/erasure/merged target. |
| [ChangeProposal controller](../src/main/java/com/company/project/module/familytree/controller/ChangeProposalController.java), [service](../src/main/java/com/company/project/module/familytree/service/impl/ChangeProposalServiceImpl.java) | Đã có PATCH_MEMBER, CREATE_RELATIONSHIP, PATCH_RELATIONSHIP; member đề xuất, owner review; revalidate/version trước apply | Report không thay ChangeProposal, không tự tạo proposal hoặc apply payload chỉnh sửa. |
| [Privacy service](../src/main/java/com/company/project/module/familytree/service/impl/MemberPrivacyServiceImpl.java) | Owner/confirmed self link submit; hold bền vững trước storage I/O; request theo dõi riêng | Người mất membership vẫn có flow quyền riêng tư riêng theo code. Không bắt họ vượt Report ACL hoặc coi Report RESOLVED là erasure COMPLETED. |
| [Website reader DTO](../src/main/java/com/company/project/module/website/dto/response/WebsiteContentResponse.java), [Post reader DTO](../src/main/java/com/company/project/module/website/dto/response/PostContentResponse.java), [PostRepository](../src/main/java/com/company/project/module/website/repository/PostRepository.java) | Member đọc Website/Post đã công bố; Post định danh bằng slug; DTO reader không có internal id/version/author | Typed target dùng clan path và postSlug; không mở management API/PII chỉ để member gửi Report. |
| [Post](../src/main/java/com/company/project/module/website/entity/Post.java), [ClanWebsite](../src/main/java/com/company/project/module/website/entity/ClanWebsite.java), [GenealogyAudit](../src/main/java/com/company/project/module/familytree/support/GenealogyAudit.java) | Có một phần author/publication provenance/audit version; không phải đầy đủ lịch sử tác giả mọi revision của mọi target | Có dữ liệu actor là căn cứ conflict, nhưng thiếu history không có nghĩa độc lập. Provenance chưa đủ thì fail-closed cho kết luận. |

Báo cáo codebase 16/09 là snapshot lịch sử, không dùng để phủ nhận các module
đã triển khai sau đó. Contract này dựa trên checkout dirty hiện tại, không chỉ HEAD.

## 2. Report khác các luồng hiện có thế nào?

| Nhu cầu | Luồng phù hợp | Report làm gì / không làm gì |
|---|---|---|
| Nêu nội dung sai, không phù hợp, nghi ngờ rò thông tin | Report | Tiếp nhận, kiểm scope, theo dõi review và ghi kết luận có căn cứ. Không coi tố cáo là sự thật đã xác minh. |
| Đề xuất giá trị cụ thể hoặc quan hệ gia phả mới | ChangeProposal / ChangeReview hiện có | Member gửi proposal; owner có quyền review theo module gia phả. Report không cấp quyền sửa trực tiếp hoặc làm proxy bypass review. |
| Hồ sơ có thể trùng | Duplicate/merge flow hiện có | Report là tín hiệu; không merge chỉ từ tên trùng hoặc tổng số báo cáo. |
| Người liên quan yêu cầu gỡ định danh | MemberPrivacyRequest theo confirmed self link/owner | Report có thể chỉ ra vấn đề, nhưng không thay kiểm danh tính/hold/xóa file của flow privacy. |
| Tạm ngừng công bố nội dung | Website unpublish / Post hide hiện có | Owner dùng command versioned riêng nếu có quyền; Report không tự hide/delete/revoke. |
| Tranh chấp tiền hoặc hoàn donation | Donation và nguồn đối soát được duyệt | Ngoài MVP; Report không chuyển/giữ/hoàn tiền hoặc xác nhận giao dịch. |

Giới hạn MVP: không Event/Media/Donation/USER target, không guest report, attachment,
upload chứng từ, URL crawler, email/SMS/push tự động, appeal/reopen/withdraw/delete
Report hoặc platform-wide dashboard. FE chờ repo/framework riêng. Không thêm BRANCH.

Public reader ngoài clan và người bị nhắc tới nhưng chưa có tài khoản/membership
chưa có kênh Report trong MVP. Đây là khoảng trống vận hành cần xử lý riêng, không
khẳng định hệ thống đã có kênh khiếu nại đầy đủ cho mọi người.

## 3. Target, lý do và người gửi

POST dùng `clanId` ở path. `target` là union có discriminator `type`, không nhận
generic URL hoặc cặp targetType/targetId tùy ý từ client:

| type | Allowlist của target | Resolve / quyền gửi |
|---|---|---|
| CLAN_WEBSITE | type | Website hiện có của đúng clan; owner hoặc ACTIVE member đọc được content hiện tại. |
| POST | type, postSlug | Slug trong Website đúng clan, theo visibility/publication ACL; member không báo DRAFT/HIDDEN/DELETED. Owner cũng không báo DELETED. |
| FAMILY_MEMBER | type, treeId, memberId | Tree thuộc clan path, member thuộc tree; áp member read ACL. Không archived/merged/erasurePending/directIdentifiersRemoved. |
| FAMILY_RELATIONSHIP | type, treeId, relationshipId | Tree/edge đúng scope; áp edge read ACL và cả hai endpoint. Không endpoint archived/merged/hold/đã gỡ định danh. |

Owner có thể gửi báo cáo cho nội dung còn tồn tại mình được quản lý/đọc, kể cả
Website chưa publish và Post DRAFT/HIDDEN; không được tự kết luận báo cáo mình gửi.
Không tự chuyển memberId nguồn đã merge sang member đích hoặc bỏ qua tree mismatch.

Canonical targetType/targetId/clanId/tree scope và observedTargetVersion được
server resolve. Người gửi không được chọn reporterId, reviewerId, ownerId, status,
version hoặc dấu xác nhận độc lập. Submission ghi revision tại thời điểm tiếp
nhận; do reader DTO chưa có version, không khẳng định đó chắc chắn là revision
client đã đọc trước đó. Review phải kiểm lại revision riêng.

| Target | reasonCode cho phép (đề xuất) |
|---|---|
| CLAN_WEBSITE / POST | CONTENT_INACCURACY, PRIVACY_CONCERN, INAPPROPRIATE_CONTENT, OTHER |
| FAMILY_MEMBER | PROFILE_INACCURACY, DUPLICATE_PROFILE, PRIVACY_CONCERN, OTHER |
| FAMILY_RELATIONSHIP | RELATIONSHIP_INACCURACY, INVALID_RELATIONSHIP, PRIVACY_CONCERN, OTHER |

`description` bắt buộc, plain text 10..4000 ký tự sau trim, không tự đoán nội dung
lý do từ danh tính hoặc họ tên. `concernsOwner` bắt buộc boolean: true ghi owner
hiện tại vào conflict context server-side; false không xóa conflict phát hiện
từ provenance. Báo hành vi owner phải gắn nội dung thuộc bốn target trên; đây
không phải endpoint tố cáo tài khoản tùy ý. Không parse free text để khẳng định
owner không liên quan. OTHER không được dùng để bypass scope.

## 4. ACL của báo cáo và giới hạn xung đột lợi ích

| Actor hiện tại | Gửi | Receipt của chính mình | Nội dung Report / queue / review |
|---|---|---|---|
| ACTIVE owner hiện tại | Nếu target hợp lệ | Được, kể cả report của mình bị blocked | Queue đúng clan; detail/history đầy đủ chỉ khi target còn được đọc và không blocked. Kết luận cần tất cả điều kiện review. |
| ACTIVE user + ACTIVE membership đúng clan | Nếu target hiện được đọc | Được | Chỉ phần mình gửi nếu target còn readable; không đọc Report người khác, không queue/review. |
| ACTIVE reporter đã mất membership/quyền target | Không gửi mới qua quyền cũ | Receipt tối thiểu còn được theo dõi | Không target/description/history free text; không dùng receipt để phục hồi quyền clan. |
| ACTIVE outsider, kể cả có Website grant, LEADER giả hoặc đã donation | Không | Chỉ receipt của chính mình từng được tiếp nhận | Không xem/sửa báo cáo người khác hoặc private target. |
| Thiếu/sai/hết hạn/REFRESH JWT, user INACTIVE/BANNED | 401 | 401 | 401; không mutation. |

Receipt tối thiểu: `id`, `version`, `status`, `submittedAt`, `updatedAt`,
`reviewAvailability`, `outcomeCode` nếu có. Không clan/target IDs hoặc slug,
reporter/reviewer/contact, description, reason hay note trong projection này.
Tự biết reportId không cho phép xem report người khác: generic404.

Own detail có thể thêm `submittedContent` gồm typed target, reasonCode,
description, concernsOwner khi current target ACL cho phép và không hold/erasure.
Không có target profile/body, author/reviewer User hoặc internal review note.
Mất quyền thì bỏ toàn bộ submittedContent, không trả bản response đã cache.

Owner queue dùng summary tối thiểu có receipt metadata và `contentAvailable`;
target reference/reason chỉ khi detail ACL cho phép, không reporter identity,
description hoặc review note. Queue metadata blocked là cần biết chưa xử lý,
không phải quyền truy cập nội dung tố cáo. Owner đọc own submission qua own route
cũng chỉ theo own-content ACL, không được coi đó là quyền reviewer.

Reviewer chỉ là ACTIVE user có id bằng persisted clan.owner_id hiện tại; không
yêu cầu owner membership nhưng phải kiểm lại ACTIVE. Trước start/conclusion:

1. Actor có quyền hiện tại, report đúng clan và target scope đã xác minh.
2. Report không do chính actor gửi; actor không phải người bị phản ánh/subject.
3. Actor không tạo, sửa hoặc công bố revision bị báo, và không tự thực hiện hành
   động khắc phục dùng làm căn cứ kết luận, theo provenance đáng tin cậy.
4. Conflict context còn nguyên; target/revision/context cần review còn khả dụng.
5. Provenance đủ chứng minh các điều kiện trên; UNKNOWN không được coi là sạch.

Định danh subject của FamilyMember chỉ từ account link CONFIRMED có provenance,
không suy từ tên, email nhập tay hoặc legacy member.user_id. Relationship kiểm
cả hai subject. Snapshot conflict tối thiểu chỉ lưu actor IDs và metadata, không
copy PII hay nội dung target; schema cụ thể phải được duyệt ở01B.

`reviewAvailability` là giá trị tính lại, không thêm ReportStatus:
AVAILABLE / INDEPENDENT_REVIEW_REQUIRED / TARGET_UNAVAILABLE / REVIEW_UNAVAILABLE.
Context độc lập thiếu hoặc creator/publisher hiện là owner thì
INDEPENDENT_REVIEW_REQUIRED. Hold/merge/missing target thì TARGET_UNAVAILABLE.
Không có owner ACTIVE đáng tin cậy thì REVIEW_UNAVAILABLE.

**Chặn cả start và conclusion khi xung đột/UNKNOWN.** Báo cáo giữ PENDING hoặc
REVIEWING đang có; không tự chuyển REJECTED, không tự assign ELDER/CO_LEADER/admin,
không hứa có người khác xử lý. Owner đổi không xóa actor/context cũ. Owner mới
cũng phải qua đầy đủ điều kiện; chuyển owner không tự chứng minh độc lập.

Website/Post hiện thường do owner tạo/công bố, gia phả owner-write-only và audit
chưa đầy đủ mọi revision. Vì vậy nhiều báo cáo có thể chỉ tiếp nhận rồi chờ.
Chốt người xử lý độc lập/delegation là task riêng cần quyền đáng tin cậy; không
tạo backdoor hoặc bổ sung quyền ngầm trong Report MVP.

Chặn kết luận không cấm owner dùng quyền có sẵn để hide/unpublish hoặc xử lý
privacy hợp lệ nhằm giảm rủi ro. Việc đó không tự làm Report RESOLVED hoặc trở
thành kiểm chứng độc lập. Incident khi owner thiếu/inactive vẫn cần quy trình
vận hành riêng; không SQL bypass, không ban user hoặc publish lại bằng Report.

## 5. Lifecycle và kết luận

| Trước | Command | Sau / điều kiện |
|---|---|---|
| Chưa có | Submit | PENDING; một receipt; server cấp version/time/context. |
| PENDING | Start review | REVIEWING; expected report+target version đúng, current reviewer eligible; ghi immutable review context. |
| REVIEWING | Conclude RESOLVED | RESOLVED; eligible, đúng report/current target versions, outcome ACTION_VERIFIED và action reference/chuỗi revision đã kiểm chứng. |
| REVIEWING | Conclude REJECTED | REJECTED; eligible, đúng versions, outcome NOT_SUBSTANTIATED / NO_VIOLATION / INSUFFICIENT_INFORMATION; reason note bắt buộc. |
| PENDING / REVIEWING | Target/authority/conflict thay đổi | Status giữ; availability tính lại; không tự terminal. |
| RESOLVED / REJECTED | Start/conclude lại | 409, không mutation; no reopen trong MVP. |

RESOLVED chỉ là kết luận review với hành động đã kiểm chứng, không bảo đảm mọi
bản sao/backup bị xóa, subject đã đồng ý, ngân hàng hoàn tiền hay toàn bộ target
hết lỗi. REJECTED không tự chứng minh người gửi cố ý báo sai hoặc cho phép ban.

Conclude không được gọi mutation của target trong cùng command. Reviewer thực
hiện hành động qua module có quyền riêng, sau đó dùng reference server kiểm tra:

- Gia phả: ChangeProposal APPROVED của đúng tree/target; kiểm phiên bản và ngữ
  nghĩa thực sự. PrivacyRequest COMPLETED chỉ là tín hiệu cần đối chiếu riêng,
  không action type mở trong MVP khi subject/Report text vẫn đang unavailable.
- Website/Post: audit/action/version của unpublish/hide hoặc cập nhật phù hợp;
  01B phải audit mức provenance hiện có, không chỉ tin một số auditId hoặc URL.
- Không đủ bằng chứng độc lập/target revision không còn khớp thì 409; không nhận
  comment "đã sửa" làm ACTION_VERIFIED. Không tự kết luận cho target bị hard-delete.

Một reference hợp lệ về kỹ thuật vẫn không xóa conflict của actor. Schema01B
phải chốt các action types có thể kiểm chứng; type chưa hỗ trợ trả400, không
fallback sang raw SQL, free text, URL hoặc automatic domain command.

Start lưu riêng revision bị báo tại submit và revision/context được review;
`expectedTargetVersion` ở conclusion là current version mà reviewer đã đối chiếu.
Target thay đổi ngoài action đã xác minh sau start ->409. Với ACTION_VERIFIED,
thay đổi do hành động khắc phục là ngoại lệ có chủ ý: server phải xác minh chuỗi
before/after revisions nối context bị báo tới current target, đúng scope/action,
không mutation xen kẽ chưa được kiểm chứng và actor khắc phục khác reviewer.
Không yêu cầu "target không bao giờ đổi" rồi làm mọi bản sửa hợp lệ không thể
RESOLVED. Nếu provenance/audit hiện có không chứng minh được chuỗi này thì409,
không hạ assertion hoặc tin version/actionId client gửi.

MVP không có refresh-review hay reopen command. Trường hợp thay đổi không thuộc
ngoại lệ kiểm chứng trên giữ REVIEWING chờ quyết định recovery riêng; không âm
thầm đổi reviewed revision. Active-case uniqueness vẫn giữ, không tạo report mới
để vòng qua pending case. Đây là giới hạn trước01B cần nhóm review rõ.

## 6. Tám route dự kiến - NOT IMPLEMENTED

Tất cả thuộc `module/moderation`, controller -> dto -> service/impl -> repository
-> entity/enums -> mapper theo quy ước; không tạo global layer cũ. Không đổi
Website/FamilyTree DTO hoặc thêm quyền để cung cấp ID nội bộ.

| ID | Method / route | Mục đích và success |
|---|---|---|
| RP-R01 | POST /api/v1/clans/{clanId}/reports | Submit typed target;201 khi mới,200 replay an toàn cùng requestId. |
| RP-R02 | GET /api/v1/reports/me | Page receipt của principal;200, không nhận reporterId/clanId tùy ý. |
| RP-R03 | GET /api/v1/reports/me/{reportId} | Own receipt + submittedContent nếu current ACL cho phép;200 hoặc404. |
| RP-R04 | GET /api/v1/clans/{clanId}/reports | Owner queue summary đã redaction;200, khác owner403. |
| RP-R05 | GET /api/v1/clans/{clanId}/reports/{reportId} | Owner detail; nếu blocked thì chỉ receipt/availability, không private content;200 hoặc404 sau owner check. |
| RP-R06 | GET /api/v1/clans/{clanId}/reports/{reportId}/history | Eligible owner đọc lịch sử metadata; report bị blocked/unavailable trả404;200 nếu hợp lệ. |
| RP-R07 | POST /api/v1/clans/{clanId}/reports/{reportId}/start-review | Versioned start;200 hoặc409; không mutation target. |
| RP-R08 | POST /api/v1/clans/{clanId}/reports/{reportId}/conclusion | Versioned terminal decision;200 hoặc409; không mutation target. |

Create body allowlist: `requestId` UUID, `target`, `reasonCode`, `description`,
`concernsOwner`. Không nhận PATCH nội dung đã submit; retry cùng key không sửa
description. Start body: `expectedVersion`, `expectedTargetVersion`. Conclusion:
hai expected versions, `decision`, `outcomeCode`, `note` plain text10..2000,
`actionReference` chỉ khi RESOLVED và đúng typed allowlist được duyệt.

Owner detail đầy đủ chỉ có receipt, canonical scope/target metadata, target
revision cần review, reason/description/concernsOwner và reviewer metadata cần
thiết; không User object/email/phone/raw target body. Reporter không xem internal
note; outcomeCode an toàn xuất trong receipt không chứa free text reviewer.
History append-only, actor IDs/time/from-to status/versions/outcome/action reference,
không full profile, credential hoặc target snapshot. Notes chỉ phần owner detail
được phép và vẫn chịu hold/redaction, không copy vào audit hạ tầng.

JSON object strict: unknown/duplicate fields, discriminator sai, numeric enum,
coercion string sang number/boolean, null bắt buộc, ID không dương, version âm
hoặc overflow ->400 atomic. Body<=8192 ký tự là giới hạn parser đề xuất, không
chứng minh transport byte limit. POST JSON sai Content-Type ->415. GET không
nhận body; query allowlist page/size/status, default0/20, size1..100, status enum
hợp lệ; không arbitrary sort/search/PII filter. Chốt bound offset ở01B sau test
overflow, không chuyển long offset thành int âm hoặc thiếu dữ liệu.

Page receipt/queue `submittedAt DESC, id DESC`, history `id ASC`, UTC Instant
cho timestamp nghiệp vụ mới. Stable paging chỉ trên dữ liệu không đổi; không hứa
snapshot xuyên nhiều request. Content và totalElements/totalPages/last phải cùng
principal/clan/status và mức projection. Receipt của mình được đếm dù target đã
ẩn, nhưng không kèm target facts; đó không phải count toàn clan cho outsider.

ApiResponse.created/success, PageResponse, HTTP thật khớp body.status. No-store
và no-referrer cho detail/list/history/error. Không raw entity/lazy collections,
contact/token/digest/bank/proof URL, target full text hoặc request body trong log.
Description/note có thể chứa PII người gửi nhập; plain text/DTO không chứng minh
sạch PII. FE phải escape, không innerHTML; không fetch URL trong text.

## 7. Retry, transaction và lỗi

- requestId bind principal + semantic payload canonical; retry cùng nội dung
  trả cùng reportId, không thêm row/audit/history. Response được project lại theo
  quyền hiện tại, không replay free text từ response cũ. Khác payload ->409.
- Một reporter tối đa một report đang PENDING/REVIEWING cho canonical target,
  bất kể reason. Duplicate ->409 generic, không chỉ ra Report của người khác.
  Reporter khác được gửi case riêng nếu có quyền; không dedup toàn clan thành
  kênh suy ra ai đã báo. Case terminal có thể nhận report mới, vẫn chịu quota.
- Persist status/version/review context/history/audit và idempotency result
  atomic trong một transaction ngắn. Audit chỉ IDs/action/versions, không note,
  description, body, token/hash hoặc tên thật. External I/O không trong TX.
- 01B phải chọn và kiểm thử integrity thật cho typed target/scope, immutable
  conflict/provenance, active-case uniqueness và requestId. Không coi precheck
  Java hoặc nullable polymorphic id hiện tại là đủ; chưa chọn DDL/entity mới.
- Khóa theo protocol writer của clan/tree/Website/target; lấy scalar IDs rồi
  đọc lại sau khóa, không dùng entity stale từ persistence context. Không đặt
  một lock order toàn cục mới trước khi audit các writer tích hợp thực tế.
- Authorization có điểm quyết định rõ: request đã authorize có thể hoàn tất
  trước revoke theo thứ tự commit hợp lệ, nhưng request mới sau commit phải
  deny/redact. Review/create phải test cả hai thứ tự với hold/merge/authority
  mutation; không tuyên bố SQL SELECT thuần tự khóa writer.
- Không giữ report text như bản sao target để phục hồi nội dung đã erasure.
  Khi hold/removal, content bị chặn; xóa/scrub description/note/backup theo policy
  riêng, không khẳng định redaction response đồng nghĩa đã xóa dữ liệu lưu trữ.

| HTTP | Semantics / mã đề xuất (chưa implement) |
|---|---|
| 400 | REPORT_INVALID_INPUT / REPORT_UNSUPPORTED_TARGET / REPORT_UNSUPPORTED_ACTION; không echo giá trị nhạy cảm. |
| 401 | ACCESS JWT/caller ACTIVE không hợp lệ, theo security chain hiện có. |
| 403 | REPORT_REVIEW_FORBIDDEN cho reviewer ngoài quyền hoặc có conflict; owner quản trị chưa hợp lệ generic403. |
| 404 | RESOURCE_NOT_FOUND generic cho target không readable/cross-scope và report không thuộc principal/authorized clan. |
| 409 | REPORT_VERSION_CONFLICT / REPORT_TARGET_CHANGED / REPORT_STATE_CONFLICT / REPORT_ALREADY_OPEN / REPORT_REQUEST_REUSED / REPORT_TARGET_UNAVAILABLE / REPORT_ACTION_UNVERIFIABLE. |
| 415 | REPORT_INVALID_CONTENT_TYPE. |
| 429 / 503 | Quota được duyệt hết / policy-store không khả dụng; chưa có limiter implementation, không local fallback tự mở. |
| 500 | Lỗi server/DB khác được sanitize; không biến mọi DataIntegrityViolationException thành409. |

Thứ tự xử lý: security/strict syntax -> current caller/parent scope -> target/report
access -> conflict -> version/state/action. Caller không có scope không nhận
version/state/constraint details. DB409 chỉ với named constraint + vendor
SQLSTATE đã nhận diện và test; unknown DB error giữ server error chung.

## 8. Gate cho 01B và vận hành

| Gate | Trạng thái / việc cần làm |
|---|---|
| Bốn target + owner conflict fail-closed | Người dùng đã duyệt phạm vi01A; không tự suy đã triển khai. |
| Review chi tiết tám route, redaction/receipt, action/provenance và stale-review recovery | CONTRACT PROPOSED; review trước implementation. |
| Model/schema + named constraints/indexes + legacy classification | CHƯA TRIỂN KHAI; cần approval riêng, cả legacy và fresh lineage. Không sửa applied V1 hoặc migration cũ; không tự assign migration version hôm nay. |
| Legacy Report null/unknown scope/type/status/provenance | Không auto-trust/backfill owner/creator hoặc resolve; inventory/manual review riêng trước tiếp nhận vào trusted queue. |
| M01 người xử lý độc lập và chống trả đũa, kênh outsider/incident | CHỜ DUYỆT; owner-only hiện tại có thể không xử lý được phần lớn case. |
| M02 retention/scrub free text, subject withdrawal, backup-access/purge | CHỜ DUYỆT; không chọn thời hạn hoặc chứng minh erasure bằng hide. |
| M03 quota/durable capacity/transport body limits/log sanitization | CHỜ DUYỆT; 8192 parser characters không là production byte bound hoặc SLA. |
| M04 verified provenance/action reference policy và legacy recovery | CHỜ REVIEW; unknown provenance/action fail-closed, không chứng nhận độc lập từ một role label. |
| M05 real-policy staging/live rollout/FE | CHỜ DUYỆT; mock fixture PASS không mở real reporting/sharing/provider hoặc migration hiện tại. |

01B lập model/schema plan và xin duyệt trước phần cần schema, sau đó triển khai
slice tối thiểu trên DB test mới/mock. 01C kiểm thử ACL/redaction/current authority,
idempotency/transaction/integration; native PostgreSQL16/race và HTTP thật là gate
riêng. Không tạo FE, không gọi ngân hàng/SMS/email/storage thật để test Report.

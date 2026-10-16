# REPORT-01A - Ma trận acceptance dự kiến

Ngày: 2026-10-13. Contract: [nghiệp vụ/API](report-01a-business-api-contract.md).
Baseline thực chạy: [báo cáo01A](report-01a-implementation-report.md).

**Tất cả 60 case dưới đây là PLANNED, chưa implement/chưa chạy.** Baseline H2
hiện có không phải PASS cho các route Report chưa tồn tại. Không tạo test users
hoặc dữ liệu gia phả thật trong01A.

Fixture dự kiến: clan A/B, owner cũ/mới, ACTIVE member A/B, outsider, reporter đã
mất membership, bốn target có scoped IDs/slugs và các revision/provenance rõ.
Mọi tên/text là giả. Fixture cần phân biệt known conflict, UNKNOWN provenance
và eligible reviewer thật theo contract; không gán fake platform-admin, dùng
legacy member.user_id hoặc UPDATE owner để giả independence trong HTTP gate.
Storage/mail/Twilio/Goong/bank/notification external dùng mock.

Mỗi case kiểm HTTP thật và JSON/headers trong gate HTTP; integration kiểm thêm
DB sau commit/rollback, versions, report/history/audit/command rows. Không chỉ
assert status; lỗi không chứa email/phone/tên/credential/body/SQL hoặc target facts
ngoài projection được phép. Loại trừ plaintext description/note trong audit/log.

| ID | Scenario | HTTP / assertion cần đạt | Trạng thái |
|---|---|---|---|
| RP-01 | Thiếu/sai/expired/REFRESH JWT trên tám route |401; không DB mutation, không dữ liệu Report/target. | PLANNED |
| RP-02 | JWT của INACTIVE/BANNED/deleted user |401 cả own receipt và management; không side effect. | PLANNED |
| RP-03 | Member A báo Website published thuộc clan A |201; đúng receipt/principal/canonical scope, target không bị sửa. | PLANNED |
| RP-04 | Member A báo Post theo slug API content đang cung cấp |201; slug resolve đúng Website/clan; không cần mở id/version/author trong reader DTO. | PLANNED |
| RP-05 | Member A báo FamilyMember readable đúng tree |201; scope/version tại tiếp nhận do server cấp, không copy hồ sơ vào audit. | PLANNED |
| RP-06 | Member A báo ACCEPTED relationship readable cả hai endpoint |201; đúng edge/tree, không suy quan hệ từ tên hoặc chuyển endpoint. | PLANNED |
| RP-07 | Relationship RESTRICTED/unaccepted hoặc một endpoint private/archived |404 cho ordinary member; không edge/endpoint/count leak. | PLANNED |
| RP-08 | Member archived/merged/hold/đã gỡ định danh |404 lúc submit; không auto-redirect merged source, không tạo report target khác. | PLANNED |
| RP-09 | Foreign clan/tree/id hoặc slug chỉ thuộc clan B |404; target B và report/audit/command không thay đổi. | PLANNED |
| RP-10 | Outsider có PUBLIC read/grant/Donation, membership REMOVED/BANNED |404 khi submit; grant/donation không là membership hoặc quyền Report. | PLANNED |
| RP-11 | Client giả reporter/reviewer/owner/status/version |400 atomic; không impersonation hoặc mutation; current principal không thay đổi. | PLANNED |
| RP-12 | Unknown/duplicate fields, JSON array/null/malformed |400; không ghi row/audit/history dù field đầu hợp lệ. | PLANNED |
| RP-13 | Discriminator sai hoặc selectors lẫn loại, số dạng string/âm/overflow |400; không coercion, IDOR, lookup arbitrary table hoặc DB500 do input. | PLANNED |
| RP-14 | Unicode trim/boundary description, body bound, media type |Valid input đúng nội dung;400 với quá giới hạn/null/blank;415 với Content-Type không hợp lệ; không echo body. | PLANNED |
| RP-15 | Script/HTML/URL trong text |Plain text không thực thi hoặc fetch URL; DTO không embed/redirect; audit/log không copy text. | PLANNED |
| RP-16 | reasonCode không hợp target, OTHER, unknown/numeric enum |400 với invalid; OTHER không bypass scope; no automatic correction. | PLANNED |
| RP-17 | Error/headers/response allowlist |HTTP khớp ApiResponse.status; no-store/no-referrer; không target full body/User/contact/token/digest. | PLANNED |
| RP-18 | Reporter A đoán reportId của B hoặc GET own list |404 detail người khác; list/count chỉ receipt A, không reporterId filter. | PLANNED |
| RP-19 | Reporter đọc own submittedContent khi target vẫn readable |200 đúng submitted text/reference; không target profile, reviewer note hoặc báo cáo người khác. | PLANNED |
| RP-20 | Reporter bị removed/banned membership sau submit, user vẫn ACTIVE |200 own receipt tối thiểu; submittedContent vắng; không clan/target/reason/text qua paging/detail. | PLANNED |
| RP-21 | Target ẩn/hard-deleted/merged/erasure sau submit |200 own receipt + unavailable; không stale text/reference, không phục hồi target/source. | PLANNED |
| RP-22 | Owner queue/detail/history đúng clan và cross-clan |200 authorized scope/projection;403 outside owner;404 report foreign sau parent check; count đúng summary. | PLANNED |
| RP-23 | Null owner, INACTIVE owner hoặc principal không còn owner |Không management/review; caller inactive401, parent management403; own receipt không cấp lại quyền. | PLANNED |
| RP-24 | Legacy Report scope/type/status/provenance chưa xác minh |Không tự vào trusted content/review; legacy rows giữ nguyên, không auto RESOLVED/backfill. | PLANNED |
| RP-25 | LEADER/CO_LEADER/ELDER/client role tự xưng admin |403 review/queue; không dùng role label hoặc JWT authority giả để xử lý. | PLANNED |
| RP-26 | Owner review report do chính mình gửi |403 start/conclusion; report còn PENDING/REVIEWING, không tự xét. | PLANNED |
| RP-27 | Reviewer là creator/editor/publisher revision bị báo |403; immutable conflict context giữ; owner-written Website/Post có thể chờ độc lập. | PLANNED |
| RP-28 | concernsOwner=true hoặc client gửi false để xóa conflict |True bind server owner context; false không xóa conflict source;403 review khi liên quan. | PLANNED |
| RP-29 | FamilyMember/edge endpoint confirmed self link với reviewer |403 conflict; tên trùng/legacy user_id không chứng minh identity hoặc independence. | PLANNED |
| RP-30 | Provenance creator/editor/reviewer thiếu/UNKNOWN |Fail-closed start/conclusion403; không suy actor không liên quan từ audit vắng. | PLANNED |
| RP-31 | Owner đổi sau submit/start |Context cũ không reset; owner mới vẫn kiểm eligibility; owner cũ403; không implicit reassignment độc lập. | PLANNED |
| RP-32 | Conflicted owner xem queue/detail/history |Chỉ summary/receipt, không reporter identity/description/internal notes; history404; own route không thành reviewer. | PLANNED |
| RP-33 | Eligible owner start PENDING với known independent provenance |200 REVIEWING, report version+1, một history/audit/context; target unchanged. | PLANNED |
| RP-34 | Hai start cùng version, connection/TX độc lập |Một200/một409; một transition/version/history, không deadlock/500 hoặc duplicate claim. | PLANNED |
| RP-35 | RESOLVED ACTION_VERIFIED với reference/chuỗi revision đã kiểm chứng |200 RESOLVED kể cả revision thay đổi do action hợp lệ; current version khớp, actor khắc phục khác reviewer; không domain mutation trong conclusion. | PLANNED |
| RP-36 | REJECTED với outcome hợp lệ và note bắt buộc |200 REJECTED; reporter chỉ safe outcomeCode, không internal note; không ban reporter. | PLANNED |
| RP-37 | PENDING conclude trực tiếp hoặc sửa terminal/start terminal |409; status/version/history/target không đổi; không reopen/withdraw/delete ngầm. | PLANNED |
| RP-38 | expectedVersion thiếu/âm/sai kiểu hoặc stale |400 syntax;409 stale khi đã authorized; không state/version leak cho outsider. | PLANNED |
| RP-39 | Target đổi revision ngoài action đã kiểm chứng sau start, gồm alias-only version change |409 target changed; không xét revision mới hoặc restart review âm thầm; old context giữ, không bypass open-case uniqueness. | PLANNED |
| RP-40 | Toàn bộ submit/start/reject/resolve trên bốn target |Target versions/content/publication/graph/money/media không đổi chỉ vì Report command. | PLANNED |
| RP-41 | Action reference sai type/scope/tree/version/không approved |400 unsupported hoặc409 unverifiable; không tin URL/comment/auditId client tùy ý. | PLANNED |
| RP-42 | Report trùng/invalid edge/privacy hoặc báo hàng loạt |Không automatic merge/delete/graph fix/PII erase/refund; các domain workflow vẫn có ACL/version riêng. | PLANNED |
| RP-43 | requestId replay cùng semantic payload rồi mất target ACL |200 cùng reportId, không thêm row/audit; response redacted hiện tại, không replay text đã cache. | PLANNED |
| RP-44 | requestId reuse khác target/reason/description/concernsOwner |409 generic, original immutable; không overwrite text/context hoặc lộ payload cũ. | PLANNED |
| RP-45 | Hai create khác key cùng reporter/canonical target đang open |Một201/một409; DB active uniqueness thật bảo đảm, không chỉ precheck Java. | PLANNED |
| RP-46 | Hai reporter khác nhau cùng readable target |Mỗi actor có receipt riêng; không dedup/lộ ai đã báo hoặc report của actor khác. | PLANNED |
| RP-47 | Gửi lại sau case terminal, quota policy/store thiếu hoặc hết |Case mới chỉ khi policy cho phép;429 cap/503 unavailable, không reset quota hoặc mở local fallback. | PLANNED |
| RP-48 | Own/owner lists có cả available/blocked/held/foreign cases |Content/count/totalPages/last cùng principal/clan/status/projection; receipt count không làm lộ target facts. | PLANNED |
| RP-49 | Paging ổn định, timestamp trùng, size/query/sort/offset overflow |submittedAt DESC,id DESC/history id ASC; không miss/duplicate trên data đứng yên;400 invalid/bound đã chốt01B. | PLANNED |
| RP-50 | Submit/read với Post hide/Website unpublish, cả hai commit orders |Authorize trước writer theo boundary hợp lệ; sau writer commit không nội dung cũ qua Report; không target mutation. | PLANNED |
| RP-51 | Submit với member merge trên hai TX, cả hai orders |Không đổi source ID client sang target; case accepted-before giữ provenance, subsequent receipt unavailable; no stale reference. | PLANNED |
| RP-52 | Read/replay/history với privacy hold/removal và storage mock outage |Hold committed vẫn che text/references; không restore/scrub false completion; retained storage risk ghi riêng. | PLANNED |
| RP-53 | Start/conclude với caller deactivation đồng thời |Hai orders hợp lệ theo locks/current authority; không review do inactive actor sau authority boundary; no deadlock/500. | PLANNED |
| RP-54 | Start/conclude với owner change/target provenance update |Owner cũ không ghi sau điểm thu hồi; version/context không mất, owner mới chưa đủ eligibility vẫn blocked. | PLANNED |
| RP-55 | Conclusion với privacy hold hoặc target delete đồng thời |Target unavailable/version guard đúng theo commit order, không ACTION_VERIFIED giả, không restore private data. | PLANNED |
| RP-56 | Known unique/FK violation và unrelated DB exception |409 chỉ named constraint/SQLSTATE nhận diện; unrelated500 sanitize, không log PII/SQL hoặc nuốt exception. | PLANNED |
| RP-57 | Inject audit/history/idempotency write failure |Toàn command rollback; không report transition riêng hoặc side effect target; retry không replay success giả. | PLANNED |
| RP-58 | DB integrity bypass Java + dependency delete race |Constraint thật từ schema01B chống wrong scope/open duplicate; no orphan/cascade mất report/history; lineage legacy/fresh test riêng. | PLANNED |
| RP-59 | Native PG16 races/timezone/fixture guard |Independent physical connections/TX, latch/barrier bounded, không sleep/outer TX; UTC/Asia time semantics; H2 PASS không PG PASS. | PLANNED |
| RP-60 | Real HTTP + retained-row restore + operational closure |curl -w đo status/parse JSON/header; auth qua HTTP/mock verification; restore giữ blocked/history/versions; real policy/provider/live DB/FE chưa approved thì NOT TESTED. | PLANNED |

## Gate triển khai sau01A

- Unit/integration cho strict parser, target adapter, ACL/redaction/receipt và
  conflict/provenance policy. Không dùng mocked authorization trả true cho suite
  security hoặc seed "độc lập" bằng role/client ownership claim.
- Focused AUTH/Website/FamilyMember/Relationship/Proposal/Privacy/Lifecycle giữ
  behavior cũ; full clean install UTC/halt-DDL. Count đọc từ XML và Maven summary,
  không ấn định số pass hoặc cộng focused vào full.
- Schema01B cần approval riêng; PostgreSQL16 chỉ DB TEMP mới có guard. Constraint
  SQLSTATE native và race không được thay bằng H2 MODE=PostgreSQL. Provider mock.
- HTTP gate chỉ sau cả hai fake accounts login200 đúng identity, không SQL sửa
  emailVerified/passwordHash; không in JWT/PII. Không restart backend IntelliJ.
- Review capacity/retention/provenance/independent reviewer/outsider escalation và
  live-policy gate riêng. Không coi 60 PLANNED hoặc baseline regressions là feature PASS.

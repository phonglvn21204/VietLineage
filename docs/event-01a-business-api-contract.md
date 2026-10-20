# EVENT-01A - Nghiệp vụ và hợp đồng API sự kiện

Ngày: 10/10/2026. Source đối chiếu: `985bb692b8fd275086d4c7160f1f2c0c524c414d`.

**Trạng thái mới nhất 11/10:** xem [EVENT-02 backend](event-02-backend-report.md)
cho baseline DB mới, preview/tạo lịch giỗ DRAFT và nhắc IN_APP. Bảy endpoint
Event/DTO/ACL/lifecycle của MVP dưới đây giữ nguyên. Các đoạn chưa triển khai,
NOT TESTED hoặc chưa có delivery ở dưới là ghi chép tại thời điểm 01A-01E.1,
không phủ định kết quả và phạm vi mới trong báo cáo 02.

**Trạng thái: hợp đồng cho implementation, chưa có API Event hoạt động.** EVENT-01A chỉ tạo tài liệu; các field, enum, route và errorCode mới dưới đây chưa được triển khai hoặc kiểm thử. Không sửa ERD, Java, configuration, migration hoặc database trong task này.

**Cập nhật implementation 10/10:** dòng trạng thái trên mô tả thời điểm chốt 01A. Model 01B và API/ACL/lifecycle 01C đã triển khai; focused H2 01C **282/282 PASS**, chi tiết tại [báo cáo 01C](event-01c-implementation-report.md). [01D](event-01d-implementation-report.md) đã kiểm range/reference/concurrency H2, full **1043/1043 PASS** tại thời điểm đó. [01E](event-01e-verification-report.md) đã chạy PG18.1 thật: focused **350/350**, full **1043/1043**, range UTC/Asia **16/16** mỗi lượt; standalone curl **48/48 PASS** qua backend test riêng, không MockMvc. Sửa finder Event khóa scalar trước hydration để tránh follow-on locking/deleted-row false conflict. **Chưa chốt toàn bộ 01E:** H2 full cuối **1043/1043 PASS** nhưng regression trước và JDBC thuần đã tái hiện FK orphan trên 2.2.224; thí nghiệm riêng 2.5.252 cũng gặp lỗi. Một lượt xanh không giải quyết rủi ro concurrency này. PG16/PG17 và migration triển khai vẫn chưa verify; không đồng nhất 48 case curl với 48 specification hoặc bulk-mark nghiệm thu PASS.

## 1. Bằng chứng hiện tại và cách đọc diagram

**Cập nhật verification 11/10 - [01E.1](event-01e1-test-strategy-and-schema.md):** PostgreSQL **16.15** focused **350/350**, full clean install **1043/1043** gồm đủ 31 case concurrency, range Asia **16/16**, curl **48/48 PASS / 77 requests**. H2 fast subset **1012/1012** loại công khai suite 31 case; H2 FK anomaly không được sửa hoặc coi là full H2 ổn định. Không đổi hợp đồng/API/quyền/business logic trong 01E.1. Các trạng thái PG16 NOT TESTED/01E chưa chốt ở đoạn lịch sử 10/10 phía trên được thay bằng bằng chứng PG16 riêng này; PG17/rollout vẫn chưa kiểm. V1 hiện tại vẫn cần task baseline riêng trước cold-start DB mới PG16, không dùng rehearsal làm migration production. Bảng dưới ghi source ở thời điểm 01A, không phải inventory implementation sau 01C.

| Bằng chứng | Hiện trạng đã đọc từ source | Hệ quả |
|---|---|---|
| `module/event/entity/Event.java` | Có clan, organizer là User, relatedMember, location, name, description, LocalDateTime startTime/endTime, notificationRules, donations và mediaAssets | Tái sử dụng Event, không tạo entity song song |
| `module/event/repository/EventRepository.java` | Chỉ bổ sung existsByLocationId; chưa có Controller/Service/DTO/Mapper Event | CRUD, ACL, lifecycle và truy vấn lịch còn phải làm |
| `module/clan/service/ClanAuthorization.java` | Nguồn quyền ghi là persisted clan.owner_id; principal là Long userId | Không dùng role label hoặc organizer để cấp quyền |
| `module/familytree/support/FamilyTreeAuthorization.java` | Owner/ACTIVE membership; member có visibility và archive | Event phải giữ phạm vi clan và quyền dữ kiện liên quan |
| `module/location/service/impl/LocationServiceImpl.java` | Owner CRUD; PRIVATE chỉ owner; Event tham chiếu chặn xóa Location | Không bypass Location ACL hoặc phá deletion guard |
| `module/familytree/service/impl/MemberLifecycleServiceImpl.java` | Merge chuyển reference relatedEvents từ source sang target | Không làm mất hoặc ghi đè reference khi thêm API Event |
| `module/familytree/service/impl/MemberPrivacyServiceImpl.java` | Erasure xóa nội dung định danh Event và tách media | API mới không được phục hồi dữ liệu qua stale update |
| `docs/genealogy-search-api-contract.md` | deathAnniversary độc lập deathDate; scheduling NOT_SCHEDULED | Không tự sinh Event hoặc chuyển lịch âm trong MVP |
| `module/notification/entity/*` | Có model, chưa có scheduler/service gửi nhắc | NotificationRule không chứng minh reminder đã hoạt động |

Diagram thể hiện Event liên quan Clan, Location, FamilyMember, NotificationRule, Donation, Media và ClanMembership. Cạnh Event-ClanMembership không có thuộc tính/use case để xác định organizer hay người tham dự. **MVP giữ organizer là User theo code; không tự thêm RSVP, attendee hoặc membership FK.** Chủ dự án cập nhật ERD ở task được giao riêng.

Context diagram có Google Maps, nhưng code hiện dùng Location và Goong proxy. Event không tạo provider bản đồ mới, không gọi Goong để tự điền hoặc cập nhật Location. Các mũi tên nội dung công khai không tự cấp quyền Guest đọc Event.

Báo cáo codebase ngày 16/09 là nguồn lịch sử; khi khác với source/memory mới, dùng source hiện tại. Không đưa entity BRANCH, chiId hoặc quyền trưởng chi vào Event.

## 2. Phạm vi đã chọn cho MVP

Đây là các quyết định thiết kế của EVENT-01A, không phải khẳng định diagram đã quy định các chi tiết này.

- Một Event thuộc đúng một Clan; clan không thay đổi sau tạo.
- Sự kiện một lần theo ngày dương lịch: giỗ/kỷ niệm, họp họ, hoạt động họ tộc hoặc khác.
- EventType: `MEMORIAL`, `CLAN_MEETING`, `CLAN_ACTIVITY`, `OTHER`. Đây là nhóm kỹ thuật khởi đầu, không đại diện mọi tập quán dòng họ.
- EventStatus: `DRAFT`, `PUBLISHED`, `CANCELLED`. Không có public visibility trong MVP.
- Owner quản lý; tài khoản ACTIVE có membership ACTIVE được đọc sự kiện đã công bố, gồm thông tin hủy của sự kiện từng công bố.
- relatedMember/location là tùy chọn. Không suy một tài khoản User là người trong gia phả, không tạo consent hoặc quan hệ huyết thống từ organizer.
- Chưa có recurrence, all-day, RSVP, guest sharing, notification delivery, upload/link media, donation/payment API hoặc FE.
- `MEMORIAL` không tự suy người đã mất, ngày mất, lịch âm hoặc năm mất. Ngày dương do owner nhập cho lần tổ chức này không ghi ngược vào deathAnniversary.

## 3. Permission matrix và thứ tự kiểm tra

| Caller | List/detail DRAFT | List/detail PUBLISHED/CANCELLED | Create/PATCH/publish/cancel/delete |
|---|---|---|---|
| Không JWT/JWT sai/hết hạn/User INACTIVE | 401 | 401 | 401 |
| Persisted owner, User ACTIVE | Được, trừ privacy hold | Được, trừ privacy hold | Được theo lifecycle/version/reference |
| User ACTIVE + membership ACTIVE, không owner | Không thấy; detail 404 | Được nếu toàn bộ điều kiện quyền Event đạt | 403 |
| PENDING/BANNED/REMOVED/INACTIVE membership, người ngoài | List/detail 404 | List/detail 404 | 403 |
| Clan owner_id NULL | List/detail 404 | List/detail 404 | 403 |

Owner không bắt buộc có membership ACTIVE để có quyền owner. Organizer và nhãn LEADER/CO_LEADER/Contributor/Platform Administrator không tự cấp quyền. Không backfill owner từ role.

Thứ tự service: xác thực caller -> tìm clan -> kiểm quyền clan -> tìm Event theo cả eventId và clanId -> kiểm quyền dữ kiện liên quan -> kiểm version/lifecycle -> validate candidate -> ghi/flush. Clan không tồn tại trả 404. Caller không có quyền ghi trả 403 trước lookup Event/reference, không để status khác nhau tiết lộ Event có tồn tại hay không. JSON sai cú pháp có thể trả 400 trước service; lỗi không echo giá trị body.

Với đọc, lọc quyền trong truy vấn trước sort/page/count, không tải cả danh sách rồi lọc Java. Event ID thuộc clan khác và Event không được xem đều trả 404 cùng thông báo chung. Thành viên lọc status=DRAFT nhận trang rỗng, không thấy tổng số bản nháp. Mọi request kiểm lại membership, không tin quyền từ token cũ hoặc cache.

## 4. Quyền của reference và nội dung sự kiện

- Khi tạo/sửa liên kết: Location phải thuộc clan path; FamilyMember.familyTree.clan phải thuộc clan path. Sai/không tồn tại trả 400 `INVALID_EVENT_REFERENCE` chung sau khi owner đã được xác thực, không trả tên hoặc dữ liệu clan khác.
- Draft có thể dùng Location PRIVATE hoặc FamilyMember RESTRICTED mà owner được quản lý. Không được tạo/gắn mới hồ sơ archived, mergedInto, erasurePending hoặc đã erased; owner chọn canonical member đang hợp lệ, không tự đổi ID do client gửi.
- Publish và PATCH trên PUBLISHED chỉ cho reference có thể chia sẻ: Location PUBLIC/MEMBERS_ONLY; FamilyMember MEMBERS_ONLY, không archived/merged/privacy hold/erased. Không đủ điều kiện trả 409 `EVENT_REFERENCE_NOT_SHAREABLE`, không tự đổi visibility của reference.
- Nếu reference bị hạn chế sau publish, **ẩn toàn bộ Event đối với thành viên**, kể cả name, description, ID và count. Chỉ bỏ field reference không đủ vì tiêu đề/nội dung có thể chứa thông tin người/địa điểm đó. Owner vẫn được xem trừ privacy hold.
- Reference legacy khác clan không được hiện trên API, kể cả owner; cần xử lý thủ công riêng, không silently reparent. Việc kiểm quyền theo clan áp dụng trước count.
- Khi relatedMember ở erasurePending hoặc đã erased: API Event không trả nội dung, list loại bỏ và detail 404 cho mọi caller. Normal Event mutation của owner bị chặn 409 `EVENT_PRIVACY_HOLD`, kể cả yêu cầu detach, để không vượt quy trình erasure. Giữ reference phục vụ privacy workflow hiện có.
- DTO không embed UserResponse/FamilyMemberResponse/LocationResponse. Chỉ trả IDs tối thiểu đã được phép xem; không email, phone, passwordHash, userId legacy của member, evidence hoặc URL media.
- Name/description là plain text, không render HTML; không log body/tên/reference riêng tư. Owner chịu trách nhiệm nội dung tự nhập; ACL reference không phải bộ phát hiện PII trong free text hoặc bảo đảm xóa hết bản sao bên ngoài.
- Response Event có `Cache-Control: no-store`; không bật lại cache.

## 5. Lifecycle, xóa và concurrency

| Thao tác | Điều kiện | Kết quả |
|---|---|---|
| Create | Payload hợp lệ, owner | DRAFT; organizer lấy từ principal |
| PATCH DRAFT | Version khớp, candidate hợp lệ | Giữ DRAFT, version tăng |
| Publish | DRAFT + startTime + reference chia sẻ được | PUBLISHED, version tăng |
| PATCH PUBLISHED | Version khớp, vẫn đủ điều kiện publish | Giữ PUBLISHED, version tăng |
| Cancel | PUBLISHED + version khớp | CANCELLED, giữ ngày và references |
| PATCH/publish CANCELLED, publish PUBLISHED, cancel DRAFT/CANCELLED | Không có transition hỗ trợ | 409 EVENT_STATE_CONFLICT |
| DELETE | DRAFT + version khớp + không có dữ liệu phụ thuộc | 204, xóa Event |

Không có unpublish/restore/hoàn thành thủ công. Sự kiện quá ngày vẫn PUBLISHED; thời gian đã qua không làm mất lịch sử. Cho phép owner nhập ngày quá khứ, không thêm luật cấm không có cơ sở nghiệp vụ.

Delete bị chặn nếu có Donation, NotificationRule hoặc event_media, kể cả rule disabled/donation failed: 409 `EVENT_IN_USE`. Không cascade xóa tài chính, rule, asset hoặc object cloud. FK từ Event tới clan/location/member/organizer là reference đi ra, tự nó không cấm xóa draft; không xóa các đối tượng đó. Delete PUBLISHED/CANCELLED trả EVENT_STATE_CONFLICT, sử dụng cancel cho sự kiện đã công bố.

Mọi mutation sau create nhận expectedVersion bắt buộc, số nguyên không âm. Version không khớp trả 409 EVENT_VERSION_CONFLICT; kiểm version trước transition. Ghi dùng @Version và flush; lỗi optimistic locking cũng cùng code. Không đảm bảo POST create idempotent trong MVP: client không tự retry mù khi timeout, cần đối chiếu dữ liệu trước tạo lại.

Transaction phải tái kiểm reference khi ghi, không chỉ Java pre-check ngoài transaction. EVENT-01D phải chứng minh thứ tự khóa tương thích với tree lock của merge/erasure và bảo vệ reference khi Location đổi visibility/xóa. Nếu chạm nhiều cây, khóa theo ID tăng dần trước khóa Event; không dùng JVM synchronized để thay DB lock. Không áp một thứ tự khóa chưa đối chiếu flow hiện có.

Implementation 01E: Event row được khóa bằng native scalar SELECT FOR UPDATE rồi mới hydrate entity, vẫn theo tree ID tăng dần -> Event -> Location. PG delete thắng khiến contender nhìn record đã mất và trả 404, không nạp Event trước follow-on lock. Lỗi FK concurrent delete/insert của H2 được giữ thành failure trong test, không đổi contract cho phép orphan.

Merge source->target tiếp tục chuyển Event reference như hiện tại; API không nhận source archived như một canonical member mới. Merge/erasure thay Event phải làm request version cũ conflict, không để PATCH sau đó hoàn nguyên name/description/reference/media đã được bảo vệ. Không coi thêm @Version riêng Event là đủ nếu chưa test các mutation từ module khác.

## 6. Thời gian và validation

MVP dùng thời gian dân sự Việt Nam theo zone **Asia/Ho_Chi_Minh** cố định, không lấy timezone JVM. Đầu vào startTime/endTime là ISO local datetime `yyyy-MM-dd'T'HH:mm:ss`, chính xác đến giây, không có offset/Z hoặc phần thập phân; response của dữ liệu mới cùng format và trả `timeZone: "Asia/Ho_Chi_Minh"`. Giới hạn biểu diễn đầu vào là năm 0001-9999. Event giữ kiểu LocalDateTime hiện có; không chuyển UTC/Instant ngầm hoặc đoán timezone của dữ liệu cũ. SQL cũ dùng timestamp(6): nếu có dữ liệu legacy với phần thập phân giây, response giữ nguyên độ chính xác đó để owner rà soát, không cắt mất hoặc tự đổi dữ liệu; owner phải gửi thời gian hợp lệ có chủ đích khi sửa candidate. Envelope timestamp/createdAt/updatedAt dùng convention auditing hiện tại, không dùng để tính thời điểm diễn ra.

| Field | Create | PATCH |
|---|---|---|
| name | Bắt buộc, trim, 1-255 ký tự, không trắng/ký tự điều khiển | Omitted giữ; null/trắng trả 400 |
| description | Tùy chọn, tối đa 5000 ký tự; null/trắng thành null; cho phép xuống dòng/tab, không control khác | Omitted giữ; null/trắng clear |
| type | Omitted mặc định OTHER; explicit null/sai enum 400 | Omitted giữ; null/sai enum 400 |
| startTime | Tùy chọn trong draft | Omitted giữ; null chỉ cho DRAFT |
| endTime | Tùy chọn | Omitted giữ; null clear |
| relatedMemberId/locationId | Tùy chọn/null, positive integer | Omitted giữ; null detach nếu không privacy hold |
| expectedVersion | Không nhận | Bắt buộc, integer >=0; boolean/string/decimal/null không hợp lệ |

endTime chỉ có khi startTime có; endTime phải lớn hơn startTime. endTime=null nghĩa là một mốc thời gian, không phải kéo dài vô hạn. PATCH phải validate trạng thái hợp nhất trước khi sửa managed entity; chỉ expectedVersion mà không có field chỉnh sửa trả 400. Không tự truncate name/description/date hoặc coercion kiểu JSON.

Allowlist create: name, description, type, startTime, endTime, relatedMemberId, locationId. PATCH thêm expectedVersion. Reject field lạ/nhạy cảm như clanId, organizerId, status, version, visibility, timeZone, recurrence, mediaAssetIds, donationIds, notificationRules; reject JSON không phải object. Publish/cancel chỉ nhận expectedVersion. Không ghi từng phần khi request sai.

## 7. Routes và response

Base: `/api/v1/clans/{clanId}/events`. clanId/eventId positive integer; JSON Content-Type application/json.

| Method + suffix | Request | Success |
|---|---|---|
| POST collection | Create allowlist | HTTP 201, ApiResponse.created(EventResponse) |
| GET collection | Query ở mục 8 | HTTP 200, ApiResponse<PageResponse<EventSummaryResponse>> |
| GET /{eventId} | Không query hỗ trợ | HTTP 200, ApiResponse<EventResponse> |
| PATCH /{eventId} | PATCH allowlist + expectedVersion | HTTP 200, EventResponse |
| POST /{eventId}/publish | {"expectedVersion": n} | HTTP 200, EventResponse |
| POST /{eventId}/cancel | {"expectedVersion": n} | HTTP 200, EventResponse |
| DELETE /{eventId} | Query expectedVersion=n; không body | HTTP 204, body rỗng |

EventResponse allowlist: id, clanId, organizerId, name, description, type, status, startTime, endTime, timeZone, relatedMemberId, relatedTreeId, locationId, version, createdAt, updatedAt. Nullable field có thể omitted theo convention NON_NULL; client không coi field vắng là reference đang được che. EventSummaryResponse dùng cùng scalar fields nhưng không description. relatedTreeId do server suy từ member được phép xem, không do client nhập.

Tái sử dụng common ApiResponse/PageResponse; status trong envelope phải khớp HTTP. PageResponse: content, pageNumber, pageSize, totalElements, totalPages, last; count chỉ dữ liệu caller được xem. Không trả collection entity, nội dung donation/rule/media hoặc total toàn clan trước ACL.

Ví dụ IDs hoàn toàn giả, không seed DB:

```json
{
  "name": "Họp họ định kỳ",
  "description": "Nội dung tổng hợp hoạt động của dòng họ.",
  "type": "CLAN_MEETING",
  "startTime": "2026-11-15T09:00:00",
  "endTime": "2026-11-15T11:00:00",
  "locationId": 900002
}
```

```json
{
  "expectedVersion": 2,
  "startTime": "2026-11-22T09:00:00",
  "endTime": "2026-11-22T11:00:00",
  "relatedMemberId": null
}
```

## 8. Danh sách và lịch

Chỉ nhận page (mặc định 0, >=0), size (20, 1-100), type, status, from, to. Enum đúng tên/case; blank/sai enum/parameter lạ trả 400. Không nhận sort hoặc q trong MVP. Từ chối query parameter trùng để tránh diễn giải khác nhau.

from/to dùng cùng format/zone của startTime; phải cùng có hoặc cùng không và from < to. Không tự mở rộng to tới cuối ngày. Với range, startTime không null và:

```text
endTime != null: startTime < to AND endTime > from
endTime == null: startTime >= from AND startTime < to
```

Khoảng truy vấn là [from,to); khoảng sự kiện có end cũng là [start,end). Trả sự kiện bắt đầu trước range nhưng còn diễn ra trong range. Không có range: draft chưa có ngày vẫn có thể xuất hiện cho owner. Sort ổn định startTime ASC NULLS LAST, id ASC, áp dụng sau ACL và filter, trước page/count; chuẩn hóa NULLS LAST cho cả H2/PostgreSQL, không phụ thuộc default khác nhau của DB.

Owner list mặc định cả ba status. Member list mặc định PUBLISHED/CANCELLED, intersect với status filter và quyền reference. Hủy không xóa sự kiện từng công bố khỏi lịch để người đọc biết đã hủy. Không có endpoint /calendar riêng vì collection range đáp ứng cùng nhu cầu.

## 9. HTTP errors

| HTTP | Code/điều kiện | Contract |
|---|---|---|
| 400 | INVALID_EVENT_REQUEST | Body/query/type/date/range không hợp lệ, không trả rejectedValue |
| 400 | INVALID_EVENT_REFERENCE | Reference không tồn tại/khác clan/không thể gắn mới; không mô tả người thật |
| 401 | Theo security handler hiện có | Không tạo code giả cho JWT; không lookup Event |
| 403 | Theo common access-denied hiện có | Không owner ghi hoặc clan không có trusted owner |
| 404 | Theo common not-found hiện có | Missing/cross-clan/không được đọc đều thông báo chung |
| 409 | EVENT_VERSION_CONFLICT | expectedVersion hoặc optimistic-lock conflict |
| 409 | EVENT_STATE_CONFLICT | Transition/edit/delete không hợp lệ theo lifecycle |
| 409 | EVENT_REFERENCE_NOT_SHAREABLE | Publish/PATCH published chưa đạt quyền chia sẻ reference |
| 409 | EVENT_PRIVACY_HOLD | Owner mutation liên quan member đang hold/erased |
| 409 | EVENT_IN_USE | Draft có Donation/NotificationRule/event_media hoặc race FK đã nhận diện |
| 500 | Lỗi không nhận diện | Không biến mọi DataIntegrityViolation thành 409 |

Các code Event là thiết kế mới, sẽ dùng module-scoped exception/handler nếu cần; common giữ lỗi dùng chung. Chỉ dịch lỗi DB theo đúng named constraint/SQLSTATE và thao tác đã kiểm chứng; log metadata, không raw SQL/body/secret/PII. Không thêm endpoint live external để chứng minh task này.

## 10. Kế hoạch implementation và gate schema

| Task | Deliverable |
|---|---|
| EVENT-01A | Hợp đồng này và ma trận acceptance; chỉ tài liệu |
| EVENT-01B | Type/status/version và DTO/Mapper/model validation; kế hoạch schema tương thích, model tests |
| EVENT-01C | Controller->Service->Impl->Repository CRUD/lifecycle, ACL SQL, allowlist/atomic patch |
| EVENT-01D | Range query, merge/erasure/location integration và concurrency theo DB lock |
| EVENT-01E | Regression H2, PostgreSQL test riêng và curl HTTP E2E; report môi trường riêng |
| EVENT-02A | Converter lịch Việt đã kiểm chứng, policies tháng nhuận/ngày 30, occurrence identity/idempotency |
| EVENT-02B | Rule/preferences/durable jobs/claim/dedup/retry/cancel; IN_APP trước provider ngoài |
| EVENT-03 | Calendar/list/form/detail FE trong repo FE được giao riêng |

Không tạo lại package layer toàn cục. Nghiệp vụ Event ở module/event; notification delivery thuộc module/notification. Controller chỉ inject service interface; helper ACL/validation ở support; DTO độc lập entity/internal model, mapper MapStruct; import tường minh, không cache.

**Gate trước EVENT-01B:** xác minh schema/Flyway history trên database test được duyệt và tình trạng deploy V1. Base chưa deploy không cộng dồn V2/V3 tùy tiện; V1 đã apply/deploy không sửa/xóa/repair checksum. DB có history khác phải có kế hoạch migration riêng theo `docs/genealogy-schema/README.md`. Giữ postgres Flyway + ddl-auto=validate, không dùng update/automatic baseline để che lỗi. Chưa áp migration hoặc tự kết nối DB thật trong EVENT-01A.

Dữ liệu Event cũ không có type/status/version: kế hoạch upgrade phải giữ name/description/references/time nguyên trạng, phân loại OTHER/DRAFT và version khởi tạo có chủ đích; không tự publish, không đoán lịch âm/timezone, không tự loại bỏ record sai. Publish chỉ sau owner rà soát, validation và xác nhận. Đây là yêu cầu migration tương lai, chưa backfill.

Không sửa hoặc gọi Storage/S3/R2/Goong/Twilio/email thật để làm Event MVP. Các test upstream phải mock, credential không ghi vào tài liệu/log. Full suite chỉ chạy DB test/H2; không chiếm hoặc restart backend IntelliJ.

EVENT-01A hoàn thành khi nguồn hiện tại được đối chiếu, mỗi route có ACL/payload/status/lifecycle, timezone và reference privacy rõ ràng, acceptance map đủ và baseline build được báo đúng. Completion này **không** nghĩa CRUD/calendar/lunar/reminder đã PASS. Số case dự kiến ở ma trận không phải số test đã chạy.

## 11. Kiểm tra thực tế của EVENT-01A

- Đã tạo contract và [48 acceptance case PLANNED](event-01a-acceptance-tests.md); kiểm ID không trùng, link nội bộ, whitespace, conflict marker và code fence đạt.
- Ngày 10/10/2026 chạy `mvn clean install "-Duser.timezone=UTC" "-Dspring.jpa.properties.hibernate.hbm2ddl.halt_on_error=true"` với các override chỉ trong tiến trình Maven: profile default, H2 in-memory, driver H2, Flyway false và ddl-auto update theo môi trường H2 hiện có. Không đổi file config hoặc profile postgres.
- Surefire XML: **758 tests, 73 suites, 0 failures, 0 errors, 0 skipped**; Maven exit 0, **BUILD SUCCESS**. Log không có marker Error executing DDL/CommandAcceptanceException. Đây là baseline code hiện có, không phải test Event API mới.
- Credential external để trống trong tiến trình test, mail host loopback; automated suite dùng mock. Không gửi SMS/email hoặc gọi Goong/storage live, không chạy PostgreSQL, không restart/kill backend IntelliJ.
- Chỉ đổi tài liệu và memory.md; không sửa Java/ERD/schema/database, không commit/push. research/ giữ nguyên untracked. EVENT-01B chưa bắt đầu.

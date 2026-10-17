# CLAN-WEB-01B - API Website PRIVATE đã triển khai

Ngày: 12/10/2026. [Schema plan](clan-web-01b-model-schema-plan.md), [verification report](clan-web-01b-implementation-report.md). Chỉ source và DB test mới được verify, chưa deploy/restart backend IntelliJ hoặc áp migration DB đang dùng.

**Sau 01B:** nguoi dung da duyet Post schema01C, xem [nine Post routes](clan-web-01c-api-contract.md). Six routes01B va ket qua ben duoi la scope01B; current release can legacyV6/freshV3/guardtarget3, khong dung bootstrap-only target1. Khong lay gate01B thay ket qua01C.

## Sáu route hiện có

Prefix `M=/api/v1/clans/{clanId}/website`. Tất cả cần JWT ACCESS hợp lệ và user ACTIVE; Content-Type application/json cho ghi. Mọi response Website có Cache-Control:no-store và Referrer-Policy:no-referrer, kể cả auth failure.

| Method/path | Quyền | Success |
|---|---|---|
| POST M | Current owner_id |201 WebsiteManagementResponse; một website/clan |
| GET M | Current owner_id |200 management, kể cả chưa publish |
| PATCH M | Current owner_id |200 management; chỉ website unpublished |
| POST M/publish | Current owner_id |200 management; PRIVATE/DEFAULT và attestation |
| POST M/unpublish | Current owner_id |200 management; stop content, không xóa dữ liệu |
| GET M/content | Owner hoặc ACTIVE member đúng clan |200 WebsiteContentResponse, chỉ publication hợp lệ |

Không có Post/AccessCode/guest/public/upload API mới. Role LEADER/CO_LEADER/MEMBER không cấp quyền viết. Owner không cần membership; member cần ACTIVE membership. Null/inactive/changed owner hoặc thiếu provenance publication trả404 ở content. Owner cũ quản trị trả403, JWT user không ACTIVE trả401.

## Payload

CREATE (chỉ dữ liệu giả trong ví dụ):

```json
{"slug":"synthetic-clan","title":"Website thử nghiệm","description":"Giới thiệu thử nghiệm"}
```

slug lowercase ASCII3..63, title1..255, description1..5000; optional theme=DEFAULT và visibility=PRIVATE. Slug bất biến. Không server generate slug từ tên clan. Metadata plain text, không HTML render/fetch/legacy media URL.

PATCH dùng version mới nhất trả về từ server, không mặc định version của hồ sơ cũ:

```json
{"version":0,"title":"Tiêu đề thử nghiệm mới"}
```

Field omission giữ nguyên; title/description/theme/visibility null không được chấp nhận. theme chỉ DEFAULT, visibility chỉ PRIVATE; không làm audience change trong01B. Payload phải thay đổi title/description/theme thật; empty/no-op400. Website đang published409, phải unpublish trước sửa.

PUBLISH:

```json
{"version":1,"acknowledgeAudienceDisclosure":true}
```

Đây là owner attestation, không consent của mọi người được nhắc trong text. Metadata hợp lệ, PRIVATE/DEFAULT, published owner/time/audience epoch được server ghi. Legacy flag true không tự có provenance; owner unpublish/review/publish mới được reader đọc. Legacy slug không hợp lệ cần recovery riêng, không đổi slug qua PATCH.

UNPUBLISH:

```json
{"version":2}
```

Tăng version/accessEpoch một lần; audienceEpoch không đổi. Giữ metadata/publication history và mọi Post/AccessCode row; không cascade/purge/restore grant. State đã unpublished hoặc stale version409. GET không nhận body/query; unknown/duplicate fields, trailing JSON, type/length/version shape sai400 atomic.

## Response và lỗi

Wrapper ApiResponse(status,message,data,timestamp); HTTP status thật khớp status. Management data: id,clanId,slug,title,description,theme,visibility,isPublished,version. Content chỉ slug,title,description,theme; không ownerId/User/email/phone/author/posts/access code/account/object key.

| HTTP | errorCode |
|---|---|
|400 |WEBSITE_INVALID_REQUEST |
|401 |Cơ chế auth hiện có |
|403 |ACCESS_DENIED |
|404 |RESOURCE_NOT_FOUND chung, generic Website resource not found |
|409 |WEBSITE_ALREADY_EXISTS / WEBSITE_SLUG_CONFLICT / WEBSITE_STATE_CONFLICT / WEBSITE_VERSION_CONFLICT |
|415 |WEBSITE_INVALID_CONTENT_TYPE khi request chọn đúng route nhưng không JSON |
|500 |WEBSITE_INTERNAL_ERROR; không raw SQL/body/PII |

Hai named unique +23505 mới map identity409. H2 adapter chỉ đọc metadata index đúng vendor/tên/table; lỗi DB không liên quan500 và rollback. Audit actor/action/id/version cùng transaction, không sao chép content. Không có idempotency replay contract cho CREATE hoặc publication commands.

## Runtime và giới hạn

- Existing lineage cần V1–V5 qua postgres sau rollout được duyệt; fresh lineage cần explicit postgres,postgres-fresh-upgrade với immutable freshV1+newV2. Bootstrap-only postgres-fresh target1 chưa đủ model mới.
- Không bật app trên DB đang dùng chỉ để thử API; new migration có thể được Flyway chạy khi restart. Inventory/backup/restore/rollout phải được yêu cầu riêng.
- Website curl standalone, transport body-size/rate-limit vận hành, multi-process, private media/retention/free-text withdrawal và public/access-code vẫn gate riêng. String input được giới hạn trước JSON-tree parse; không coi đó là chứng nhận giới hạn transport trên server/proxy.
- 01C tiếp theo là Post lifecycle/schema/paging; không xem metadata PRIVATE01B là website frontend hoặc đủ toàn bộ Capstone.

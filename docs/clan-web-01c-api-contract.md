# CLAN-WEB-01C - Post API

Ngay: 12/10/2026. Prefix `M=/api/v1/clans/{clanId}/website`. Them nine routes P01-P07/R02-R03 vao six Website01B routes; PRIVATE/text-only, guest/security permit khong doi. [Schema va approval](clan-web-01c-model-schema-plan.md), [contract goc](clan-web-01a-business-api-contract.md).

| Method + path | Actor | Input | Success |
|---|---|---|---|
| POST M/posts | Current ACTIVE owner | slug,title,content,excerpt? |201 management |
| GET M/posts | Owner | page,size,status? |200 management summary page |
| GET M/posts/{postId} | Owner | Khong body/query |200 management |
| PATCH M/posts/{postId} | Owner | version,title?,content?,excerpt? |200 management |
| POST M/posts/{postId}/publish | Owner | version,acknowledgeAudienceDisclosure=true |200 management |
| POST M/posts/{postId}/hide | Owner | version |200 management |
| DELETE M/posts/{postId}?version=N | Owner | Version query duy nhat, khong body |204 empty, soft delete |
| GET M/content/posts | Owner/ACTIVE member | page,size |200 reader summary page |
| GET M/content/posts/{postSlug} | Owner/ACTIVE member | Khong body/query |200 reader detail |

Write Content-Type application/json, bao gom charset hop le; sai415. Unknown/duplicate/trailing JSON keys, coercion, arbitrary sort/query/repeated parameters, GET body va invalid numeric shape400. List default page0/size20, page>=0,size1..100; owner status DRAFT/PUBLISHED/HIDDEN, khong DELETED. Slug client immutable ASCII lowercase 3..100, reserved admin/api/access/content/me/posts; leading/trailing whitespace cua slug khong normalize. Title1..255/content1..50000 trim; excerpt optional <=255 trim, null clear; omission giu nguyen. No-op400, version nonnegative integer bat buoc khi mutate; stale409.

Owner tu persisted owner_id/ACTIVE caller, khong membership role/authorId/access token/Donation. Author server-set principal tai create, khong doi khi owner khac review. Cross-parent post404 sau owner scope, unauthorized management403; reader fail-closed404, khong count oracle. Owner khong can membership, user member can ACTIVE membership dung clan.

| DTO | Fields |
|---|---|
| Management detail | id,websiteId,authorId,slug,title,content,excerpt,status,version,publishedAt |
| Management summary | id,slug,title,status,version,publishedAt |
| Reader summary | slug,title,excerpt,publishedAt |
| Reader detail | slug,title,content,excerpt,publishedAt |

Nullable Post fields duoc serialize null trong record DTO hien tai; publishedAt null cua DRAFT khong la approval. Khong DTO nao serialize User/coverImageUrl/properties/biography/private references. Owner summary va reader summary duoc query bang constructor scalar projection, khong fetch content/User/properties de tao collection. Content plain text, client phai escape; server khong render/fetch script/HTML/URL va khong tu loc PII.

Offset ky thuat `page * size` phai <= Integer.MAX_VALUE de JPA co the thuc thi; vuot gioi han400, khong500. Offset lon nhat hop le van tra page rong va total theo cung predicate SQL. Thoi diem cong bo Website/Post duoc truncate den micro giay truoc persist de response va PostgreSQL timestamp(6) nhat quan; van Instant UTC, khong doi timestamps legacy.

## Lifecycle va review

CREATE DRAFT/version0; PATCH DRAFT stays DRAFT, PATCH HIDDEN ->DRAFT; PATCH PUBLISHED409, hide truoc edit. Publish DRAFT/HIDDEN, hide chi PUBLISHED. Delete DRAFT/HIDDEN ->DELETED/version+1; published409/deleted404, khong restore/hard delete/cascade. Slug unique ke ca deleted. Moi command mutation/audit commit cung TX, tang version mot lan. Audit actor/action/entity/id/version/time, khong sao chep free text.

Publish bai khi Website unpublished duoc phep de chuan bi. Reader SQL chi chap nhan site published PRIVATE/current ACTIVE owner/site provenance-epoch, caller ACTIVE owner/member, Post PUBLISHED/non-null provenance/current reviewer/current audience/publishedVersion=version. New owner publish site khong tu ke thua old Post approval: hide/review/publish tung bai. Unpublish site an detail/list/count, giu bai; republish same audience va same owner giu bai da duyet. Legacy PUBLISHED/null provenance khong reader-visible, khong infer approval tu author/createdAt.

Owner list id DESC; reader publishedAt DESC,id DESC. Cung predicate SQL cho content/count; read-list REPEATABLE_READ de page/count cung request cung snapshot. Dataset unchanged phan trang khong thieu/lap; khong hua snapshot xuyen cac request co mutation.

Writer caller/clan authority ->Website scalar lock/refresh ->Post scalar lock/refresh ->candidate/version/state check ->flush/audit. Website lock serialize Post publication voi Website writes, nhung chuan bi bai khi site unpublished khong bi cam. Named uk_posts_website_slug +23505 moi POST_SLUG_CONFLICT409; error DB khac sanitized WEBSITE_INTERNAL_ERROR500, khong fake duplicate. Version/state/validation reuse Website error codes01B, no-store/no-referrer ca401/404/500.

## Schema va gioi han

Nguoi dung duyet V6 legacy/fresh V3 +guard target3 chi test owned PG16 TEMP. Applied V1-V5/fresh V1-V2 khong doi; fresh-bootstrap target1 van historical-only. Duplicate legacy non-null slug cung website phai dung/rollback migration, khong tu rename/delete/merge de qua test. Multiple legacy NULL slugs duoc preserve; API create moi khong cho NULL. Khong connect/apply DB15433/5432 hoac restart IntelliJ.

Public/protected/AccessCode/grant/limiter, audience bulk invalidation, media/FE va Website curl/Website row restore thuoc01D/01E. Owner attestation khong la subject consent, erasure free text/binary/backups, cultural/legal certification hoac retention approval. Soft delete giu content/cover/property/history, khong purge. H2fast exclude postgres-concurrency khong la native race proof; so PASS chi ghi sau khi chay trong report/memory.

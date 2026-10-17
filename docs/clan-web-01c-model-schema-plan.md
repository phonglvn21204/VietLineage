# CLAN-WEB-01C - Ke hoach bai viet va schema

Ngay: 12/10/2026. Branch: `feat/clan-member-onboarding`; HEAD doi chieu: `dc59abeea929bc4a958d7f6337552a738d505c6c`.

**Nguoi dung da duyet truc tiep: "Duyet lam tiep"** va callback xac nhan new migration/test DB TEMP. Implementation01C da verify; xem [ket qua that](clan-web-01c-implementation-report.md), khong coi approval hoac ke hoach test duoi day la PASS. Approval nay khong cho phep rollout DB dang dung.

Can cu: [contract 01A](clan-web-01a-business-api-contract.md), [acceptance 01A](clan-web-01a-acceptance-tests.md), [API 01B](clan-web-01b-api-contract.md), [ket qua 01B](clan-web-01b-implementation-report.md).

## 1. Pham vi

Implement P01-P07 va R02-R03 cua contract 01A, them vao six routes Website 01B; khong viet lai API 01B. Owner ACTIVE hien tai theo persisted `clan.owner_id` duoc quan tri; owner hoac ACTIVE member dung clan doc noi dung da cong bo. PRIVATE/text-only, khong guest/access code/media/FE, delegation theo role hay private reference.

| Route tuong doi voi `/api/v1/clans/{clanId}/website` | Nghiep vu |
|---|---|
| POST `/posts` | Tao DRAFT, author tu principal server |
| GET `/posts` | Owner summary page, `id DESC`, status tuy chon |
| GET `/posts/{postId}` | Owner detail cua dung website |
| PATCH `/posts/{postId}` | Version + title/content/excerpt; khong live-edit PUBLISHED |
| POST `/posts/{postId}/publish` | Version + attestation; ghi provenance cong bo |
| POST `/posts/{postId}/hide` | PUBLISHED -> HIDDEN |
| DELETE `/posts/{postId}?version=...` | DRAFT/HIDDEN -> DELETED; khong hard-delete |
| GET `/content/posts` | Published summary page, `publishedAt DESC, id DESC` |
| GET `/content/posts/{postSlug}` | Published detail, khong User/cover/properties |

Lifecycle va DTO giu dung contract 01A. PATCH HIDDEN thanh DRAFT; PATCH DRAFT giu DRAFT; DELETE PUBLISHED409, DELETED404. Publish bai khi website unpublished duoc phep de chuan bi, nhung reader van404. Slug immutable, lowercase ASCII 3..100, unique trong website ke ca DELETED; title1..255, content1..50000, excerpt optional <=255. Null chi clear excerpt, omission giu nguyen; no-op400, stale409, mutation version tang mot lan.

## 2. Hien trang source da doi chieu

- `Post` co website/author FK bat buoc, title, nullable slug/content/excerpt/status, coverImageUrl va lazy PostProperty. Chua co version/publication timestamp/provenance hoac unique `(website_id,slug)`.
- V1 co `posts_status_check`; khong doi CHECK/FK cu. PostProperty FK khong cascade; soft delete phai giu rows va collections cu.
- `ClanWebsite` 01B da co version/audienceEpoch/current publication owner va PRIVATE SQL ACL. Website writes lay caller/clan authority locks roi scalar Website lock, hydrate/refresh sau lock.
- Fresh upgrade hien tai chi chap nhan exact SQL V1 hoac V1+V2, target2. Bootstrap-only `postgres-fresh` target1 la gate lich su, khong du schema JPA Website hien tai.
- Chi audit source va fixture gia; **chua inventory Post hoac duplicate slug trong DB dang dung**. Khong suy luong du lieu/vi pham thuc te tu entity.

## 3. De xuat schema, khong sua migration cu

Sau khi duyet, them hai payload SQL tuong duong:

- `db/migration/V6__clan_website_posts.sql` cho legacy V1-V5.
- `db/fresh-upgrades/V3__clan_website_posts.sql` cho fresh V1-V2.

| Field moi tren posts | Mapping / y nghia |
|---|---|
| `version` | bigint NOT NULL DEFAULT0, JPA @Version; CHECK >=0 |
| `published_at` | nullable timestamptz / Instant; server clock UTC, khong dung createdAt legacy |
| `published_owner_id` | nullable bigint FK users; owner da review, khong phai quyen tu author |
| `published_audience_epoch` | nullable bigint >=0; approval cho audience website tai thoi diem publish |
| `published_version` | nullable bigint >=0 va <= version; version noi dung da duyet sau publish flush |

Publication CHECK: tat ca bon field provenance null, hoac tat ca non-null va cac gia tri version/epoch hop le. CHECK reviewed content chi ap khi co provenance: required title/content/slug/status hop le, gioi han va pattern dung contract. Khong backfill reviewer, approval hay timestamp tu status/createdAt/author.

Them stable `uk_posts_website_slug` UNIQUE `(website_id,slug)` tren toan bo rows, khong partial chi cho PUBLISHED va khong reclaim sau soft delete. PostgreSQL UNIQUE cho phep nhieu slug NULL cua legacy; API create moi bat buoc slug. Them index cho owner paging va published paging, publisher FK khong cascade. Khong bang moi, khong PostProperty publication flag hay generic property bag.

**Duplicate legacy:** neu co hai non-null slug trung trong cung website, migration phai refuse/rollback, giu nguyen rows/schema/history. Khong tu generate slug, merge bai, delete, normalize de lam migration PASS. Preflight chi bao loi chung khong echo slug/title/content; rollout can inventory/review duoc duyet rieng. SQL UNIQUE van la hang rao DB that, khong thay bang Java precheck.

Atomic refusal duoc kiem tai ranh gioi legacy V5 -> V6 va fresh V2 -> V3. Day la rollback **migration Post**, khong hua rollback cac migration truoc da commit rieng neu caller chay ca mot chuoi pending. Inventory/backup/restore/preflight tren ban sao DB thuc te van bat buoc truoc rollout; khong co current-DB rollout trong01C.

Legacy PUBLISHED + null provenance khong reader-visible. Owner co the xem management, hide va review/publish lai neu du lieu hop le theo lifecycle. Null status/invalid slug can manual review, khong tu sua qua API hay infer thanh DRAFT/approved. Fields cu, cover URL, PostProperty va BaseEntity timestamps giu nguyen; cover/properties khong vao DTO.

Hashes bao ve da doc truoc 01C:

| File | SHA-256 |
|---|---|
| V5 Website / fresh V2 Website (cung bytes) | `D2A5A8836C59A55F52C94A386858183C7A881217B5FB5D7F3D1419583E49EB9E` |
| Fresh V1 | `BE141F050002F66D1981A9206289ACBF80B8578B40D2E9D9B0A6FD98950FCE55` |

Old V1-V4 va archive tiep tuc doi chieu manifest hien co. Khong regenerate fresh V1, repair/checksum/baseline/update, sua generator lich su hay doi IntelliJ connection.

## 4. Fresh upgrade va harness

Sau approval, nang **opt-in** `postgres,postgres-fresh-upgrade` len target3; exact locations public/history va PG16/no-clean/no-baseline/no-out-of-order giu nguyen. Guard chi chap nhan empty DB, exact successful SQL fresh V1, V1+V2 hoac V1+V2+V3 theo dung script/order; checksum van do Flyway validate, khong repair. Khong broad latest/unknown history acceptance; bootstrap guard target1 giu nguyen.

Cap nhat exact lineage assertions trong test-only Donation helpers tu5/2 thanh6/3, them expected V3 script; khong bo assertion hay sua Donation business. Historical `FreshBaselineVerification` van pin old V1-V4 so voi fresh V1. Website migration test can doi current cold-start equivalence sang6/3, giu cac old-boundary fixtures de verify upgrade preservation va refusal.

Chi dung owned PostgreSQL16 TEMP moi cua guarded runner; khong connect/apply15433/vietlineage_test hoac5432/vietlineage. Source snapshot/hash freeze trong luc build; khong sua code khi runner dang chay. Moi provider ngoai mock, khong SMS/email/Goong/storage that.

## 5. Authority, SQL reads va transaction

Writer order: ACTIVE caller shared lock -> clan shared authority lock -> Website scalar row lock -> Post scalar row lock -> hydrate/refresh -> version/lifecycle/full candidate validation -> mutation/flush -> minimal same-TX audit. Moi Post writer lay cung Website lock; khong tree/Event/Location/Donation locks vi CMS khong co reference den nhung module nay.

Reader predicate ket hop trong SQL: Website da publish PRIVATE/default theme, current owner ACTIVE va Website publishedOwner/epoch hop le; caller ACTIVE va owner hoac membership ACTIVE; Post PUBLISHED, non-null provenance, publishedOwner=current owner, approved audience=current audience, publishedVersion=current Post version. Dung cung predicate cho content/detail/count truoc paging; scalar DTO projections khong lazy User/property/cover serialization. List/detail khong preview draft qua route content.

Reader page va count can cung transaction read snapshot phu hop; pagination on-dataset unchanged phai khong thieu/lap. Khong hua snapshot xuyen nhieu HTTP request khi co mutation. Owner management list summary khong content/author/properties, chi allowed status va scope dung website, khong DELETED. Owner change/site unpublished/provenance mismatch phai fail-closed404, khong tra count cua toan bang.

Publish tao version+1 va ghi approval cho chinh version sau flush. Hide/PATCH lam version approval cu khong con hop le, khong restore bang stale command. Website unpublish khong tu xoa/hide bai; republish cung audience giu bai da duyet cua **cung owner hien tai**. Owner moi publish Website khong tu ke thua approval Post cua owner cu. Thay audience/bulk invalidate thuoc01D, chua mo visibility mutation trong01C.

Input strict unknown/duplicate/trailing/type/query/version, Content-Type415, no-store/no-referrer ke ca errors/auth401. Parser Post phai co bounded limit rieng du cho 50000 ky tu va JSON escapes, khong reuse gioi han16384 cua metadata de vo tinh tu choi content hop le. Application parser limit khong la transport/proxy DoS protection.

Hai compatibility issues da tai hien trong qua trinh test: offset page*size vuot int cua JPA gay500, va publication Instant nano giay bi DB round len micro giay. Source cuoi them offset bound400 va truncate Website/Post publication den MICROS truoc persist, khong noi assertion hoac doi timestamps legacy. Chi ket qua source cuoi trong report moi la gate ban giao.

Audit actor/action/resource/version/time, khong copy slug/title/content/excerpt/contact/private payload; audit fail rollback toan mutation. Chi exact named unique + vendor23505 duoc map POST_SLUG_CONFLICT409; foreign-key/unknown integrity khong tu bien thanh duplicate. H2 vendor-index metadata classifier can tests actual signature, khong substring heuristic.

## 6. Ke hoach test

| Nhom | Gate du kien |
|---|---|
| Parser/DTO | Boundary slug100/title255/content50000/excerpt255, Unicode/escaped JSON, omission/null/no-op, unknown/duplicate/trailing/coercion, repeated query/page/size/status/sort/GET body/version shape |
| Lifecycle/ACL | Nine routes qua JWT filter, author server-set, current owner/member/cross-clan/no-JWT/invalid JWT; prepare publish/hide/edit/soft delete; legacy fail-closed |
| Paging | Owner id DESC va reader timestamp tie/id DESC, hidden/deleted/unreviewed filtered truoc content/count; no omission/duplicates tren dataset tinh; minimal fields/no cover/property/PII |
| Integration | Site unpublish/republish, owner change/null/inactive, audience/version mismatch; foreign Post path404; properties/dependencies giu sau delete |
| Rollback/errors | Audit fault, unknown DB error sanitized500, actual known slug unique409; khong double version/audit |
| PG16 schema | Both lineages cold/replay/full schema equivalent; old rows/timestamps/cover/properties preserve; unique bypass precheck, same slug khac website, multiple legacy NULL; version/provenance/content CHECK/FK; duplicate legacy migration atomic refusal |
| PG16 races | Physical connections/transactions rieng, barrier/latch timeout/no sleep: PATCH/PATCH, publish/PATCH, hide/delete, create same slug; Post publish voi Website unpublish va owner revocation, assert response va committed DB state |
| Regression | Focused Website + AUTH/security; UTC va Asia/Ho_Chi_Minh publication tests; clean install UTC/halt-on-DDL-error H2fast va PG16 legacy/fresh; case-set/hash/protected migration comparisons |

H2fast cong khai exclude postgres-concurrency; khong bao H2 race la native PostgreSQL proof. Khong an dinh so tests truoc khi chay, khong cong focused/repeated/native harness vao JUnit total. Website curl/full synthetic Website restore/public-code/media/FE/real DB rollout van NOT TESTED hoac task01D/01E; Donation curl132 va restore16 cua01B khong thay Website gate.

## 7. Approval va diem dung

Nguoi dung da duyet new V6/fresh V3, guarded target3 va test-only PG16 TEMP. Chi sau approval nay moi sua JPA/SQL/profile/harness. Day khong la approval retention/free-text consent/backup access, guest production hoac deployment database dang dung. Khong stage/commit/push, giu dirty01A/01B/Donation va research untracked.

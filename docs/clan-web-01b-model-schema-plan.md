# CLAN-WEB-01B - Model, schema và phạm vi triển khai

Ngày: 12/10/2026. Contract gốc: [01A](clan-web-01a-business-api-contract.md).

Người dùng đã duyệt trực tiếp **V5 cho lineage V1–V4, V2 cho fresh V1, đường upgrade fresh opt-in có guard riêng; chỉ test PostgreSQL16 TEMP mới**. Đây không phải approval áp DB hiện tại, mở guest, sửa migration đã apply, retention hay private media.

## 1. Phạm vi

Sáu route W01..W05 và R01: create/get/patch/publish/unpublish Website, authenticated content. Chỉ PRIVATE và theme DEFAULT. Không Post CRUD/list, public/protected/access code/grant, logo/banner hoặc frontend. Không sửa SecurityConfig/ERD/module gia phả/Event/Donation business.

Publication website là metadata được owner duyệt, không công bố bài legacy hoặc dữ liệu module khác. Payload lấy principal Long; owner ACTIVE từ persisted owner_id, member đọc phải ACTIVE user/membership đúng clan. Null/inactive/changed owner hoặc provenance cũ fail-closed.

## 2. Model và legacy

Giữ bảng clan_websites và tất cả cột cũ, không thêm entity BRANCH hoặc website mới cho clan đã có website. Thêm:

| Field | Mapping / mục đích |
|---|---|
| version | bigint NOT NULL DEFAULT0, JPA @Version;0 không tự chứng minh legacy được duyệt |
| visibility | varchar NOT NULL DEFAULT PRIVATE;01B chỉ API PRIVATE, public/protected chưa bật |
| audienceEpoch | bigint NOT NULL DEFAULT0, revision audience;01B không đổi audience |
| accessEpoch | bigint NOT NULL DEFAULT0;unpublish invalidate grant tương lai, không sửa audience |
| publishedOwnerId | nullable FK users, không cascade; ai thực sự phê duyệt publication |
| publishedAt | nullable timestamptz / Instant UTC; không chuyển created_at legacy thành Instant |
| publishedAudienceEpoch | nullable bigint; content cần match audience hiện tại |

Legacy giữ nguyên slug/title/description/theme/is_published và phụ thuộc Post/AccessCode/AccessLog. Publication fields mới null nên legacy is_published=true vẫn không được member đọc. Owner có thể unpublish để stop, chỉnh metadata hợp lệ và publish PRIVATE bằng version/attestation mới. Slug bất biến; legacy slug sai/thiếu cần recovery riêng, không tự sinh/đổi URL hoặc backfill owner từ role.

Không bắt legacy metadata thành NOT NULL/DEFAULT mới rồi suy đã được review. Constraints mới kiểm version/epoch/visibility/provenance shape; publication có provenance cần metadata đủ hợp lệ, PRIVATE/DEFAULT trong01B. Không UPDATE/drop/purge dữ liệu lịch sử để làm migrate pass.

Reuse audit_logs cho metadata tối thiểu actor/action/entity/id/version, không content/description/slug/User contact. Audit cùng transaction; lỗi audit rollback command. Không đầy đủ revision history/erasure proof.

## 3. Hai lineage

| Target | Path mới | Upgrade / guard |
|---|---|---|
| Original postgres V1–V4 | db/migration/V5__clan_website_foundation.sql | DDL incremental; V1–V4/snapshot checksum giữ nguyên |
| Fresh V1 | db/fresh-upgrades/V2__clan_website_foundation.sql | Cùng payload DDL byte-identical với V5; không rewrite fresh V1 |

Fresh bootstrap postgres,postgres-fresh và FreshPostgresMigrationStrategy target1 giữ nguyên. **Model mới cần upgrade trước Hibernate validate**; bootstrap-only không là profile chạy app Website mới. Profile postgres,postgres-fresh-upgrade có explicit DB_URL/DB_USER, location fresh-baseline+fresh-upgrades, target2, validate/clean-disabled/out-of-order=false/no automatic baseline. Guard riêng chỉ PG16, empty DB hoặc exact SQL fresh V1/V1+V2 history; không chấp nhận legacy/BASELINE/failed/unknown history. Không activate hai fresh profiles cùng lúc.

Giữ constraint unique thực có, rename qua migration mới từ uk_2op60y8otnnlenh587c243t0s/uk_e3tok8jlheqegd31s6j0tearu sang uk_clan_websites_clan/uk_clan_websites_slug; không drop unique/FK hoặc sửa V1. DB error mapping cần named constraint+23505; unrelated errors500.

Đường test cũ phải giữ đúng mục đích: baseline equivalence so original V1–V4 với fresh V1 được pin target4; current full schema/restore dùng legacy5 hoặc fresh1+2 và kiểm exact history, không chấp nhận count tùy ý. Không sửa business assertions để làm green.

## 4. Lock và read policy

- Writer caller ACTIVE -> clan authority -> scalar website FOR UPDATE -> hydration/refresh -> version/state validation -> mutation+audit commit. No provider I/O, JVM lock, auto-flush trước validate hoặc private references ngoài Website.
- Read content lọc trong một SQL predicate: trusted owner ACTIVE/current publisher, publication/epoch hợp lệ, PRIVATE, ACTIVE caller owner hoặc ACTIVE member. Không load private entity rồi fallback trả title/count.
- Hai PATCH cùng version một200/một409; no-op400; publish/unpublish chỉ tăng version một lần. Revoke/owner transfer phải theo authority lock protocol; tests native cần connection/TX độc lập và state sau commit.

## 5. Gate kiểm thử và bàn giao

Unit parser/duplicate JSON/DTO/errors; MockMvc JWT chain six routes/ACL/lifecycle/audit rollback; H2 fast và PG16 legacy/fresh full; native constraints/legacy preservation/history refusal/replay/schema equivalence; UTC+7 focused timestamp/regression. Mock provider, SQL fixtures giả; không credentials/real users/DB hiện tại.

01B không đánh dấu60 acceptance01A đều PASS, không làm Website curl/public/media/retention đã nghiệm thu. Kết quả thực chạy nằm ở báo cáo01B/memory sau verification; approval schema không cho phép deploy/restart/commit/push.

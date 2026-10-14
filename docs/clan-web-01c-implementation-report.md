# CLAN-WEB-01C - Báo Cáo Triển Khai

Thực hiện: 12-13/10/2026. Branch `feat/clan-member-onboarding`, HEAD `dc59abeea929bc4a958d7f6337552a738d505c6c`.

**Hoàn tất 01C trong phạm vi PRIVATE/text-only BE.** Source cuối qua focused, UTC+7, full H2fast và full PostgreSQL legacy/fresh,0 fail/error/skip. Runner exit1 do cleanup pg_ctl timeout60s; cluster tự hoàn tất fast shutdown sau80,7s, đã xác minh không PID file/listener/process còn lại. Không coi timeout này là Maven BUILD failure hoặc ghi runner exit0.

## Phạm Vi

Thêm 9 route bài viết P01-P07/R02-R03, giữ 6 route metadata Website 01B: create/list/detail/PATCH/publish/hide/soft-delete của owner, published list/detail của owner hoặc ACTIVE member. [API](clan-web-01c-api-contract.md), [schema và approval](clan-web-01c-model-schema-plan.md), [contract gốc](clan-web-01a-business-api-contract.md).

- Chỉ current ACTIVE owner_id quản trị; author server-set, role/access code/Donation không cấp quyền. Không guest permit, public/protected, media/cover upload, contributor CMS, FE hoặc private genealogy/Event/Donation projection.
- DRAFT/HIDDEN/PUBLISHED/DELETED theo contract; hide trước edit/delete bài đã công bố, stale409/no-op400, mỗi mutation/version/audit commit một lần. Delete là soft-state, giữ text/cover/PostProperty và lịch sử, không purge/cascade/restore.
- Reader SQL dùng cùng ACL cho content/count; current ACTIVE owner, Website publication owner/audience, Post reviewer/audience/version đều phải hợp lệ. Owner mới publish Website không kế thừa approval Post cũ. Website unpublish ẩn detail/list/count; republish cùng audience/owner giữ bài đã duyệt.
- Owner summary `id DESC`, reader `publishedAt DESC,id DESC`; constructor scalar projections không lấy content/User/property cho collections. List REPEATABLE_READ, dataset tĩnh paging không thiếu/lặp; không hứa snapshot xuyên nhiều request có mutation.
- Strict JSON/query/type/version/duplicate/trailing fields, Content-Type415, bounded Post parser đủ 50000 ký tự kể cả JSON escapes, no-store/no-referrer kể cả auth/errors. Plain text không render/fetch, không tự chứng minh nội dung sạch PII.

## Schema Được Duyệt

Người dùng đã xác nhận “Duyệt làm tiếp” cho V6 legacy/fresh V3/guard target3, chỉ test PostgreSQL16 TEMP mới. Post thêm version và bốn publication fields (Instant/owner/audience/approved version), stable `uk_posts_website_slug`, publisher FK không cascade, version/publication/reviewed-content CHECK và paging/FK indexes.

Payload V6/fresh V3 byte-identical SHA256 `BB9B6B2357D1C7D97923E9DF20CAC310E3D90E44D57B8B1238BF05837FEF69C3`. V1-V5/fresh V1-V2 và archive/generator/bootstrap guard giữ nguyên. Fresh upgrade chỉ exact known successful SQL V1/V1+V2/V1+V2+V3 hoặc empty target; PG16/locations/public/history/target3, không clean/baseline/repair/unknown-history acceptance. Test-only Donation helpers assert exact6/3, historical baseline reference vẫn target4.

Native migration tests đã PASS trong focused PostgreSQL: full canonical legacy6/fresh3 equivalence/replay; bảo toàn mọi cột Post cũ/timestamps/cover/properties; không backfill legacy PUBLISHED thành approval; multiple NULL legacy slugs; SQL bypass service bị chặn bởi named23505,23514,23503; mọi constraint Post validated và FK không cascade. Duplicate legacy non-null slug cùng website refuse/rollback V6/V3, giữ fingerprint tại boundary legacyV5/freshV2. Không hứa rollback các migration trước đã commit riêng trong một chuỗi pending; rollout cần inventory/backup/preflight được duyệt riêng.

## Lỗi Đã Tái Hiện

| Lượt | Bằng chứng | Xử lý |
|---|---|---|
| a1 H2 focused126 |3 FAIL: null field expectation, UTF-8 fixture, response nano giây khác persisted micro giây | Sửa đúng fixture; Post publish truncate MICROS, giữ assertion response bằng dữ liệu đọc lại |
| a2 |testCompile FAIL do protected HttpResult constructor khác package | Scoped UTF-8 send helper trong PostIntegrationTest; không sửa Event fixture/production module khác |
| Probe offset riêng |1 FAIL, GET owner posts với page2147483647/size100 trả500, InvalidDataAccessApiUsageException | PostServiceImpl.validatePage chặn page*size vượt int,400; test cả owner/member và offset cực đại vẫn hợp lệ |
| a3 legacy full1664 |1 FAIL WebsiteIntegrationTest: persisted timestamp cao hơn clock 0,5 micro giây do DB round | WebsiteServiceImpl.publish truncate MICROS giống Post, không nới isBetween assertion/đổi legacy timestamps |

a3 focusedH2126/PG153, H2fast1553 và Asia72 thuộc source trước sửa cuối; không dùng thay final gate hoặc cộng lượt chạy. Probe sửa thử1/1 PASS ngoài repo không tính vào suite bàn giao. Lỗi/diagnostic logs được giữ ngoài Git.

## Kết Quả Source Cuối

Java Microsoft17.0.16/Maven3.9.9; source copy chỉ pom/src vào TEMP với ACL hạn chế, scrub process environment, secrets test sinh RAM, classpath config và mock providers. Native PostgreSQL **16.15**, initdb/pg_ctl cluster mới `127.0.0.1:15442`, role trust test-only, tên DB do runner tạo. Không Docker/user DB credentials, không localhost15433/5432 hoặc backend8080/IntelliJ.

| Gate | Suites / cases | Fail / Error / Skip | BUILD |
|---|---|---|---|
| Focused H2 UTC |6 /136 |0/0/0 |SUCCESS,01:11 |
| Focused PG16 fresh |9 /163 |0/0/0 |SUCCESS,02:05 |
| H2 UTC+7 |3 /82 |0/0/0 |SUCCESS,01:26 |
| H2 fast clean install UTC |113 /1563 |0/0/0 |SUCCESS,02:45 |
| PG16 legacyV1-V6 clean install UTC |127 /1674 |0/0/0 |SUCCESS,04:21 |
| PG16 freshV1-V3 clean install UTC |127 /1674 |0/0/0 |SUCCESS,04:28 |

Full builds dùng halt-on-DDL-error. H2 fast loại công khai postgres-concurrency; không chứng minh native race hay sửa known H2 FK engine anomaly. Focused/native subsets chứa unit lẫn integration, không gọi mọi JUnit case là DB test. Source cuối thêm66 H2-compatible và14 native cases so với01B; số full/focused/rerun không cộng lại thành tổng duy nhất.

XML/log totals khớp; không DDL/schema error marker bất ngờ. Legacy/fresh testcase sets bằng nhau, PostgreSQL-only111/H2-only0;14 tagged native suites không nằm trong H2fast. Source688 pom/src/resource inputs snapshot/trước/sau byte-identical. Protected V1-V5/fresh V1-V2/archive hashes PASS, không POM/SecurityConfig/bootstrap guard change.

PostInput38/PostIntegration28/Post concurrency8; native Website migration suite17 (6 case mới), Website01B46 và2 race cũ, common upgrade guard15/AUTH-019. Các race chạy TX/physical connection độc lập, PID/barrier/timeout hoặc pg_blocking_pids, không sleep/transaction bao test: PATCH/PATCH, lifecycle3 cặp, same-slug create, prepare publish với Website unpublish, owner revocation **cả hai thứ tự**. Assert response/version/committed DB state; không tuyên bố mọi lifecycle order/multi-process/deactivation race hoặc load đã được phủ.

Regression harness source cuối đã chạy: Donation real curl **132/132**,168 requests; restore HTTP **16/16**; restored native SQL **10/10**; historical baseline **11/11**,0 failures/blocked. Ba login200 qua register/verify-email/mail mock và principal khác nhau, không SQL auth bypass. Mock proof upload8/seal8 thấy commit trên connection độc lập và I/O ngoài TX, download3; shared storage/Twilio/Goong/evidence0 calls. Backup custom326128 bytes/readable/full fake rows/schema/sequences match sau restore. **Không Website curl hoặc restore có Website/Post rows**, không binary proof/bank thật.

Evidence ngoài Git:

```text
C:\Users\ngocp\AppData\Local\Temp\vietlineage-donation01f-website01c-release-20261013-a4\
C:\Users\ngocp\AppData\Local\Temp\vietlineage-website01c-asia-20261013-a4\
```

## File Thay Đổi

So với source snapshot01B:17 file mới và13 file sửa, không file source/resource/POM bị xóa. Các file mới: PostController, PostService/PostServiceImpl, PostRepository, PostMapper, PostInput, hai request và bốn response DTO, V6/freshV3, PostInputTest/PostIntegrationTest/PostPostgresConcurrencyTest.

Sửa Post entity; scoped WebsiteInput/exception/constraint classifier; shared ClanWebsiteRepository READABLE predicate (không đổi ACL01B); WebsiteServiceImpl chỉ publication precision; guarded fresh-upgrade/profile và unit tests; WebsiteMigrationIntegrationTest; hai Donation **test-only** lineage assertions. Runner chỉ đổi comment mô tả incremental upgrade. Tài liệu: schema plan/API/report01C, note01B, db-baseline README và memory sau chốt gate.

Không đổi POM/SecurityConfig/ERD, applied SQL, business Donation/Clan/User/Auth/Event/Location/storage/gia phả. Giữ dirty cũ và research untracked, không stage/commit/push. HEAD/branch vẫn như đầu báo cáo; working tree dirty gồm công việc cũ và01C, staged0/tracked research0. git diff --check sạch; Git chỉ cảnh báo LF->CRLF đối với hai file Event đã dirty từ trước, không rewrite chúng.

Cleanup audit: postgres.log ghi fast shutdown request00:19:37.452 và database system is shut down00:20:58.159 ngày13/10; postmaster.pid không còn, listener15442=0, owned Java/PostgreSQL/pg_ctl=0. Tất cả Maven/runner/Asia/probe sessions đã exit; không kill/restart process backend người dùng. Nguyên nhân shutdown chậm hơn60s chưa xác định, không suy là lỗi business hoặc tự đổi timeout/production config. Logs/failed runs/evidence giữ ngoài Git.

## Còn Lại

- 01D public/protected/access code/grant/shared limiter, narrow guest permit và audience bulk invalidation cần schema/policy gate riêng.
- 01E Website standalone curl, restore có dữ liệu Website/Post/grant và broader revocation/multi-process/load; không lấy Donation harness thay nghiệm thu Website.
- FE/media publication, free-text withdrawal/retention/backup access/incident policy, proxy body limit/rate-limit và actual DB rollout chưa nghiệm thu. Attestation không subject consent/anonymous erasure/certification; text có thể chứa PII.
- Không thao tác DB đang dùng, real provider, restart/kill IntelliJ hoặc commit/push. Default postgres từ source mới có thể áp pending migrations khi restart: **không tự restart/deploy**, phải inventory/backup/restore/approval riêng.

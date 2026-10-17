# CLAN-WEB-01B - Báo cáo triển khai và kiểm chứng

Ngày: 12/10/2026. Branch feat/clan-member-onboarding, HEAD dc59abeea929bc4a958d7f6337552a738d505c6c không đổi. [Schema plan](clan-web-01b-model-schema-plan.md), [API thật](clan-web-01b-api-contract.md), [60 cases target01A](clan-web-01a-acceptance-tests.md).

**01B hoàn tất trong scope metadata PRIVATE và DB test mới**, không guest/Posts/media/DB rollout/Website standalone acceptance. Người dùng đã duyệt V5 legacy/V2 fresh/guard upgrade riêng, không cho phép sửa applied baselines hoặc DB đang dùng.

## 1. Thay đổi

- Website slice: six controller routes, strict raw JSON parser/typed requests, response DTO/MapStruct, service/repository/authorization, exceptions và scoped privacy headers. Không thêm global layer cũ hoặc mở SecurityConfig.
- ClanWebsite: version/visibility/audienceEpoch/accessEpoch/publishedOwnerId/publishedAt/publishedAudienceEpoch. Nullable legacy metadata/cờ published giữ nguyên; reader cần provenance/current owner ACTIVE/epoch +PRIVATE/DEFAULT và caller ACL trong SQL.
- AuditLogRepository reuse bảng audit_logs; create/update/publish/unpublish cùng transaction, metadata actor/action/id/version, không free text/PII.
- V5__clan_website_foundation.sql và db/fresh-upgrades/V2__clan_website_foundation.sql cùng payload byte-identical; stable unique rename, FK publisher/no cascade, version/epoch/visibility/publication/reviewed-metadata CHECK và publisher index. Không Post schema mới.
- FreshPostgresUpgradeStrategy và opt-in application-postgres-fresh-upgrade.yml: PG16, target2/location exact/strict history/empty target/no repair. Original fresh guard/profile/target1 và V1–V4/freshV1/archive không đổi.
- Test-only compatibility: runner và DonationHttpE2EVerification chọn fresh upgrade cho current model; financial schema/restore asserts exact legacy5/fresh2; historical baseline verifier pin legacy target4. Donation business/permissions/provider policy không sửa. Fingerprint helper được expose test-only để tái sử dụng canonical verification, không duplicate SQL fingerprint logic.
- Tài liệu model/schema/API/report,01A delta, db-baseline guide và memory cập nhật. Không FE/ERD/real provider/commit/push.

Source đối chiếu với snapshot01A: **27 inputs mới,5 inputs cũ đổi**. Năm cũ là ClanWebsite.java và bốn test helper DonationFinancialSchemaIntegrationTest/DonationBackupVerification/DonationHttpE2EVerification/FreshBaselineVerification. POM, auth/User/Clan/Event/Location/storage/Donation production logic và original configuration byte-identical. Các dirty changes trước phiên giữ nguyên.

## 2. Diagnostic giữ nguyên bằng chứng

| Lượt | Kết quả thực | Root cause / xử lý |
|---|---|---|
| diagnostic-a1 |H2 focused67,1 FAIL/0 ERROR;BUILD FAILURE |Trùng slug trả500: H2 metadata không là plain constraint name |
| diagnostic-a2 |H2 focused67,1 FAIL/0 ERROR;BUILD FAILURE |H2 signature còn dấu nháy mở đầu; không nới409 assertion |
| H2-name probe |Một case FAIL, exit1 |Observed23505/vendor JdbcSQLIntegrityConstraintViolationException/signature bắt đầu quoted PUBLIC.UK_CLAN_WEBSITES_SLUG_INDEX_F; không in values/token |
| diagnostic-a3 |H2 focused70/70,PG focused83/83,baseline11/11 PASS;HTTP startup FAIL; chưa full gate |DonationHttpE2EVerification.start còn hardcode postgres-fresh; Hibernate missing access_epoch. Chỉ test harness đổi sang approved opt-in upgrade profile |
| release-a4 |Toàn bộ gates bên dưới PASS, runnerexit0 |Source cuối cố định; không cộng diagnostic/focused vào full total |

Classifier hiện chỉ23505+hai known constraints; H2 fallback anchored identifier/index/table và exact vendor, không search arbitrary exception message. Unrelated integrity error test vẫn500 +rollback. Không thay H2 dependency hoặc coi đây là sửa engine FK race.

## 3. Kết quả source cuối

Native PostgreSQL **16.15**, binary cache đã có; initdb cluster mới owned TEMP, loopback127.0.0.1:15442/trust role test riêng. Các focused/full/restore/probe DB đều mới. Java17.0.16/Maven3.9.9; mocks mail/Twilio/Goong/storage/evidence/bank/proof theo suite. Không localhost15433/vietlineage_test, localhost5432/vietlineage hoặc IntelliJ8080.

| Gate | Suites / cases | Fail/Error/Skip | BUILD / thời gian |
|---|---|---|---|
| H2 focused +AUTH-01 |4 /70 |0/0/0 |SUCCESS,57.984s |
| PG16 focused +AUTH-01 |6 /83 |0/0/0 |SUCCESS,01:29 |
| H2 fast clean install UTC/haltDDL |111 /1497 |0/0/0 |SUCCESS,02:38 |
| PG16 legacy V1–V5 clean install UTC/haltDDL |124 /1594 |0/0/0 |SUCCESS,03:55 |
| PG16 fresh V1+V2 clean install UTC/haltDDL |124 /1594 |0/0/0 |SUCCESS,03:59 |
| H2 focused UTC+7 Asia/Ho_Chi_Minh |2 /46 |0/0/0 |SUCCESS,55.425s |

XML/Maven totals khớp; không DDL error marker. Website subset H2 **46** và PG **59**; new common upgrade guard15, nên **61** H2-compatible và **13** native-only cases mới. Focused còn9 AUTH-01 cũ. PG legacy/fresh case sets bằng nhau; PG-only97/H2-only0.13 tagged suites excluded công khai ở H2 fast, không coi excluded là PASS/skipped hoặc full H2. Known H2 FK anomaly còn nguyên.

Lệnh release:

```powershell
./scripts/Verify-Donation01F.ps1 -RunSyntheticDonationTests -VerifyFreshBaseline `
  -PgBin '<cached PostgreSQL16 bin>' -JavaHome '<JDK17>' `
  -FocusedTests 'WebsiteInputTest,WebsiteIntegrationTest,FreshPostgresUpgradeStrategyTest,WebsiteMigrationIntegrationTest,WebsitePostgresConcurrencyTest,Auth01UserPrivacyIntegrationTest' `
  -OutputRoot '<new owned TEMP directory>'
```

Runner full dùng mvn clean install -Duser.timezone=UTC/halt-on-DDL-error, no skip và cached-context bound. H2 fast explicit excludedGroups=postgres-concurrency; PG chạy toàn bộ. UTC+7 dùng mvn clean test chỉ WebsiteInputTest/WebsiteIntegrationTest trên cùng byte-identical source copy; không sửa timezone/config persistent.

## 4. Nội dung đã chứng minh

- Management current-owner-only; fake LEADER không đủ quyền; null/inactive/changed owner fail-closed; ACTIVE membership đúng clan mới đọc publication hợp lệ. DTO content đúng4 fields, không private entity/collections/media URL.
- Strict duplicate/unknown/trailing JSON/type/version/slug/no-op/query/body checks; UTF-8 Vietnamese text; missing JWT/private headers và415 Content-Type; repeated state/stale version không mutation.
- Metadata publication/unpublication/version/accessEpoch, không live edit; explicit legacy review, không infer approval từ old published flag; audit failure rollback/unknown integrity500 sanitized.
- **Hai race thật PG**: same-version PATCH một200/một409/version+1/no lost update; same-clan CREATE một201/một409/one row. Independent request transactions/physical backend PIDs, barrier timeout, no sleep. Không claim owner-transfer races hoặc multi-process đã verify.
- **11 native migration cases**: cold legacy5/fresh2 full canonical schema equivalent; replay no mutation; legacy/fresh upgrade giữ website text/theme/published flag/Post/AccessCode rows, không invent publisher; native unique23505/ck version23514/ck publication23514 bypass service; exact unsafe-history/nonempty/nonpublic/function/failed/unknown targets refusal; checksum drift no repair; final-index failure rolls back all Website DDL on both lineages.
- Old baseline protection native11/11 cũng chạy lại, pinned referenceV1–V4 so immutable freshV1, checksum/refusal/atomic failure; đó là gate lịch sử riêng, không gọi fresh current app còn mộtV1.

## 5. Regression Donation HTTP/restore

| Gate cũ chạy lại trên source/schema mới | Actual |
|---|---|
| Real curl Donation |132/132 cases,168 requests;0 FAIL/BLOCKED |
| Restored Donation HTTP |16/16;16 requests |
| Restored native SQL |10/10; exact23505/23514/23503 |
| Register/email mock/HTTP login |3 distinct verified principals,HTTP200; không SQL auth bypass |
| Providers |Shared storage/Twilio/Goong/evidence0;upload8/seal8 new connections committed/outsideTX;download3;mail/bank/proof mock |
| Backup |322850 bytes;readable custom dump;64 public tables/60 sequences/full synthetic rows+canonical schema match restore |

**Không phải Website curl PASS.** Donor harness không tạo Website fixture cho standalone; Website backup/restore rows, public/protected và binary proof/media vẫn NOT TESTED. Donation bank/proof production gates409/503 giữ nguyên; không giữ/chuyển tiền qua nền tảng.

## 6. Bảo toàn, evidence và giới hạn

671 pom/src/resource inputs trước/snapshot/sau hash byte-identical; đối chiếu27 additions/5 existing changes đúng scope. Four original migration/source archive SHA match manifest, fresh V1 SHA BE141F050002F66D1981A9206289ACBF80B8578B40D2E9D9B0A6FD98950FCE55 unchanged; payload V5/V2 byte-equal. Không regenerate baseline hoặc repair history.

Evidence:

```text
C:\Users\ngocp\AppData\Local\Temp\vietlineage-donation01f-website01b-release-a4\
  verification-summary.json
  h2-focused-reports\
  pg-focused-reports\
  h2-fast-reports\
  pg-legacy-full-reports\
  pg-full-reports\
  h2-asia-focused.log
```

All build runners đã exit; owned cluster stopped, không postmaster.pid,15442 free. Evidence riêng ngoài Git có ACL riêng; không đưa log/dump/hash fixture auth vào report/commit. Git staged0, HEAD/branch không đổi, research/ untracked/tracked0. git diff --check PASS; CRLF warnings chỉ hai Event files dirty cũ, không rewrite.

Chưa nghiệm thu: Website standalone curl/Website-data restore; owner/membership-revocation race/multi-process/load; frontend; Post lifecycle/schema/search/paging; guest/access-code/grant/shared limiter; media publication; transport body limit/rate limiting; free-text withdrawal/retention/backup-access và existing-DB rollout. New source postgres restart có thể apply pendingV2–V5, nên không tự restart/deploy. Bootstrap-only postgres-fresh target1 sẽ thiếu Website columns với model mới; dùng upgrade path chỉ theo approval DB đích.

Tiếp theo01C Post model/lifecycle/SQL paging và regression, với schema change/lineage được chốt trước.01D mới public/protected,01E Website standalone. Không dùng test giả/ngân hàng mock để báo production acceptance hoặc đánh dấu toàn bộ60 cases01A PASS.

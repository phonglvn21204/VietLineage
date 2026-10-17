# CLAN-WEB-01D - Implementation and verification

## Scope

Approved 2026-10-13: legacy V7/fresh V4 and guarded target4, owned PostgreSQL16 TEMP only; real sharing remains fail-closed pending operational policy. Existing migration payloads, business modules, private providers and database rollout are outside this change.

Seven routes added: three owner code management operations and four guest website/post/exchange operations. Total Website/Post/code/guest contract routes implemented: 22. This does not mean all 60 original acceptance specifications or operational gates are complete.

Code/grant secrets are generated with 256-bit SecureRandom, stored as digest only and returned once. Legacy plaintext/expiry/logs remain untouched and untrusted. Code version and row locks serialize uses/revocation; issuance commits grant, usage and minimal audit together. Expiry uses Instant at microsecond precision. Guest page/count/detail use shared publication/current owner/live grant predicates and scalar DTOs without private references or media URLs.

Visibility changes require an unpublished website, atomically bump audience/access epochs and hide/version-bump published Posts. Existing authenticated member reads work across audiences. Guest security permits only three GET patterns and one POST exchange; invalid supplied JWT is 401 rather than anonymous fallback. No-store/no-referrer apply before security.

The default sharing policy always rejects real issuance/non-PRIVATE publication/guest sharing with 503. Tests replace the policy explicitly. No fake production enable flag. Stop/unpublish/revoke/return to PRIVATE remain available. Limiter uses 129 fixed database rows, separate committed transaction before lookup, 60-second test windows, 500 global/30 per HMAC peer shard. No persisted IP, peer hash or user agent; forwarded headers ignored. This is not a production-approved proxy/rate policy or a claim of per-IP fairness.

## Verification Checkpoints

- Direct H2 a1: 183 tests, one failure from a superseded PRIVATE-only reader assumption. Updated the case to assert stale audience epoch remains hidden; real visibility transition is covered separately. PUBLIC input unit case now rejects UNKNOWN instead; PUBLIC is explicitly valid in 01D.
- Direct H2 a2/a3: 191/191 then 194/194 PASS; diagnostic logs retained in TEMP.
- Release a1: focused H2 198/198 PASS; native PG234 tests, 5 FAIL/1 ERROR, all six new race cases. Harness used callRealMethod on abstract Spring Data @Query interfaces and raised MockitoException. Fixed only the test bridge to execute the identical FOR UPDATE SQL in the active transaction; no service/constraint change or weaker assertions. Owned cluster stopped.
- Release a2: H2 focused198/198 and native focused234/234 PASS, including6/6 new races after the SQL bridge fix. Historical baseline11/11 and initial Donation132 HTTP cases passed, but backup capture stopped at the old exact64-table assertion (DonationBackupVerification.capture). V7 adds two tables and one sequence. Updated this test-only catalog gate to exact66 tables/61 sequences plus explicit sharing-table presence; full row/sequence/schema fingerprint equality is retained. No financial or Website business logic change. Owned cluster stopped.
- Release a3: baseline11/11, DonationHTTP132/132, restoreHTTP16/16, nativeSQL10/10, backup336217 bytes/66 tables/61 sequences PASS. H2 fast clean install1610/1610/116 suites/305 Donation BUILD SUCCESS. Full legacy PG1730 tests/one FAIL: unchanged FamilyMemberUpdateIntegrationTest.replacementNamesDoesNotLeaveDuplicatesAndIncrementsVersion, second alias PATCH expected200 actual409 VERSION_CONFLICT. All Website cases passed; fresh full was not reached in this run. Root cause is not yet established; no familytree source/test/assertion change. Owned cluster stopped. A new owned run checks the existing family test in isolation before repeating full gates; the failed run remains evidence.
- Timezone setup a4:47 tests/29 context errors, missing app.jwt.secret before integration execution. Corrected test process setup only: explicit known classpath application.yml, scrubbed environment, synthetic RAM credentials and the existing H2 PostgreSQL mode. No source/config change.

## Final Results

| Gate | Actual | Result |
|---|---|---|
| Website + AUTH/security + guard focused UTC (a2) | H2 198 / PG16.15 234 | All PASS, BUILD SUCCESS |
| Unchanged family alias test isolated (a4) | H2 12 / PG16.15 12 | All PASS, not proof of root-cause repair |
| H2 fast clean install UTC (a4) | 1610 tests,116 suites,305 Donation,02:46 | 0 fail/error/skip, BUILD SUCCESS |
| Legacy PG16.15 V1-V7 clean install UTC (a4) | 1730 tests,131 suites,344 Donation,04:44 | 0 fail/error/skip, BUILD SUCCESS |
| Fresh PG16.15 V1-V4 clean install UTC (a4) | 1730 tests,131 suites,344 Donation,04:48 | 0 fail/error/skip, BUILD SUCCESS |
| Sharing H2 JVM Asia/Ho_Chi_Minh (a5) | 47 tests,3 suites,37.943s | 0 fail/error/skip, BUILD SUCCESS |
| Historical baseline / Donation HTTP / restore HTTP / native restore SQL | 11 /132 /16 /10 | All PASS, not Website HTTP acceptance |

Full builds use halt-on-DDL-error and match XML/log totals. PG case selections are identical; PG-only120/H2-only0. H2 explicitly excludes15 native tagged suites and does not fix the known H2 FK anomaly. Added47 H2-compatible and9 native-only cases versus01C; the new native cases are6 races and3 migration tests, not9 races. Both lineage migration tests preserve legacy code/note/expiry/usage/logs, prove named digest unique/CHECK/issuer/scoped grant FK, bounded129 budget rows, replay/refusals/checksum/atomic DDL failure and canonical schema equality. Independent connection IDs, barrier/latches/timeouts and post-commit data assertions cover issuance and exchange/revoke/unpublish orders; no sleep or transaction wrapping the test.

Final evidence: `C:\Users\ngocp\AppData\Local\Temp\vietlineage-donation01f-website01d-release-20261013-a4`; core focused evidence remains release-a2, timezone log `C:\Users\ngocp\AppData\Local\Temp\vietlineage-website01d-asia-a5.log`. Failed a1/a2/a3 and initial timezone diagnostics remain retained and are not counted as PASS. a4 dump336105 bytes,66 public tables/61 sequences/full fake financial row and schema fingerprints; Website/Post/Code/Grant rows are absent from the standalone fixture, so their row restore remains NOT TESTED. Mock upload8/seal8/download3 observations and zero shared storage/Twilio/Goong/evidence calls are Donation regression only.

714 source/POM/resource inputs are byte-identical before/snapshot/after the successful release; subsequent work edits docs/memory only. Runner exit0, all four owned clusters stopped, no postmaster PID files/owned Java-PG helpers, dedicated15442 port free. No15433/5432/current DB mutation,8080/IntelliJ restart, real provider calls, stage/commit/push or research tracking. HEAD dc59abeea929bc4a958d7f6337552a738d505c6c on feat/clan-member-onboarding;9 tracked dirty files include preserved older work, plus prior/new untracked files, staged0/research tracked0.

**Residual regression:** legacy full a3 had an unchanged family alias test fail409 VERSION_CONFLICT. It passed isolated12/12 on both engines and both final full PG runs without code/test changes. Root cause remains UNKNOWN/NOT FIXED; a green rerun does not resolve this risk. This warrants a separate genealogy/version investigation, not a hidden assertion change in Website.

## Files

26 new and 17 changed source/resource/test inputs relative to the verified 01C snapshot. New code stays in module/website slices: controllers, request/responses, AccessGrant/Budget entities, three repositories, sharing service and security/crypto/policy/clock/limiter support. Updates integrate Website/Post visibility and guest projections. Common SecurityConfig has only narrow route/filter additions; FreshPostgresUpgradeStrategy/profile target4 is explicitly approved. Donation changes here are test-only exact 7/4 lineage assertions, not financial behavior.

V7 and fresh V4 payload SHA-256: C562FCCF13B2F4C14AB203CC5233884B528DB950D9D4E89B0EBC6150AC5D0C5A. Previous legacy V1-V6 and fresh V1-V3 hashes match the 01C record. Bootstrap guard, four-source baseline generator/archive and POM remain unchanged. Runner owned pg_ctl shutdown wait increased from 60 to 180 seconds, not PostgreSQL configuration; prior 01C timeout remains historical evidence.

## Remaining Gates

Website standalone curl, backup/restore containing actual fake Website/Post/Code/Grant rows, broader owner/membership/deactivation races, separate-process/load/browser/CORS/proxy acceptance remain 01E or operational work. The two limiter objects in native tests share one JVM, not two deployed processes. In-flight authorized reads may complete before concurrent revoke commits. Future authority writers must follow shared lock/invalidation protocol; direct DBA mutations are not covered.

Retention/purge/backup access and production limiter secret/proxy/threshold policies are not approved. Grants expire for access but retained rows/backups are not erased. Legacy secret/log retention, free-text PII, consent, uploaded binaries and media publication are not solved by a text-only projection or disclosure acknowledgement. No real providers, existing DB application, IntelliJ restart, commit/push, research tracking or FE work is authorized.

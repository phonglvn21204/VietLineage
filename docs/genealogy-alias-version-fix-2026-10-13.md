# Genealogy Alias PATCH Version Fix

+## Git Delivery on Donation Base, 2026-10-14

The user approved a separate commit/push of this already implemented fix.
Base: f0572b81d2721b0440b78d81b5bd5c40bcc3828f (Donation delivery).
This verification excludes the still-uncommitted Website/Sharing/Report code;
the larger 13/10 results below remain historical, not this run's totals.

Only the five Java files listed below, this report and scoped memory are committed.
No new business change, endpoint, DTO, permission, POM/resource/config/schema or
migration edit. Production matches the reviewed local fix; no rewrite.

| Current gate | Actual result |
|---|---|
| Focused H2 UTC: profile version + AUTH/privacy/proposals/lifecycle/Event references | 79/79, 8 suites, BUILD SUCCESS, 01:15 |
| Focused native PostgreSQL 16.15, including both physical-connection races | 81/81, 9 suites, BUILD SUCCESS, 01:18 |
| Full H2 fast clean install UTC | 1443/1443, 109 suites, BUILD SUCCESS, 02:59 |
| Full PG16 legacy V1-V4 clean install UTC | 1529/1529, 121 suites, BUILD SUCCESS, 03:27 |
| Full PG16 fresh one-V1 clean install UTC | 1529/1529, 121 suites, BUILD SUCCESS, 03:24 |
| Exported Git index H2 profile tests, Asia/Ho_Chi_Minh | 19/19, 2 suites, BUILD SUCCESS, 01:23 |
| Supplemental Donation real curl regression | 132/132 cases, 168 requests |
| Supplemental Donation restored HTTP/native constraints | 16/16 HTTP, 10/10 SQL probes |
| Unchanged protected baseline/native schema gate | 11/11 |

All current Maven XML/log totals match, with 0 failures/errors/skips/unexpected
DDL markers and halt-on-DDL-error. H2 fast explicitly excludes 86 native-tagged
cases (12 suites); PG runs them. The two PG case sets are equal; H2-only=0.
These are separate executions, not a combined unique-test total. Donation
HTTP/backup/restore is regression, not standalone genealogy or Website proof.

The exported index (core.autocrlf=false) passes the unchanged baseline generator.
Its compiled 631 production and 177 test .class files byte-match the native run.
No need to change SQL or relax tests to accommodate Git checkout.

Guarded committed runner, JDK17/Maven3.9.9, new owned PostgreSQL16.15 TEMP cluster
bound to loopback15442 and synthetic role/databases; all external providers mock.
647 source/resource/POM inputs match before/snapshot/after. Runner exit0,
owned helpers/listener0 and postmaster.pid absent; no current DB15433/5432,
IntelliJ8080, real providers, .env or research interaction.
Private fake dump/log/source evidence remains outside Git under restricted ACL.

Current evidence: %TEMP%\vietlineage-donation01f-versionpush-mv7tucon.
UTC+7 source/log: %TEMP%\vietlineage-memberversion-index-mv7u22s7.
The version fix was not altered in this Git task. Only verification and delivery
documentation are new. Historical no-commit/push statements below describe 13/10;
this run is separately authorized. Push SHA/result is recorded after Git returns.

Date: 2026-10-13. Scope: the version issue reported during CLAN-WEB-01D;
not CLAN-WEB-01E implementation or approval to deploy an existing database.

## Evidence and Root Cause

The retained Website01D full PostgreSQL run `website01d-release-20261013-a3`
failed `FamilyMemberUpdateIntegrationTest.replacementNamesDoesNotLeaveDuplicatesAndIncrementsVersion`.
Sanitized JSON extraction shows that the first alias PATCH returned HTTP 200 with
version **0**, then the second PATCH with expectedVersion=1 returned HTTP 409,
`VERSION_CONFLICT`, message `Profile has changed`. The historical response does
not contain the clock values: its precise timestamp/interleaving cannot be proven
retroactively. Passing reruns were not evidence of a fix.

The reproducible defect is in `FamilyMemberServiceImpl.updateMember`:

1. `FamilyMember.names` deliberately excludes collection changes from optimistic
   locking, to avoid multiple profile-version increments during alias replacement.
2. An alias-only or same-value PATCH may leave every profile field unchanged.
3. Setting updatedAt to the same value as the stored timestamp is not a dirty update.
4. Hibernate therefore need not UPDATE the parent or increment its version, even
   though new aliases and an UPDATE audit entry are committed.

Regression tests freeze LocalDateTime.now() to a microsecond-exact timestamp for
both profile creation and PATCH. They assert the initial persisted timestamp,
response version, committed profile/alias rows and metadata-only audit versions.
Before the production fix, H2 and **real PostgreSQL 16.15** each ran 7 tests:
**2 PASS, 5 FAIL, 0 ERROR, 0 SKIP**, with expected version 1 but actual version 0.
This confirms a clock/dirty-checking defect on both databases, not a PostgreSQL
schema compatibility failure or proof of every possible historical failure.

## Narrow Fix

After the existing validation and repository flush, if the member version still
equals expectedVersion, use JPA `PESSIMISTIC_FORCE_INCREMENT`. This increments the
managed entity and database version before constructing the audit entry and DTO.
If an ordinary dirty profile update already incremented the version, do not force
another increment. Keep tree-before-member lock order and the existing alias
replacement-before-profile-mutation ordering.

No manual @Version assignment, fabricated timestamp, global clock/provider change,
schema/migration/config change, endpoint change or access-control change.
The original regression now also asserts the first PATCH response version=1.

## Regression Coverage

- Alias creation/replacement, including identical replacement at the same timestamp.
- Alias clearing and accepted same-value profile PATCH.
- Combined dirty profile and aliases: exactly one increment, not two.
- Stale expectedVersion: 409, no alias overwrite or additional audit.
- Duplicate alias validation: 400, no profile/alias/version/audit mutation.
- Deliberate transaction rollback: version, aliases and audit roll back together.
- Two native PostgreSQL races: alias-only and alias-plus-profile PATCH at the same
  clock value. Barrier before the real tree lock, two distinct pg_backend_pid()
  values, independent transactions, bounded waits, no sleep or outer test transaction.
  Exactly one 200/version1 and one 409; committed winner fields and one audit entry.

## Executed Gates

| Gate | Tests | Result |
| --- | ---: | --- |
| Pre-fix H2 reproduction | 7 | 2 PASS / 5 FAIL, expected red regression |
| Pre-fix PostgreSQL 16.15 reproduction | 7 | 2 PASS / 5 FAIL, expected red regression |
| Final-source focused H2, UTC | 79 | PASS / BUILD SUCCESS |
| Final-source focused PostgreSQL fresh V1-V4, UTC | 81 | PASS / BUILD SUCCESS |
| Final-source full H2 fast clean install, UTC | 1617 / 117 suites | PASS / BUILD SUCCESS / 02:52 |
| Final-source full PostgreSQL legacy V1-V7 clean install, UTC | 1739 / 133 suites | PASS / BUILD SUCCESS / 04:47 |
| Final-source full PostgreSQL fresh V1-V4 clean install, UTC | 1739 / 133 suites | PASS / BUILD SUCCESS / 04:48 |
| H2 original/new profile PATCH tests, Asia/Ho_Chi_Minh | 19 | PASS / BUILD SUCCESS / 01:03 |

Focused selection also covers AUTH/security, proposal application, merge/archive,
privacy and Event reference integration. Final counts above are separate executions;
do not add focused/repeated/HTTP runs to a full-suite JUnit total.

An intermediate harness run had H2 79/79 PASS and native focused 81 tests / 2 FAIL:
both new race spies incorrectly used callRealMethod() on an abstract Spring Data
proxy method. Only the test delegate was corrected, using the existing Event-test
pattern (Mockito default delegate answer); production logic and assertions were
not changed to accommodate the harness failure. The subsequent focused native
81/81 run includes both races. Failed evidence is retained, not relabeled PASS.

All final gates have 0 failures/errors/skips and no DDL error markers; full builds
use `clean install`, `-Duser.timezone=UTC` and halt-on-DDL-error. H2 fast explicitly
excludes `postgres-concurrency`; PostgreSQL full includes it. Native legacy/fresh
test-case sets match: PostgreSQL-only 122, H2-only 0. Counts are checked against
both Surefire XML and Maven summaries.

Supplemental unchanged runner gates also passed: 11 baseline/schema guard cases,
Donation HTTP 132 cases, restore HTTP 16, and native restored SQL 10. Three fake
accounts registered/verified/logged in using mock mail. The dump was 336127 bytes,
with matching row/sequence/schema fingerprints. These are Donation regression
gates, not genealogy/Website data-filled restore or Website curl proof.

## Files Changed in This Follow-Up

- `src/main/java/com/company/project/module/familytree/service/impl/FamilyMemberServiceImpl.java`
- `src/test/java/com/company/project/module/familytree/controller/FamilyMemberUpdateIntegrationTest.java`
- `src/test/java/com/company/project/module/familytree/FamilyMemberVersionTestFixture.java`
- `src/test/java/com/company/project/module/familytree/controller/FamilyMemberVersionIntegrationTest.java`
- `src/test/java/com/company/project/module/familytree/controller/FamilyMemberVersionConcurrencyIntegrationTest.java`
- `docs/genealogy-alias-version-fix-2026-10-13.md`
- `memory.md`

## Evidence and Safety

- Pre-fix reproduction: `%TEMP%\vietlineage-genealogyversion-repro-20261013-a1`.
- Intermediate harness failure: `%TEMP%\vietlineage-donation01f-genealogyversion-20261013-a2`.
- Final guarded runner: `%TEMP%\vietlineage-donation01f-genealogyversion-20261013-a3`.
- UTC+7 gate: `%TEMP%\vietlineage-genealogyversion-asia-20261013-a4`.
- PostgreSQL 16.15 native binaries, owned new TEMP clusters, loopback port 15442,
  synthetic trust-auth test roles/data only. Never connected to 15433/5432 or used
  the existing database. External mail/Twilio/Goong/storage are mocked.
- Final runner exited 0 and verified 717 byte-identical source/POM inputs across
  workspace/snapshot/after-run. Workspace target/research were untouched. All 16
  POM/resource files match the pre-fix snapshot, including every migration/profile.
- All three owned PostgreSQL clusters stopped; postmaster PID files absent and
  port15442 has no listener. No IntelliJ/backend process was restarted or stopped.
- Branch remains `feat/clan-member-onboarding`, HEAD
  `dc59abeea929bc4a958d7f6337552a738d505c6c`. Existing dirty work is preserved;
  no staging/commit/push and research has 0 tracked files.
- Final Git status: 11 tracked modified files, 91 untracked entries (including
  previous work), 0 staged. `git diff --check` passes; only pre-existing Event
  LF/CRLF warnings remain. Owned Java/PostgreSQL/pg_ctl helper process count=0;
  all runner sessions finished.

## Remaining Scope

H2 fast excludes the public postgres-concurrency tag. H2 FK engine anomalies are
not fixed by this change. The races are two connections in one test JVM, not a
multi-process production/load test. Other timestamp-only writers and tree-version
semantics are unchanged; this is not a blanket audit of all genealogy mutations.

Website-specific real curl/Website-Post-Code-Grant data-filled restore and broader
revocation belong to CLAN-WEB-01E. Donation runner HTTP/restore gates are not
Website acceptance. Real sharing remains fail-closed pending operational policy;
no live provider, existing-DB rollout, IntelliJ restart, staging, commit or push.

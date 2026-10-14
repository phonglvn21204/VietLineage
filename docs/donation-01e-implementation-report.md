# DONATION-01E - Security and integration hardening

Date: 2026-10-12 (Asia/Saigon). Source branch: feat/clan-member-onboarding.
HEAD remains dc59abeea929bc4a958d7f6337552a738d505c6c. No commit, push or staging.

## Implemented

- Stop-only close/cancel on a held Event, with the existing version/lifecycle/owner
  checks and a minimal acknowledgement. Normal reads, count, summary, PATCH and
  OPEN remain privacy guarded. No Event reference is detached or restored.
- Fresh shared caller/clan/membership authority checks for writing transactions;
  authority locks precede reference and money locks. Private donor history/replay
  survives membership removal without granting new intake or genealogy access.
- Current-owner replay and proof access tests, inactive-user and cross-clan/member
  denial, actor-bound VERIFIED proof replay, and loss of access during provider I/O.
- Monetary and reference race coverage, plus atomic rollback on an unrelated
  injected integrity failure. No fake conversion of an unknown database error to 409.

Root of the stop gap was DonationCampaignServiceImpl.command calling
DonationConfigurationLocks.campaign -> lockEvents -> EventReferenceGuard.requireCurrent
for every lifecycle command. The hold guard correctly rejects reference mutations,
but that also prevented stopping intake. Only terminal commands now use stopCampaign;
the mapper's stopped method prevents a successful stop from disclosing held content.

Previous authority checks were not protected until financial commit and could use
cached entities. DonationAuthorization now takes PESSIMISTIC_READ and refreshes the
rows. Native PostgreSQL tests observe pg_blocking_pids for authority changes after
the lock and verify cached-clan rejection when revocation commits before the lock.
This is transaction-ordering evidence, not a new owner-transfer production API.

## Executed Tests

All external providers are mocked. Money and user/profile fixtures are synthetic.
Source/POM/resources were copied to an owned TEMP checkout, not the IntelliJ target.

| Run | Tests | Suites | Failure/error/skip | Build |
|---|---:|---:|---|---|
| PostgreSQL integration checkpoint, clean install UTC | 41 | 6 | 0/0/0 | SUCCESS, 01:29 |
| H2 fast final source, clean install UTC | 1397 | 106 | 0/0/0 | SUCCESS, 02:53 |
| PostgreSQL 16.15 final full, clean install UTC | 1474 | 115 | 0/0/0 | SUCCESS, 03:36 |
| H2 hardening/proof/rollback/window, clean test UTC+7 | 24 | 4 | 0/0/0 | SUCCESS, 01:02 |

Final totals match Surefire XML and Maven logs; full runs have no DDL error markers.
The checkpoint preceded the last two early-membership checks; both final full runs
and the Asia run use the final source. An earlier H2 full checkpoint also passed
1397/1397; repeated runs are not summed into unique test counts.

New tests: 34, comprising 9 security/stop integration, 6 proof integration, 2 rollback,
11 PostgreSQL authority/monetary cases and 6 PostgreSQL reference-order cases.
Donation totals are 281 in H2 and 313 in PostgreSQL. XML comparison has 77 PG-only
cases and zero H2-only cases. H2 explicitly excludes postgres-concurrency; it is not
full unfiltered H2 or evidence that the documented H2 FK race anomaly was repaired.

Native monetary tests cover transfer/release, two transfers, correction/approval and
two allocations. They assert one 200/one 409, versions, projection/reservation and
registry/journal state. Intake races cover close/cancel/account disable; both commit
orders cover real HTTP merge, privacy processing and Location visibility workflows.
No test-wide transaction or sleep is used; connections/transactions are independent,
with barriers/latches/timeouts and database lock observations where appropriate.

Intermediate failures were retained as diagnostic context: the first new H2 fixture
sent an invalid PATCH reason field; a JDBC test helper needed an Object-to-Number
cast; the old OPEN/CANCEL race barrier did not cover the new stop lock. These were
fixed without weakening status/state assertions. The first normal stop-response
redaction expectation failed before the mapper change. Final results above have no
remaining failures; the first malformed-fixture run is not claimed as a valid hold
regression reproduction.

## Actual PostgreSQL Setup

Native PostgreSQL reports 16.15, Windows x64. Existing local binaries were used with
initdb --encoding=UTF8 --locale=C, a new owned TEMP data directory, a test-only
trust-auth role, and pg_ctl listening only at 127.0.0.1:15441. No password was read,
printed, embedded or required. Databases donation01e_focused/donation01e_full were
new and disposable; neither localhost:15433 nor localhost:5432 was used.

Full database SQL confirmed Flyway 1/2/3 success=true, 62 application/join tables,
zero unvalidated public constraints, and uk_donation_bank_transaction plus
uk_donation_bank_scope. The existing six native financial schema tests also ran,
including real constraint and immutable-history checks; rollback fault injection is
not counted as a native constraint test. Hibernate validate and Flyway were enabled.

The cluster was stopped after verification. Owned postmaster PID 24196 is gone,
15441 has no listener, and postmaster.pid is absent. No user backend was restarted.

## Files and Evidence

Production edits are confined to these existing Donation classes:

- service/impl/DonationCampaignServiceImpl.java
- service/impl/DonationFinancialServiceImpl.java
- support/DonationAuthorization.java
- support/DonationFinancialAccess.java
- support/DonationConfigurationLocks.java
- mapper/DonationConfigurationMapper.java

New test classes: DonationHardeningIntegrationTest,
DonationProofHardeningIntegrationTest, DonationRollbackIntegrationTest,
DonationHardeningConcurrencyTest and DonationReferenceConcurrencyTest. The existing
DonationConfigurationConcurrencyTest barrier now covers both campaign lock paths.
The [01E contract](donation-01e-hardening-contract.md), 01D API remaining-gates section,
this report and memory.md were updated. Other dirty files predate this slice.

Evidence root: %TEMP%/vietlineage-donation01e-20261012-19c428. Final logs/reports are
h2-source-final, pg-full-final and h2-asia-final; the successful 41-case checkpoint
XML is in donation01e_focused-reports/surefire-reports (an earlier archive is above it).
Final 625 source/resource/POM byte hashes match the workspace; 104 Donation Java
files pass import/annotation/sleep/disabled/whitespace checks. git diff --check passes.

Unchanged migration SHA-256:

- V1: 9ED9335A674ED9F684F5F0F6792BE395ED76A745252F51D8A55F86A6B9B0BFD2
- V2: F9E62843D339CDF60966FEFD9B1BA67DFFFF963E3021098152D5B226522CAB07
- V3: E3EBFEC10D88E83E9FF17A91B9FC2BAFA21998A4E324004BCFD6B3AE3C85AE88

No schema, ERD, POM, application config or other module logic was changed. Existing
01A-D edits are retained. Git is dirty with untracked Donation work and research/;
there are zero staged paths and zero tracked research files.

## Remaining Release Gates

Standalone curl/login E2E, existing-database rollout/financial backup-restore, real
bank policy/receiving-account verification and real proof storage: NOT TESTED here.
The 72 original acceptance specification rows are not bulk-marked PASS.

No real money movement, bank API, SMS, email, Goong or cloud upload occurred.
Real bank policy remains fail-closed; proof store remains unavailable. No notification
or frontend was added. PostgreSQL two-transaction races are not multi-process/load
or production acceptance.

Retention/free-text erasure, orphan/quota cleanup, content scan/EXIF, backup access
and signed-URL/copy handling still need operational approval. Financial reasons
remain private retained records, not anonymous data. Read snapshots and already
issued URLs cannot be retroactively revoked. Stop requires the known current
campaign version; no held-content lookup or blind version override was introduced.
Recovery of that version while normal GET is hidden needs a separate decision.

Next: 01F standalone HTTP with test-only mock providers and dedicated PostgreSQL,
plus approved backup/restore and deployment planning. Applying V2/V3 to an existing
database remains a separate explicit approval, never an automatic restart/deploy.

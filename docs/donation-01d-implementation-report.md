# DONATION-01D - Implementation and verification

Date: 2026-10-11. Branch: feat/clan-member-onboarding.
HEAD: dc59abeea929bc4a958d7f6337552a738d505c6c.
No staging, commit or push. This is a mock/test-gated financial recording slice,
not production acceptance or evidence that real money moved.

Contract: [01D API](donation-01d-api-contract.md), extending
[01A business rules](donation-01a-business-api-contract.md).

## Delivered

- 26 financial/proof routes beside the 10 existing fund/campaign routes:
  pending declaration, private history/owner ledger/instructions, owner review,
  amount consent, request-scoped refund approval/reservation/withdraw/release,
  individual partial/full transfer recording, issue review, immutable correction,
  cancellation-purpose allocation and scoped summaries.
- Current ACTIVE principal and persisted clan owner determine authority. Donor
  history remains private and readable after membership removal. Member summary
  contains no donor list. Finance DTOs never serialize Event/member/location/User
  entities, bank statement references or private object keys.
- Confirmation, refund transfer, correction, projection/version, typed journal
  and APPLIED idempotency command are atomic. Exact reference registry identity
  includes account identity, direction, approved-policy namespace and scope.
  Retries recheck current access; request mismatch is a conflict, not a PII replay.
- Partial/full refund transfer history remains after RELEASED/PARTIALLY_RELEASED.
  Release requires owner reason and noOutstandingTransfer=true. It is a manual
  assertion, not bank verification or an automatic cancellation of a transfer.
- Private ticket/proof provenance binds Donation, actor, purpose and refund
  request. Reservations and claims commit before storage I/O. Fresh ACL/version,
  random claim tokens and leases prevent stale completion. No Event/public media
  fallback. Default production bank policy and proof store are unavailable.
- Corrections preserve the original receipt, require fresh donor consent, and
  cannot reduce confirmed funds below refunds/reservations/allocations.
  Change-purpose allocation needs the donor, source/target versions, eligible
  same-clan target and original bank/account identity. It is not new bank income.
- Summary retains gross receipts after full refund and separates completed
  refund, reservation, allocation and net recorded amount. Legacy unverified
  Donations are excluded from MVP totals and cannot be promoted by these writes.
- Campaign DTO adds the non-PII fundAccountVersion metadata required by claim
  submission; fundAccountVersionId remains the snapshot identifier.

## Files

New production files are within module/donation:

- Controllers: DonationFinancialController, DonationProofController.
- Service interfaces/implementations: DonationFinancialService,
  DonationFinancialServiceImpl, DonationProofService, DonationProofServiceImpl.
- Entities: DonationBankTransaction, DonationFinancialEntry,
  DonationRefundRequest, DonationProofUpload, DonationProof.
- Support: DonationFinancialAccess, DonationDispositionLocks, DonationHttpInput,
  DonationBankPolicy/UnapprovedDonationBankPolicy,
  DonationProofStore/UnavailableDonationProofStore.
- Model/enums: RefundReservation, DonationFinancialAction, DonationProofPurpose,
  RefundRequestStatus. Request/response DTOs, financial mapper and seven scoped
  repositories complete the slice.
- Existing DonationCommand/operation/check, exceptions/constraint classifier,
  DonationCampaignResponse/DonationConfigurationMapper are extended. No new
  global-layer package, storage SDK implementation or platform-admin permission.
- Migration: src/main/resources/db/migration/V3__donation_financial_history.sql.
  V1/V2 and existing legacy snapshots are byte-identical to the starting source.

New test sources:

- DonationFinancialFixture (fake policy, mocked proof store and inherited provider mocks).
- DonationFinancialIntegrationTest: 30 cases.
- DonationProofIntegrationTest: 15 cases.
- DonationFinancialPolicyTest: 8 cases.
- DonationFinancialConcurrencyTest: 5 real-PostgreSQL-only cases.
- DonationFinancialSchemaIntegrationTest: 6 real-PostgreSQL-only cases.

Thus 64 new automated cases, including 53 runnable in H2 and 11 PostgreSQL-only.
The earlier 72 business specification rows remain PLANNED: this report does not
bulk-mark them PASS or equate them with an automated test count.

Documentation changes: this report, the 01D contract, memory.md and the schema
README warning about V2/V3 rollout.

## Actual results

| Run | Tests | Failures/errors/skips | Suites | Build |
|---|---:|---:|---:|---|
| Initial focused H2 financial/proof/policy | 46 | 0/0/0 | 3 | SUCCESS, 01:06 |
| Focused PostgreSQL Donation/Auth + races/schema | 175 | 0/0/0 | 9 | SUCCESS, 01:40 |
| Final H2 fast clean install, UTC | 1380 | 0/0/0 | 103 | SUCCESS, 02:51 |
| Final PostgreSQL full clean install, UTC | 1440 | 0/0/0 | 110 | SUCCESS, 03:42 |
| Final H2 financial/proof/policy/window, UTC+7 | 60 | 0/0/0 | 4 | SUCCESS, 59.614s |

Early focused counts predate the additional negative authorization/intake tests
and final native ticket/proof FK; final full and UTC+7 runs include the final source.
Donation module totals in the final runs: H2 264, PostgreSQL 279.

H2 explicitly excludes postgres-concurrency; PostgreSQL runs unfiltered.
XML testcase-set difference is exactly 60 PostgreSQL-only cases, H2-only 0:
49 historical tagged cases plus 11 new financial race/schema cases. This is not
60 financial races, and no H2 result is used as PostgreSQL locking evidence.

Five new race cases use independent transactions/connections, barrier/latch
timeouts and no sleep: same-version reviews, competing refund approvals,
duplicate bank reference across independent Donation locks, identical create
idempotency key, and expired proof claim versus newer finalization. They assert
HTTP results and committed DB state; monetary losers roll back and no stale
proof replaces the newer proof. Broader cross-module races remain 01E.

Maven 3.9.9/Java 17, halt-on-DDL-error, bounded context cache/minimum idle,
scheduler disabled through process-only flags. No POM/profile/config rewrite.
Full command base: mvn clean install -Duser.timezone=UTC.
H2 additionally uses -DexcludedGroups=postgres-concurrency.
The UTC+7 subset uses mvn clean test -Duser.timezone=Asia/Ho_Chi_Minh.
Final logs and XML summaries agree; no unexpected DDL failure marker remains.

## Real database evidence

Native PostgreSQL **16.15**, Windows distribution, owned TEMP cluster bound only
to 127.0.0.1:15440. initdb/pg_ctl, disposable trust-authenticated local test account;
no password was required, recorded in source or read from user configuration.
Fresh databases: donation01d_focused and donation01d_full. Application tests use
the postgres profile, explicit dedicated URL and Hibernate validate.

Final empty DB migrates V1 -> V2 -> V3, all success=true, 62 application/join tables
excluding Flyway history; unvalidated public constraints=0. Direct metadata
verification confirms validated constraints:

- uk_donation_bank_transaction, uk_donation_journal_version, uk_donation_consumed_proof.
- fk_entry_bank_scope, fk_entry_proof_scope, fk_entry_parent_scope.
- fk_proof_upload_binding, fk_upload_proof_ticket, ck_donation_refund_amounts.

Native service-bypass tests exercise actual SQLSTATE 23505 duplicate transaction,
23503 cross-Donation parent/ticket-proof binding and 23514 fractional refund /
immutable completed bank/proof/journal update/delete. No financial-table cascade
FK was found. Legacy receipt declaration is not backfilled or reconciled.

V3 adds append-only history and monotonic refund/proof-provenance guards.
API locks/atomicity protect aggregate projections; these are not a claim that
a privileged DBA cannot disable constraints or tamper with projections.

Cluster stopped successfully: owned postmaster PID 40744 gone, port 15440 has no
listener, postmaster.pid absent. Startup wrapper's Start-Process -Wait waited for
the server process tree; databases were explicitly created in a separate owned
command before tests. Its delayed post-stop create/connect attempts failed against
the stopped owned port and exited. They are not Maven/application test failures;
no helper or test session remains running.

No connection, seed or migration against localhost:15433/vietlineage_test or
localhost:5432/vietlineage; no IntelliJ restart/kill or workspace target build.

## Debugging and limits

Prototype failures were corrected in this slice: extra parenthesis in new JPA
refund CHECK; first-write versus replay timestamp/numeric serialization; Hibernate
rejecting refresh of an Immutable journal row (use scalar stored timestamp);
mock varargs type inference and nested same-thread MockMvc clearing authentication.
No authentication rule was weakened to make a test pass.

Known integration limitation: DonationCampaignServiceImpl.command calls
DonationConfigurationLocks.campaign -> lockEvents -> EventReferenceGuard.requireCurrent.
An Event privacy hold therefore prevents existing close/cancel configuration
commands. New intake is already blocked. The late-finance test cancels first and
then applies the real hold, proving private finance review/refund still work;
it does NOT prove that cancelling an already-held campaign succeeds. Stop-only
lifecycle/redacted response behavior needs explicit 01E review, not a silent
privacy bypass in this financial slice.

Remaining NOT TESTED / not approved:

- Real bank policy, webhook, transfer, refund or bank attestation.
- Real Donation private storage adapter/bucket ACL, conditional copy, scanning,
  EXIF, quota, retention, orphan purge and backup-access policy.
- Existing-DB V2/V3 rollout, upgrade inventory and restore of financial history.
- Standalone curl/register/login E2E; MockMvc is not curl.
- Wider Clan ownership/membership/reference races, load/multi-process resilience.
- Donation notification/inbox/outbox and FE.

No real SMS/email/Goong/cloud/bank calls. Default providers fail closed even if a
client supplies the fake source name used by tests. Do not deploy/restart the
postgres backend on the existing DB until migration rollout is separately approved.

## Evidence and Git

Evidence directory:
C:/Users/ngocp/AppData/Local/Temp/vietlineage-donation01d-c74c9b29

Logs: h2-focused.log, pg-focused.log, h2-full-final.log, pg-full.log, h2-asia.log.
Full XML archives: h2-full-reports, pg-full-reports.
620 source/resources/POM inputs match the workspace byte hashes; no .env or
research was copied into the build.

Working tree remains dirty with Donation 01A-01D work. Five tracked modified files:
docs/genealogy-schema/README.md, memory.md, Donation.java, EventConstraintViolation.java
and EventConstraintViolationTest.java. The latter three predate this slice.
Untracked Donation files/docs/V2/V3 and research remain untracked; staged paths=0.
Branch/HEAD unchanged. research tracked/staged paths=0, no commit/push/force-push.

Next: DONATION-01E security/integration hardening, including the hold stop-only
gap, then 01F standalone HTTP and approved deployment verification.

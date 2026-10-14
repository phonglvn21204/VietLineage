# DONATION-01F - Implementation and verification report

Verified 2026-10-12. This is an isolated synthetic HTTP/database gate, NOT approval
to receive real money, enable production bank/proof providers, or migrate the
existing database. The existing 36 routes/permissions/DTOs/lifecycle and all
production Java, V1/V2/V3, POM and application configuration are unchanged in 01F.

## Changes

- Test-only DonationHttpE2EVerification: real Tomcat/curl auth and all 36 Donation
  route shapes, data/HTTP/no-store assertions, mock mail/bank/proof, current privacy
  and financial invariants. No SQL auth bypass or production fake-provider flag.
- Test-only DonationBackupVerification: complete synthetic DB snapshot/restore,
  canonical schema comparison using the PostgreSQL parser, fresh HTTP reads/replay
  and eight exact native constraint probes. Failed probes roll back without
  consuming sequences or deleting history.
- Opt-in scripts/Verify-Donation01F.ps1: new TEMP source snapshot/cluster/databases,
  restricted evidence ACL, environment isolation, XML/log/tag/source gates, cleanup
  of only its owned cluster. No workspace target or research copied/changed.
- [Verification and rollout contract](donation-01f-verification-and-rollout.md).
  Existing-database rollout is a separately approved inventory/backup/restore task.

No new default-discovered JUnit cases are claimed. The standalone main is opt-in;
the 131 counted curl cases below are separate from Maven and from the 72 PLANNED
specification rows in 01A. Repeated diagnostic attempts are not added to final totals.

## Actual Final Results

| Gate | Tests/cases | Suites | Failures/errors/skipped | Result |
|---|---:|---:|---|---|
| H2 fast, clean install UTC | 1397/1397 (281 Donation) | 106 | 0/0/0 | BUILD SUCCESS, 02:54 |
| PostgreSQL 16 full, clean install UTC | 1474/1474 (313 Donation) | 115 | 0/0/0 | BUILD SUCCESS, 03:25 |
| Standalone original HTTP | 119/119 | N/A | 0 FAIL/BLOCKED | PASS, 151 curl requests |
| Standalone restored HTTP | 12/12 | N/A | 0 FAIL/BLOCKED | PASS, 12 curl requests |
| Restored native SQL probes | 8/8 | N/A | 0 FAIL | PASS |
| Negative runner safety guards | 4/4 | N/A | 0 FAIL | Exact refusal verified |

Maven runs used Java 17/Maven 3.9.9, halt-on-DDL-error, a bounded context cache of 8
and minimum-idle=0. Both XML/log totals match, with no DDL error markers. H2 fast
explicitly excludes postgres-concurrency; PostgreSQL runs all nine tagged suites.
Case-set comparison: PostgreSQL-only 77, H2-only 0. These 77 are tagged cases
across domains, not 77 Donation races. H2 does not prove native constraints/races
or fix the known H2 FK concurrency anomaly. The full PostgreSQL suite contains
both unit and DB integration cases, not 1474 DB-only cases.

Four safety refusals were exercised with exact expected reasons: missing opt-in,
output outside TEMP, existing output directory and occupied dedicated port.
The wrong-major guard is implemented; no wrong-major binary run is claimed.

## Runtime and Providers

PostgreSQL actually used: **16.15 native Windows x64**, existing official PG16
distribution binaries, new initdb/pg_ctl cluster in owned TEMP, UTF-8/locale C,
dedicated trust-auth role vl_donation01f, listening only 127.0.0.1:15442.
No Docker service installation/reset or existing database was used. Three new
UUID-named databases cover HTTP population, full regression and restore.
Both owned HTTP servers use ephemeral loopback ports, not IntelliJ/8080.

Each application verifies effective JDBC metadata, server_version_num and the
exact owned data_directory. Flyway V1/V2/V3 cold-start and subsequent restore
startup run with Hibernate validate and baseline-on-migrate=false. No applied
migration/history/config or user database was changed.

Three fake users registered via HTTP, were denied login before email verification
with HTTP 403, completed verify-email with a mock-mail OTP, then each logged in
with HTTP 200 and /me proved distinct principals. Tokens/password/OTP remain in
RAM or short-lived private request/response files, never reports/command lines.
curl uses UTF-8 no-BOM files, --data-binary @file, separate -w status and stdin
Authorization config; JSON and actual status are checked before artifact deletion.

Proof upload/seal/download are outside Spring DB transactions. Eight uploads and
eight seals each observe the already committed PENDING/VERIFYING state using a
brand-new DriverManager physical connection, independent of managed Hikari
reservation/claim connections. Three mock downloads check the same outside-TX
boundary. No synthetic URL is contacted and no actual binary is uploaded.
Mock mail has exactly three verification sends; shared storage/Twilio/Goong/evidence
have zero calls. Actual production fail-closed bank/proof beans are delegated to:
HTTP 409/503, no new Donation/ticket. Bank reconciliation is synthetic owner
recording only, not independent bank verification or actual payment/refund.

## Actual Backup and Database Verification

Custom archive: **309992 bytes**, pg_restore --list readable, restored in one
transaction with --exit-on-error into a new owned DB. All **63 public tables**
(62 application plus Flyway history), **59 sequences**, full row fingerprints,
column types/lengths/precision/collations/defaults, constraints, index metadata/
predicates, triggers and functions match. All public constraints are validated.

PostgreSQL reparses CHECK/partial-index predicate definitions on BOTH sides using
empty owned temporary tables. This preserves exact typed expressions rather than
ignoring pg_dump's equivalent varchar-array cast representation. No cast stripping,
constraint omission or public-schema/data change is used. Read fingerprints stay
unchanged after restored HTTP reads/idempotent replay and all rolled-back probes.

The restored financial dataset includes six Donations, six IN/OUT bank records,
partial and completed refund history, immutable snapshots, journal/APPLIED
commands, eight finalized proof/ticket metadata bindings, amount corrections,
explicit purpose allocation and self-review. Confirmed=320, refunded=100,
allocated=60 are synthetic recorded projections, never an actual bank balance.
Proof binary backup/restore and operational backup access/retention are NOT TESTED.

| Restored bypass-service probe | SQLSTATE | Exact named constraint | Result |
|---|---|---|---|
| Duplicate bank transaction | 23505 | uk_donation_bank_transaction | PASS |
| Bank-history UPDATE | 23514 | ck_donation_immutable_history | PASS |
| Journal DELETE | 23514 | ck_donation_immutable_history | PASS |
| Proof UPDATE | 23514 | ck_donation_immutable_history | PASS |
| Applied-command DELETE | 23514 | ck_donation_append_only | PASS |
| Account-snapshot UPDATE | 23514 | ck_donation_append_only | PASS |
| Campaign DELETE with ledger | 23503 | fk_donation_campaign | PASS |
| Fractional refund INSERT | 23514 | ck_donation_refund_amounts | PASS |

Required financial composite constraints/validated flags and refund/proof scope
bindings are additionally checked, not only Java pre-checks. Current financial
history/private reads, idempotent current-state replay and member denial are
checked again via curl against the restored application.

## Intermediate Harness Issues

- Native PowerShell waited for the pg_ctl descendant tree; runner now launches
  hidden pg_ctl and waits only for that process. Only owned test clusters stopped.
- Backup metadata concatenation needed contype::text (internal PostgreSQL
  "char"); exact file/method: DonationBackupVerification.fingerprint. No business
  compatibility issue or production change.
- Raw catalog text equality initially rejected 21 CHECKs/two partial predicates
  after pg_dump's equivalent array-cast rewrite. Both sides now use PostgreSQL
  parser canonicalization, retain metadata and run exact native SQL probes.
- Initial H2 transition left spring.flyway.enabled as an empty environment value:
  1397 tests, 0 assertion failures, 797 context errors, BUILD FAILURE. Explicit
  Remove-Item Env: now unsets null overrides/restores absent variables. Final H2
  and PostgreSQL clean installs above both PASS; assertions were not relaxed.

## Evidence and Cleanup

Final evidence (outside Git, restricted to the current Windows account):
C:/Users/ngocp/AppData/Local/Temp/vietlineage-donation01f-20261012-a5

Includes http-e2e.log/http-summary.json/backup-summary.json, the custom archive,
Maven logs/XML archives, source snapshot and verification-summary.json.
627 source/resource/POM input byte hashes match snapshot and workspace at the
final gate; V1/V2/V3/POM hashes equal the pre-01F values. The runner exits 0.
Owned application processes close; pg_ctl fast stop completes, postmaster.pid
is absent and the dedicated port is free. Failed-attempt clusters are also stopped.
No IntelliJ restart/kill, existing DB/bucket/provider call or real money action.

## Remaining Gates and Git

- Existing-database inventory/migration/restore/deployment: **NOT EXECUTED**.
  Do not restart postgres source onto an existing DB to auto-apply V2/V3.
- Real bank statement/reference policy, proof SDK/private cloud bucket/content
  scanning/EXIF/quota/orphan purge/retention/backup-access: **NOT TESTED/UNAPPROVED**.
- Full private binary/operational DR/RPO/RTO and financial free-text erasure:
  **NOT TESTED**. Signed URLs/copies already issued are not retroactively revoked.
- Held campaign version recovery, financial IN_APP notification and FE: deferred;
  no new permission, endpoint, custody, bank initiation or automatic refund.

Branch remains feat/clan-member-onboarding, HEAD dc59abeea929bc4a958d7f6337552a738d505c6c.
The inherited 01A-01E dirty work is preserved. Only test harness/helper, runner,
01F docs and memory are new in this slice; production source/schema/config are
unchanged. Nothing staged/committed/pushed; research remains untracked/tracked=0.

## Actual HTTP Case Table

Labels contain no identities, tokens, passwords, bank destination or proof keys.
Actual status is curl's -w value, asserted independently from body/JSON.

| TC | Scenario | Expected HTTP | Actual HTTP | Data assertion | Result |
|---|---|---:|---:|---|---|
| DON-HTTP-001 | unverified-login-OWNER | 403 | 403 | PASS | PASS |
| DON-HTTP-002 | unverified-login-DONOR | 403 | 403 | PASS | PASS |
| DON-HTTP-003 | unverified-login-OTHER_MEMBER | 403 | 403 | PASS | PASS |
| DON-HTTP-004 | no-jwt | 401 | 401 | PASS | PASS |
| DON-HTTP-005 | invalid-jwt | 401 | 401 | PASS | PASS |
| DON-HTTP-006 | member-create-account-denied | 403 | 403 | PASS | PASS |
| DON-HTTP-007 | create-account | 201 | 201 | PASS | PASS |
| DON-HTTP-008 | member-account-list-denied | 403 | 403 | PASS | PASS |
| DON-HTTP-009 | owner-account-list | 200 | 200 | PASS | PASS |
| DON-HTTP-010 | append-account-snapshot | 200 | 200 | PASS | PASS |
| DON-HTTP-011 | create-draft-campaign | 201 | 201 | PASS | PASS |
| DON-HTTP-012 | member-draft-hidden | 404 | 404 | PASS | PASS |
| DON-HTTP-013 | patch-draft | 200 | 200 | PASS | PASS |
| DON-HTTP-014 | open-campaign | 200 | 200 | PASS | PASS |
| DON-HTTP-015 | member-open-campaign | 200 | 200 | PASS | PASS |
| DON-HTTP-016 | member-campaign-page | 200 | 200 | PASS | PASS |
| DON-HTTP-017 | missing-idempotency | 400 | 400 | PASS | PASS |
| DON-HTTP-018 | duplicate-json | 400 | 400 | PASS | PASS |
| DON-HTTP-019 | coerced-money | 400 | 400 | PASS | PASS |
| DON-HTTP-020 | client-authority-field | 400 | 400 | PASS | PASS |
| DON-HTTP-021 | create-claim-not-receipt | 201 | 201 | PASS | PASS |
| DON-HTTP-022 | create-exact-replay | 201 | 201 | PASS | PASS |
| DON-HTTP-023 | create-conflicting-replay | 409 | 409 | PASS | PASS |
| DON-HTTP-024 | own-detail | 200 | 200 | PASS | PASS |
| DON-HTTP-025 | other-member-detail-denied | 404 | 404 | PASS | PASS |
| DON-HTTP-026 | other-member-private-collection/history | 404 | 404 | PASS | PASS |
| DON-HTTP-027 | other-member-private-collection/issues | 404 | 404 | PASS | PASS |
| DON-HTTP-028 | other-member-private-collection/refund-requests | 404 | 404 | PASS | PASS |
| DON-HTTP-029 | own-history-page | 200 | 200 | PASS | PASS |
| DON-HTTP-030 | member-ledger-denied | 403 | 403 | PASS | PASS |
| DON-HTTP-031 | owner-ledger | 200 | 200 | PASS | PASS |
| DON-HTTP-032 | private-transfer-instructions | 200 | 200 | PASS | PASS |
| DON-HTTP-033 | other-member-instructions-denied | 404 | 404 | PASS | PASS |
| DON-HTTP-034 | reserve-DONOR_RECEIPT | 201 | 201 | PASS | PASS |
| DON-HTTP-035 | finalize-DONOR_RECEIPT | 200 | 200 | PASS | PASS |
| DON-HTTP-036 | finalize-replay-DONOR_RECEIPT | 200 | 200 | PASS | PASS |
| DON-HTTP-037 | donor-receipt-download | 200 | 200 | PASS | PASS |
| DON-HTTP-038 | owner-receipt-download | 200 | 200 | PASS | PASS |
| DON-HTTP-039 | other-member-receipt-denied | 404 | 404 | PASS | PASS |
| DON-HTTP-040 | reserve-REVIEW | 201 | 201 | PASS | PASS |
| DON-HTTP-041 | finalize-REVIEW | 200 | 200 | PASS | PASS |
| DON-HTTP-042 | finalize-replay-REVIEW | 200 | 200 | PASS | PASS |
| DON-HTTP-043 | donor-owner-proof-denied | 403 | 403 | PASS | PASS |
| DON-HTTP-044 | owner-proof-download | 200 | 200 | PASS | PASS |
| DON-HTTP-045 | donor-review-denied | 403 | 403 | PASS | PASS |
| DON-HTTP-046 | confirm-receipt | 200 | 200 | PASS | PASS |
| DON-HTTP-047 | confirm-exact-replay | 200 | 200 | PASS | PASS |
| DON-HTTP-048 | stale-new-review | 409 | 409 | PASS | PASS |
| DON-HTTP-049 | request-refund-not-reservation | 200 | 200 | PASS | PASS |
| DON-HTTP-050 | approve-refund-reservation | 200 | 200 | PASS | PASS |
| DON-HTTP-051 | reserve-REFUND_TRANSFER | 201 | 201 | PASS | PASS |
| DON-HTTP-052 | finalize-REFUND_TRANSFER | 200 | 200 | PASS | PASS |
| DON-HTTP-053 | finalize-replay-REFUND_TRANSFER | 200 | 200 | PASS | PASS |
| DON-HTTP-054 | partial-refund | 200 | 200 | PASS | PASS |
| DON-HTTP-055 | release-requires-attestation | 400 | 400 | PASS | PASS |
| DON-HTTP-056 | release-untransferred-only | 200 | 200 | PASS | PASS |
| DON-HTTP-057 | partial-release-keeps-history | 200 | 200 | PASS | PASS |
| DON-HTTP-058 | request-refund-not-reservation | 200 | 200 | PASS | PASS |
| DON-HTTP-059 | approve-refund-reservation | 200 | 200 | PASS | PASS |
| DON-HTTP-060 | reserve-REFUND_TRANSFER | 201 | 201 | PASS | PASS |
| DON-HTTP-061 | finalize-REFUND_TRANSFER | 200 | 200 | PASS | PASS |
| DON-HTTP-062 | finalize-replay-REFUND_TRANSFER | 200 | 200 | PASS | PASS |
| DON-HTTP-063 | full-refund | 200 | 200 | PASS | PASS |
| DON-HTTP-064 | over-refund-denied | 409 | 409 | PASS | PASS |
| DON-HTTP-065 | fully-refunded-gross-retained | 200 | 200 | PASS | PASS |
| DON-HTTP-066 | create-additional-claim | 201 | 201 | PASS | PASS |
| DON-HTTP-067 | open-issue | 200 | 200 | PASS | PASS |
| DON-HTTP-068 | issue-under-review | 200 | 200 | PASS | PASS |
| DON-HTTP-069 | issue-resolved | 200 | 200 | PASS | PASS |
| DON-HTTP-070 | issues-latest-state | 200 | 200 | PASS | PASS |
| DON-HTTP-071 | reject-claim-not-refund | 200 | 200 | PASS | PASS |
| DON-HTTP-072 | create-additional-claim | 201 | 201 | PASS | PASS |
| DON-HTTP-073 | reserve-REVIEW | 201 | 201 | PASS | PASS |
| DON-HTTP-074 | finalize-REVIEW | 200 | 200 | PASS | PASS |
| DON-HTTP-075 | finalize-replay-REVIEW | 200 | 200 | PASS | PASS |
| DON-HTTP-076 | mismatch-without-consent-denied | 409 | 409 | PASS | PASS |
| DON-HTTP-077 | donor-specific-amount-consent | 200 | 200 | PASS | PASS |
| DON-HTTP-078 | consented-mismatch-confirmation | 200 | 200 | PASS | PASS |
| DON-HTTP-079 | reserve-ADJUSTMENT | 201 | 201 | PASS | PASS |
| DON-HTTP-080 | finalize-ADJUSTMENT | 200 | 200 | PASS | PASS |
| DON-HTTP-081 | finalize-replay-ADJUSTMENT | 200 | 200 | PASS | PASS |
| DON-HTTP-082 | fresh-correction-consent | 200 | 200 | PASS | PASS |
| DON-HTTP-083 | correction-not-second-receipt | 200 | 200 | PASS | PASS |
| DON-HTTP-084 | request-refund-not-reservation | 200 | 200 | PASS | PASS |
| DON-HTTP-085 | withdraw-request | 200 | 200 | PASS | PASS |
| DON-HTTP-086 | request-refund-not-reservation | 200 | 200 | PASS | PASS |
| DON-HTTP-087 | reject-refund-request | 200 | 200 | PASS | PASS |
| DON-HTTP-088 | create-additional-claim | 201 | 201 | PASS | PASS |
| DON-HTTP-089 | reserve-REVIEW | 201 | 201 | PASS | PASS |
| DON-HTTP-090 | finalize-REVIEW | 200 | 200 | PASS | PASS |
| DON-HTTP-091 | finalize-replay-REVIEW | 200 | 200 | PASS | PASS |
| DON-HTTP-092 | owner-self-review-labelled | 200 | 200 | PASS | PASS |
| DON-HTTP-093 | create-draft-campaign | 201 | 201 | PASS | PASS |
| DON-HTTP-094 | open-campaign | 200 | 200 | PASS | PASS |
| DON-HTTP-095 | create-draft-campaign | 201 | 201 | PASS | PASS |
| DON-HTTP-096 | open-campaign | 200 | 200 | PASS | PASS |
| DON-HTTP-097 | create-additional-claim | 201 | 201 | PASS | PASS |
| DON-HTTP-098 | reserve-REVIEW | 201 | 201 | PASS | PASS |
| DON-HTTP-099 | finalize-REVIEW | 200 | 200 | PASS | PASS |
| DON-HTTP-100 | finalize-replay-REVIEW | 200 | 200 | PASS | PASS |
| DON-HTTP-101 | allocation-source-receipt | 200 | 200 | PASS | PASS |
| DON-HTTP-102 | cancel-campaign-stop-only | 200 | 200 | PASS | PASS |
| DON-HTTP-103 | cancelled-new-intake-denied | 409 | 409 | PASS | PASS |
| DON-HTTP-104 | owner-cannot-consent-for-donor | 403 | 403 | PASS | PASS |
| DON-HTTP-105 | donor-specific-purpose-consent | 200 | 200 | PASS | PASS |
| DON-HTTP-106 | target-allocation-not-bank-income | 200 | 200 | PASS | PASS |
| DON-HTTP-107 | donor-refund-choice-not-transfer | 200 | 200 | PASS | PASS |
| DON-HTTP-108 | close-target-stop-only | 200 | 200 | PASS | PASS |
| DON-HTTP-109 | create-draft-campaign | 201 | 201 | PASS | PASS |
| DON-HTTP-110 | open-campaign | 200 | 200 | PASS | PASS |
| DON-HTTP-111 | create-additional-claim | 201 | 201 | PASS | PASS |
| DON-HTTP-112 | held-campaign-hidden | 404 | 404 | PASS | PASS |
| DON-HTTP-113 | held-instructions-denied | 409 | 409 | PASS | PASS |
| DON-HTTP-114 | stop-held-campaign-minimal | 200 | 200 | PASS | PASS |
| DON-HTTP-115 | held-private-finance-no-event | 200 | 200 | PASS | PASS |
| DON-HTTP-116 | held-count-filtered | 200 | 200 | PASS | PASS |
| DON-HTTP-117 | production-bank-policy-fail-closed | 409 | 409 | PASS | PASS |
| DON-HTTP-118 | production-proof-store-fail-closed | 503 | 503 | PASS | PASS |
| DON-HTTP-119 | old-create-replay-current-state | 201 | 201 | PASS | PASS |
| RESTORE-HTTP-001 | restored-read-0 | 200 | 200 | PASS | PASS |
| RESTORE-HTTP-002 | restored-read-1 | 200 | 200 | PASS | PASS |
| RESTORE-HTTP-003 | restored-read-2 | 200 | 200 | PASS | PASS |
| RESTORE-HTTP-004 | restored-read-3 | 200 | 200 | PASS | PASS |
| RESTORE-HTTP-005 | restored-read-4 | 200 | 200 | PASS | PASS |
| RESTORE-HTTP-006 | restored-read-5 | 200 | 200 | PASS | PASS |
| RESTORE-HTTP-007 | restored-read-6 | 200 | 200 | PASS | PASS |
| RESTORE-HTTP-008 | restored-read-7 | 200 | 200 | PASS | PASS |
| RESTORE-HTTP-009 | restored-read-8 | 200 | 200 | PASS | PASS |
| RESTORE-HTTP-010 | restored-idempotent-current-state | 201 | 201 | PASS | PASS |
| RESTORE-HTTP-011 | restored-cross-user-denied | 404 | 404 | PASS | PASS |
| RESTORE-HTTP-012 | restored-member-ledger-denied | 403 | 403 | PASS | PASS |

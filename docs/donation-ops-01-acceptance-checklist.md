# DONATION-OPS-01 - Approval and acceptance checklist

Date: 2026-10-12. This is a release checklist, not an automated PASS report.
All bank/provider/data-policy release checks are PENDING or NOT TESTED unless
explicitly supported by new evidence. Historical gates remain dated evidence.

## Approval sheet

| Approval | Status / required evidence |
|---|---|
| Direct donor-to-recipient money flow | APPROVED earlier; unchanged. No custody, initiation or automated refund. |
| Real bank/source identity policy | BLOCKED by user decision on 2026-10-12: no bank selected; keep real sources blocked. B01-B09 from [operating policy](donation-ops-01-operating-policy.md) remain unapproved. |
| Real proof/provider policy | BLOCKED: user selected continue mock on 2026-10-12; P01-P09 unapproved. |
| Exceptional transaction remediation | PENDING for reversal, wrong reference/beneficiary, unmatched or multiple IN rows. Existing amount adjustment is not their remedy. |
| Data/retention/backup access | PENDING; do not publish a fabricated retention deadline or compliance statement. |
| Existing DB/cloud rollout | NOT AUTHORIZED by this task. Fresh V1/legacy chain gate is not live deployment. |
| FE / external notification / bank transfer initiation | OUT OF SCOPE. |

Approval records must identify revision, approver role, date, evidence and exact
scope. Store private names, contacts, statements and credentials outside Git using
the team's secure channel. Approval of a bank source does not approve proof
storage, DB rollout or outgoing transfers.

## Source-specific bank acceptance - NOT TESTED

| ID | Scenario | Required assertion |
|---|---|---|
| OPS-B01 | Supported official source and unsupported/unknown source | Deterministic supported policy identity; unknown source rejects before claim/receipt/transfer write. |
| OPS-B02 | Exact case, leading zero, whitespace and identifier limits | No lossy normalization/collision; unsupported representations rejected; synthetic examples only. |
| OPS-B03 | Same row repeated in overlapping exports / HTTP replay | Exactly one account transaction, journal outcome and notice; no duplicate amount. |
| OPS-B04 | Legitimate reused bank reference across approved domains | Bank-documented scopes distinguish legitimate reuse; unsupported ambiguity rejects rather than guessing a date scope. |
| OPS-B05 | Same reference across accounts and IN/OUT | Match actual bank uniqueness rules and current composite key; cross-direction mismatch triggers contract review, not fabricated identity. |
| OPS-B06 | Pending/rejected/reversed/fee/non-VND/sub-second/timezone data | No completed receipt/refund guessed from unsupported source status/precision; posting-time rule documented. |
| OPS-B07 | Concurrent receipt/refund attempts on independent PG16 connections | Named native uniqueness, one winner; loser rolls back totals/history/proof consumption/notice. Mock policy race evidence alone is not real bank policy evidence. |
| OPS-B08 | Wrong reference/donor/account or multiple IN rows / unmatched credit | Escalate known unsupported remediation, preserve history; never edit immutable records or auto-reassign a payer. |
| OPS-B09 | Bank outage or ambiguous refund result | No automatic outgoing payment/retry; IN_APP means recording update, not bank confirmation. |

Current bank policy tests exercise FAKE-TEST-ONLY semantics, not the scenarios of
any named real bank. These rows cannot be marked PASS without a chosen official
source specification and approved synthetic examples.

## Real private-proof acceptance - NOT TESTED

| ID | Scenario | Required assertion |
|---|---|---|
| OPS-P01 | Anonymous/user/other-clan/former-owner access | Anonymous GET denied on pending/sealed/versioned objects; API donor/owner proof permissions match approved matrix; generic no-store denials. |
| OPS-P02 | Ticket reserve / finalize / sealed-object overwrite | Committed reservation visible on independent connection before I/O; provider calls outside TX; conditional copy protects source; sealed bytes cannot be replaced via an old PUT URL. |
| OPS-P03 | Mime/length/signature/decode/scan/EXIF tamper | Approved scanner/redaction outcomes and byte hashes; metadata check alone cannot mark safe content. |
| OPS-P04 | Revoke ownership, stale version/token/lease while provider responds | No verified/adopted proof or renewed download after fresh ACL failure; eventual orphan handling follows approved lease/retention policy. |
| OPS-P05 | Expired/failed/orphan/sealed/held object versions | Purge respects active claims, holds and retention; all eligible versions/delete markers removed with evidence, never only a DB link. |
| OPS-P06 | Restricted DB plus binary backup/restore / key recovery | Consistent DB/proof-version manifest, bytes/hash and replay/ACL checks; approved operators, RPO/RTO and retention propagation. Synthetic DB-only restore is insufficient. |
| OPS-P07 | Provider outage, quota exhaustion, logs and URLs | Fail closed without public fallback or financial mutation; no private URL/token/PII in logs, reports or notifications. |
| OPS-P08 | Browser CORS/TLS/IAM staging | Actual approved deployment tested; local MinIO Event evidence is not Donation S3/R2 production acceptance. |

## Existing regression evidence mapping

These are exact existing test methods/suites, not additional tests. Repeated runs
must be counted separately from unique JUnit cases and from the pending rows above.

| Existing coverage | Evidence location |
|---|---|
| Default policy/store refuse all real use | `DonationFinancialPolicyTest.productionProvidersFailClosedWithoutFakeFallback` |
| No claim when bank policy unavailable | `DonationFinancialIntegrationTest.unapprovedBankIntakeFailsClosedWithoutCreatingClaim` |
| No ticket when proof unavailable | `DonationProofIntegrationTest.unavailableRealStorageDoesNotCreateTickets` |
| Claim/replay, wrong amount and duplicate bank row | `DonationFinancialIntegrationTest` |
| Partial refund/release/correction/cancel consent | `DonationFinancialIntegrationTest` |
| Fresh proof ACL/committed reservation/outside-TX mock provider | `DonationProofIntegrationTest`, `DonationProofHardeningIntegrationTest` |
| Private IN_APP/replay/rollback/owner change | `DonationNotificationIntegrationTest` |
| User private profile regression | `Auth01UserPrivacyIntegrationTest` |
| Native races/schema and standalone curl/restore | Prior dated 01F/01G/DB-BASELINE-01 reports; not repeated as part of this documentation review unless recorded below. |

## This review's verification record

Actual run: 2026-10-12, Java 17 / Maven 3.9.9, JVM UTC, halt-on-DDL-error.
No production/test Java, API, schema, provider adapter or config was changed.
Verification used 643 byte-identical source/resource/POM inputs in a new
access-restricted TEMP snapshot. Before/after hashes matched, as did Git HEAD,
branch and status during execution. Workspace `target`, `research`, IntelliJ
and all existing databases were untouched. Source fixtures use mock providers;
environment secrets/provider overrides were cleared only in the child process.

| Run | Suites | Tests | Donation subset | Fail / Error / Skip | Build |
|---|---:|---:|---:|---|---|
| Focused six suites from the mapping above | 6 | 92/92 PASS | 83 | 0/0/0 | SUCCESS, 01:08 |
| `mvn clean install "-Duser.timezone=UTC"` H2 fast | 108 | 1436/1436 PASS | 305 | 0/0/0 | SUCCESS, 02:37 |
| PostgreSQL / native race / real curl | - | NOT RERUN | - | - | No new claim |
| Real bank / proof / binary backup / live rollout | - | NOT TESTED | - | - | NO-GO |

The focused selection was `DonationFinancialPolicyTest`,
`DonationFinancialIntegrationTest`, `DonationProofIntegrationTest`,
`DonationProofHardeningIntegrationTest`, `DonationNotificationIntegrationTest`
and `Auth01UserPrivacyIntegrationTest`. No new tests were added; do not add the
92 repeated focused cases to the full-suite total. XML and Maven summary counts
matched; unexpected DDL markers were zero. The excluded native-tagged suites
were absent from H2 reports, not counted as PASS or skipped tests.

Evidence: `%TEMP%/vietlineage-donationops01-20261012-9ec297133a124623b97ab16a65380299`
contains private logs, focused/full XML and `verification-summary.json`. Runner
completed with exit 0. Documentation ASCII/whitespace/local-link checks, 18
approval identifiers and three exact test-method mappings passed.

Git at handoff: `feat/clan-member-onboarding`, HEAD
`dc59abeea929bc4a958d7f6337552a738d505c6c`, zero staged. This review adds only
the two OPS documents and updates `memory.md`; all inherited Donation/baseline
changes remain. No commit/push; `research/` remains untracked.

H2 fast explicitly excludes `postgres-concurrency`. It cannot approve PostgreSQL
races or real bank/proof sources. Previous PG16/curl results are historical, not
new runs and not evidence of real operational policy acceptance.

## Final go/no-go

Until the separate approvals and live staging checks above are satisfied:

- Real bank policy: NO-GO, keep 409 `DONATION_BANK_POLICY_UNAPPROVED`.
- Real proof: NO-GO, keep 503 `DONATION_PROOF_UNAVAILABLE`; user chose mock.
- Existing DB rollout/IntelliJ restart: NO-GO in this task.
- Synthetic development and mock tests: allowed; do not advertise a ready
  payment processor, bank balance, compliance certificate or real-proof backup.

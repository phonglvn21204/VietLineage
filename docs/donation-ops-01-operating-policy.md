# DONATION-OPS-01 - Operating policy review package

Date: 2026-10-12. Status: PREPARED FOR REVIEW, NOT APPROVED FOR REAL MONEY DATA.

The user has confirmed that proof storage stays mocked. No real bank source has
been selected in this review. Unanswered questions and proposed controls below
are not approvals. This document does not enable a provider, authorize a database
rollout, establish a legal retention period, or change the existing API.

## 1. Approved product boundaries

- Money goes directly from the donor to the designated recipient's bank account.
  VietLineage never holds money or instructs a bank to transfer/refund it.
- The current persisted clan owner records reconciliation. The account holder or
  a role label does not acquire API authority merely by receiving money.
- An owner can review their own donation; the server records `selfReviewed`.
  This is not independent verification by the bank or by VietLineage.
- Refunds can be partial or full. Each completed transfer is recorded separately.
  Approval/reservation and release are not bank transfers.
- Cancellation stops intake and proposes refund. Reallocation requires explicit
  donor consent, with the current same-clan/same-account-identity limitation.
- A contribution grants no additional genealogy editing or approval privileges.
- Real bank policy stays fail-closed. Proof stays mock-only until a later approval.

## 2. Current implementation, not future capabilities

| Area | Current behavior / code evidence |
|---|---|
| Bank admission | `UnapprovedDonationBankPolicy` throws `DONATION_BANK_POLICY_UNAPPROVED` (409); `DonationFinancialServiceImpl.eligible` calls it before a new claim or fresh transfer instructions. Configuration of a campaign is not bank approval. |
| Receipt/refund identity | `DonationBankPolicy.identify` must derive namespace/scope; `DonationFinancialServiceImpl.bank` records account identity, direction, reference, amount and bank time. The default policy refuses identity resolution. |
| Duplicate transaction | `DonationBankTransaction` and `uk_donation_bank_transaction` enforce account identity + direction + namespace + scope + exact reference. This is not proof that a particular bank uses that uniqueness scope. |
| Proof provider | `UnavailableDonationProofStore.available` is false; reserve/finalize/download are unavailable (503 for an otherwise valid request). No working Donation S3/R2/MinIO adapter exists. |
| Proof permissions | Donor receipt: donor/current owner. Owner REVIEW/ADJUSTMENT/REFUND_TRANSFER proof: current owner only. Original actor finalizes their ticket; purpose and refund request bindings are checked. |
| History | Append-only financial journal, bank records and finalized proof provenance; authorization is rechecked for replay. No financial hard-delete/rebind endpoint. |
| Notifications | Three private IN_APP routes from 01G; generic, same-transaction and deduplicated. No bank-success claim, email/SMS/push or provider callback. |
| Deployment | Old `postgres` lineage retains V1-V4; empty PG16 DB may explicitly use `postgres,postgres-fresh`. Neither test success nor this document permits migrating an existing DB. |

Implementation references: [01D API](donation-01d-api-contract.md),
[01E authority/privacy](donation-01e-hardening-contract.md),
[01G inbox](donation-01g-in-app-notifications.md),
[DB lineage](db-baseline/README.md).

## 3. Responsibility matrix

This separates existing API authority from operating responsibilities. The
receiver and operations reviewer below are proposed human responsibilities, not
new platform roles or delegated API permissions.

| Actor | Responsibility | Must not claim |
|---|---|---|
| Donor | Check the displayed frozen destination before sending; declare a claim; provide only their own evidence; raise an issue or refund request; give exact consent when required. | A claim or uploaded screenshot proves bank settlement. |
| Recipient / fund custodian | Receive and refund money using their bank; obtain a trustworthy statement; investigate wrong destination, pending transfer or reversal with the bank. | VietLineage has custody or guarantees recovery. |
| Current clan owner | Compare statement/evidence with the frozen destination and claim; record review, reasons, reservations, actual transfers and issue decisions. | Their review is independent bank attestation; `RESOLVED` means a refund occurred. |
| Platform operator | Protect data, operate backups and availability, enforce approved access/retention and collect sanitized technical incident evidence. | Platform-admin identity automatically grants Donation proof or financial API access. |
| Project/data-policy approver | Approve source rules, responsibilities, retention, exceptions and release evidence before real-provider rollout. | An AI-generated proposal is a legal/compliance approval. |

Proposed service levels for reviewing claims, complaints and refunds need named
responsible people, escalation contacts and agreed deadlines. No deadline is
invented here; record contacts securely outside this repository.

## 4. Bank source approval record - ALL ITEMS PENDING

User decision on 2026-10-12: **no bank selected; keep real sources blocked**.
Do not choose a bank, infer statement reference rules or enable a real policy
without a new explicit decision. Synthetic/mock development can continue.

Use a separate approval record with policy identifier, revision, approver and
approval date. Include public official documentation URLs and redacted examples;
do not put statements, account numbers, credentials or customer contacts in Git.

| ID | Required decision / evidence |
|---|---|
| B01 | Bank and exact source product; bank-exported CSV/PDF or official API. Establish permitted access and how the owner verifies the source. No screen scraping, guessed credentials or arbitrary uploaded screenshot as the source of truth. |
| B02 | Define the actual reference field and bank-documented uniqueness domain: account, direction, day/statement/year or another explicit domain. Supply examples of duplicates across exports and legitimate reused identifiers. |
| B03 | Map source identity to immutable account identity. `namespace` <=64, `scope` <=128, exact `reference` <=128. Account identity already preserves leading zero/case; reference rejects surrounding whitespace and controls. No unapproved case folding, zero stripping or lossy composite-key construction. |
| B04 | Prove compatibility with the direction-separated database unique key. If the bank requires uniqueness across IN/OUT, or needs information the current `identify(account, direction, reference, occurredAt)` port cannot receive, stop for contract/schema review. Do not manufacture a scope to hide ambiguity. |
| B05 | Define bank posting time versus transaction time, timezone and finality. Current request is whole VND and civil seconds in Asia/Ho_Chi_Minh; recording time is separate. Source precision/currency/timezone mismatches must be rejected or reviewed, not silently rounded. |
| B06 | Define posted/completed, pending, rejected, reversed, fee, duplicate and disputed rows. A pending notification or donor screenshot alone cannot become a recorded receipt. |
| B07 | Specify safe import/manual entry and duplicate prevention across accounts, exports, campaigns, retries and concurrent owners. The current API takes manual fields; CSV/PDF import, OCR, polling and bank webhook processing are NOT implemented. |
| B08 | Define how the custodian verifies destination, donor/claim mapping and actual refund beneficiary without collecting unnecessary PII. Refund destination verification is presently a human/bank responsibility, not a backend guarantee. |
| B09 | Assign bank outage, uncertain result, complaint and reversal escalation, maintenance and rollback responsibilities. Approve a synthetic acceptance dataset before any real data is used. |

`DonationBankPolicy` is an identity/source policy port, not a bank connection or
signature verifier. Merely replacing it with an allow-all bean would not verify
that submitted amounts, references or screenshots correspond to bank records.
Approval must specify the trusted human/manual process or a separately designed
official read-only adapter; it never enables outgoing payment initiation.

## 5. Operating procedures - proposed, subject to source approval

1. Before intake, verify the intended recipient and immutable account snapshot;
   approve the campaign terms, contacts and supported source policy. Do not tell
   donors to transfer using a campaign whose real-provider gates are still closed.
2. Donor reads current instructions, transfers through the bank, then submits a
   claim. PENDING means declared, not received. No platform charge is initiated.
3. Owner/custodian obtains the approved statement and matches final IN row,
   destination, reference, bank time and amount. REVIEW proof is owner-supplied
   and separate from donor receipt. Missing/uncertain matches stay unconfirmed.
4. CONFIRM_RECEIPT requires a valid proof, exact identity, current version and
   fresh donor amount consent on mismatch. Rejection records FAILED but does not
   reverse a bank payment. Record and explain any dispute through the issue flow.
5. Donor requests a refund; owner approves/reserves or rejects with a reason.
   Custodian separately pays through the bank. Only after verifying the actual
   final OUT row should owner record each partial/full transfer with its bound
   proof. A timeout or ambiguous bank result must never cause a second payment
   merely to obtain a new reference.
6. To release an unused reservation, verify no outstanding transfer, attest
   `noOutstandingTransfer=true` and give a reason. Completed history is retained;
   PARTIALLY_RELEASED does not erase earlier refunds.
7. On cancellation, stop new intake; owner/custodian contacts donors using the
   agreed process. A recorded REFUND choice is not a completed refund. Explicit
   CHANGE_PURPOSE consent only reallocates purpose, not bank income/money.
8. Retry an uncertain HTTP outcome with the same idempotency key and identical
   payload after checking current authorization/state. A new key cannot bypass
   an existing bank transaction. Stale-version 409 requires a fresh authorized
   read; do not overwrite, edit journal SQL or blindly repeat a bank transfer.

## 6. Wrong / exceptional transactions

| Situation | Safe handling with current contract | Gap / constraint |
|---|---|---|
| Donor sends to wrong account | Do not confirm an IN row absent from the designated account. Custodian/donor contacts the bank; record an issue if a claim exists. | No bank recovery or cross-account reassignment API. |
| Amount differs from declaration | Require exact fresh donor consent and REVIEW proof before confirmation; retain declaration. | Consent is not bank authenticity. |
| Reused/duplicate transaction | Reject second consumption under the approved identity scope; inspect existing authorized history. | Native PG unique protection does not decide which donor owns a disputed payment. |
| Recipient receives two real transfers | Match separate statement identities; current claim confirmation is single-receipt. | Multiple IN rows per donation, unknown payer and unmatched bank credits need a separate contract; no auto-combine or automatic user creation. |
| Wrong recorded amount after confirmation | Raise issue; owner uses ADJUSTMENT proof and fresh donor consent; preserve original receipt. | Adjustment cannot reduce below completed refunds/reservations/allocations. |
| Wrong reference, account, donor or campaign recorded | Raise issue; stop further decisions on the disputed item operationally and escalate. Preserve history. | Current adjustment changes amount, not bank identity/ownership. No SQL overwrite, cancel-to-unconfirm, retarget or automatic reversal is authorized. Issue state alone is NOT a technical financial freeze. |
| Bank reversal, failed/wrong refund beneficiary | Investigate with bank; record issue and preserve existing transfer history. | No reversal ledger or beneficiary-verification adapter; real release requires a separately approved handling contract. |
| Campaign cancelled / held | Stop-only close/cancel remains available with known version; retain private financial history and explicit refund/consent flow. | No version recovery when campaign detail is hidden, no owner recovery/delegation or silent purpose change. |
| Proof provider outage or lost owner authority | Fail closed; retry only after scope/state checks. Do not adopt public/Event files. | Pending/sealed orphan cleanup and recovery require approved policy/implementation. |

## 7. Proof and privacy approval record

User decision on 2026-10-12: **continue mock; real provider UNSELECTED**.

| ID | Decision required before real storage |
|---|---|
| P01 | Choose dedicated private S3/R2/MinIO storage and deployment region; name infrastructure/data-policy approvers. Do not reuse a public bucket or Event authorization. |
| P02 | Approve proof purpose and current donor/current-owner viewer matrix; restrict operators/backups separately. No public CDN, broad clan member access or implicit platform-admin proof access. |
| P03 | Define retention trigger, exact period and eventual removal for temporary upload, failed/expired/orphan upload, sealed proof, financial free text, notification and backups. No universal number is approved here. |
| P04 | Define legal/dispute hold, release authority and treatment of immutable financial history. Existing genealogy privacy completion does not prove proof-binary or financial-text erasure. Any future purge must preserve approved provenance/obligations and needs reviewed schema/service behavior. |
| P05 | Approve minimal content, file signature/decode validation, scan/quarantine, EXIF/redaction policy, maximum size and MIME. Current 1 byte..5 MiB JPEG/PNG/WebP metadata validation is not a scanner or sanitization proof. |
| P06 | Approve pending-to-sealed conditional copy, non-overwrite server keys, versioning/lifecycle/object-lock interaction, TTL and cleanup with active leases. DonationProofStore currently has no purge/backup operation. |
| P07 | Approve TLS, least-privilege IAM, encryption/key access, narrow CORS and safe logging. Presigned URL/PII must not enter reports, analytics or notification payloads. A signed download may remain usable until expiry; unlink is not immediate revocation or remote-copy deletion. |
| P08 | Name backup/restore operators outside Git; require encrypted restricted backups, object-version manifests/checksums, restoration of DB AND binaries, replay/access checks, retention/hold propagation and lost-key recovery. Set and rehearse RPO/RTO rather than infer them from synthetic DB restore. |
| P09 | Define quota, abuse/rate limits, orphan cleanup, incident response, access review and provider downtime responsibilities. Test on isolated staging; no existing cloud data or credential access in this task. |

## 8. Release gates and next executable tasks

- OPS review package complete does not mean B01-B09 or P01-P09 approved.
- Bank implementation needs B01-B09 and exception handling compatibility first.
  Use synthetic statement examples, then separately approved read-only staging.
- Proof adapter/purge/content/backup work waits for P01-P09 and the user's later
  decision to stop mocking. Reuse shared SDK infrastructure, not Event key guards.
- Existing DB rollout remains separate: inventory/history/checksum, backup and
  restored-copy rehearsal, migration approval and operator-controlled deployment.
  Never repair, replay V1, erase applied history or restart IntelliJ to bypass it.
- Frontend remains deferred until a separate FE repository/framework is supplied.
- Use the [acceptance checklist](donation-ops-01-acceptance-checklist.md) to record
  evidence. No checkbox below or synthetic test authorizes handling real funds.

# DONATION-01D - Financial recording API

This is a testable recording workflow, not a payment processor. Money moves directly
from the donor to the designated receiving bank account. The platform never sends,
holds or refunds money. A review or transfer record is an owner's reconciliation,
not independent bank verification. User decisions approved for this slice:

- Fake bank identity policy only in automated tests. All real sources fail closed.
- Owner may release an untransferred refund reservation with an explicit attestation
  and reason. Completed transfers remain immutable.
- Private proof tests use mocks. Real uploads remain unavailable until operational
  retention, backup-access, content verification and storage policy are approved.

## Access and transport

All routes below start with /api/v1 and require an ACTIVE JWT caller. Current
clan.owner_id determines owner authority, never a role label or receiving-account
holder name. Donors retain access to their own financial history after membership
removal; that does not restore clan, Event or genealogy access. Other members may
only read eligible campaign summaries. Finance responses are no-store and omit
Event/member/location details, user contacts, statement references and object keys.

Mutations use raw JSON with an exact allowlist, duplicate/trailing-key rejection,
no query parameters, integer versions and VND amounts. Idempotency-Key is required
for all financial commands: one header value, 1..128 ASCII letters/digits/._:-.
Create returns 201; other commands return 200 with data.donation and data.entry.
Retries recheck current authorization and return the current Donation plus the
original journal entry. Different request content under the same key returns 409.
The command stores a SHA-256 digest, not a serialized response or JWT.

Amounts are whole VND, each 1..999999999999 (corrections permit zero). Bank time is
ISO local civil time with seconds, Asia/Ho_Chi_Minh. Server recording time is separate.
Reference strings retain exact case/leading zero. Production has no assumed bank
namespace, date scope or normalization rule.

## Routes

| Method and path | Authority and body |
|---|---|
| POST /clans/{clanId}/donation-campaigns/{campaignId}/donations | Owner or ACTIVE member; amount, currency=VND, optional message, expectedCampaignVersion, expectedFundAccountVersion |
| GET /donations/me | Own history; page, size |
| GET /donations/{id} | Donor or current owner; no query |
| GET /clans/{clanId}/donations | Owner ledger; page, size |
| GET /donations/{id}/transfer-instructions | Donor, PENDING and fresh intake eligibility; private frozen destination, no bank operation |
| GET /donations/{id}/history | Donor/current owner; page, size; immutable command journal |
| POST /donations/{id}/reviews | Owner; expectedVersion, reason, decision=CONFIRM_RECEIPT or REJECT_CLAIM |
| POST /donations/{id}/amount-consents | Donor; expectedVersion, reason, amount, bankReference, bankOccurredAt |
| POST /donations/{id}/issues | Donor/current owner; expectedVersion, reason |
| GET /donations/{id}/issues | Donor/current owner; page, size; roots with latest review state |
| POST /donations/{id}/issues/{issueId}/review | Owner; expectedVersion, reason, state=UNDER_REVIEW or RESOLVED |
| POST /donations/{id}/adjustments | Owner; expectedVersion, reason, correctedAmount, proofId, mismatchConsentId |
| POST /donations/{id}/refund-requests | Donor; expectedVersion, reason, amount |
| GET /donations/{id}/refund-requests | Donor/current owner; page, size |
| POST /donations/{id}/refund-requests/{requestId}/review | Owner; expectedVersion, expectedRequestVersion, reason, decision=APPROVE with amount or REJECT without amount |
| POST /donations/{id}/refund-requests/{requestId}/withdraw | Donor; expectedVersion, expectedRequestVersion, reason; REQUESTED only |
| POST /donations/{id}/refund-requests/{requestId}/release | Owner; expectedVersion, expectedRequestVersion, reason, noOutstandingTransfer=true |
| POST /donations/{id}/refund-requests/{requestId}/transfers | Owner; expectedVersion, expectedRequestVersion, reason, amount, proofId, bankReference, bankOccurredAt |
| POST /donations/{id}/disposition-consents | Donor; expectedVersion, reason, choice=REFUND or CHANGE_PURPOSE |
| GET /clans/{clanId}/donation-campaigns/{campaignId}/summary | Owner/eligible member; no donor list or bank balance |

CONFIRM_RECEIPT also requires amount, owner REVIEW proofId, bankReference and
bankOccurredAt. If amount differs from the declaration, mismatchConsentId must
bind the exact bank identity/reference/time/amount and current Donation version.
REJECT_CLAIM cannot include receipt or money fields. selfReviewed is computed on
the server. Every correction reuses the original IN transaction and requires
fresh donor consent plus an owner's ADJUSTMENT proof; it is not a second receipt.

CHANGE_PURPOSE additionally requires amount, targetCampaignId,
expectedCampaignVersion and expectedTargetCampaignVersion. Source must be
CANCELLED, target OPEN/eligible in the same clan and bank account identity. Only
unrefunded, unreserved, unallocated money can be allocated. REFUND is a recorded
choice; it is not a bank refund or an automatic approved request.

Campaign responses now also expose fundAccountVersion (config version), beside
fundAccountVersionId (snapshot ID), so a member can submit the required version
without access to owner-only account configuration.

## Refund and journal semantics

REQUESTED -> APPROVED -> PARTIALLY_COMPLETED -> COMPLETED. REQUESTED may also be
REJECTED/WITHDRAWN. Owner release of the remaining reservation yields RELEASED
when no transfer completed or PARTIALLY_RELEASED otherwise. Release requires a
manual check that no outstanding transfer exists; the platform cannot verify
that assertion against a real bank. Partial/full completed transfers remain in
the append-only history and are never deleted by release.

Donation money/version, request reservation, bank registry, journal entry and
APPLIED command commit in one transaction. Donation row locks serialize monetary
commands. Reference-dependent intake locks tree -> Event -> Location -> fund ->
campaign; change-purpose locks sorted campaign/account IDs before Donation.
Private finance reads/review/refund do not require Event visibility.

The physical model uses one typed immutable financial journal for review, issue
state changes, amount consent, corrections and allocation, not five parallel
audit tables. It preserves parent links, actor, reason and resulting version.
V3 adds five tables, native PostgreSQL scope/unique/check constraints and immutable
history/refund/proof-provenance guards; V1/V2 are unchanged. There is no generic
hard-delete or cascade-delete financial endpoint.

Summary separates originalReceived, completedRefund, refundReserved, allocationOut,
allocationIn, netRecordedReceived and purposeRecordedAmount. Fully refunded receipts
stay in originalReceived. Reservations do not reduce net. Allocation is not new
bank income. Legacy unverified records remain excluded from MVP totals.

## Private proof

| Method and path | Body/access |
|---|---|
| POST /donations/{id}/receipt-uploads | Donor; expectedVersion, mime, sizeBytes |
| POST /donations/{id}/proof-uploads | Owner; common fields plus purpose=REVIEW/REFUND_TRANSFER/ADJUSTMENT; refundRequestId only for REFUND_TRANSFER |
| POST .../receipt-uploads/{ticketId}/finalize | Original donor; expectedVersion |
| POST .../proof-uploads/{ticketId}/finalize | Original owner actor; expectedVersion |
| GET /donations/{id}/receipts/{proofId}/download | Donor/current owner |
| GET /donations/{id}/proofs/{proofId}/download | Current owner only |

JPEG/PNG/WebP only, 1 byte..5 MiB. Tickets expire after 5 minutes; claims have a
90-second lease and random server token/sealed key. Reserve/claim commit before
provider I/O; finalization and download recheck fresh ACL/version/provenance.
Expired claim responses cannot finalize another claim. No public asset or Event
media key can be adopted. Owner proof consumption is single-use and bound to the
same Donation, actor, purpose and refund request. Finalize replay cannot upload
replacement evidence.

DonationProofStore is an unavailable production port, not a working S3 adapter.
The existing shared private-media implementation only understands Event keys;
this slice does not pass Donation keys into it or invent a public fallback.
A future approved adapter must reuse the shared SDK safely and implement verified
content, conditional sealed copy, short-lived attachment signing and orphan purge.
Mock tests are not evidence of real bucket ACL, antivirus, EXIF removal or retention.

## Remaining gates

01E adds current-authority locks, broader membership/ownership/reference races,
negative authorization and rollback verification. Close/cancel now have a stop-only
path with a minimal acknowledgement, including when the linked Event is held;
normal reads, PATCH and OPEN retain their privacy gates. See
[the 01E contract](donation-01e-hardening-contract.md) for the response change and
transaction boundary. Operational free-text privacy/retention and real provider
acceptance remain release gates; new intake is blocked during hold.

01F owns final PostgreSQL rollout/restore and standalone curl login E2E. V3 has only
been designed for isolated test DBs; never restart/deploy it onto an existing DB
without inventory/backup/rollout approval. Notification, FE, real bank policies,
real proof provider, money movement and production compliance remain separate.

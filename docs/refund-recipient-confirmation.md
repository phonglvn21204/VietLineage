# Refund recipient confirmation — draft API

GET /api/v1/donations/{id}/refund-transfers/{transferEntryId}/receipt returns state, version, amount, source, refundRequestId, allowedStates and the latest 50 statements (newest first). The transferEntryId is the financial history entry id (REFUND_TRANSFER or SANDBOX_REFUND), not the sandbox attempt id or request id.

POST same path, JSON {expectedVersion, state, reason, proofId?}, Idempotency-Key required. Only donor can state RECEIVED or NOT_RECEIVED; only current owner can move NOT_RECEIVED to UNDER_REVIEW and UNDER_REVIEW to AWAITING_RECONFIRMATION. Donor may acknowledge while disputed. Reason required except RECEIVED. State/actor and prior version are recorded; exact replay returns current authoritative state. Approval alone cannot create a receipt confirmation.

Existing recorded transfers without a statement are AWAITING_CONFIRMATION, never automatically RECEIVED. SEPAY_SANDBOX is simulated money, not real bank receipt. No ledger amount, provider attempt, reservation or disbursement is changed by these endpoints. Notifications use separate source keys and route to the specific refund request (not yet a precise transfer deep link).

Optional dispute image: POST /proof-uploads beneath the receipt path with {expectedVersion: donation.version,mime,sizeBytes}; PUT to the returned private signed URL; POST /proof-uploads/{ticket}/finalize with {expectedVersion: donation.version}; include the resulting proofId in NOT_RECEIVED. GET /proofs/{proof}/download beneath the same receipt path only allows an attached proof for the donor/current owner. JPEG/PNG/WebP <=5 MiB; storage must be configured and available. No public URLs.

**Draft limitations:** proof storage and integration are unverified; image upload may be unavailable until deployment configuration is approved. No reminders, owner-wide queue, historical paging beyond 50, provider reversal or retry handling. Do not deploy until H2/PG16 tests across all five lineages, permission/replay/concurrency tests, and live Web/Mobile integration pass. No database applied by this change.

# DONATION-01E - Authority, privacy and concurrency

This slice keeps the existing 36 routes, money movement model, permissions and
V1/V2/V3 migrations. Real bank policies and proof providers remain unavailable.
No authority is granted by a role label, receipt, contribution or account holder.

## Stop-only campaign commands

POST close/cancel still require an ACTIVE current persisted clan owner, the exact
campaign version, the existing lifecycle transition and a cancellation reason
when cancelling. They lock only the campaign after authority locks. They never
hydrate Event content, detach a reference, clear a hold or modify financial data.

Their successful response uses the existing DonationCampaignResponse shape but
only returns id, clanId, version, status, closedAt and cancelledAt. Other fields
are null/omitted, including name, purpose, contact, reason, Event/account references
and publication dates. This minimal acknowledgement is used even without a hold;
it is not an extra lookup or a signal revealing which reference is held.

Normal GET/list/count/summary, OPEN and PATCH retain their reference/privacy gates.
Stopping does not make held content readable. Ordinary members cannot stop a
campaign. There is no reopen, automatic refund, ledger deletion or changed purpose.
The expected version is still mandatory. If the owner has lost the current version
while GET is hidden, this slice does not add a recovery lookup or blind override;
that operational recovery workflow requires a separate contract decision.

## Current authority and transaction boundaries

Writing transactions re-read an ACTIVE caller under PESSIMISTIC_READ, then lock
and refresh the clan before checking persisted ownership. Intake and change-purpose
also lock/re-read the membership if authority depends on ACTIVE membership. Missing
or removed membership is never treated as approval. Existing private donor history
and its valid idempotent replay do not require membership.

On PostgreSQL these are shared locks: unrelated financial commands are not
serialized behind an exclusive clan/user lock. An authority UPDATE/DELETE that
arrives after the lock waits for the financial transaction to finish; one that
commits first must be observed by the fresh check. Tests include cached old clan
state, a concurrent owner replacement, user deactivation and membership removal.
Owner replacement is simulated by a test transaction, not a new production API.

Lock order is caller -> clan -> membership (when intake requires it), followed by
the existing sorted tree -> Event -> Location -> fund -> campaign -> Donation
order. Private finance needs no Event lock. Stop-only commands need no reference
lock. Future cross-module authority writers must respect this ordering.

Read-only lists/details retain their authorized REPEATABLE_READ snapshot semantics;
this does not promise retroactive cancellation of a response that was already
authorized. Every storage reserve/claim/completion/signing recheck has its own short
fresh transaction. All authority locks end before provider I/O, so owner loss or
deactivation during I/O can commit and suppress the returned ticket/proof/URL.
No old response may publish a new proof after access is lost. A new owner cannot
finalize a ticket issued to the previous actor, including VERIFIED replay.

## Financial races and failures

Native PostgreSQL tests cover transfer/release, two transfers, correction/approval,
two allocations, claim vs close/cancel/account-disable, and both reference commit
orders for merge/privacy hold/Location visibility. Monetary races assert one winner,
one version conflict and committed projection/request/journal/registry state.
An allocation is not a second bank receipt; reserved or transferred funds cannot
be spent twice. Existing bank-reference uniqueness and create idempotency races
remain regression tests.

Injected unrelated command-storage integrity failures remain sanitized HTTP 500,
not guessed HTTP 409. The entire transaction must roll back its projection,
reservation, bank registry, journal and command. Existing finalized proof remains.
Fault injection is not a claim that a native constraint was exercised; the existing
native schema suite separately tests actual PostgreSQL constraints.

## Remaining release limits

H2 fast excludes the explicit postgres-concurrency tag. Its results do not prove
PostgreSQL locking, fix the documented H2 FK anomaly or demonstrate multi-process
load. MockMvc does not replace standalone curl/login E2E.

Private financial reasons/history are retained under financial ACL. This slice
does not erase free text, prove anonymization or revoke downloaded copies/signed
URLs immediately. A ticket abandoned after authority loss stays quarantined;
automatic orphan purge, quota, content scanning, EXIF removal, retention and backup
access still need approved operational policy and an actual proof adapter.

No migration rollout, real bank reconciliation, external money movement,
notification or frontend acceptance is implied. See the implementation report for
only the tests that were actually executed.

# DONATION-01G - Private IN_APP notifications

## Scope and Money

Money still moves directly from donor to the designated recipient's bank account.
VietLineage neither holds money nor initiates bank transfers/refunds. A notice is
an update to an owner-recorded ledger, NOT an independent bank confirmation.
Real bank/proof policies remain fail-closed; EMAIL/SMS/PUSH are not implemented.

The existing 36 Donation financial/configuration/proof routes, authorization,
versions and lifecycle remain intact. Event reminders/inbox are unchanged.

## API

| Method | Route | Result |
|---|---|---|
| GET | /api/v1/donations/notifications?page=0&size=20 | Private paged inbox, newest createdAt then binding ID descending |
| GET | /api/v1/donations/notifications/unread-count | Number of visible SENT notices |
| POST | /api/v1/donations/notifications/{id}/read | 204, idempotent; no body or query parameters |

JWT principal must be ACTIVE. Unknown/repeated query parameters, invalid paging,
or a read body are rejected. Maximum page size is 100. All responses use no-store.
Hidden, foreign, Event-only or unknown notification IDs return 404 on read.
An inbox row contains notification ID, kind, generic title, SENT/READ status and timestamp.
Financial notices have donationId, clanId and optional journal-derived refundRequestId
or issueId. CAMPAIGN_OPENED has clanId and campaignId, without donationId.
There is no account/amount/reason/message/proof/key/link to Event/member/location
or other user's identity. Client navigation must re-read the target using the current JWT.
Opening donation history still requires that endpoint's current authorization.

## Creation and Audience

- CREATE_DONATION, REQUEST_REFUND, WITHDRAW_REFUND, AMOUNT_CONSENT, DISPOSITION and
  REFUND_CHOICE notify the current owner. REVIEW (CONFIRM_RECEIPT/REJECT_CLAIM),
  refund approval/rejection/release/transfer, issue review and correction notify
  the donor. OPEN_ISSUE notifies the other party. Each committed journal entry
  creates one notice, not one per HTTP attempt.
- When owner and donor are the same user, there is one donor-audience notice,
  not two copies. Self-review remains explicitly labelled in financial history.
- If no current owner exists, owner-directed updates do not fabricate a recipient
  or block the donor's existing private financial operations. Owner recovery and
  routing undelivered administrative work are separate tasks.
- Campaign cancellation creates one notice per distinct MVP donor, including
  pending/rejected declarations. It is informative, not automatic refund or
  consent to another purpose. Multiple contributions do not duplicate this notice.
  DRAFT and CLOSED do not broadcast notifications. The new OPEN transition sends
  a CAMPAIGN_OPENED in-app notice to active clan members who can see the campaign.
  Campaign notices carry clanId/campaignId instead of donationId; financial notices
  retain donationId and may carry refundRequestId or issueId, derived from the journal.
  Current campaign visibility is rechecked in inbox/count/read; financial history ACLs remain.
- Source operations call DonationNoticeWriter with MANDATORY propagation. The
  Notification, IN_APP Delivery and immutable provenance binding commit in the
  same transaction as the journal/command or campaign cancellation. Any failure
  rolls back everything; replay does not call the writer. No after-commit task,
  volatile queue, external I/O or additional recipient lock is introduced.
- SENT means available in the in-app inbox, not seen by a person or sent by a bank.
  Reading only changes Notification.status to READ; Delivery remains SENT.
  There is no notification preference, scheduler or backfill of old commands.

## Privacy and Concurrency

Content, page count and unread count share one SQL ACL. A binding is visible only
to its recipient and matching Notification user, on an MVP donation, and either
to its donor or (owner audience) its CURRENT clan owner. Former owners cannot
read/count their previous owner notices; new owners do not inherit them. Donor
financial notices remain private and available after membership removal, loss of
owner or a genealogy privacy hold, without restoring genealogy visibility.

Read locks caller/clan authority before the notification scalar row lock, then
requeries visibility and refreshes the entity. It does not take Donation/Event/
tree/Location locks, change money/version, or reverse journal history. Existing
financial authority/reference lock order is preserved by the writer.

Cancellation fan-out is synchronous and transactional in this MVP. Large-campaign
load, fairness and multi-process deployment are NOT proved by two-connection
tests. If measured load requires batching, use a durable outbox with explicit
current-authority checks, not partial in-memory dispatch.

## Schema and Verification

V4 adds donation_notices, source/entry/notification unique constraints, recipient
and entry-scope composite FKs, inbox indexes and immutable binding trigger.
Notification read status is separate from immutable provenance. V1/V2/V3 remain
unchanged. Existing-database rollout is NOT APPROVED by this source change:
inventory, exact-history backup/restore and explicit migration approval remain
required. Starting the postgres profile against an existing DB could apply V4;
do not restart/deploy there as part of this task.

The guarded 01F runner is reused with optional -FocusedTests. It creates only
owned native PG16 databases and a byte-identical TEMP source snapshot, mocks all
providers, runs focused H2/PG, original real curl/restore regression and both full
clean install suites. Backup verification now includes V4/new provenance rows.
Actual counts/results belong in the 01G implementation report after execution;
the old 01F report remains historical evidence, not a new 01G result.

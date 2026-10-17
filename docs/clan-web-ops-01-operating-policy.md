# CLAN-WEB-OPS-01 - Sharing operating policy review

Date: 2026-10-13. Status: PREPARED FOR REVIEW, NOT APPROVED FOR REAL SHARING.

Local policy follow-up: [SHARING-POLICY-01](sharing-policy-01-local-protected.md)
records the user's limited choice of fake-only PROTECTED/direct loopback, code
<=60 minutes/one committed exchange and <=7-day retention for a NEW staging run.
It does not approve PUBLIC, real personal data, production S01-S12, existing-DB
rollout or activation. [ENABLE follow-up](sharing-enable-01-verification.md)
implements scoped local controls and records separate test evidence. Numeric
transport was explicitly approved for local fake staging only (LP-D05);
assignments/activation sign-off remain pending. Default503 is unchanged.
See the historical [handoff](sharing-policy-01-handoff.md).

The later [LOAD01](clan-web-load-01-verification.md) proves finite synthetic
two-JVM/10k-50k checks, not representative sustained capacity, real proxy/clock/
key-rotation acceptance or operational approval. Historical NOT TESTED notes
below do not negate those finite test results or make S01-S12 PASS.

Approval to prepare these documents is not approval to publish personal data,
replace the default sharing policy, configure a production proxy, or migrate an
existing database. Unanswered decisions below remain PENDING. No retention
deadline, legal compliance claim, infrastructure SLA or provider is invented.

## 1. Product boundaries already established

- Website is text-only and PRIVATE by default. It does not publish private
  genealogy, Event, Donation, contacts or media merely because a website exists.
- Current ACTIVE `clan.owner_id` controls management/publication/codes. An ACTIVE
  member reads approved published content. Role names, donations, authorship and
  operating responsibilities below do not create delegated API authority.
- PUBLIC/PROTECTED guest access needs an explicitly approved sharing policy.
  The production default is still 503 `WEBSITE_SHARING_UNAVAILABLE`, including
  issuance/exchange and non-PRIVATE publication or audience changes requiring it.
- Existing authorized unpublish/revoke/return-to-PRIVATE paths do not require
  policy approval. Normal ownership, current version and lifecycle rules remain.
- A Website grant is a scoped bearer capability, not JWT authentication, clan
  membership or permission to read another module. Invalid supplied JWT stays401.
- Publication acknowledgement is not consent from each subject, a PII scanner,
  verification of genealogy facts or permission to publish everything in a clan.

Technical contracts: [Website](clan-web-01b-api-contract.md),
[Posts](clan-web-01c-api-contract.md), [sharing](clan-web-01d-sharing-contract.md).
[01E](clan-web-01e-verification-report.md) supersedes historical Website curl and
Website-data restore NOT TESTED statements only for its synthetic test scope.

## 2. Current implementation versus operational gaps

| Area | Existing behavior / evidence | Not established |
|---|---|---|
| Admission | `UnapprovedWebsiteSharingPolicy.requireApproved/limiterSecret` refuse with503; no production allow-fake environment switch. | A real approved policy implementation or deployment enable/disable procedure. |
| Publication | Current owner/audience/content approval, access/audience epochs, approved text DTOs; no cover/media URL in guest projection. | Subject consent, browser rendering safety, automated detection/erasure of PII in free text. |
| Codes | 256-bit random secret returned once; modern codes store SHA-256 digest, issuance/expiry/issuer/usage/version. Legacy plaintext remains unchanged and untrusted. | Safe distribution, recipient identity, purge of old plaintext/records/backups. |
| Grants | Digest-only, website/code/epoch scope, <=15 minutes and <=code expiry; live owner/code/revoke/expiry predicates on reads. | Identity of the bearer, recovery of a lost token, or removal of downloaded copies. |
| Usage | Code use is consumed atomically by committed issuance, even if the successful response is lost. No successful-response replay guarantee. | An operator override to restore usage or a reason to repeatedly exchange after an uncertain result. |
| Stop | Unpublish invalidates grants; audience change while unpublished hides/version-bumps published Posts atomically; code revoke denies subsequent protected reads. | Immediate cancellation of a response authorized before revoke, PUBLIC-site restriction by revoking a code, or deletion of retained text. |
| Limiter | `WebsiteAccessLimiter`: independent committed TX before lookup; 129 fixed DB rows, global500/shard30 per60s, HMAC servlet peer, no local fallback. Later LOAD01 tested finite synthetic two-JVM/restart contention. | Approved production thresholds, fairness, DDoS protection, representative sustained capacity and real topology/key-rotation acceptance. |
| Logs | Minimal management/issuance audit: actor where applicable, action/entity ID/version; no secret or body in those records. Header filter emits no-store/no-referrer. | Every guest read audited, safe proxy/APM logs, backup operator access, full historical content revisions. |
| Lifecycle | Expiry/revoke/hide/unpublish/soft-delete restrict reads and preserve records; deleted Post slug remains reserved. | A purge endpoint/job, physical erasure, or propagating erasure into all backups/restored environments. |

Parser length checks occur after a String body is read. They do not establish
transport byte limits, connection/read timeouts, decompression bounds or safe
proxy buffering. Invalid request/authentication may fail before the limiter;
application limiting is not a blanket ingress limit for all traffic.

## 3. Responsibility matrix

These are human operating responsibilities, NOT new roles/permissions/endpoints.
Named people, contacts and private approval evidence belong outside Git.

| Responsible party | Proposed responsibility | Authority boundary |
|---|---|---|
| Current clan owner | Review website/post text for exact audience, obtain required subject permission through an approved process, distribute codes securely, unpublish/revoke promptly. | Cannot override membership/other-clan privacy, use SQL to bypass provenance, or treat old owner's review as new approval. |
| Data-policy reviewer | Approve minimal data, subject/minor/representative verification, disputed facts, retention, holds and removal process. | A review record does not automatically grant Website API access. |
| Platform operator | Approved TLS/proxy/limits/key/monitoring/backup procedures, incident triage, restricted evidence and deployment rehearsal. | No invented platform-admin content access, owner impersonation or blind version override. |
| Backup/restore operator | Restricted encrypted backups, key access and restoration into isolated nonpublic destinations; verify access revocation and retention/holds before reopening. | Backup possession does not authorize publication or testing with real PII in reports. |
| Release approver | Accept a specified policy revision, implementation, staging evidence, rollout and rollback responsibilities separately. | Test PASS or approval of this document alone is not a release sign-off. |

## 4. Sharing approval record - all S01-S12 PENDING

Use an external controlled record: policy ID/revision, approver responsibility,
date, exact scope, redacted evidence and expiry/review date. Do not put secrets,
codes/grants, private content, IP addresses or named subject lists in the repo.

| ID | Decision and evidence needed before enabling real sharing |
|---|---|
| S01 | Exact PUBLIC/PROTECTED audiences and prohibited content; subject permission and minor/representative verification; facts/dispute review. Owner acknowledgement alone is insufficient. |
| S02 | Named content/privacy incident reviewers, secure intake/escalation channels and response deadlines. No new report endpoint is assumed. |
| S03 | Retention/deletion/hold rules for every category in section5, including old plaintext and restored copies; authority and auditable removal evidence. |
| S04 | Who may access DB/backups/keys, encryption and access reviews, backup expiry and RPO/RTO; isolated restoration and reapplying stops/holds before exposure. |
| S05 | Approved deployment/TLS/trusted proxy chain and effective servlet peer. Prove spoofed Forwarded/X-Forwarded-* cannot rewrite the peer through container/framework configuration. Raw-header non-use alone is insufficient. |
| S06 | Ingress byte/header/body limits, timeout/connection limits, content-type/GET-body handling, decompression bounds and sanitized errors. Numeric parser ceilings are not transport acceptance. |
| S07 | Capacity model and approved limiter thresholds; NAT/shard collision trade-offs, DB lock contention, availability and abuse alerts. Current hardcoded500/30/60 values are test defaults, not configurable SLA. Changing them needs a separate reviewed implementation. |
| S08 | >=32-byte independent HMAC key supply via secure channel, shared-instance consistency, startup failure, rotation/restart/recovery. Do not reuse JWT/OTP/code secrets or add per-peer persistence. Rotation reshuffles shards while budgets remain; decide safe transition rather than silently resetting counters. |
| S09 | Code/grant delivery/revoke/lost-response procedure; approved operational TTL/use ceilings within existing limits, client storage and exposure controls. No URL/query-string secrets or authentication fallback. |
| S10 | Monitoring/log/APM/access-log policy, redaction and retention. Do not log Authorization/X-Website-Access-Token, exchange bodies, secret digests, signed URLs or website/post text. Define evidence needed without retaining sensitive bodies. |
| S11 | Exact clock synchronization/drift/outage policy and safe DB failure behavior; verify monotonic windows, expiry,503/429 and recovery with no local bypass. A controlled test clock is not a wall-clock SLA. |
| S12 | Reviewed real policy implementation, emergency closure/control procedure and approved staging/native/multiprocess/load/browser evidence. The two-method `WebsiteSharingPolicy` port does not enforce retention, consent, proxy limits or purge by itself. |

No production key variable, fake-policy switch, purge SQL or live rollout command
is introduced here. Required changes discovered in review need a scoped follow-up;
do not substitute an allow-all bean for the decisions and controls above.

## 5. Retention and deletion worksheet

Every duration, hold/release rule, operator and physical removal method below is
PENDING. Apply approved rules to source DB, replicas, logs, snapshots and restores.

| Category | Current retained data / gap to decide |
|---|---|
| Website/Post text, including hidden/deleted/legacy content | Soft state preserves text and slug; define subject removal, dispute/hold, provenance and re-publication review. No current purge guarantee. |
| Modern codes | Digest/issuer/scope/usage/expiry/revocation/version retained; code expiry does not delete row or audit. |
| Legacy AccessCode/AccessLog | Old plaintext/time/note/log values remain untrusted, not automatically sanitized. Inventory without exporting values to logs; define safe remediation separately. |
| Modern grants | Digest/code/website/epochs/expiry retained; define expiry retention and deletion order respecting FKs/audit obligations. No cleanup job is assumed. |
| Limiter budgets | Exactly129 bounded aggregate rows; no stored IP/per-peer digest. Decide reset/maintenance behavior without destroying enforcement or creating unbounded rows. |
| Audit/technical monitoring | Minimal module audit versus possible external request logs; define least privilege, redaction, deletion/hold and evidence granularity. |
| Backups/restored environments and external copies | Define encryption/key access, expiry, restored-data restrictions and post-backup revocation handling. Cannot promise remote-copy recall or deletion of already downloaded content. |

Unpublishing removes guest exposure, NOT private member access to every underlying
record or physical data. Owner management can retain hidden text. Individual Post
hide/soft-delete does not necessarily withdraw the Website description or other
posts that repeat the same information. Full privacy erasure needs a separately
designed and verified cross-module process; genealogy hold is not automatically
a Website free-text scrubber. Do not disable immutable/FK protections to purge.

## 6. Proposed safe operating procedures

1. Prepare approved minimal text and subject review evidence outside Git. Owner
   reviews the exact audience and current content; legacy publication flags and
   prior-owner approvals are not publication permission.
2. Only after independent policy, implementation, staging and rollout approvals,
   owner uses current versions and existing publish/prepare-publish flows. Do not
   advertise PUBLIC/PROTECTED as usable while the default503 policy remains.
3. For PROTECTED, issue only necessary limited codes; deliver using the approved
   private channel. Grant is bearer access: recipient must not share it further.
   Secret is returned once; lists/audit do not recover it. Lost-response retries
   can consume another use and must not pretend exchange is idempotent.
4. On code leak, current owner reads authorized metadata and revokes that code
   using its latest version. On Website/content exposure, unpublish the site
   first. Code revoke alone cannot stop PUBLIC access. Check site/list/detail
   denials and retained rows using synthetic safe probes; preserve minimal evidence.
5. For audience/content correction, respect lifecycle: unpublish before Website
   change; hide before Post edit. Returning to PRIVATE still requires normal ACL
   and versions. Visibility change invalidates/hides approvals; content must be
   explicitly re-reviewed/re-published. Do not silently carry prior approvals.
6. On409, authorized owner re-reads current state/version and assesses the intended
   stop/correction; no blind version reset/SQL mutation. Already-authorized reads
   may complete; downloaded copies are outside revocation guarantees.
7. Missing/inactive owner, unavailable DB, unknown version or failed audit can
   prevent normal API stops. Escalate to an authorized operator using approved
   external ingress/emergency closure controls. Those controls are proposals,
   not implemented admin API/owner recovery or permission to alter DB authority.
8. Record affected scope/actions/status/time without bodies or credentials;
   notify the designated reviewer via the approved channel. Removal/hold/recovery
   follows S01-S04; preserve restricted evidence, not a public PII incident dump.
9. Recovery requires review of current owner/audience/content, revoked codes,
   expired grants, clock/key/limiter state and restored-data restrictions. Never
   auto-republish or reuse old publication flags because service has recovered.

## 7. Database release boundaries

Current legacy application schema is V1-V7; current fresh lineage is immutable
freshV1 plus incrementalV2-V4 with guarded target4, profiles
`postgres,postgres-fresh-upgrade`. Bootstrap-only `postgres,postgres-fresh`
target1 is deliberately insufficient for the current model. Keep both histories
and old migration checksums unchanged; do not regenerate/gather them into V1.

Existing DB inventory/backup/restored-copy rehearsal/application startup and
cutover require separate explicit approval. Default postgres startup can apply
pending migrations; do not restart IntelliJ just to inspect a target. Refusal of
one migration does not roll back earlier migrations already committed.

Follow the D01-D08 release worksheet in the [checklist](clan-web-ops-01-acceptance-checklist.md)
and [DB lineage guide](db-baseline/README.md). This task does not access or change
any existing database. Shared/teammate/production history is UNKNOWN.

## 8. Handoff / NO-GO

Policy package prepared is not S01-S12 approval. Real sharing remains NO-GO503;
existing DB rollout and FE/private media/complete erasure remain separate tasks.
Synthetic development with mocked providers can continue. Next actions are review
of these decisions and a scoped implementation/staging task once they are approved,
not enabling sharing or purging data in this documentation task.

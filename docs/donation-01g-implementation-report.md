# DONATION-01G - Implementation and verification report

Verified 2026-10-12. Private IN_APP Donation notifications are implemented and
verified on synthetic data. This is NOT permission to receive real money, enable
real bank/proof providers, or migrate the existing database.

## Changes

- Seven new production classes in module/donation: DonationNotice provenance,
  repository, transactional writer, response DTO, service/interface/implementation
  and controller. Reuses existing Notification and IN_APP NotificationDelivery.
- Two narrow integration hooks: DonationFinancialServiceImpl.record and
  DonationCampaignServiceImpl.command (successful CANCELLED transition only).
  Existing commands/replay, money, permissions and Event endpoints are unchanged.
- Three new endpoints: private inbox, unread count, idempotent read. See the
  [business/API contract](donation-01g-in-app-notifications.md).
- V4__donation_in_app_notifications.sql: one table, named dedup/FK constraints,
  indexes and immutable provenance trigger. Reuses V3's entry-scope unique key;
  V1/V2/V3, POM, application configuration and ERD are unchanged.
- Three new JUnit suites (31 cases), 13 new real curl cases and four restored
  notification reads. The guarded 01F runner accepts optional focused tests;
  its snapshot, isolated cluster, provider mocks and cleanup safeguards remain.
  Backup helper now includes V4, all notice rows and two additional native probes.

## Actual Results

| Gate | Actual result | Failures / errors / skipped |
|---|---|---|
| H2 focused | 24/24, 1 suite, BUILD SUCCESS (57.166 s) | 0 / 0 / 0 |
| PostgreSQL focused | 31/31, 3 suites, BUILD SUCCESS (01:11) | 0 / 0 / 0 |
| H2 fast clean install UTC | 1421/1421, 107 suites, 305 Donation, BUILD SUCCESS (02:55) | 0 / 0 / 0 |
| PostgreSQL full clean install UTC | 1505/1505, 118 suites, 344 Donation, BUILD SUCCESS (03:40) | 0 / 0 / 0 |
| Original standalone curl | 132/132, 168 HTTP requests, including 13 new notification cases | 0 FAIL / BLOCKED |
| Restored standalone curl | 16/16, 16 requests, including 4 notification inbox/count reads | 0 FAIL / BLOCKED |
| Restored native SQL probes | 10/10, including notice immutability and source dedup | 0 FAIL |

Focused cases repeat in the full suites and are not added to full totals. Curl
cases and SQL probes are not JUnit cases. The 31 new JUnit cases comprise 24
functional/security/rollback cases, three races and four native constraint cases.
Full PostgreSQL includes unit tests too; it is not 1505 database-only tests.
H2 fast explicitly excludes postgres-concurrency: PG-only 84, H2-only 0, all
11 tagged suites present on PG and absent from H2. The known H2 FK race anomaly
is unchanged; H2 fast PASS is neither unfiltered H2 PASS nor PG race proof.

### Verified Behavior

- Claim/replay creates one notice and delivery, not a bank receipt; self donation
  does not duplicate audiences. Receipt/rejection, issue routing/review, refund
  reservation, partial transfer and release have distinct journal-kind notices.
- Generic inbox contains no amount, account number, reason, message, proof/key,
  Event/member/location reference or other user's PII. Shared SQL ACL filters
  content/count/unread before pagination. Event inbox does not include Donation.
- Foreign read is 404; missing/invalid/inactive JWT is 401; malformed paging,
  client recipient/query and read bodies are rejected. 204 read has no body and
  no-store, is repeatable, and changes neither money nor Donation version.
- Former owners lose owner-notice read/count; new owners do not inherit them.
  Donor notices survive membership removal and null clan owner. Donor issue
  continues without fabricating an owner recipient when owner is absent.
- Real genealogy privacy-hold processing followed by campaign cancellation
  creates one generic cancellation notice per distinct MVP donor, without
  reopening hidden campaign/Event data or automatically refunding money.
- Injected unknown notice integrity failures return sanitized 500 and roll back
  financial declaration/journal/command/delivery or campaign cancellation/fan-out.
  Production bank policy remains fail-closed, with no claim/notice created.
- Three PG races use independent physical connections/transactions and a timed
  barrier, no sleep/test-wide transaction: identical claims commit one notice;
  competing review versions yield one 200/one 409 and one result notice; parallel
  reads both return 204 with one READ state and unchanged money/version.
- Native bypass-service probes prove source unique (23505), recipient composite
  FK (23503) and immutable UPDATE/DELETE (23514), checking exact constraint names.

## Runtime, Backup and Safety

Actual PostgreSQL: 16.15 native Windows x64, existing official-distribution PG16
binaries, new initdb/pg_ctl TEMP cluster, loopback 127.0.0.1:15442, dedicated
trust-auth role vl_donation01f. Four UUID databases cover focused/full/HTTP/restore.
Owned HTTP servers use ephemeral loopback ports, not IntelliJ/8080. Effective
JDBC/server/data_directory, Flyway V1-V4 and Hibernate validate were checked.

Three synthetic users register/verify mock email/login over HTTP (200/distinct
principals; pre-verification login 403). Tokens/passwords/OTP remain private and
are not printed into reports. No direct SQL authentication bypass. All bank/proof/
mail providers are mocked: upload 8/seal 8 observe committed reservations using
fresh physical connections outside transactions; download 3 outside transactions.
Shared storage/Twilio/Goong/evidence have zero calls. No real binary PUT/GET.

Custom backup: 320345 bytes, readable TOC, restored into a new database. All 64
public tables (63 application plus history), 60 sequences, complete synthetic
financial/notice rows and canonical schema fingerprints match before/after
restored reads/replay and rollback-only SQL probes. READ status, unread counts,
immutable journal and notification provenance survive restore. This is NOT private
binary backup or operational disaster-recovery/RPO/RTO acceptance.

Final runner exited 0; owned cluster stopped and port released. All 638 source/
resource/POM inputs match workspace/snapshot byte hashes; workspace target and
IntelliJ were untouched. Evidence is outside Git in the restricted directory:

`%TEMP%\vietlineage-donation01f-01g-20261012-a4`

### Intermediate Failures (Not Added to PASS)

- a1: test compile found AssertJ's SQLException Throwable/Iterable overload
  ambiguity. Fixed the fixture's type assertion, not production behavior.
- a2: 24 H2 cases, three failures due to exact Cache-Control string expectation
  on 204; Spring Security returned stricter directives including no-store. Fixed
  the assertion to require no-store while retaining status/empty-body checks.
- a3: H2 24/24 PASS, PG 31 context errors before test bodies because new V4 line 3
  recreated uk_donation_entry_scope, already defined in V3 (SQLSTATE 42P07).
  Removed only the redundant V4 ALTER; reused V3's existing key. No IF NOT EXISTS,
  checksum repair, history rewrite or change to applied migration was used.
- a4: final source passed every gate in the table above. Failed clusters were
  stopped and diagnostic evidence retained outside Git.

## Remaining Gates and Git

V4 is NOT applied to any existing database; rollout V2/V3/V4 requires exact target
history inventory, restricted backup/restore rehearsal and separate approval.
Real bank rules, private proof SDK/bucket/scanning/EXIF/retention/quota/orphan
cleanup, backup operators, free-text erasure, held-campaign version recovery,
owner recovery, large fan-out/load/multi-process, preferences, external channels
and FE remain NOT TESTED or separate tasks. IN_APP has no external I/O, scheduler
or historical-notification backfill; cancellation fan-out is synchronous/atomic.

Money remains donor -> designated recipient, never through VietLineage. Neither
SENT notices nor ledger totals are bank confirmations/balances.

Branch remains feat/clan-member-onboarding; HEAD dc59abeea929bc4a958d7f6337552a738d505c6c.
Existing dirty Donation 01A-01F work is preserved. No stage/commit/push; research
remains untracked and no research file is in the Git index.

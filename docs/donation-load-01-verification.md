# DONATION-LOAD-01 - Synthetic load and durability verification

Date: 2026-10-12. Real bank/proof providers and existing databases are out of scope.

## Scope and method

This task measures the existing Donation APIs, synchronous cancellation fan-out
and concurrent financial commands. No new endpoint, permission, schema, migration,
bank initiation or proof adapter is introduced. Money remains donor-to-recipient.

`DonationLoadVerification` is an explicit opt-in JUnit class, deliberately outside
default Surefire filename discovery. Its execution condition checks the opt-in,
owned TEMP source, exact loopback `_load` database/role and actual PostgreSQL 16
data directory before Spring startup. The existing runner creates that database
on its own new cluster; it never uses localhost:15433, localhost:5432, IntelliJ,
workspace `target`, `.env`, `research` or an existing cloud bucket.

```powershell
./scripts/Verify-Donation01F.ps1 -RunSyntheticDonationTests `
    -VerifyFreshBaseline -VerifyDonationLoad `
    -FocusedTests 'DonationFinancialPolicyTest,DonationFinancialIntegrationTest,DonationProofIntegrationTest,DonationProofHardeningIntegrationTest,DonationNotificationIntegrationTest,Auth01UserPrivacyIntegrationTest,DonationNotificationConcurrencyTest,DonationNotificationSchemaTest' `
    -PgBin '<PostgreSQL16-bin>' -JavaHome '<JDK17-home>' -Maven '<mvn.cmd>'
```

`-DonationLoadOnly` is diagnostic only: it explicitly reports full regression
NOT RUN. Optional `-DonationLoadFilter` selects one simple method name, not a
script/expression. Default runner behavior is unchanged without these switches.

Measurement conditions:

- Native PostgreSQL 16.15, new trust-auth test role, 127.0.0.1:15442, no service
  installation. Runtime DB/server/data-directory ownership is checked.
- Java 17 / Maven 3.9.9; JVM UTC; Flyway enabled and Hibernate validate. Final
  release also verifies both protected legacy and fresh one-V1 lineages.
- Local Intel Core i7-13620H, 10 cores / 16 logical processors, 31.63 GiB visible
  RAM. No CPU pinning or production hardware equivalence is claimed.
- MockMvc requests run the real JWT filter/controller/service/transaction code.
  The load measurements are NOT curl/network/browser throughput measurements.
- Three warmups and 20 measured requests per read, nearest-rank p50/p95/max.
  Hibernate prepared-statement deltas include the request's JWT/authorization
  and ORM work, not raw JDBC fixture seeding. Cancel is one measured sample per
  scale, not a p95 estimate or an approved production SLA.
- Seed 1,000/5,000 fake donors and 10,000/50,000 PENDING contributions, immutable
  creation entries and matching owner notices/deliveries using SQL in the test
  fixture only. This is not a benchmark of 50,000 API claim submissions.
- Each scale also creates one actual API claim and mock-backed receipt of 1,000
  VND, then reserves 300 VND for refund. Thus actual measured populations are
  1,001/5,001 donors and 10,001/50,001 contributions. Summary must remain 1,000
  received, zero completed refund and 300 reserved before/after cancellation.
- Bulk users are synthetic fixtures, not a register/login E2E. Separate curl
  regression uses register/verify-email/mock-mail/login, never SQL auth bypass.
- Bank/proof mocks only. No signed mock URL is contacted; shared Twilio/mail/
  Goong/storage/evidence calls are denied by the inherited fixture checks.

## Measured issue and narrow fix

Baseline evidence:
`%TEMP%/vietlineage-donation01f-load01-baseline-20261012-a1`.

`DonationNoticeWriter.cancelled` previously called `em.find` per donor and then
`saveAndFlush` for notification, delivery and binding. It kept all hydrated/written
entities in the persistence context. This produces one donor SELECT and three
full-context flushes per recipient; dirty-checking cost grows as the context grows.

| Baseline | Cancel elapsed | Hibernate statements | Hibernate flushes |
|---|---:|---:|---:|
| 1,001 donors / 10,001 contributions | 8,252.24 ms | 4,018 | 3,006 |
| 5,001 donors / 50,001 contributions | 163,207.16 ms | 20,018 | 15,006 |

The baseline diagnostic had two cases: one PASS, one TimeoutException ERROR
(300-second whole-case limit, including fixture/read/full paging work), BUILD
FAILURE. The large case wrote metrics but is NOT a passing test. Preserve this
evidence; do not reinterpret its timeout as a PostgreSQL schema or integrity bug.

Narrow change in `module/donation/support/DonationNoticeWriter.java`:

- Keep the existing sorted minimum donation ID per MVP donor, source key, generic
  payload, recipient semantics and database deduplication constraints.
- Hydrate donor references in groups of 100; save each of the same three rows,
  flush once per bounded group and detach just the batch-owned objects. Preserve
  the current owner and campaign authority context; no global `em.clear`.
- All groups remain in the ORIGINAL campaign transaction. Flush is not commit:
  later failure rolls back earlier groups and the lifecycle/version transition.
  DB locks remain held to transaction completion; no async queue or partial commit.
- Ordinary financial-entry notices keep their previous immediate-flush behavior.
  Their contract, journal/command atomicity and idempotency are unchanged.
- This is bounded flushing/hydration, NOT JDBC bulk insertion: three INSERTs per
  donor remain because entity IDs use IDENTITY. There is still a synchronous
  transaction and an in-memory list of distinct donor IDs.

Intermediate optimized diagnostic:
`%TEMP%/vietlineage-donation01f-load01-optimized-20261012-a2`, 5/5 PASS,
0 fail/error/skip, BUILD SUCCESS (03:49).

| Diagnostic after fix | Cancel elapsed | Statements | Flushes |
|---|---:|---:|---:|
| 1,001 donors | 1,886.51 ms | 3,028 | 14 |
| 5,001 donors | 3,369.93 ms | 15,068 | 54 |

Final release results are recorded below after execution, not inferred from this
diagnostic. An intermediate release a3 was deliberately stopped before the full
gate to correct a newly added test assertion: `donation_commands` has no `state`
column. Its persisted rows already represent committed commands; the check uses
the actual row count. No schema/assertion meaning was weakened or result reused
as a completed release. Only its owned test JVM was stopped; IntelliJ untouched.

## Durability assertions

The opt-in suite has five cases (two scales plus three durability/concurrency
cases). It uses independent transactions and physical backend PID observations;
there is no transaction around a whole test, sleep-based race or single JVM lock.

| Case | Assertions |
|---|---|
| Scale 1,001 and 5,001 donors | Ledger first/last page, own history, owner inbox/unread and non-zero summary status/data; exact ACL counts; no leaked contacts/account/key; bounded statement/flush counts; one cancel notification/delivery/binding per donor; stale cancel 409; financial values/versions unchanged; all ordered ledger page IDs equal native scoped IDs without missing/duplicate rows; outsider inbox/history empty and member ledger denied. |
| Failure at donor 500 of 1,000 | HTTP 500 for the deliberate persistence exception, campaign/version remain OPEN/original, no partial notices/deliveries/notifications after rollback, then retry completes exactly 1,000 donors. Sequence consumption on rollback is not claimed to reverse. |
| Cancel versus new intake during fan-out | Hold the cancel TX at its first notice, observe zero uncommitted cancel bindings externally, then observe the intake backend blocked by that exact cancellation backend using `pg_blocking_pids`. Release latch: cancel 200, intake 409, exactly 1,000 complete notices, no new contribution. |
| Eight-way financial contention | Eight actual request transactions meet before the business lock, with eight distinct native backend PIDs. Same-key claims return eight 201 replays but persist one claim/creation entry/notice. Receipt and partial refund each have one 200/seven 409, one bank row/notice per direction, expected amount/reservation/version, exactly five journal and five committed command rows. No unexpected 500 or deadlock. |

All latch/barrier/future waits have timeouts. The cancellation SQL/flush bounds
guard against reintroducing per-donor hydration/full flush, not against every
possible production latency. Existing small rollback test now injects at `save`
for the cancellation path instead of `saveAndFlush`; its rollback assertions remain.

## Final release verification

Evidence: `%TEMP%/vietlineage-donation01f-load01-release-20261012-a4`.
Final runner exit 0; XML/log summaries match, zero unexpected DDL markers.

| Final gate | Suites | Actual result | Time / notes |
|---|---:|---|---|
| Focused H2 | 6 | 92/92 PASS, 0 fail/error/skip | BUILD SUCCESS, 01:06; 83 Donation / 9 AUTH-01 |
| Focused native PG16.15 | 8 | 99/99 PASS, 0 fail/error/skip | BUILD SUCCESS, 01:22; 90 Donation / 9 AUTH-01 |
| Full H2 fast `clean install` UTC | 108 | 1436/1436 PASS, 0 fail/error/skip | BUILD SUCCESS, 02:39; 305 Donation |
| Full PG16.15 legacy `clean install` UTC | 119 | 1520/1520 PASS, 0 fail/error/skip | BUILD SUCCESS, 03:22; 344 Donation |
| Full PG16.15 fresh `clean install` UTC | 119 | 1520/1520 PASS, 0 fail/error/skip | BUILD SUCCESS, 03:24; 344 Donation |
| Opt-in native PG load | 1 | 5/5 PASS, 0 fail/error/skip | BUILD SUCCESS, 03:51; all five cases on final source |
| Fresh/legacy native baseline verification | - | 11/11 PASS | Canonical schemas equal, refusal/rollback/replay gates retained |
| Actual curl regression | - | 132/132 PASS; 168 requests | Three distinct verified HTTP logins; mock providers |
| Curl after restore | - | 16/16 PASS; 16 requests | New owned restored DB/server |
| Native SQL after restore | - | 10/10 PASS | Exact named constraint and SQLSTATE probes |
| Negative runner preflight | - | 5/5 PASS | Missing opt-in, load-only without approval, unsafe filter, old output and research output refused before side effects |

The full legacy/fresh JUnit case sets match exactly. PG-only 84/H2-only zero;
11 tagged native suites are present on PG and explicitly excluded from H2 fast.
H2 does not run or pass those cases. The opt-in five load cases are outside the
1520 default total; do not add repeated focused/diagnostic/lineage runs as unique
tests, or call all 1520 cases DB-only tests.

Final read metrics (20 samples after three warmups, ms):

| Operation | p95 at 10,001 contributions | p95 at 50,001 contributions | Hibernate statements/request |
|---|---:|---:|---:|
| Owner ledger first page | 21.49 | 15.40 | 7 |
| Owner ledger last page | 16.05 | 20.35 | 6 |
| Own donation history | 10.03 | 5.98 | 4 |
| Owner inbox | 43.12 | 365.47 | 4 |
| Owner unread | 22.16 | 200.39 | 3 |
| Campaign summary | 20.49 | 28.12 | 8 |

Final cancellation metrics:

| Donors | Baseline cancel | Final cancel | Statements before -> after | Flushes before -> after |
|---|---:|---:|---|---|
| 1,001 | 8,252.24 ms | 1,450.84 ms | 4,018 -> 3,028 | 3,006 -> 14 |
| 5,001 | 163,207.16 ms | 3,472.76 ms | 20,018 -> 15,068 | 15,006 -> 54 |

These are observed single-command improvements, not a cancellation p95, payment
settlement guarantee or throughput SLA. Read queries/schema were NOT tuned; their
timing differences across runs must not be attributed to a read-path optimization.

Backup: readable 320192-byte custom archive; all synthetic rows, sequences and
canonical schema fingerprints match on restore (64 public tables / 60 sequences).
No private binary or real statement was used. Mock upload/seal observations each
8, outside DB transactions and after independently observed committed reservations;
download observations 3; shared external providers zero calls in HTTP verification.

644 source/resource/POM inputs byte-match before/after the snapshot run. Protected
source/archive baseline check passes; fresh SQL SHA256 remains
`BE141F050002F66D1981A9206289ACBF80B8578B40D2E9D9B0A6FD98950FCE55`.
Independent cleanup check: no postmaster.pid, exclusive port15442 probe succeeds,
zero owned Java/PostgreSQL/pg_ctl processes. Failed/aborted diagnostic clusters
were also stopped, and all execution sessions ended.

## Files and Git

Task edits only:

- `src/main/java/com/company/project/module/donation/support/DonationNoticeWriter.java`
- `src/test/java/com/company/project/module/donation/DonationLoadVerification.java` (new opt-in suite)
- `src/test/java/com/company/project/module/donation/DonationNotificationIntegrationTest.java` (one cancellation fault-injection hook)
- `scripts/Verify-Donation01F.ps1` (optional guarded load phases)
- `docs/donation-load-01-verification.md` (this report)
- `memory.md`

No POM, production config, SQL, ERD, other domain or live-target changes. Git
`diff --check` passes; the two inherited Event LF-to-CRLF warnings remain untouched.
Branch `feat/clan-member-onboarding`, HEAD
`dc59abeea929bc4a958d7f6337552a738d505c6c`; five inherited tracked modified files
and 57 untracked status entries overall, zero staged. Research stays untracked,
tracked research zero. No commit/push and no existing database migration.

## Remaining limits

- No real bank policy, private Donation proof provider, content scan, retention,
  binary backup, cloud acceptance, existing-DB rollout or FE acceptance.
- No sustained RPS, multi-process deployment, production SLA, CPU saturation or
  exhaustive history sizes. Warmup/read percentiles are local descriptive results.
- Owner inbox/unread are slower at 50,000 owner notices; constant SQL count does
  not make their count/sort cost constant. Do not call the global read path
  production-scalability certified. Query-plan/index work requires measurements
  and the separate approved immutable-schema migration path, not editing V1.
- Cancellation still holds the campaign/authority locks while inserting three
  rows per distinct donor. Much larger campaigns need a separately designed
  benchmark and possibly durable asynchronous fan-out with an approved contract.
- H2 fast excludes native concurrency cases and cannot prove PostgreSQL races.
- Database/schema/provider secrets are not written into this report. No
  stage/commit/push; inherited Donation/baseline work and untracked research stay.

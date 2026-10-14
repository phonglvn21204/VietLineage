# CLAN-WEB-01E - Standalone HTTP, Restore and Revocation

Date: 2026-10-13. This is a verification task, not a deployment, operational-policy
approval, frontend implementation or change to the 22 existing Website routes.

## Scope and Guards

- Explicit `VerifyWebsite` opt-in on the existing guarded synthetic runner.
- New owned native PostgreSQL 16 TEMP cluster, loopback15442, synthetic test role;
  dedicated source/restored databases and ephemeral Tomcat ports, never8080.
- Effective JDBC URL, PostgreSQL product/version and owned data_directory checked.
- Register -> unverified login403 -> mock-mail OTP -> verify-email -> login200 ->
  /me identity check for three distinct synthetic Website accounts. No SQL edits
  to passwordHash/emailVerified and no real mail/SMS/Goong/storage/bank calls.
- Actual `curl.exe -o response -w "%{http_code}"`, JSON UTF-8 without BOM via
  `--data-binary @file`. JWT/grant headers travel through stdin; status and JSON
  are parsed before private request/response files are removed. Reports contain
  only case labels/status/data-assertion results, never credentials or bodies.
- Approved sharing policy/controlled clock exist only in explicit src/test
  configuration selected by the standalone test main. A separate app startup
  without that configuration verifies real default-policy503 and allowed stop.
- No production Java, migration, POM, application profile, ERD or live DB changes.

## HTTP Coverage

Management lifecycle, private member content, public/protected guest projection,
post preparation/publish/hide/soft-delete, same/cross-scope slugs, optimistic
versions, strict body/query validation, access-code creation/list/revoke, digest-only
persistence, code exhaustion, grant scope/expiry/revocation, unchanged AUTH-01 and
grant-not-JWT rules. Each Website response checks status/envelope plus no-store
and no-referrer; reader DTO keys are allowlisted. Controlled clock advances into
new limiter windows; expiry tests use exact instants without sleeping. This is
not a wall-clock or production-threshold acceptance test.

Final route coverage is required to be 22 normalized method/path shapes and is
written to website-route-coverage.txt. Case totals count actual assertions, not
the 60 historical specification IDs or a claim that every variation was tested.

## Data-Filled Restore

Four synthetic Websites include PRIVATE, PROTECTED and retained PUBLIC scope;
Posts include published and soft-deleted records. Modern Codes/Grants include
live, revoked/exhausted and short-expiry states. Current code digests are checked
against in-memory secrets; trusted codes must not store legacy plaintext.

The existing backup gate captures every public table row, sequence and canonical
schema/constraint/index/function/trigger fingerprint, creates a readable custom
pg_dump archive, then restores into a new owned DB. Full fingerprints must match
before reads. Saved Website requests are replayed with RAM-only original tokens
and the captured clock. Expected projections/revocation/scope must persist.

Guest reads legitimately commit limiter counters. After restore reads only the
data fingerprint of website_access_budgets may change: it must retain exactly
129 bounded rows. Every other table, sequence and schema fingerprint must remain
identical. This does not ignore Website/Post/Code/Grant changes or grant use counts.

Four additional restored native probes require exact vendor SQLSTATE and named
constraint: duplicate grant digest23505, cross-website code scope23503, immutable
modern code identity23514, and duplicate retained/deleted post slug23505.
Each probe rolls back and must preserve the complete fingerprint.

## Native Revocation Races

Ten new PostgreSQL-only cases, independent transactions/backend PIDs and bounded
latches, no sleep/outer test transaction:

- Guest site read versus code revoke/site unpublish: both authorization orders.
- Member site read versus membership removal/null owner/inactive owner: both orders.

A request whose query already authorized may finish after revoke commits. A query
released only after revoke commit must be denied; subsequent site/list/detail
reads must all fail closed and retained Post/Code/Grant rows must not disappear.
These schedule query authorization boundaries, not a claim that MVCC SELECTs
block revocation. Existing native write/exchange/audience races are rerun separately.
Two connections in one JVM are not multi-process or sustained-load acceptance.

## Execution Checkpoint

| Gate | Actual Result |
| --- | --- |
| Initial focused H2 | 134/134 PASS / BUILD SUCCESS |
| Initial focused PostgreSQL 16.15 | 150/150 PASS / BUILD SUCCESS, including 10 new races |
| Initial standalone | Stopped after 109 successful assertions; retained-public-site expected200/actual503 |
| Final focused H2 / PostgreSQL | 134/134 and 150/150 PASS / BUILD SUCCESS |
| Website standalone | 124/124 PASS, 133 curl requests, 22 normalized routes |
| Website restored HTTP reads | 14/14 PASS; only bounded limiter counters changed |
| Default real sharing policy | 5/5 PASS; guest/exchange503, private member read and revoke still work |
| Restored Website native constraints | 4/4 PASS, exact named SQLSTATE23505/23503/23514 |
| Full H2 fast clean install UTC | 1617/1617 PASS, 117 suites, BUILD SUCCESS / 02:56 |
| Full PostgreSQL legacy V1-V7 clean install UTC | 1749/1749 PASS, 134 suites, BUILD SUCCESS / 05:02 |
| Full PostgreSQL fresh V1-V4 clean install UTC | 1749/1749 PASS, 134 suites, BUILD SUCCESS / 08:39 |
| H2 Website core/sharing Asia/Ho_Chi_Minh | 91/91 PASS, 5 suites, BUILD SUCCESS / 04:16 |

Initial standalone failure was test-only clock rollback after checking expiry.
WebsiteAccessLimiter correctly rejects a timestamp earlier than its committed
window_start. Removed clock rewind; limiter, policy and assertions remain intact.
Initial evidence stays in TEMP website01e-20261013-a1 and is not relabeled PASS.

Supplemental unchanged Donation regression gates passed: HTTP132/132, restore16/16,
native restored SQL10/10 and baseline/schema guards11/11. The Website-data-filled
custom dump is339025bytes; all66 public tables/61 sequences and complete canonical
fingerprints matched before reads. These executions are separate from JUnit totals.
All final gates have zero failures/errors/skips and no DDL error markers. Full
builds use clean install/UTC/halt-on-DDL-error; XML and Maven totals match.
Legacy/fresh native case sets are equal, PostgreSQL-only132 and H2-only0. H2 fast
excludes the17 postgres-concurrency suites; native runs include them. UTC+7 here
is H2 only, not a claim of PostgreSQL/standalone UTC+7 execution.

## Specification Evidence Boundaries

| Historical IDs | Evidence Here | Boundary |
| --- | --- | --- |
| CW-59 | 22 Website route shapes, real curl/verified mock-mail login/status plus JSON/headers | Test backend only, no production provider/IntelliJ |
| CW-60 | Full data fingerprints, saved projections/revoked access, 4 restored named DB probes | No existing-DB rollout or binary backup claim |
| CW-49 | 4 new read-stop authorization orders plus rerun exchange-stop tests | Not every read route/concurrent ordering or multiple processes |
| CW-31/CW-50 | 6 new member-read authority cases plus rerun existing owner-write tests | Owner recovery/ABA/direct DBA/future writers remain separate |
| CW-40 | Exact before/at expiry under monotonic controlled clock | No wall-clock expiry/operational clock SLA claim |
| CW-27/CW-28 | Curl scoped pages/count, rerun original stable-paging tests | Not standalone sustained large-dataset performance |
| CW-32/CW-56 | Allowlisted text DTOs, lifecycle hide/unpublish | Browser escaping and complete free-text/binary/User/backup erasure NOT TESTED |
| CW-43 | Existing mock/DB limiter tests and native runs; backward-clock fail-closed observed | Operational proxy/key/threshold/body policy and DDoS acceptance NOT APPROVED |
| CW-57/CW-58 | Website response headers/sanitized reports and full regression gates | No assurance about external proxy/access-log/provider deployment |

This is not a replacement live status for all60 specification rows. Variations
not explicitly exercised are NOT TESTED; operational-policy decisions are not
inferred from a passing fixture. Historical01A PLANNED labels refer to that stage.

## Files and Evidence

- New WebsiteHttpE2EVerification and WebsiteAuthorityRevocationPostgresTest in module/website tests.
- Existing DonationHttpE2EVerification: explicit Website hook and default-policy startup only.
- Existing DonationBackupVerification: Website probes and strict budget-only read exception.
- scripts/Verify-Donation01F.ps1: opt-in and checked Website summaries.
- This report, acceptance evidence notes and memory are updated from executed results.
- Final runner TEMP: vietlineage-donation01f-website01e-20261013-a2, exit0.
- UTC+7 TEMP: vietlineage-website01e-asia-20261013-a3, exit0.

## Final Audit

Both owned PostgreSQL clusters are stopped; no postmaster PID file, listener15442
or owned Java/PostgreSQL/pg_ctl/curl helper remains. All execution sessions finished.
No existing DB15433/5432, backend8080, IntelliJ, production provider, stage, commit
or push was used. Research remains untracked (0 tracked files).

Runner verified719 byte-identical source/POM inputs before/snapshot/after; all558
production/POM files separately match the pre01E genealogy-version snapshot.
Workspace target/research and all prior dirty work were preserved.

Branch `feat/clan-member-onboarding`, HEAD
`dc59abeea929bc4a958d7f6337552a738d505c6c` unchanged. Final status11 tracked dirty
files/92 untracked entries (including previous work)/0 staged. Diff-check passes
with only existing Event LF/CRLF warnings. Eight files changed in this task:
the two new Website test classes, two existing Donation test helpers, the runner,
this report, the historical acceptance intro, and memory.md.

## Remaining Gates

Real sharing operational retention/backup-access/trusted proxy/body-size/key/threshold
policy remains NOT APPROVED and sharing defaults503. No automatic free-text/User/
binary/backup erasure claim. Browser escaping/FE, private Website media, multiprocess
load, owner recovery and existing-DB inventory/backup/rollout require separate scope.
H2 fast excludes postgres-concurrency and does not fix the H2 FK engine anomaly.
Do not turn the historical 60 PLANNED rows into a blanket PASS from these results.

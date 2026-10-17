# CLAN-WEB-LOAD-01 - Synthetic scale and two-JVM verification

Date: 2026-10-13. Scope: test-only PostgreSQL16 load harness, not production load
acceptance, operational sharing approval, new API, schema change or frontend.

## Scope / safety

- Reuse the guarded native TEMP runner with explicit `VerifyWebsiteLoad`.
  Owned loopback15442, dedicated fake role/database, effective JDBC/PG16 and
  data_directory checked before Spring startup and in both HTTP runtimes.
- No existing DB15433/5432, backend8080, IntelliJ restart, provider activation,
  production key, migration edit/application, stage, commit or push.
- Default sharing503 is unchanged. Approved policy/shared key/monotonic clock
  exist only in explicit src/test configuration and a guarded test main.
- All prior dirty work/research preserved. No production Java/POM/config/SQL change.

## Scale gate

`WebsiteLoadVerification` is opt-in, outside default Surefire discovery.
Two cases: 10,001 and50,001 Posts, including one actual API-created/reviewed Post.
Bulk fixture distributes70% PUBLISHED,10% HIDDEN,10% DRAFT,10% DELETED, with exact
synthetic owner/audience/version provenance. Bulk SQL is volume preparation,
not an assertion that ordinary clients can bypass publication approval.

Existing MockMvc/controller/service/native repository flow, mock providers and
synthetic JWT fixtures measure member first/last/page100 and owner first/last.
Three warmups/20 samples report nearest-rank p50/p95/max, Hibernate statements
and entity loads. Bound20 SQL/entities per request detects per-Post hydration;
there is no unapproved latency/RPS SLA assertion. All pages are compared in order
with an independent scoped native slug census,7,001/35,001 published rows, no
missing/duplicate items. Count/DTO allowlists/negative ACL/unchanged versions and
retained states are checked. Timeout300 seconds remains unchanged.

Exact Hibernate member page/count SQL templates are captured without bind values;
EXPLAIN ANALYZE/BUFFERS on the owned fixture produces local JSON plans. The probe
rolls back; it does not rewrite production queries or force production plan modes.
After bulk insert, ANALYZE covers Posts and the small ACL parent tables, which may
not cross autovacuum's analyze threshold. This is fixture preparation, not a live
DB maintenance command or proof that every deployment has suitable statistics.

## Two-process gate

`WebsiteMultiProcessVerification` starts a real Tomcat in the coordinator JVM
and another real Tomcat in a child JVM. Different OS PIDs/ephemeral ports, shared
owned PG16 database/JWT key/independent HMAC test key. HTTP uses Java HttpClient,
not MockMvc or curl. User registration -> unverified login403 -> mock-mail OTP ->
verify -> login200 -> /me occurs through real HTTP for two distinct fake accounts;
the second JVM validates the member's token/principal. No passwordHash or
emailVerified SQL edits are used for those HTTP principals. Tokens/passwords/codes
remain in RAM; logs/results contain only static case labels/status/counts.

| Case | Assertion |
|---|---|
| Verified principals across JVMs | Two distinct HTTP accounts, second backend validates shared JWT identity. |
| Large read burst | 80 real requests,8 barrier-synchronized clients, both backends; first/last page count/projection and immutable versions at50,001 Posts. |
| Single-use code exchange | Eight concurrent attempts across both nodes: one200/seven404, one grant/use/audit; resulting grant works on either node. |
| Shared peer quota | Same loopback peer/key,32 attempts across nodes:30x200/two429, global+one shard counters30. Not a global500 or different-IP fairness test. |
| Quota after restart | Stop/restart only the owned child JVM; next read429, committed counters unchanged. |
| Missing global budget | Both nodes503 with no local fallback/grant mutation; restore only the missing fake budget row. Not a network/whole-server outage test. |
| Code revoke, authorized read first | Actual native read authorized before writer commits may finish200; later site/list/detail denied on both nodes. |
| Unpublish, authorized read first | Same boundary; no physical Post deletion. |
| Code revoke before query | Query released after real HTTP writer commit404; subsequent reads denied. |
| Unpublish before query | Same commit-before-query ordering on separate JVMs. |
| Same-version PATCH | Exactly one200/one409, version+1, one audit and DB content equals winner. |

Read boundary wraps/delegates the real Spring Data repository in test only; native
SQL executes and the real HTTP writer runs in the other JVM. Coordination uses
bounded latches/barriers and worker stdin/file-watch acknowledgements, no sleep or
test transaction around both sides. Already-authorized response completion is
allowed; this does not claim plain SELECT blocks a writer or immediate recall.
The remaining stop list/detail checks use a retained populated PUBLIC site; the
PROTECTED stop fixture has no Posts, so its detail404 is not independent proof of
blocking a retained protected Post. Original01E regression covers that separately.

## Diagnostic history - retained, not counted as final PASS

- a1: testCompile failure, reassigned variable captured by lambda; no test ran.
- a2: two scale cases, one timeout ERROR at50,001; complete paging assertions
  eventually returned but300-second JUnit gate failed. Not relabeled PASS.
- Equivalent SQL bind-scope experiment barely changed timings, so no speculative
  production ACL/query change was made. Actual Hibernate SQL plan on a3 fixture
  improved roughly115ms ->42ms after parent-table ANALYZE (single diagnostic sample).
  This establishes statistics influence, not the entire latency/root-cause/SLA.
- a3: probe accidentally bound a detail-query slug as bigint; fixture probe failure,
  not a production endpoint/DB compatibility error. Filter restricted to exact
  paged/count templates, with per-case capture reset and proper slice parameters.
- a4: scale2/2 PASS/BUILD SUCCESS; HTTP gate stopped after verified principals
  because Clan create uses HTTP201/body success200. Harness now asserts that exact
  existing create/member convention, retaining strict Website envelope and HTTP.
- a5: multiprocess-only diagnostic11/11 PASS,80-read burst4383.66ms. Scale/full
  regression explicitly NOT RUN in that diagnostic. Both JVMs and cluster stopped.

Initial experiment statistics differ with cache/load/plan/fixture state. Do not
report the diagnostic115->42ms as a production optimization or generic-plan fix.
No service/repository/permission/schema change was justified by these experiments.

## Final gate - executed

Final evidence: `%TEMP%/vietlineage-donation01f-websiteload01-release-20261013-a6`.
Native PostgreSQL16.15 started with bundled initdb/pg_ctl in a new owned TEMP
data_directory, loopback15442/trust-auth fake role. No Docker/shared DB used.
Java17/Maven3.9.9/UTC/halt-on-DDL-error. Final runner exit0; XML and Maven counts
match, no failures/errors/skips or DDL markers. All722 input bytes matched before/
snapshot/after;558 production/resource/POM files independently match pre-task OPS.

| Gate | Actual result | Build / time |
|---|---|---|
| Focused H2 | 115/115,7 suites | SUCCESS / 04:41 |
| Focused native PG16 fresh | 131/131,9 suites | SUCCESS / 02:48 |
| Full H2 fast clean install UTC | 1617/1617,117 suites | SUCCESS / 02:50 |
| Full PG16 legacy V1-V7 clean install UTC | 1749/1749,134 suites | SUCCESS / 04:48 |
| Full PG16 fresh V1-V4 clean install UTC | 1749/1749,134 suites | SUCCESS / 04:47 |
| Opt-in native scale cases | 2/2,10,001/50,001 Posts;7,001/35,001 ordered published rows | SUCCESS / 01:37 |
| Two-JVM real HTTP | 11/11,0 failures,80-read/8-client batch1565.63ms | PASS, separate from JUnit |
| Negative guard probes | 4/4: no opt-in/foreign URL/role/cwd rejected before Spring | PASS, separate process probes |

Legacy/fresh test case sets are equal; PG-only132/H2-only0. H2 explicitly excludes
all17 postgres-concurrency suites, not counted as PASS/skipped. No H2 FK engine fix
or H2 native-race proof. The2 load cases and11 HTTP scenarios are separate from
default full totals; do not add repeated focused/diagnostic executions to them.
The guard checker was rerun with explicit shell Path/Pattern arguments; only the
corrected v2 checks are used as evidence. No foreign target was connected.

Final scale samples (MockMvc/native SQL, not HTTP RPS or a production SLA):

| Operation | p95 at10,001 Posts | p95 at50,001 Posts | Hibernate SQL / loaded entities per request |
|---|---:|---:|---|
| Member first20 | 32.49ms | 55.38ms | 5 /3 |
| Member last20 | 17.46ms | 53.48ms | 4 /3 |
| Owner first20 | 16.04ms | 20.02ms | 7 /4 |
| Owner last20 | 11.22ms | 18.20ms | 6 /4 |
| Member first100 | 21.60ms | 65.24ms | 5 /3 |

Independent census/paging and retained-version assertions passed at both scales.
Four captured exact Hibernate page/count plans (two per scale) are local evidence;
no bind values or data bodies are put in this report. Performance differs from
earlier diagnostics under machine/cache/plan state; no source optimization claimed.

Unchanged regression gates reran successfully: Website curl124/22 routes/133requests,
restore14/default-policy5/native restored SQL4; Donation curl132/168requests,
restore16/native SQL10; historical baseline/schema11. Custom DB dump339032bytes,
all66 public tables/61 sequences/canonical rows/schema retained; after Website
guest reads only bounded budget counters may change. All providers mocked; shared
Twilio/Goong/storage/evidence zero calls, no real mail/SMS/bank/cloud data or binary
DR claim. This reruns01E evidence, not all60 historical acceptance variations.

All six owned diagnostic/release clusters are stopped, including the diagnostic
plan replays. No postmaster PID file, listener15442 or owned Java/PG/pg_ctl/curl
helper remains; all execution sessions completed. Workspace target/research and
IntelliJ/current databases untouched. No staged files/commit/push.

## Files / Git

Six files changed in this task: new WebsiteLoadGuard, WebsiteLoadVerification,
WebsiteMultiProcessVerification, existing scripts/Verify-Donation01F.ps1 opt-ins,
this report and memory.md. No endpoint/DTO/lifecycle/permission/production query,
POM/YAML/SQL/migration/schema/ERD change. Existing untracked source/dirty work kept.

Branch `feat/clan-member-onboarding`, HEAD
`dc59abeea929bc4a958d7f6337552a738d505c6c` unchanged. Final status11 tracked dirty
files/95 untracked entries,0 staged; research0 tracked. Diff-check passes with only
pre-existing Event LF/CRLF warnings. Real sharing still503, not rollout approval.

## Reproduction

```powershell
./scripts/Verify-Donation01F.ps1 -RunSyntheticDonationTests -VerifyFreshBaseline `
    -VerifyWebsite -VerifyWebsiteLoad -PgBin '<native-PG16-bin>' `
    -JavaHome '<JDK17-home>' -Maven '<mvn.cmd>'
```

`WebsiteLoadOnly` skips regression for diagnostics. `WebsiteMultiprocessOnly`
requires that diagnostic mode and also skips scale tests; neither is a complete
release gate. OutputRoot must be new/owned under TEMP. Helpers refuse foreign URLs,
roles, data_directory/cwd and backend8080. No live-database command is provided.

## Remaining boundaries

This is a finite two-JVM correctness/burst test with a controlled clock and shared
key, not sustained RPS, independent wall-clock drift, mixed keys/rotation, arbitrary
nodes, network partitions, global quota saturation, TLS/proxy/DDoS/fairness/browser
or production operating-policy acceptance. Representative larger user/membership
cardinality, larger text/datasets and cold/warm plan variability need approved
capacity work. Bulk statistics/plan sensitivity remain operational considerations.
Retained data/expiry/revoke do not imply purge/complete erasure or backup deletion.

Real sharing still503; S01-S12 and D01-D08 from the
[OPS review](clan-web-ops-01-operating-policy.md) /
[release checklist](clan-web-ops-01-acceptance-checklist.md) remain unapproved.
FE/private Website media and existing-DB rollout remain separate scopes.

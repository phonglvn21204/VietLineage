# BE coverage: web batch 01 — 2026-12-13

## Scope and source

Input: `aaca1b862b68e2ea01d1019e8bac96a88e33ef9f` on
`codex/be-coverage-90-20261212`. This batch adds business-decision tests in six
classes. It does not change production code, the POM, exclusions, coverage
thresholds, existing assertions, SQL/migrations, or FE code.

The four handoff drafts were reviewed against the current production source and
existing tests, then revised before integration. They are not counted as tested
merely because they were present in `next-batch-drafts`. The original handoff
reports and draft files remain historical inputs.

**Execution status: focused PASS; full H2 PASS.** Focused execution completed
316/316 tests in six XML reports; the final full H2 run completed **5,112/5,112
tests in 287 XML reports**. Both have zero failures/errors/skips, Maven exit 0
and `BUILD SUCCESS`. Independent validation reconciled all 173 new invocations
against the 73 mapped methods in both runs, verified unchanged source/POM
input, and matched all 1,410 production class files to the input build.

**The 90% LINE and BRANCH objective is not yet met.** The final H2 measurement is
**91.671382% LINE** and **79.247573% BRANCH**. The coverage threshold gate and
native PostgreSQL groups are **NOT RUN** for this batch. [results.json](results.json)
contains the machine-readable outcome and the limits of this verification.

## Business requirements

The complete method-level mapping is in [requirements.md](requirements.md).

| Test class | Added behavior |
| --- | --- |
| `ClanMembershipDecisionBoundaryTest` | Legacy membership conflicts; SQL-state/constraint classification; authorization after refresh; partial clan updates; directory paging; current management capabilities; role creation and duplication. |
| `SuccessionCouncilBoundaryTest` | Vietnam civil-date boundaries; inclusive terms/appointments; unavailable users/profiles/memberships; identity-link changes during refresh; stable council fingerprints; missing owners and branch holders. |
| `FamilyBranchDecisionBoundaryTest` | Unavailable roots and parent redaction; inventory/graph bounds; valid ancestry; null root/parent patches; unreadable parent filters; audit and no-write oracles. |
| `WebsitePublicationDecisionBoundaryTest` | Publication acknowledgement; live-theme changes; no-op edits; legacy or malformed selections; guest-subset limits; current resource ownership; deterministic slug alternatives. |
| `BankHubIntegrationTest` | Hosted-link reservations; delayed responses and successor preservation; version/environment gates; disabled commands/worker; uncorrelated/stale lifecycle callbacks; reactivation retaining fund identity and its unique snapshot. |
| `GenealogyImportIntegrationTest` | Explicit SOURCE/TARGET alias reconciliation; disclosed destination evidence; private file metadata redaction; changed evidence eligibility; rejected evidence outside the disclosure grant. |

The service-unit refresh scenarios verify revalidation logic. BankHub uses a
synthetic provider. Neither establishes PostgreSQL lock scheduling, native
transaction isolation, or live bank-provider compatibility.

## Focused execution

The successful focused retry used the preceding clean compilation with new
Surefire and JaCoCo destinations. It ran the complete six classes, including
their existing integration cases. It was an `install` retry, not another clean
build. The final full H2 run used a separate fresh `clean install` build.

| Class | Executed cases | Added cases | Failures / errors / skipped |
| --- | ---: | ---: | --- |
| `ClanMembershipDecisionBoundaryTest` | 25 | 25 | 0 / 0 / 0 |
| `SuccessionCouncilBoundaryTest` | 44 | 44 | 0 / 0 / 0 |
| `FamilyBranchDecisionBoundaryTest` | 42 | 42 | 0 / 0 / 0 |
| `WebsitePublicationDecisionBoundaryTest` | 27 | 27 | 0 / 0 / 0 |
| `BankHubIntegrationTest` | 86 | 25 | 0 / 0 / 0 |
| `GenealogyImportIntegrationTest` | 92 | 10 | 0 / 0 / 0 |
| **Total** | **316** | **173** | **0 / 0 / 0** |

[focused-validated.json](focused-validated.json) records independently checked
XML/testcase counts, source and report hashes, bytecode equality, Maven success,
and the explicit distinction between measured coverage and an executed gate.
The focused coverage percentage describes only this subset and is not the BE
full-suite coverage result.

[new-cases-focused.json](new-cases-focused.json) and
[new-cases-full-h2.json](new-cases-full-h2.json) both confirm **73 new methods /
173 new invocations**, matched to the requirement mapping and actual testcase
elements. These invocations are included in the reported run totals; they are
not added to those totals a second time.

The separate [test bytecode comparison](focused-full-test-bytecode.json) also
matches all **500 test class files** from the successful focused retry to the
fresh `full-h2-03` compilation, by relative path and SHA-256. This confirms
compile identity; execution is established separately by the completed reports.

## Original-source baseline retry

**FAILED / INCOMPLETE.** The original-source retry exited Maven **1** with
Surefire fork exit **137** while `EventFinanceIntegrationTest` was active.
Its 57 completed reports contain **956 tests, 0 failures, 0 errors, 0 skips**;
these suite attributes were independently reconciled with testcase elements.
The active class did not produce a completed report, and the complete baseline
must not be called PASS. The reason for the fork termination is not established
by the available evidence.

[baseline-attempt.json](baseline-attempt.json) preserves the completed-report
hashes, counts, exit codes, unchanged-input check and log hash. There is no full
JaCoCo report from this failed retry. The 4,939-case / 91.36% LINE / 78.28% BRANCH
reference remains the **historical handoff** result, not a newly reproduced
baseline.

## Incomplete modified full attempts

The first modified full attempt, `full-h2-01`, was deliberately interrupted
after prolonged status/launch delays, with launcher exit **130**. Its completed
68 XML reports contain **1,226 cases, 0 failures/errors/skips**, independently
reconciled with testcase elements. It is **INCOMPLETE**, not a successful full
run, and has no full coverage report. Source/POM input remained unchanged.
See [full-h2-attempt-01.json](full-h2-attempt-01.json).

A fresh `full-h2-02` clean build used these additional process properties:

```text
-Dspring.test.context.cache.maxSize=8
-Dspring.datasource.hikari.minimum-idle=0
```

Both are already used by the project's
[Donation verification script](../../../../scripts/Verify-Donation01F.ps1) and
[recorded H2/PG verification](../../../donation-01c-implementation-report.md).
They bound retained test contexts and idle pool capacity. No test selection,
assertion, timeout, crypto, production source, POM, exclusion or coverage
threshold was changed. The cause of the earlier delays and baseline fork
termination remains unconfirmed; this retry does not establish an OOM diagnosis.

The second modified full attempt, `full-h2-02`, was deliberately interrupted
after three existing `LocalSharingArtifactsTest` cases reported
`NullPointerException`. The failure occurred in `LocalSharingArtifacts.create`
at `Path.of(System.getenv("TEMP"))`: the isolated launcher had not supplied
`TEMP`. This is an **INCOMPLETE run with observed errors**, not a full-suite
PASS. Its 146 completed reports contain **2,462 cases, 0 failures, 3 errors,
0 skips**, independently reconciled with testcase elements. Source/POM input
remained unchanged. Numeric launcher/Maven exit codes are unavailable, and
neither a completed Maven build result nor a full JaCoCo XML report is present.
See [full-h2-attempt-02.json](full-h2-attempt-02.json).

## Temporary-directory diagnostics

The scratch launcher was then updated to set `TEMP`, `TMP` and `TMPDIR` to the
same owned, per-run `tmp` directory. No Java source, guard, test, assertion or
timeout was changed. This environment correction applies to
`local-artifacts-01`, `local-artifacts-02` and the subsequent `full-h2-03`; it
must not be attributed to the earlier attempts. These environment variables and
the JVM's `java.io.tmpdir` point to the same owned directory in each such run.

`local-artifacts-01` is a separate diagnostic selecting only
`LocalSharingArtifactsTest`. It reuses the `full-h2-02/build` compilation, runs
`install` with new report and JaCoCo destinations, and retains the two documented
cache/pool settings. It completed **3/3 tests, 0 failures/errors/skips**, Maven
exit **0** and `BUILD SUCCESS`, with unchanged source input. This confirms only
the selected cases; it does not complete the interrupted full run.

The additional `local-artifacts-02` diagnostic selects
`LocalSharingArtifactsTest,LocalSharingRuntimeBoundaryTest` against the same
reused compilation and aligned temporary-directory settings. It checks the
runtime boundary cases affected by the same environment assumption. It completed
**40/40 tests in two reports, 0 failures/errors/skips**, Maven exit **0** and
`BUILD SUCCESS`, with unchanged source input. It has separate report and
execution-data paths and does not supply the full-suite result.

## Final full H2 measurement

The fresh `full-h2-03` `clean install` completed successfully with the documented
cache/pool settings and corrected per-run temporary-directory environment.
The following results come only from this run's completed XML and JaCoCo report.
Interrupted attempts, the focused run and the diagnostics are not combined with
this execution data.

| Final measurement | Observed result |
| --- | --- |
| Maven completion and exit code | **BUILD SUCCESS**, exit **0** |
| Elapsed time | **1,776.226 seconds** |
| Completed Surefire reports and executed cases | **287 reports; 5,112 / 5,112 cases** |
| Failures / errors / skipped | **0 / 0 / 0** |
| LINE covered / total and percentage | **25,921 / 28,276 = 91.671382%**; 2,355 missed |
| BRANCH covered / total and percentage | **13,060 / 16,480 = 79.247573%**; 3,420 missed |
| Source/POM inventory | **1,726 files unchanged** during the run |
| Production bytecode | **1,410 / 1,410 class files identical** to the input build |
| Test bytecode | **500 / 500 class files identical** to the successful focused compilation |
| Coverage denominator validation | **Unchanged** LINE and BRANCH totals; independently reconciled counters |
| Coverage threshold gate | **NOT RUN**: this measurement uses `-Dvietlineage.coverage.check.skip=true`. |

[full-h2-validated.json](full-h2-validated.json) records independent validation
of the completed build, suite attributes against actual testcase elements,
source/POM fingerprints, production bytecode, report hashes and coverage
counters. The H2 plan minimum of **5,112** is now confirmed by the completed XML.

Against the **historical handoff** reference, this batch adds **89 covered lines
and 159 covered branches**, or **0.314755 and 0.964806 percentage points**,
respectively. This comparison does not turn the failed current baseline retry
into a successful reproduction. With the unchanged denominator of 16,480,
90% BRANCH requires **14,832 covered branches**; the current measurement is
**1,772 covered branches short**.

The following updated reports were generated from the single completed
`full-h2-03` JaCoCo XML. The original handoff reports remain unchanged.

| Report | Contents |
| --- | --- |
| [coverage-summary.json](coverage-summary.json) | Report counters, source-report and CSV hashes, inventories, focused package/source summaries and counter reconciliation. |
| [be-classes.csv](be-classes.csv) | Missed LINE/BRANCH per class, ordered by missed branches and lines. |
| [be-missed-methods.csv](be-missed-methods.csv) | Methods with missed lines or branches, including descriptors and available source-line positions. |
| [be-missed-branches.csv](be-missed-branches.csv) | Source-file lines with missed branch outcomes and their covered/missed counts. |

Coverage percentages use the report-level counters. Source-file LINE totals and
additive class BRANCH counters reconcile to that report; nested-class LINE sums
are not substituted for the LINE denominator.

## Runtime and commands

The execution runtime is Temurin JDK 21.0.10+7, Java compilation release 17,
Maven 3.9.9, JaCoCo 0.8.15, JVM timezone UTC. The source/POM hashes are recorded
before each run and checked after execution. Test-only `JWT_SECRET` and
`OTP_PEPPER` values are generated in memory; their values are not included in
this report.

The sandbox requires the environment's CA trust store for Maven downloads and
preloading `byte-buddy-agent-1.14.13.jar` in the test JVM because Mockito's
dynamic self-attach is unavailable. These are launcher settings; project
dependencies and test assertions are unchanged. Each retry receives a new
Surefire directory and new JaCoCo execution data.

All H2 measurements use `-DexcludedGroups=postgres-concurrency` and
`-Dvietlineage.coverage.check.skip=true`. The skip flag bypasses only the coverage
threshold check for this measurement. It does not skip the selected H2 tests and
does not establish acceptance.

The exact Maven argument arrays are in [commands.json](commands.json), copied
from each run's recorded command file after that run is launched. Per-run
environment overrides are recorded separately from the argument arrays. The
final full measurement is the `full-h2-03` entry; earlier attempts and the two
diagnostics retain their distinct command and result histories.

### Infrastructure diagnostics retained in the history

An initial dependency-resolution attempt failed with a PKIX trust-chain error
before compilation or tests. Using the environment's CA trust store resolved
that launcher issue. The first original-source clean run was then interrupted
during the environment diagnosis, before any completed Surefire XML report.
The first clean focused run produced two completed reports with **69 tests,
0 assertion failures, 69 initialization errors, 0 skips**, caused by Mockito's
unavailable dynamic self-attach. That run was interrupted and is not PASS.

Preloading the existing ByteBuddy agent resolved self-attach. The focused retry
above completed all 316 cases successfully. No failed or interrupted attempt is
merged into the successful run's JaCoCo data; no dependency, assertion, timeout,
crypto setting, or production code was changed to obtain this result.

## PostgreSQL and acceptance

**NOT RUN:** `pg-main`, `pg-finance`, `pg-bank`, `pg-clan`, and the final
`scripts/coverage-run.py --mode acceptance` workflow. This web environment has no
PostgreSQL server/client binaries, Docker/Podman, or provisioned disposable PG16
database satisfying the native guards. No guard was bypassed. The historical
404/404 native result in the parent handoff is not a result for this batch.

The updated [acceptance-plan.json](acceptance-plan.json) preserves all 43 native
classes and their four group minima (323 / 41 / 22 / 18). Its H2 minimum is 5,112,
confirmed by the final full-run XML. Plan validation checks inventory and
structure only; it does not execute the native groups or the acceptance gate.

After reviewing this commit, AI local should run the focused classes, a full
clean H2 build, and the five-group acceptance workflow on one fresh compilation
with guarded disposable native databases. Acceptance must remove the coverage
skip flag and meet both unchanged 90% thresholds. Do not merge historical native
execution data with this web run.

## Evidence handling

Only sanitized summaries, report hashes, source/bytecode fingerprints, and
coverage tables belong in this folder. Raw logs, Surefire XML properties, test
tokens, and database credentials are not committed. The updated missing-coverage
tables were generated only from the completed final full H2 report, without
using the focused subset or mixing execution data from different runs.

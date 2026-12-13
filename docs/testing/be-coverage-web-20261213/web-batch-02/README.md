# BE coverage: web Batch 02 — 2026-12-13

## Outcome and source

**Batch 02 is ready for AI local review.** Fresh focused and full H2 builds passed:
**266/266** and **5,272/5,272**, respectively, with zero failures, errors or skips.
This batch adds **88 business-test methods / 160 executed cases** in four test files.
All 5,112 baseline testcase identities remain in the full result.

**The 90% LINE and BRANCH objective is not met.** Final full H2 coverage is
**92.368086% LINE** and **80.388350% BRANCH**.
Every Maven run in this batch explicitly uses
`-Dvietlineage.coverage.check.skip=true` as a baseline/measurement. Test success
is not acceptance: the coverage threshold check and PostgreSQL groups are
**NOT RUN**. The POM still defaults to enforcing both 0.90 thresholds.

Input/confirmed remote HEAD before editing:
`9cf0ff6f81127e5678e47d3c7b192148bdecc05f` on
`codex/be-coverage-90-20261212`. The complete `memory.md`, `AGENTS.md`, style
guide and handoff were read before edits. The input is the current Git branch,
not historical ZIP/patch artifacts or uncompiled drafts.

Only the four test files below, this new evidence folder and an append to
`memory.md` change. Production, POM, migrations, FE, existing test assertions,
exclusions, coverage denominators and thresholds remain unchanged.

## Behavior and test mapping

The exact requirement → source predicate → method → expected result mapping is
in [requirements.md](requirements.md). Each new invocation is reconciled against
actual focused and full XML in [new-cases-focused.json](new-cases-focused.json)
and [new-cases-full-h2.json](new-cases-full-h2.json).

| Test class | New methods | New cases | Entire focused class | Failures / errors / skips |
|---|---:|---:|---:|---|
| `SuccessionIntakeAndReviewBoundaryTest` | 32 | 57 | 57 | 0 / 0 / 0 |
| `MemberLifecycleDecisionBoundaryTest` | 24 | 49 | 49 | 0 / 0 / 0 |
| `GenealogyImportIntegrationTest` | 13 | 26 | 118 | 0 / 0 / 0 |
| `EventFinanceIntegrationTest` | 19 | 28 | 42 | 0 / 0 / 0 |
| **Total** | **88** | **160** | **266** | **0 / 0 / 0** |

| Area | Business decisions and protected state |
|---|---|
| Genealogy import planning | Duplicate evidence/identity reasons; canonical relationship and partnership conflicts; temporary endpoint normalization; nested branch reuse; archived roots/metadata; existing parent links; excluded roots; invalid and valid order graphs. Exact blockers, authority denials, provenance/mappings, destination name/version/parent preservation and scoped request/audit state are checked. |
| Succession | Designation visibility; owner/holder/nominee authority; stale plans and authority; candidate eligibility and fallback; unplanned intake; amendments/cancellation; disputes, consent and council timing including exact 14-day boundaries; evidence/rejection attestations; notices and scope boundaries. Rejections preserve plans, requests, owner/branch state and do not write/transfer/notify. |
| Member lifecycle | Archive/merge eligibility; composition and clearing of legacy/structured dates; validation of resulting profiles; graph bounds; foreign/legacy relationships; order cycles and converging parents; symmetric and unconfirmed facts; alias/media retention; source consent/proposal handling; stale versions/authority; malformed or foreign restoration data. Expected profile/graph changes and protected state are asserted separately. |
| Event finance | Draft assignee validation before replacement; current-owner checks on replay; replay after later progress, submission or payment; cancelled events, missing end dates and open bank campaigns; refund/return amount and time boundaries; reservation preservation; cross-event items; reused payment references with committed rollback/proof reuse; automatic-closure actor/history. HTTP ACLs and full scoped financial rows are checked. |

Finance snapshots read all columns of the scoped tables used by the assertions,
including command history, balances, proof, ownership, membership and bank facts.
Import snapshots cover the listed genealogy columns and versions, complete import
request state, authority and scoped audit; they do not claim every column of every
database table. Authorized preview adds exactly one attributed audit entry;
denied operations add none. Unit tests check collaborator boundaries and exact
state; they do not establish SQL execution or PostgreSQL locking.

## Fresh baseline and completed runs

A detached worktree at the exact input commit reproduced the complete baseline
before this batch. Its source and POM stayed unchanged during execution.

| Run | Build | XML reports | Executed / passed | Failure / error / skip | Seconds |
|---|---|---:|---:|---|---:|
| `batch02-baseline-h2-01` | fresh `clean install`, exit 0 | 287 | 5,112 / 5,112 | 0 / 0 / 0 | 452.214 |
| `batch02-focused-01` | fresh `clean install`, exit 1 | 4 | 266 / 260 | 6 / 0 / 0 | 120.02 |
| `batch02-focused-02` | fresh `clean install`, exit 1 | 4 | 266 / 265 | 1 / 0 / 0 | 129.806 |
| `batch02-focused-03` | fresh `clean install`, exit 0 | 4 | 266 / 266 | 0 / 0 / 0 | 121.877 |
| `batch02-full-h2-01` | fresh `clean install`, exit 0 | 289 | 5,272 / 5,272 | 0 / 0 / 0 | 520.533 |

The failed attempts remain recorded in [focused-attempt-01.json](focused-attempt-01.json)
and [focused-attempt-02.json](focused-attempt-02.json). They are not PASS and their
execution data is not merged into any successful report. Both compiled; failures
were in new test assertions/fixtures, with no errors or skips.

The corrections, checked against unchanged production source, were:

- Draft budget replacement has an exact plan-version increment of **2** because
  existing code flushes the changed budget, then touches and flushes the plan.
  Budget revision still increments exactly **1**, and replay changes neither.
- `budgetItemId` compares exact numeric identity rather than Jackson's Java
  numeric-node subclass. No old assertion changes.
- Future-time fixtures use seconds precision to satisfy the existing exact
  19-character input grammar. Reader **403** and owner future-date **400**
  assertions remain intact.
- Reused-branch preview projects the exact source label. Execution still must
  preserve the destination's stored name, version, parent and relationship.
- The new command-receipt assertion uses the actual DTO field `resultVersion`
  and requires equality with the persisted plan version.

All corrections are confined to added tests. No test was removed, disabled,
skipped or given a weaker pre-existing assertion.

## Coverage from the single final full H2 report

| Metric | Fresh input baseline | Final Batch 02 | Delta |
|---|---:|---:|---:|
| LINE | 25921 / 28276 = 91.671382% | 26118 / 28276 = **92.368086%** | +197 lines; +0.696704 percentage points |
| BRANCH | 13059 / 16480 = 79.241505% | 13248 / 16480 = **80.388350%** | +189 branches; +1.146845 percentage points |

Final missed counts are **2158 lines** and **3232 branches**.
With the unchanged branch denominator, 90% requires **14,832**
covered branches: **1,584 more** are still needed.

| Priority production class | Baseline BRANCH | Final BRANCH | Covered delta |
|---|---:|---:|---:|
| `SuccessionServiceImpl` | 156 / 209 (74.641148%) | 208 / 209 (99.521531%) | +52 |
| `EventFinanceServiceImpl` | 148 / 184 (80.434783%) | 177 / 184 (96.195652%) | +29 |
| `GenealogyImportPlanning` | 490 / 552 (88.768116%) | 525 / 552 (95.108696%) | +35 |
| `MemberLifecycleServiceImpl` | 130 / 174 (74.712644%) | 173 / 174 (99.425287%) | +43 |

[coverage-comparison.json](coverage-comparison.json) preserves exact before/after
class counters. [be-classes.csv](be-classes.csv),
[be-missed-methods.csv](be-missed-methods.csv) and
[be-missed-branches.csv](be-missed-branches.csv) were regenerated only from the
completed final full report. [coverage-summary.json](coverage-summary.json)
contains all report counters, inventories and reconciliation.

The user's AI local reference for the input commit is **5,112 PASS, LINE91.69%,
BRANCH79.28%**. Those rounded percentages are attributed local evidence, not
exact raw counters available here. This session's fresh baseline is stated
separately. Against Batch01's preserved web XML, the fresh baseline differs by
one covered branch in `AuthServiceImpl` (120 instead of121); production source
and bytecode are equal. The runtime-path cause is not diagnosed, and no delta
is inferred from the user's rounded percentages.

The final full run covers121 `AuthServiceImpl` branches again. One branch of the
observed +189 total delta therefore repeats that already observed path variation;
it is not attributed to the new Batch02 tests. The four priority classes account
for159 additional covered branches in the exact class-counter comparison.

## Independent integrity checks

- Surefire suite attributes, individual testcase outcomes, unique identities,
  class selection and zero retry/flaky elements were reconciled. All **5,112**
  prior testcase identities remain; exactly **160** additions match the **88**
  mapped methods.
- Source/POM inventories cover **1,728 files** in both successful modified runs,
  unchanged before/after. A separate comparison to input confirms only two new
  and two appended test files; **2,028 protected tracked files** are byte-equal.
- Every original line in both modified integration files is retained. Source
  comparisons contain insertions only, including imports and helpers.
- All **1,410 production `.class` files** match the fresh baseline byte-for-byte.
  All **506 test `.class` files** match between the successful focused
  compilation and independent fresh full compilation.
- JaCoCo report/package counters reconcile to source-file LINE counters and
  additive class BRANCH counters. LINE and BRANCH denominators and the class
  inventory are unchanged. Nested-class LINE sums are not substituted for the
  source-file denominator.
- All builds/reports/JaCoCo data use separate fresh directories. No focused,
  failed, historical or native data is merged into the final measurement.

See [baseline-validated.json](baseline-validated.json),
[focused-validated.json](focused-validated.json),
[full-h2-validated.json](full-h2-validated.json),
[source-comparison.json](source-comparison.json) and
[retention-and-test-bytecode.json](retention-and-test-bytecode.json).

## Commands and runtime

The exact executed Maven argument arrays and exit codes for all five runs are
in [commands.json](commands.json). Runtime: Temurin JDK21.0.10+7, compilation
release17, Maven3.9.9, JaCoCo0.8.15, JVM timezone UTC. The existing ByteBuddy
1.14.13 agent is preloaded because dynamic self-attach is unavailable here.
Maven uses the environment CA trust store. Synthetic `JWT_SECRET`/`OTP_PEPPER`
are generated in memory and not published.

The scratch launcher invocations for the final verified runs were:

```text
python3 runtime/run-maven.py /workspace/scratch/046cde76478e/batch02-baseline-source batch02-baseline-h2-01 -Dspring.test.context.cache.maxSize=8 -Dspring.datasource.hikari.minimum-idle=0 clean install
python3 runtime/run-maven.py /workspace/scratch/046cde76478e/VietLineage batch02-focused-03 -Dspring.test.context.cache.maxSize=8 -Dspring.datasource.hikari.minimum-idle=0 -Dtest=SuccessionIntakeAndReviewBoundaryTest,MemberLifecycleDecisionBoundaryTest,GenealogyImportIntegrationTest,EventFinanceIntegrationTest clean install
python3 runtime/run-maven.py /workspace/scratch/046cde76478e/VietLineage batch02-full-h2-01 -Dspring.test.context.cache.maxSize=8 -Dspring.datasource.hikari.minimum-idle=0 clean install
```

The launcher supplies `-DexcludedGroups=postgres-concurrency`,
`-Dspring.jpa.properties.hibernate.hbm2ddl.halt_on_error=true`,
`-Dvietlineage.coverage.check.skip=true`, UTC, isolated build/reports/JaCoCo paths
and the documented JVM arguments. `TEMP`, `TMP`, `TMPDIR` and `java.io.tmpdir`
all point to the same owned per-run directory. Context cache8 / Hikari minimum
idle0 are the previously documented runtime controls. No timeout, crypto or
dependency changes were made.

## PostgreSQL, acceptance and review handoff

**NOT RUN:** `pg-main`, `pg-finance`, `pg-bank`, `pg-clan`, the non-skipped
JaCoCo threshold check and the final `scripts/coverage-run.py` acceptance
workflow. This environment has no `postgres`, `initdb`, `pg_ctl`, `psql`,
Docker/Podman or `pwsh`, and no provisioned owned disposable PostgreSQL16
database satisfying the existing native guards. No guard was bypassed.
Historical **404/404** native results are not Batch02 verification.

[acceptance-plan.json](acceptance-plan.json) preserves all **43 native classes**.
Its minima are H2 **5,272**, pg-main **323**, pg-finance **69**, pg-bank **22**,
pg-clan **18**. The finance increase includes the **28 inherited additions** in
`EventFinancePostgresIntegrationTest`; **432 native invocations** is only a
source expectation, not a pass count. Plan structure was checked by the existing
runner; [acceptance-plan-validation.json](acceptance-plan-validation.json)
explicitly records structure-only validation. Native and H2 counts must not be
added as a unique-system test total.

AI local should review this commit, rerun the focused classes and a fresh full
clean H2 build, then run guarded native groups on an owned disposable environment.
When the remaining coverage work reaches both thresholds, acceptance must use
one fresh compilation for the declared groups, remove the coverage skip flag,
and require zero failures/errors/skips. This batch stops for that review;
no merge or deployment is part of the handoff.

Only sanitized summaries, testcase/report hashes, source/bytecode fingerprints
and coverage tables are committed. Raw Surefire properties, logs, JWT/test
secrets and database credentials are excluded from this evidence folder.
`SHA256SUMS` is generated from staged Git blob bytes, excluding itself.

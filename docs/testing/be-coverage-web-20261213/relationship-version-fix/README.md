# Relationship tree version fix — verified baseline for Person 1

Parent: `eaa797ae4dcbda78d98d812f3a8a968a7d839f3b` (`codex/be-coverage-90-20261212` checked at start).
The separate fix commit is the starting point of `codex/be-coverage-person-1`; Batch04 starts only after this full H2 gate.

## Defect and correction

Creating a relationship called `touchTrees()` but a repeated timestamp did not dirty the endpoint tree. The successful write therefore left `@Version` unchanged. A fixed-clock regression reproduced this: **9 tests / 7 failures / 0 errors / 0 skips**. The natural-timestamp and unauthorized cases already passed.

`saveNew()` now captures endpoint versions, touches and flushes the trees, then uses `PESSIMISTIC_FORCE_INCREMENT` only for an endpoint whose revision has not advanced. Same-tree endpoints are deduplicated by ID. The existing clan/tree lock scope, transactional boundary, invariants, audit, update behavior and rollback are preserved. No timestamp is invented and no version field is assigned manually.

## Executed verification

| Run | Tests | XML | Failures / errors / skips | Result |
| --- | ---: | ---: | --- | --- |
| Fixed-clock RED | 9 | 1 | 7 / 0 / 0 | Expected regression failure |
| Relationship focused clean install | 98 | 6 | 0 / 0 / 0 | PASS |
| Fresh full H2 clean install | 5,441 | 296 | 0 / 0 / 0 | PASS |

All 5,432 baseline invocations remain, plus exactly nine regressions. Original test and fixture files and POM are byte-identical. Of 1,410 compiled production classes, only `FamilyRelationshipServiceImpl.class` changes. Regression source bytes are identical from RED to green.

Actual full JaCoCo: **LINE 26180/28285 = 92.557893%**; **BRANCH 13360/16486 = 81.038457%**. The authorized production fix adds nine line and six branch obligations versus Batch03 (28,276→28,285; 16,480→16,486). Thresholds/exclusions have not changed. Do not attribute the denominator change or this shared baseline fix to Batch04 test-only progress. Coverage checking was skipped for measurement; 90% BRANCH has not been accepted.

## Review and handoff

`regression-cases.json` maps every new method to its business oracle. `commands.json` retains the actual Maven commands; each run has a separate fresh build, report, temp and JaCoCo directory. Independent validation reconciles Surefire testcases, XML counters, source manifests, JaCoCo class/package/source/line counters and the BUILD SUCCESS/exit code. Raw logs and Surefire properties are not copied because they can contain runtime credentials.

No shared fixture changes. No migrations, frontend changes, or unrelated production fixes. The Person 2 writer should reuse this baseline fix before combining work; do not duplicate it.

**Not run:** PostgreSQL groups (main/finance/bank/clan), native locking/races, real storage, and the combined five-group acceptance with the 90% gate enabled. H2 rollback and fixed-clock tests do not prove native PostgreSQL concurrency. The user-reported 69 finance PASS belongs to the earlier local input, not this commit.

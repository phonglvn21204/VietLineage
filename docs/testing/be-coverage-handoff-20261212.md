# VietLineage BE coverage collaboration — 12/12/2026

## Branch and shared source

- Local branch: `codex/be-coverage-90-20261212`.
- Base: `44b5c340d5bf6367ca0b0ec9d70f7756c4cce1e1` from `feat/event-recurrence-anniversaries`.
- Worktree: `C:\Users\ngocp\.codex\worktrees\be-coverage-90-20261212\VietLineage`.
- Scope: BE only. Batch 1-3 plus direct local boundary/contract tests. Production fixes address the reproduced Event clan/tree deadlock and a paid subscription period rounding into the future at database microsecond precision. Applied SQL and FE remain unchanged.
- The user has requested publishing this branch so AI web can continue directly on GitHub. The current handoff, branch maps and draft status are in [the 13 December handoff](be-coverage-web-20261213/README.md). Do not reapply old ZIP patches to this source.

## Current execution ownership

The latest user request transfers authoring to AI web on `codex/be-coverage-90-20261212`; AI local will review and verify subsequent commits. Commit/push of this work on that branch is authorized for the handoff. No force-push, merge or deployment is authorized.

## Latest verified progress

| Full H2 clean install | Tests | LINE | BRANCH |
| --- | ---: | ---: | ---: |
| Phase A | 3523/3523 | 89.95% | 72.03% |
| Phase B | 3648/3648 | 90.22% | 72.86% |
| Phase C | 3716/3716 | 90.29% | 73.09% |
| Phase D | 3842/3842 | 90.40% | 73.91% |
| Phase E | 3992/3992 | 90.54% | 74.47% |
| Phase F | 4110/4110 | 90.69% | 75.02% |
| Phase G | 4182/4182 | 90.83% | 75.52% |
| Phase H | 4318/4318 | 90.89% | 76.09% |
| Phase I2 | 4484/4484 | 91.01% | 76.81% |
| Phase J | 4787/4787 | 91.27% | 77.88% |
| Phase K | 4939/4939 | 91.36% | 78.28% |

All eleven accepted baseline full runs passed with zero failures/errors/skips and unchanged source fingerprints during each build. K covered25832/28276 lines and12901/16480 branches, source `83035fb4169551874483583a36225e9fd44ae4e0c731287b5f3856701f2e6874`,283 reports. Denominator increases come only from the reproduced production fixes. K added152 financial input/decision and import identity/branch cases. Four further drafts remain outside compiled sources and are explicitly NOT RUN.

The first full I run had4476/4477 passes. A SePay receipt was APPLIED but the newly created period started100–500ns after the coarse Windows clock because the database rounded nanoseconds to microseconds. Temporary diagnostic repetitions reproduced1/200 and3/200 failures;7 deterministic regressions had5 failures before the fix and7 passes after it. New/lapsed subscription starts now truncate to microseconds; renewal boundaries stay unchanged. Afterward200/200 diagnostic API repetitions passed. Those repetitions are not included in baseline totals or the final coverage gate, and temporary RepeatedTest annotations were restored byte-for-byte.

The native I2 snapshot passed404/404 with43 reports and0 failure/error/skip; all1410 main class files match H2K by SHA256. The test-source snapshots differ, so this remains baseline evidence rather than the one-compile final gate. All five owned clusters were clean-stopped and verified by pg_ctl exit3, control state shut down and absent PID files. Native E evidence below is historical.

Native execution reproduced a real cycle: Event creation held a tree lock and waited on the clan foreign key, while genealogy mutation held clan and waited on tree. The shared clan lock now precedes Event tree access. The original outcomes remain required: Event concurrency 31/31, donation references 6/6 and duplicate-review concurrency 18/18 passed on PostgreSQL16.16. Other fixes align test hooks with member-manager access and current migration inventory; no migration payload was rewritten.

Current-schema comparison explicitly preserves the retired GLK table metadata captured at legacy V17 while requiring every active schema entry to match canonical fresh. The retirement decision is recorded in memory.md on 2026-11-14. The 26 restoration/website migration cases passed after this correction. The separately selected clan concurrency group exposed an accepted-spouse fixture without a required episode; the corrected fixture passed all 18 native cases.

The complete native E snapshot passed **404/404 invocations** with zero failures/errors/skips across **43 reports**: pg-main 323, pg-finance 41, pg-bank 22, pg-clan 18. These counts are separate from H2, because native subclasses also run inherited cases. Every one of the 1410 compiled main class files matched the Phase F bytecode by SHA256. The diagnostic merge reached 25708/28275 LINE (90.92%) and 12405/16480 BRANCH (75.27%). It is labelled diagnostic because the full test-source snapshots differ; no 90% gate pass is claimed.

These results do not constitute 90% acceptance. The 90% LINE and BRANCH thresholds remain enabled by default. Baseline full builds skip the coverage check only to collect counters. Final acceptance requires all default tests plus every mandatory isolated PostgreSQL group against matching compiled classes, zero skips/failures, and an actual successful coverage gate.

Evidence root: `E:\SEP_490\target\be-completion-d0cc8f20f272437b8e082890a527a185`. Each phase retains logs, XML, JaCoCo data/report and before/after source hashes. Native diagnostics with failed/skipped tests are retained and never counted as passing runs. On 2026-12-13 all five owned PostgreSQL16.16 data directories reported no server running (pg_ctl exit 3). `native-resources.json` records their directories and ports; PIDs must be revalidated after any restart. Docker Desktop has been restored to stopped.

## Historical Batch 1-3 baseline

## Batch 3 correction

`DonationProviderReceiptIntegrationTest.oneProviderEventCannotCreditASecondDonation` originally expected no journal rows for the second pending donation. The real create endpoint already records `CREATE_DONATION`, so that expectation was wrong.

The corrected test validates that initial manual creation entry, snapshots its complete persisted row, and verifies that it remains unchanged after duplicate receipt processing. It separately checks zero receipt/provider/bank-linked entries for the second donation, preserves its PENDING/zero-confirmed-amount/version-zero assertions, and verifies exactly one receipt journal and bank transaction globally for the original provider event. No production behavior was changed or assertion removed to avoid the failure.

Focused Maven test execution: **63/63 PASS**, zero failure/error/skip across five classes. The earlier 62/63 failed review remains historical evidence and is not presented as passing.

## Historical full verification

Full H2 `mvn clean install` completed successfully: **3158/3158 PASS**, zero failure/error/skip, 239 Surefire XML reports. Source fingerprint remained unchanged through the build: `77427315a657f1018600aec529576eee13af5abcaddb29fabb87a28e3a239ae0`.

| JaCoCo root counter | Covered / total | Coverage | Increase since accepted Batch 2 |
| --- | ---: | ---: | ---: |
| LINE | 25288 / 28268 | 89.46% | 51 lines |
| BRANCH | 11504 / 16474 | 69.83% | 92 branches |

This was the initial H2 baseline, not 90% acceptance. With the unchanged denominator, another 154 covered lines and 3323 covered branches are needed to reach 90%. These are coverage counters, not a required test count.

Verification used JDK 21.0.10 with Java release 17, Maven 3.9.9 and JaCoCo 0.8.15. The final build log, raw JaCoCo XML and counter CSVs are in the handoff archive. Raw local evidence: `E:\SEP_490\target\be-coverage-branch-c0c2560f30cd4a62ad4bb95875498842`.

The first full build attempt failed before tests because Maven compiler could not relativize a C: source path against an E: build path (`'other' has different root`). The retry uses a fresh output directory under this worktree's C: target directory. The failed log is retained. Coverage check is intentionally skipped for baseline measurement; this does not constitute a 90% acceptance result.

Full H2 scope uses the default profile, UTC JVM, Hibernate halt-on-DDL-error, fresh test keys supplied only through environment variables, and excludes the existing `postgres-concurrency` tag. Native PostgreSQL and opt-in groups require their separate isolated execution; H2 results do not replace them.

## Historical handoff archive

The original handoff archive contains initial LINE/BRANCH root counters, class/method CSVs, raw JaCoCo XML, verification metadata, and two alternative patches:

- `be-current-from-base.patch`: all current BE changes relative to the base above. Apply to a clean exact-base checkout; do not layer it on top of the older Batch 1-3 patches.
- `be-batch3-local-ledger-fix.patch`: only the local correction, for an existing snapshot that already contains Batch 1-3.

Use one matching route, then confirm the source state before adding tests. Do not apply both patches to the same snapshot. The next returned patch is incremental after the corrected current source.

Keep the existing production coverage denominator and 90% LINE/BRANCH thresholds. Prioritize missing handwritten business decisions and meaningful persistence/authorization/idempotency assertions. If Maven/JDK or native PostgreSQL are unavailable, report NOT RUN rather than inferring PASS or a coverage increase. Do not change production, migrations, exclusions, test timeout or crypto work to increase coverage. Do not commit, push, merge or deploy without an explicit request.

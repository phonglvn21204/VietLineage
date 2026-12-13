# PostMedia nullable metadata — separate authorized fix

Parent: `da3f0abb8d93b9f705594251113f4aafeace7fd1` on `codex/be-coverage-person-1`. This is a separate production fix and regression commit before the Batch04 test commit.

## Discovery and approved correction

Batch04 focused02 executed 264 cases: 261 passed, two fixture failures and one real NPE. The real error occurred in `PostMediaSupport.hydrateBlocks()` when a stored JSON block referenced an asset that was absent from hydration. The two fixture defects are recorded separately in `discovery-diagnosis.json`; they are not production issues and are not represented as passing tests.

`WebsiteMediaUpload.fileSize` is primitive `long`; `MediaAsset.fileSize` is nullable `Long`. The original conditional selected a numeric type and unboxed null on the legacy branch. The user explicitly authorized this exact one-line fix:

```diff
- Long fileSize = upload != null ? upload.getFileSize() : (asset != null ? asset.getFileSize() : null);
+ Long fileSize = upload != null ? Long.valueOf(upload.getFileSize()) : (asset != null ? asset.getFileSize() : null);
```

Both outer operands now remain references. Missing legacy size is null, and verified-upload size is preserved. Access control, file signing, write validation, lock scope and transactions are unchanged.

Stored blocks are TEXT JSON; legacy/stale JSON can retain an asset ID without a current asset row. This test does not claim ordinary API deletion bypasses the current post-asset FK. Existing assets with a null size are also allowed by the media schema. The regression covers both read states, with management and content responses, plus a verified upload whose exact size must remain 128.

## Executed verification

| Run | Testcase | XML | Failures / errors / skips | Result |
| --- | ---: | ---: | --- | --- |
| Focused nullable regression + existing website tests | 37 | 3 | 0 / 0 / 0 | PASS |
| Fresh full H2 clean install of this fix | 5,445 | 297 | 0 / 0 / 0 | PASS |

The tested source set differs only by this production line and the regression class. All 5,441 baseline cases remain, plus exactly four new invocations. No Batch04 test files are included in this fix-only full count. Original test/fixture/POM bytes are unchanged; only `PostMediaSupport.class` changes among 1,410 production class files.

Actual JaCoCo: **LINE 26175/28285 = 92.540216%**; **BRANCH 13362/16486 = 81.050588%**. Covered deltas versus the relationship fix baseline: LINE -5, BRANCH +2. LINE/BRANCH denominators remain **28,285 / 16,486**; no threshold or exclusion change. Coverage gate was skipped solely for measurement, so 90% BRANCH is not accepted.

The authorized production change has an INSTRUCTION denominator delta of -1; all metric counters are recorded in `coverage-comparison.json`. Batch04 will use this fix as its production baseline and require unchanged production bytes and denominators.

The net report delta includes three class-level changes: `PostMediaSupport` +2 BRANCH, `WebsiteMediaUpload$WebsiteMediaUploadBuilder` +1 BRANCH, and the out-of-scope `SubscriptionSePayServiceImpl` -5 LINE / -1 BRANCH. The subscription source, class bytes and existing tests are unchanged. Its conflict-recovery catch in `receive()` was executed in the previous full run but not in this one; the existing 19 subscription SePay cases, including simultaneous callbacks, still pass. Their concurrency oracle permits either finding the earlier inbox row or recovering from an insert conflict. Aggregate coverage cannot establish the precise scheduling cause. This observation is reported without changing Person 2 tests or rerunning to select a higher counter. Person 1 credit for the nullable regressions is +3 BRANCH; the outside delta is excluded.

## Regression oracle

One parameterized method, four invocations: missing asset/null-size asset × management/content response. Each checks exact block order, type, ID, caption, nullable metadata and preserved verified PDF size/name/MIME. Serialized responses contain no raw URL/source/sealed key. Hydration does not call signing or write post-link data. The Batch04 case that originally exposed the NPE is retained and will be rerun in Batch04.

## Handoff limits

No shared fixture edits. The user authorized commit/push on the Person1 branch. PostgreSQL groups, native races/locks, real storage and the combined five-group acceptance gate are **NOT RUN**. The new regression is a repository/read boundary test, not a production storage or SQL performance test. Continue Batch04 from this verified fix, keeping production bytes fixed for its final coverage comparison.

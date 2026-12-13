# Whole-BE branch coverage batch — connector-only handoff

- Baseline SHA: `d739850e27c7693154a758d4414552f5c3a2152e`
- Target branch: `codex/be-coverage-person-1`
- User-verified baseline: H2 **5,826/5,826 PASS**, LINE **26,272/28,296 = 92.85%**, BRANCH **13,589/16,488 = 82.42%**.
- Acceptance target: LINE >= 90% and BRANCH >= 90%; with the stated denominator, BRANCH requires 14,840/16,488.
- Runtime in this web session: **NOT RUN**. The execution container cannot resolve github.com, so there is no checkout/Maven runner. No JaCoCo counter in this folder is presented as a new measurement.

## Scope and coordination

The remote branch was re-checked immediately before editing and still pointed at the baseline SHA. Branch discovery found `codex/be-coverage-90-20261212` and `codex/be-coverage-person-1`; no `person-2` coverage branch was present, so there was no Person 2 branch to overwrite or duplicate.

Only new backend tests plus this handoff and the required `memory.md` update are included. Production code, migrations, POM, thresholds, exclusions, shared fixtures, and existing assertions are unchanged.

## Added tests

1. `RefundReservationDecisionBoundaryTest`
   - validates all persisted refund states and their amount invariants;
   - exercises approve, partial/full transfer, full/partial release, reject, withdraw;
   - verifies invalid transitions and over-reservation never return a replacement state.
2. `SubscriptionCatalogDecisionBoundaryTest`
   - isolates each price/currency/duration/sale constraint;
   - rejects unknown, duplicate, missing, malformed, and over-limit benefit properties;
   - checks restoration-only classification and optional retro-restoration defaulting.
3. `WebsiteSelectionRequestDecisionBoundaryTest`
   - covers optional guest selections and explicit guest selections;
   - rejects missing/non-array/oversized ID lists;
   - rejects fractional, non-long, non-positive, duplicate IDs.
4. `SePayBankHubPropertiesDecisionBoundaryTest`
   - pins sandbox/live origins;
   - covers timeout lower/upper bounds, expiry lower/upper bounds;
   - rejects null/malformed/http/missing-host/userinfo/fragment completion URLs.
5. `EventFinanceGateDecisionBoundaryTest`
   - covers plan-required vs optional opening, ended collection, state/environment/budget conflicts;
   - verifies plan/budget binding on successful opening;
   - checks contribution cutoff refresh/state/environment;
   - checks recorded auto-close cutoff;
   - checks settled/funds/cross-event disposition and expense-reference decisions.

There are **21 new JUnit test methods/invocations**. Individual methods intentionally contain several business-decision assertions so a single test can cover multiple JaCoCo branches.

## JaCoCo mapping from the input report

These are *coverage opportunities*, not measured deltas:

| Production method | Missed branches in input CSV | New test coverage intent |
| --- | ---: | --- |
| `RefundReservation.<init>` | 20 | every valid status plus broken amount/state invariants |
| `RefundReservation.release` | 1 | full and partial release plus illegal states |
| `RefundReservation.rejectOrWithdraw` | 1 | reject/withdraw and invalid target/state |
| `SubscriptionCatalog.validatedBenefits` | 10 | independent plan and property short-circuit conditions |
| `WebsiteSelectionRequest.ids` | 8 | missing/guest, type, size, range, conversion, duplicate conditions |
| `SePayBankHubProperties.validate` | 6 | timeout, expiry, completion URL conditions |
| `EventFinanceGate.beforeOpen` | 9 | deadline, missing required plan, state/env/budget, successful binding |
| `EventFinanceGate.contribution` | 2 | ended/state/environment branches |
| `EventFinanceGate.disposition` | 10 | source/target plan, environment and event identity branches |
| `EventFinanceGate.settled` | 3 | no plan / non-settled / settled |
| `EventFinanceGate.expenseReferenceUsed` | 1 | zero/non-zero aggregate |
| `EventFinanceGate.plan` | 1 | event-backed lookup vs absent plan |

The directly mapped input gaps above total **72 missed-branch opportunities**. Actual JaCoCo gain can be lower because of already-covered paths, compiler branch layout, and overlap.

## Local acceptance

Run the new classes focused first for diagnosis, then perform the user's single fresh full H2 acceptance on the final SHA:

```bash
mvn -Dtest=RefundReservationDecisionBoundaryTest,SubscriptionCatalogDecisionBoundaryTest,WebsiteSelectionRequestDecisionBoundaryTest,SePayBankHubPropertiesDecisionBoundaryTest,EventFinanceGateDecisionBoundaryTest test
mvn clean install
```

For final acceptance, retain the repository's existing PostgreSQL groups and run the combined JaCoCo gate without skipping the 0.90 thresholds. Confirm at least the prior 5,826 H2 cases remain and report the exact LINE/BRANCH counters from the fresh report.

## Status

- Focused: **NOT RUN**
- Fresh full H2: **NOT RUN**
- PostgreSQL groups: **NOT RUN**
- Combined 90% gate: **NOT RUN**
- Production bug reproduced: none claimed in this connector-only batch.

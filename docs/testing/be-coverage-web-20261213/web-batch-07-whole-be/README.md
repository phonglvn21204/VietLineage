# Whole-BE branch coverage batch 07

## Baseline and scope

- Branch: `codex/be-coverage-person-1`
- Working/base SHA: `053145c834269dd217dcc60fa704e9f68af3f2ad`
- User/local verified baseline: H2 **5,847/5,847 PASS**; LINE **26,291/28,296 = 92.91%**; BRANCH **13,656/16,488 = 82.82%**.
- 90% branch target at the current denominator: **14,840/16,488**, requiring **+1,184 net covered branches**.
- Scope in this batch: tests + handoff docs + `memory.md` only. No production Java, POM, migration, shared fixture, previous assertion, JaCoCo threshold or exclusion is changed.
- Maven/focused/full H2/PostgreSQL/JaCoCo for this batch: **NOT RUN** in this connector-only environment. The numbers below are mapping opportunities from the baseline CSV, never measured coverage delta.

## Added tests

This batch adds **23 test classes / 121 JUnit test methods**. Many methods exercise several independent boundary inputs in loops or repeated assertions.

| Module | Source class / methods targeted | Decision conditions exercised | New test class | Baseline CSV missed-branch opportunities |
|---|---|---|---|---:|
| subscription | `SubscriptionSePayGateway.requireAvailable/snapshot/instructions/valid` | enablement, environment, API key, bank/account/holder/VA boundaries, snapshot and routing fallback | `SubscriptionSePayGatewayDecisionBoundaryTest` | 15 |
| subscription | `SubscriptionSePayWebhookValidator.parse/text/amount` | strict JSON, ids, required/optional text, transfer direction, amount/date bounds | `SubscriptionSePayWebhookValidatorDecisionBoundaryTest` | 11 |
| common/SePay | `SePayBankHubProtocol.parse/normalize/read/text/requireText/content/amount/date` | provider evidence normalization, text bounds, dates, directions, amount and legacy payload forms | `SePayBankHubProtocolDecisionBoundaryTest` | 23 |
| donation | `BankHubVerifiedAccount.from/bounded` | provider identity, ordinary/virtual bank routing, active VA cardinality, holder fallback | `BankHubVerifiedAccountDecisionBoundaryTest` | 10 |
| location | `CreateLocationRequest.fromJson/textOrNull/numberOrNull` | object allowlist, type/null/numeric semantics | `LocationRequestDecisionBoundaryTest` | 9 |
| location | `UpdateLocationRequest.fromJson/textOrNull/numberOrNull` | omitted vs explicit null, allowlist and scalar types | `LocationRequestDecisionBoundaryTest` | 9 |
| event | `GenerateAnniversaryRequest.<init>/fromJson/version` | year/time/version/reference boundaries, unknown fields and normalization | `EventAnniversaryDecisionBoundaryTest` | 16 |
| event | `AnniversaryCalculator.calculate` | exact recurring date, solar absent date, lunar month/leap policy | `EventAnniversaryDecisionBoundaryTest` | 9 |
| common/security | `PlatformAdminAccess.require` | auth principal, missing user, active/verified/admin checks and locked refresh | `PlatformAdminAccessDecisionBoundaryTest` | 7 |
| restoration | `RestorationQuotaReader.read/admissionPeriodId/usage` | no-period credits, period ownership, base/add-on limits, consumed/reserved and admission | `RestorationQuotaReaderDecisionBoundaryTest` | 10 |
| event | `AnniversaryDirectoryRequest.<init>/fromQuery/integer/date/includes` | year/month/page/size/search/range/query and inclusion boundaries | `AnniversaryDirectoryRequestDecisionBoundaryTest` | 16 |
| website | `UpdatePostRequest.<init>` | patch presence flags, null clearing, cover id and blocks cardinality/copy | `UpdatePostRequestDecisionBoundaryTest` | 10 |
| familytree | `RelationshipRequestValidator.validateRequest/requirePatchShape/validateEpisodeRules/validateNoEpisode/validateParentageKindApplicability/validatePartnershipRules` | patch shape/version, episode, parentage and partnership applicability | `RelationshipRequestValidatorDecisionBoundaryTest` | 14 |
| donation | `BankHubEventRequest.fromJson/activates` | supported events, activation semantics, timestamp and metadata/provider ids | `BankHubEventRequestDecisionBoundaryTest` | 10 |
| profileshare | `ProfileShareMapper.publicProfile/date/safeImage` | member/user projections, legacy date fallback, URL credential/query/fragment rejection | `ProfileShareMapperDecisionBoundaryTest` | 16 |
| subscription | `VnpayGateway.available/paymentUrl/verify` + canonical/verify predicates | configuration, IP/create-time fallback, envelope/hash shape and notification result | `VnpayGatewayDecisionBoundaryTest` | 26 |
| subscription | `SubscriptionInput.order/cancel/cancelSubscription/contentType/parse/version` | exact shape, duplicate/trailing input, IDs/version and JSON media type | `SubscriptionInputDecisionBoundaryTest` | 13 |
| moderation | `ReportInput.parse/object/text/number/id/json/page` | object allowlist, Unicode/surrogates, numeric/id/media/page boundaries | `ReportInputDecisionBoundaryTest` | 12 |
| notification | `NotificationInput.object/number/enabled/inApp/name` | exact shape, numeric conversion, boolean/channel/name validation | `NotificationInputDecisionBoundaryTest` | 11 |
| website | `WebsiteInput.parse/text/slug/version/defaults/jsonContentType` | strict parser, text/slug/version, PRIVATE default and JSON media type | `WebsiteInputDecisionBoundaryTest` | 11 |
| restoration | `RestorationInput.key/page/number/parse` | upload/create/version parser, size/id/mode/key/page boundaries | `RestorationInputDecisionBoundaryTest` | 10 |
| media | `MediaInputValidator.validateAssetUpload/validateMimeType` | file size/URL/thumbnail and MIME matrix | `MediaInputValidatorDecisionBoundaryTest` | 9 |
| eventfinance | `EventFinanceInput.budgetRevision/proof/object` | row shape, duplicate IDs, quantity/new-items and proof target family | `EventFinanceInputDecisionBoundaryTest` | 7 |
| website | `WebsiteThemeInput.code/layout/font/color/imageUrl/requiredConfiguration/page/create/update/configuration` | scalar allowlists, HTTPS policy, paging, required configuration and update presence | `WebsiteThemeInputDecisionBoundaryTest` | 15 |
| event | `VietnameseLunarCalendar.fromSolar/toSolar` | supported years, month/day limits, valid round trips and impossible leap month | `VietnameseLunarCalendarDecisionBoundaryTest` | 8 |

**Direct mapped total: 307 baseline missed-branch opportunities.** This is the sum of the relevant rows in `be-missed-methods.csv`; a single test can cover multiple branches and some branches may already be reached indirectly by other tests, so it is not a promised +307 JaCoCo delta.

## Why this batch stops below the requested 1,300-1,500 opportunity envelope

The CSV still contains many more missed branches, but the remaining high-count methods are predominantly transaction/persistence/authorization workflows (for example `DonationProviderReceiptServiceImpl.confirm`, `BankHubServiceImpl.apply`, `GenealogyImportWriter.execute`, `MemberLifecycleServiceImpl.plan/merge`, `SuccessionServiceImpl`, and large import/finance flows). Adding hundreds of static-only tests for those without a Maven/JPA runner would require substantially more fixture inference and would create high compile/duplicate-oracle risk. This batch therefore implements the largest grounded low-risk cross-module set completed in this session and records the remaining integration work instead of inflating the opportunity count with Lombok/getter/equals/hashCode filler.

## Verification and acceptance

- Static source/signature review: performed against the exact base SHA and existing tests.
- New focused run: **NOT RUN**.
- Fresh `mvn clean install`: **NOT RUN**.
- New JaCoCo LINE/BRANCH counters: **NOT RUN**.
- PostgreSQL/native groups: **NOT RUN**.
- Production bug reproduced in this batch: none claimed.

Codex local should run one fresh `mvn clean install` on the final SHA, retain all 5,847 baseline H2 cases, record the exact new test count and JaCoCo XML counters, then run the existing PostgreSQL acceptance groups before declaring the 90% gate. High-value remaining service/locking groups should be measured after this run so the next batch uses the new missed-branch CSV rather than this stale baseline map.

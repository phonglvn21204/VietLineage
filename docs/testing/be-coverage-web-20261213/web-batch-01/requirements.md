# BE coverage web batch 01: requirement-to-test mapping

## Status and counting rules

**Execution evidence:** see the accompanying [execution report](README.md) and its validated JSON artifacts. This document inventories test source and business oracles; the matrix alone does not certify execution, coverage, PostgreSQL concurrency, or acceptance.

The working input is commit `aaca1b862b68e2ea01d1019e8bac96a88e33ef9f` on `codex/be-coverage-90-20261212`. Counts below expand parameter sources into JUnit invocations. The 73 new methods define **173 expected invocations**. Actual method-by-method reconciliation with the successful focused run and fresh full H2 run is recorded separately in [new-cases-focused.json](new-cases-focused.json) and [new-cases-full-h2.json](new-cases-full-h2.json).

| Changed test class | New methods | Expected invocations from source |
|---|---:|---:|
| `ClanMembershipDecisionBoundaryTest` | 13 | 25 |
| `WebsitePublicationDecisionBoundaryTest` | 15 | 27 |
| `FamilyBranchDecisionBoundaryTest` | 14 | 42 |
| `SuccessionCouncilBoundaryTest` | 15 | 44 |
| `BankHubIntegrationTest` | 12 | 25 |
| `GenealogyImportIntegrationTest` | 4 | 10 |
| **Total** | **73** | **173** |

The H2 acceptance-plan minimum is **4,939 + 173 = 5,112**, matching the completed full H2 run's 5,112 cases with zero failures, errors, or skips. The four new classes contribute 138 cases; the two modified integration classes contribute 35. No existing tests are deleted by these changes. These six classes have no `@Disabled` or PostgreSQL exclusion tag, and no subclasses extending either modified integration class were found. This batch does not change the existing native PostgreSQL group inventories or their minimum counts. H2 and inherited PostgreSQL cases must not be combined into a single distinct-test total.

The goal remains at least 90% for both LINE and BRANCH, with the existing denominator, exclusions, thresholds, and assertions preserved. Test count alone does not establish that goal.

## Production source references

Paths are relative to `src/main/java/com/company/project/module/`. Line references describe the unchanged production source at the input commit.

| Key | Production file |
|---|---|
| C | `clan/service/impl/ClanServiceImpl.java` |
| W | `website/service/impl/WebsiteServiceImpl.java` |
| F | `familytree/service/impl/FamilyBranchServiceImpl.java` |
| S | `clan/support/SuccessionAccess.java` |
| B | `donation/service/impl/BankHubServiceImpl.java` |
| IW | `familytree/service/impl/GenealogyImportWriter.java` |
| IP | `familytree/service/impl/GenealogyImportPlanning.java` |
| IS | `familytree/service/impl/GenealogyImportServiceImpl.java` |

Each case count below describes the source expansion; the linked reconciliation artifacts provide the corresponding observed runtime counts. The oracle states what the test asserts. Native PostgreSQL behavior and acceptance remain outside this matrix's execution claim.

## ClanMembershipDecisionBoundaryTest: 25 cases

Test file: `src/test/java/com/company/project/module/clan/service/impl/ClanMembershipDecisionBoundaryTest.java`.

| Exact new method | Cases | Source predicate | Business oracle |
|---|---:|---|---|
| `legacyMembershipWithoutStatusStillBlocksASecondMembership` | 1 | C:153,211; existing membership with null status | `MEMBERSHIP_EXISTS`/409; existing membership unchanged; no insert or default-role query. |
| `hibernateMembershipFailureNeedsBothUniqueStateAndMembershipConstraint` | 6 | C:229-233; SQLSTATE 23505 and membership constraint, including null and case variants | Matching failures become `ALREADY_MEMBER`/409; unrelated failures preserve the exact original exception. |
| `unnamedHibernateFailureCanStillIdentifyMembershipUniquenessFromItsSqlCause` | 1 | C:231,236-240; absent Hibernate constraint name with recognized SQL cause | SQL cause still yields `ALREADY_MEMBER`/409. |
| `uniqueSqlFailureWithoutAnIdentifiableConstraintIsNotReportedAsDuplicateMembership` | 2 | C:237-239; null/empty SQL message | Exact integrity exception is rethrown. |
| `constraintTextInANonSqlExceptionDoesNotFabricateAMembershipConflict` | 1 | C:229,236; exception type guards | Non-SQL text does not produce duplicate-member classification. |
| `aClanPatchPreservesOmittedMetadataAndChecksAuthorityAfterLocking` | 4 | C:122-127; refresh/authority order and nullable patch fields | Only selected name/description/avatar/cover changes; omitted metadata and owner are preserved; refresh, authority, save occur in order. |
| `aRejectedClanPatchDoesNotMutateMetadataOrPersist` | 1 | C:123; ownership rejection before mutation | Access rejection; original state; no save. |
| `memberListingKeepsTheRequestedStatusClanAndPageMetadata` | 2 | C:274-279; unfiltered or BANNED query | Correct clan/status query and mapped members; page, size, total, page count and last flag preserved; alternate query unused. |
| `membershipAndRoleDirectoriesAreNotQueriedWhenOwnershipIsDenied` | 2 | C:273,286; directory owner gates | Access denied; membership and role repositories untouched. |
| `aVisibleMembershipWithoutACurrentManagerRoleDoesNotGrantManagement` | 2 | C:103-104; inactive membership or null role | All management flags false despite a preceding visibility check; fresh capability lookup verified. |
| `anActiveMemberCanReadAnUnownedClanWithoutInheritingOwnershipCapabilities` | 1 | C:96,101; absent owner with active membership | Read succeeds; owner remains null; all management flags false; no save. |
| `creatingARoleWithoutADisplayNameUsesItsCodeWithinTheCurrentClan` | 1 | C:295-307; omitted display name | Role belongs to current clan and takes its code as name; refresh, owner, uniqueness and save ordering checked. |
| `anExistingRoleCodeCannotCreateASecondRole` | 1 | C:301; duplicate role code | Exact `DuplicateResourceException` message; no role save. |

The constraint classifier currently recognizes a constraint substring; these tests do not claim an exact identifier parser. Capability rechecks use sequential changed facts and do not establish database concurrency behavior.

## WebsitePublicationDecisionBoundaryTest: 27 cases

Test file: `src/test/java/com/company/project/module/website/service/impl/WebsitePublicationDecisionBoundaryTest.java`.

| Exact new method | Cases | Source predicate | Business oracle |
|---|---:|---|---|
| `aThemeChangeCannotSmuggleTextOrAudienceChangesIntoAPublishedWebsite` | 3 | W:85-87; published theme request also contains title/description/visibility | `WEBSITE_STATE_CONFLICT`/409; original metadata, publication and epochs; no theme/policy/post queries, writes or audit. |
| `aDescriptionOnlyDraftEditPreservesItsIdentityAudienceAndTitleAndRecordsItsActor` | 1 | W:90,96; changed description, other fields omitted | Description alone changes; exact actor/action/entity/id/version audit; flush precedes audit. |
| `unchangedMetadataIsRejectedBeforeWritesOrAudit` | 3 | W:96-97; unchanged description/theme/visibility | `WEBSITE_INVALID_REQUEST`/400; unchanged state; no writes or audit. |
| `directPublicationWithoutDisclosureAcknowledgementFailsBeforeAuthorityOrWebsiteLookup` | 1 | W:123; missing disclosure acknowledgment | `WEBSITE_INVALID_REQUEST`/400 before authority, repository or publication dependencies. |
| `anUnregisteredLegacyThemeCannotGainPublicationApproval` | 1 | W:138; theme absent from registry | `WEBSITE_STATE_CONFLICT`/409; unpublished, no approval identity/time/audience, no writes. |
| `legacySelectionsKeepTheirMemberResourcesWithoutImplicitGuestAccess` | 2 | W:221-223; omitted/null guest arrays | Member selections intact; guest lists empty; current entity version returned; stored JSON untouched. |
| `malformedStoredSelectionFailsClosedWithoutReplacingItWithEmptyContent` | 1 | W:219,224-225; JSON parse failure | `WEBSITE_STATE_CONFLICT`/409; malformed stored value preserved; no writes. |
| `unavailableMemberResourcesCannotReplaceTheStoredWebsiteSelection` | 2 | W:182,184-185; unavailable album/event | `WEBSITE_INVALID_REQUEST`/400; correct clan/id and event publication parameters; prior JSON retained. |
| `guestSelectionsCannotIntroduceResourcesOutsideTheMemberSelection` | 2 | W:187-188; guest event/album outside member selection | 400; selection unchanged; no count query or writes. |
| `memberContentFiltersResourcesThatHaveLeftTheClanWithoutRewritingTheOwnerSelection` | 2 | W:208,210,230-244; tree/album ownership counts | Only resources still in the clan returned; stored selection intact; correct per-resource clan queries. |
| `invalidClanIdentifiersNeverReachTheContentRepository` | 3 | W:163; null/zero/negative clan ID | Not found after caller check; no readable lookup or writes. |
| `aBlankDesiredSlugFallsBackToTheClanNameWhenItsCodeIsAbsent` | 3 | W:263,275; blank desired slug and null/empty/blank code | Exact normalized name-based base and three suffix suggestions; available=true; no writes. |
| `aCodeSuffixThatRecreatesTheBaseSlugDoesNotDuplicateASuggestion` | 1 | W:278,306; code suffix recreates existing base | Exact four unique suggestions; duplicate code candidate absent. |
| `longClanNamesLeaveRoomForAlternativeSlugSuffixesWithinTheIdentityLimit` | 1 | W:306; base truncation to fit suffix | Exact 63-character base and alternatives; suffixes preserved; no trailing dash. |
| `exhaustedSlugCandidatesReturnNoUnavailableSuggestionAndStopAfterFiftyAlternatives` | 1 | W:284,286; all candidates occupied and 50-alternative cap | available=false; suggestions empty; exactly 51 existence lookups; alternative 51 never queried. |

The disclosure-acknowledgment test exercises the service entry point directly. The audit test verifies its recorded entity version without claiming a JPA version increment from a mocked flush.

## GenealogyImportIntegrationTest: 10 new cases

Test file: `src/test/java/com/company/project/module/familytree/controller/GenealogyImportIntegrationTest.java`. Existing methods in this class are outside the following inventory.

| Exact new method | Cases | Source predicate | Business oracle |
|---|---:|---|---|
| `reusedIdentityReconcilesOnlyTheExplicitlyChosenAliasSet` | 2 | IW:88-120,124-142; SOURCE/TARGET alias decision, matching value and name type | SOURCE preserves matching target alias ID, copies an added alias, removes different-value/type aliases and updates citation/visibility. TARGET preserves its aliases and omits unmatched mapping. Source aliases remain unchanged. |
| `disclosedTargetEvidenceCanProveIdentityWithoutCopyingItsPrivateFile` | 1 | IP:545-552,743-752,895-897; permitted target evidence as identity proof | Executable preview exposes permitted metadata without private key/URL. Import reuses target member. Target evidence is not copied/mapped; its file metadata and version remain intact. |
| `targetEvidenceIsRecheckedAfterDisclosureBeforeItCanProveIdentity` | 4 | IP:547,549-551,895-897; deleted evidence or archived/privacy-hold/identifier-removed holder | Previously executable plan becomes non-executable; evidence metadata/title/description disappear; `IDENTITY_CONNECTION_UNCONFIRMED`; no destination writes or source imported markers. |
| `targetDisclosureRejectsEvidenceOutsideItsExplicitMemberGrant` | 3 | IS:174-177; missing evidence or member outside explicit disclosure, including a foreign-tree member | HTTP 400 with exact invalid-payload message; no sensitive evidence leakage; version/disclosure unchanged; existing valid plan remains executable; mappings empty. |

## BankHubIntegrationTest: 25 new cases

Test file: `src/test/java/com/company/project/module/donation/BankHubIntegrationTest.java`. Existing methods in this class are outside the following inventory.

| Exact new method | Cases | Source predicate | Business oracle |
|---|---:|---|---|
| `onlyAnUnexpiredCompleteReservationBlocksANewHostedLink` | 3 | B:158-160; missing expiry, expired reservation, expiry without request | New request/token/purpose/actor persisted; no authorization or local bank account; existing company reused; one provider token call. |
| `activeAccountCannotStartAReactivationOrAcquireAnotherReservation` | 1 | B:169-170; reactivation of ACTIVE account | `DONATION_BANK_LINK_CONFLICT`/409; connection/account versions and eligibility unchanged; no provider calls. |
| `refreshRejectsStaleVersionOrEnvironmentBeforeProviderIo` | 2 | B:197-199,494-495; version/environment guards | Exact version/environment error; account identity/version/verified timestamp/state unchanged; no provider calls. |
| `disabledBankHubRejectsCommandsWithoutChangingVerifiedAccountOrCallingProvider` | 3 | B:98,192,227,488-489; link/refresh/event while disabled | HTTP 503/error or exact service exception; receipts/reservation/account facts unchanged; no provider calls. |
| `disabledWorkerLeavesDueReceiptUntouchedUntilItIsEnabledAgain` | 1 | B:257-265; worker enabled gate | Disabled worker returns zero and preserves receipt; re-enabled worker applies it and produces an eligible account. |
| `uncorrelatedLifecycleReceiptIsIgnoredWithoutCreatingAConnectionOrFund` | 4 | B:280-282,305-315; linked/reactivated/unlinked/inactivated without connection scope | IGNORED receipt; no connection/account/fund; revocations require no provider IO; activating types perform one verification lookup. |
| `providerRevocationWithoutHostedTokenStillRemovesEligibilityAndPreservesFund` | 2 | B:310-311,355-364; unlink/inactivate via existing account scope | APPLIED revocation; UNLINKED/INACTIVE; timestamp advances; fund and single snapshot retained; ineligible; no provider calls. |
| `olderRevocationCannotOverwriteANewerVerifiedAccountState` | 2 | B:348-352; stale unlink/inactivate occurrence | IGNORED receipt; account remains ACTIVE/eligible with unchanged version/timestamps; no provider calls. |
| `lateHostedResponseCannotFinalizeAnInvalidReservationOrClearItsSuccessor` | 3 | B:135,461-463; replaced request, missing expiry, expired reservation | Exact conflict; no stale provider URL/token disclosure; successor preserved or invalid original cleared; no account/fund created. |
| `correlatedReactivationRestoresEligibilityUsingTheSameFundAndSnapshot` | 1 | B:367-406; correlated REACTIVATE with existing account | Repeated receipt applies once; same account/fund/snapshot; current actor authorization; reservation cleared; eligible. |
| `inactiveReactivationKeepsTheReservationForRetryAndNeverReplacesTheFund` | 1 | B:384-389,391-406; provider inactive then active on retry | Deferred receipt/next attempt; reservation/fund retained; eventual same account/fund eligible; one snapshot. |
| `onboardingNeedsAnExistingClanWithACurrentOwner` | 2 | B:442-443,450-452; missing clan or owner | Missing clan 404 or ownerless 403; no connection/fund/provider calls. |

Provider behavior is mocked. These cases do not certify live SePay/BankHub integration or native database concurrency.

## FamilyBranchDecisionBoundaryTest: 42 cases

Test file: `src/test/java/com/company/project/module/familytree/service/impl/FamilyBranchDecisionBoundaryTest.java`.

| Exact new method | Cases | Source predicate | Business oracle |
|---|---:|---|---|
| `aMemberCannotReadABranchWhoseRootIsNoLongerAvailable` | 4 | F:194,310,314-315; archived/merged/erasure/removed root | Unavailable root produces not found. |
| `readableChildrenDoNotDiscloseAnUnavailableParentsIdentifier` | 5 | F:305,310,314-315; restricted/unavailable parent root | Child remains readable; parent identifier redacted. |
| `ownersRetainBranchMetadataButUnavailableRootsAreRedacted` | 6 | F:302-303; owner with restricted/unavailable/null root | Metadata retained; unavailable/null root redacted; owner may still see a merely restricted root. |
| `creatingABranchCannotUseAnUnavailableRoot` | 4 | F:105-108,314-315; unavailable selected root | Not found; no save or audit. |
| `incompleteGenealogyCannotAuthorizeCreatingOrChangingTheBranchHierarchy` | 2 | F:100-101; graph limit reached during create/patch | `BRANCH_GRAPH_LIMIT_REACHED`; no mutation/write/audit. |
| `anUnavailableIntermediatePersonCannotProveBranchDescent` | 5 | F:162-164,274-285; available-node and edge filtering | Four unavailable intermediates fail descent without mutation; available control allows the parent and exact audit. |
| `rootContinuationCannotBeCombinedWithAnotherGraphScope` | 2 | F:233; continuation plus focus/branch | Bad request before graph/inventory queries. |
| `explicitlyClearingTheRootPreservesBranchMetadataAndAuditsTheChange` | 1 | F:104-108,122,318-322; explicit null root | Root cleared; metadata retained; exact update audit. |
| `explicitlyClearingTheParentKeepsTheChildsOwnRoot` | 1 | F:111-112,123,318-322; explicit null parent | Parent cleared; child root retained; exact audit. |
| `rootlessBranchesCanChangeMetadataWithoutInventingAnAnchor` | 1 | F:85,103-105,116-124; patch with no root | Metadata changes with null root preserved; exact audit. |
| `metadataHierarchyDoesNotInventDescentWhenEitherBranchHasNoRoot` | 2 | F:162; rootless parent or child | Metadata hierarchy permitted without inventing a root or descent evidence. |
| `branchCreationEnforcesTheInventoryLimitBeforeLoadingTheGraph` | 3 | F:68,290; 999/1000/1001 existing branches | 999 permits creation; 1000/1001 reject at their respective guards; rejects avoid graph/write/audit. |
| `filteringByAnUnreadableParentCannotExposeItsChildren` | 5 | F:205-206,310; restricted/unavailable parent filter | Not found; child list query never issued. |
| `convergingAncestorPathsDoNotProveDescentToAnUnrelatedRoot` | 1 | F:175,179; visited-node traversal and target equality | Converging BFS paths do not fabricate descent; exact root-not-descendant conflict; no mutation/audit/flush. |

## SuccessionCouncilBoundaryTest: 44 cases

Test file: `src/test/java/com/company/project/module/clan/support/SuccessionCouncilBoundaryTest.java`.

| Exact new method | Cases | Source predicate | Business oracle |
|---|---:|---|---|
| `aCurrentTermLabelCannotOverrideItsExplicitDatePeriod` | 4 | S:117-120; missing endpoints, future/ended term | Empty council before appointment/entity queries. |
| `currentCouncilExcludesUnavailableUsersAppointmentsAndProfiles` | 11 | S:129,136-141; missing/inactive/unverified user, invalid appointment dates, unavailable/deceased profile | Ineligible appointment excluded in both read and locked modes. |
| `anAppointmentNeedsAnActiveClanMembershipAndAConfirmedIdentityLink` | 3 | S:145,162; missing/inactive membership or missing link | Appointment excluded from council. |
| `aLinkThatChangesDuringRefreshCannotKeepItsFormerCouncilAuthority` | 5 | S:154-162; revoked link or null/wrong confirmed user/member after refresh | Former authority excluded. |
| `lockedCouncilRevalidatesAuthorityFactsAfterRefresh` | 3 | S:132-141,146-148; user/person/membership loses eligibility during refresh | Refreshed ineligible authority excluded. |
| `termAndAppointmentEndpointsAreInclusiveForEligibleCouncilMembers` | 4 | S:118,138-139; exact term/appointment start/end | Eligible user retained; exact confirmed-link query parameters. |
| `councilDatesFollowVietnamCivilTimeAcrossUtcMidnight` | 1 | S:115,118,138-139; Vietnam civil-date boundary | Eligibility changes at the correct local-date boundary using deterministic clock instants. |
| `councilFingerprintIsOrderIndependentAndBindsEachConfirmedIdentityRevision` | 1 | S:166-173; identity revision facts and sorting | Reordering eligible rows preserves fingerprint; changed confirmed-link version changes it. |
| `anUnverifiedCandidateIsRefusedInBothReadAndLockedModes` | 2 | S:70-74; verification guard with/without lock | Exact verified-active requirement; no membership lookup; locked mode refreshes first. |
| `aCandidateCannotRelyOnAnAbsentOrInactiveMembership` | 3 | S:69,76-82; absent user/member or inactive membership | Missing user/member gives not found; inactive membership gives access denied. |
| `aCandidateLosingMembershipDuringRefreshCannotBeReturnedAsEligible` | 1 | S:78-82; refreshed removed membership | Exact active-membership rejection. |
| `aClanWithoutAPersistedOwnerDoesNotGrantSuccessionAccessFromMembership` | 2 | S:54-63; ownerless clan in read/write modes | Not found; active-membership existence cannot authorize the clan. |
| `aMissingClanCannotReachSuccessionAuthorityRefresh` | 2 | S:55,57; missing lock target or clan | Not found; no entity refresh or membership authority query. |
| `anArchivedBranchCannotSupplyASuccessionHolder` | 1 | S:89-90; archived branch | Not found. |
| `aHeadlessBranchDoesNotInheritTheClanOwnerAsItsHolder` | 1 | S:95-99; clan scope versus headless branch | Branch holder is null; clan-scope holder is the clan owner. |

Refresh callbacks in unit tests model changed authority facts deterministically. They verify revalidation logic, not PostgreSQL lock scheduling or transaction isolation. The accompanying execution report records actual runtime results, coverage, and work that remains unverified.

# BE coverage web Batch 02: behavior-to-test mapping

Input commit: `9cf0ff6f81127e5678e47d3c7b192148bdecc05f`; branch `codex/be-coverage-90-20261212`.

This matrix describes the source and exact business oracles. Actual focused/full execution is reconciled separately in `new-cases-focused.json` and `new-cases-full-h2.json`; coverage acceptance is separate from test success.

| Test class | Added methods | Added invocations | Whole focused class |
|---|---:|---:|---:|
| `SuccessionIntakeAndReviewBoundaryTest` | 32 | 57 | 57 |
| `MemberLifecycleDecisionBoundaryTest` | 24 | 49 | 49 |
| `GenealogyImportIntegrationTest` | 13 | 26 | 118 |
| `EventFinanceIntegrationTest` | 19 | 28 | 42 |
| **Total** | **88** | **160** | **266** |

The full H2 source expectation is **5,112 + 160 = 5272** cases. All original test bodies and assertions are preserved. No getter, equals or hashCode padding is included.

`EventFinancePostgresIntegrationTest` inherits the modified finance integration class. Its 28 added inherited cases raise the source-based pg-finance minimum from 41 to 69; the four native groups therefore have an expected minimum of 432. These are review expectations, **NOT RUN** results, and inherited/native invocations are never added to H2 as a distinct-test total.

Production source lines refer to the unchanged input source. Integration cases execute HTTP authorization and committed H2 state checks; unit cases assert service decisions and collaborator boundaries without claiming database locking, SQL execution or rollback. The lifecycle proposal-selection check evaluates the actual JPA Specification predicate construction, not native SQL.

Finance denials compare all scoped plan/item/cash/expense/command/entry/proof rows, events, ownership, memberships, campaigns, donations and bank references. Import denials compare source/target genealogy, tree/owner epochs, memberships/roles, complete import request state and scoped audit rows. An authorized import preview is allowed exactly one attributed audit entry; denied requests append none.

## SuccessionIntakeAndReviewBoundaryTest: 57 new cases

Test: `src/test/java/com/company/project/module/clan/service/impl/SuccessionIntakeAndReviewBoundaryTest.java`.

Production: `src/main/java/com/company/project/module/clan/service/impl/SuccessionServiceImpl.java`.

| Exact new method | Cases | Production predicates | Expected business result |
|---|---:|---|---|
| `onlyTheOwnerHolderNomineesAndCurrentCouncilCanReadTheDesignation` | 5 | 77-86 | Owner, holder, primary, backup and current council read the bound branch designation without writes. |
| `anOrdinaryMemberCannotDiscoverTheDesignationEvenWhenItExists` | 1 | 81-84 | An ordinary member receives an exact hidden 404; protected state and write collaborators remain unchanged. |
| `aMissingDesignationCannotBeReadOrAccepted` | 2 | 79,139 | Read and accept reject a missing designation with exact 404, without writes. |
| `aHeadlessBranchCannotCreateADesignationFromTheClanOwnersAuthority` | 1 | 95-96 | Headless branch returns BRANCH_HEAD_REQUIRED before plan lookup, even for the owner. |
| `anOrdinaryMemberCannotReplaceTheHoldersNominees` | 1 | 98-99 | Ordinary membership cannot replace nominees; exact403 before plan lookup, consent unchanged. |
| `anOldDesignationVersionCannotOverwriteCurrentConsent` | 1 | 111-112 | Old plan version returns VERSION_CONFLICT409 without overwriting existing consent. |
| `theCurrentBranchHolderCanReplaceNomineesAndInvalidateOnlyThatScope` | 1 | 98,114-129 | Current branch holder may replace nominees; revision increases, consent resets, exact scope invalidation/audit/notice, authority unchanged. |
| `theBackupNomineeCanWithdrawWithoutRemovingThePrimaryNomineesConsent` | 1 | 151-157 | Backup may withdraw its acceptance without removing primary consent; scope invalidation, response audit and holder notice. |
| `intakeRequiresAnExistingHolderAndADifferentCandidate` | 2 | 168-169 | Headless branch or self-successor returns exact400 before request search. |
| `plannedIntakeCannotBindAnotherOrMissingDesignation` | 2 | 177-179 | Absent or mismatched designation cannot be bound to a request; exact404 without intake write. |
| `plannedIntakeNeedsTheSelectedNomineesConsentToThisRevision` | 3 | 182-187 | Old primary consent, old backup consent or non-nominee fail selected-nominee acceptance despite the other nominee consenting. |
| `anEligibleConsentingBackupStillPreventsBypassingTheDesignation` | 5 | 189-193,439-441 | Primary consent/account/membership ineligibility falls back to the eligible consenting backup, blocking unplanned bypass. |
| `unplannedIntakeRemainsAvailableWhenNeitherNomineeHasCurrentEligibleConsent` | 6 | 189-215,439-441 | Withdrawn primary plus absent/withdrawn/old/inactive/unverified/nonmember backup permits UNDER_REVIEW intake, exact current authority versions and OPEN audit/notice, no automatic consent/transfer. |
| `anObsoleteDesignationCannotBlockIntakeForTheCurrentHolder` | 3 | 189-190 | Revoked/previous-holder/previous-version designation cannot block unplanned intake for current authority or be rewritten by it. |
| `theClanOwnerCannotAmendAnotherParticipantsRequest` | 1 | 235-236 | Clan owner alone cannot amend another participant request; exact403 and no mutation. |
| `theCandidateCanAmendAndMustObtainFreshConsentAndReview` | 1 | 235,238-243 | Candidate amendment increases revision, changes trigger/description, resets acceptance/window and records exact AMEND statement/audit/notice. |
| `anUnrelatedActorCannotReplayACompletedTransfer` | 1 | 250-255 | Completed execution idempotency is candidate-bound; unrelated actor receives terminal409 without write/transfer. |
| `changedAuthorityBlocksCandidateAcceptanceWithoutRecordingAStatement` | 1 | 257-258 | Changed authority blocks candidate acceptance before consent or statement mutation. |
| `aParticipantOrCurrentOwnerCanCancelAfterAuthorityChanges` | 4 | 257,288-295 | Current owner/holder/requester/candidate can cancel stale-authority request, clearing deadline and recording reason/audit/notice without transfer. |
| `anIndependentCouncilCannotResolveAnUndisputedRequest` | 1 | 280-282 | Independent council cannot resolve an undisputed request; NOT_DISPUTED409 before resolution. |
| `candidateAcceptanceDoesNotLiftAnUnresolvedDispute` | 1 | 263-267,333-335 | Candidate acceptance does not lift DISPUTED even with two valid votes; no window notice. |
| `twoConfirmationsCannotOpenTheWindowWithoutCandidateConsentToThisRevision` | 2 | 334-335 | Absent or previous-revision candidate consent leaves UNDER_REVIEW with no deadline despite two current confirmations. |
| `confirmingAgainInTheSameCouncilDoesNotExtendTheObjectionDeadline` | 1 | 338-344 | Repeated current-council confirmation retains existing deadline and emits no repeated window notice. |
| `currentCouncilReconfirmationRestartsTheWindowForTheFullFourteenDays` | 1 | 338-344 | Current-council reconfirmation after fingerprint change restarts exact14days and emits all-member WINDOW:7 notice. |
| `objectionsAtOrAfterTheDeadlineCannotReopenTheDispute` | 2 | 271-273 | Objection at or after deadline returns WINDOW_ENDED409 without mutation. |
| `anObjectionImmediatelyBeforeTheDeadlineStopsTheWindow` | 1 | 271-277 | Objection1ns before deadline enters DISPUTED, clears deadline and records reason/audit/all-member notice. |
| `anObjectionDuringInitialReviewDoesNotRequireAWaitingWindow` | 1 | 271-277 | Initial-review objection does not require waiting window and enters DISPUTED with audit/notice. |
| `aCouncilConfirmationRequiresExplicitEvidenceVerification` | 1 | 306-308 | Confirmation without explicit evidence verification returns exact400 before statement write. |
| `aCouncilRejectionRequiresAReasonBeforeRecordingItsDecision` | 1 | 310-311 | Rejection without reason returns exact400 before statement write. |
| `anUnknownActionCannotRecordAStatementOrChangeTheRequest` | 1 | 298 | Unsupported action returns exact400 without statement or state mutation. |
| `anOldLeadershipVersionCannotReplaceTheCurrentBranchHead` | 1 | 382-387 | Owner check precedes stale leadership version409; branch/tree/ownership preserved. |
| `aNoticeFromAnotherClanCannotMarkItsUnderlyingNotificationRead` | 1 | 498-501 | Cross-clan notice returns404 before notification lookup; existing notification remains SENT. |

## MemberLifecycleDecisionBoundaryTest: 49 new cases

Test: `src/test/java/com/company/project/module/familytree/service/impl/MemberLifecycleDecisionBoundaryTest.java`.

Production: `src/main/java/com/company/project/module/familytree/service/impl/MemberLifecycleServiceImpl.java`.

| Exact new method | Cases | Production predicates | Expected business result |
|---|---:|---|---|
| `repeatingTheCurrentArchiveStateDoesNotMutateOrAudit` | 2 | 103,112,113 | Archive/restore matching the current state is a conflict, not a successful write. MEMBER_STATE_UNCHANGED/409; profile, archive timestamp, versions and tree timestamp unchanged; tree write authorization boundary invoked; no flush, alias/order/recovery write or audit. |
| `inactiveOrLegacyMergedIdentitiesCannotEnterMergePlanning` | 4 | 135,136,137,138 | An archived or legacy merged source/target cannot participate in a new merge. MEMBER_INACTIVE/409 for each side/state; no graph/branch/heritage reads, no writes/audit; complete protected profile snapshots unchanged. |
| `choosingADateMovesOrClearsItsStructuredAndLegacyFormsTogether` | 4 | 144,146,147,149,150,547 | Source birth/death preference must move both date representations together, including explicit unknown dates. Preview has no conflicts or writes; selected structured and legacy date both equal source or both clear; unselected date retained; source and target full before snapshots compared after the same JSON round trip; archived source, recovery actor and MERGE audit verified. |
| `individuallyValidProfilesCannotBeCombinedIntoImpossibleDates` | 2 | 166,167,168,169,360,361 | Combining separately valid dates must not create death-before-birth data. Preview contains only PROFILE_INVALID; commit409 with exact code; both profiles/tree versions/timestamps unchanged and no writes/audit. |
| `aTargetBranchRootIsProtectedEvenWhenTheSourceIsNotARoot` | 1 | 160,161,360,361 | A destination branch root is protected independently of the source root predicate. Preview BRANCH_ROOT_IN_USE and commit409; protected snapshots unchanged; no writes/audit. |
| `anOverLimitInventoryCannotAuthorizeAPartialMerge` | 2 | 186,187,252,253 | An edge/order count beyond its bound must refuse merge instead of operating on partial inventory. 20,001 relationship or10,001 order count produces MERGE_LIMIT_REACHED/409; source/target/tree unchanged; no writes/audit. |
| `unscopedOrForeignLegacyRelationshipsRequireReviewWithoutRewiring` | 4 | 228,230,231,233,235,237,238 | Incoming and outgoing legacy relationships without tree scope or belonging to another clan require review. Preview/merge MERGE_LEGACY_RELATIONSHIP_REQUIRES_REVIEW; original endpoints, tree, version and protected profiles retained; no writes/audit. |
| `anEventFromAnotherClanCannotBeRetargetedByTheMerge` | 1 | 274,275 | Merge cannot transfer a source-linked Event belonging to another clan. Preview events count1 and MERGE_FOREIGN_EVENT_REFERENCE; commit409; Event member/clan/title/version and profiles unchanged; no writes/audit. |
| `collapsingIdentitiesCannotCreateSelfOrderingOrAnOrderCycle` | 2 | 270,271,609,610,640,641 | Identity collapse must reject self sibling order and a new cycle within one parent group. Original accepted ADOPTIVE/UNSPECIFIED parent links validate before invocation; preview/merge MERGE_ORDER_CONFLICT; order endpoints/versions, relationship snapshots, profile/tree state unchanged; no writes/audit. |
| `duplicateOrdersKeepOneRowAndTheStrictestVisibilityForEveryReboundRole` | 3 | 293,294,295,517,518,519,523,524,527,530,533 | Equivalent sibling assertions collapse safely when source is parent, older child or younger child. Reachable accepted adoptive-parent fixtures; one surviving row retargeted at the correct role, RESTRICTED visibility, survivor source note retained; only duplicate row deleted/flushed; both original notes/IDs retained in recovery; MERGE audit. |
| `independentParentGroupsAndConvergingOrderPathsRemainValidAfterRebinding` | 1 | 607,613,615,635,640,527,530,533 | Separate parent groups and converging acyclic ordering paths must not be mistaken for a cycle. Accepted adoptive-parent fixtures; preview no conflicts and source-order count3; correct source-to-target substitutions, unrelated parent group row preserved, no duplicate order deletions, MERGE audit. |
| `replacementReordersSymmetricRelationshipEndpointsWithoutLosingProvenance` | 3 | 208,209,210,211,212,213,460,463 | SPOUSE, PARTNER and SIBLING_ASSERTION endpoints must remain canonical when the survivor ID changes ordering. Preview leaves original edge unchanged; commit yields counterpart20 to target30 with exact canonical key, ACCEPTED status, RESTRICTED visibility and original note; MERGE audit. |
| `unconfirmedSourceAssertionsKeepTheirStatusWhenReboundBesideAcceptedFacts` | 3 | 215,440,441,448,452,460,463 | PROPOSED, DISPUTED and REJECTED source facts must never gain accepted authority during merge. Source assertion retargets but preserves status/private provenance and null canonical key; existing accepted parent fact remains ACCEPTED with its original note/key; MERGE audit. |
| `unrelatedRelationshipsInTheClanDoNotChangeTheirTreeOrProvenance` | 1 | 200,203,452,453,454,455,456,457,463 | The clan-wide merge inventory must preserve unrelated relationships and their separate tree. Unrelated endpoint identity, tree, canonical key, note and version unchanged; unrelated tree version17/timestamp unchanged; target incident relation retained; MERGE audit. |
| `duplicateAliasesKeepTheTargetIdentityAndAllDistinctSourceNotes` | 4 | 466,469,473,474,476 | Exact alias collisions retain target identity and strict visibility while coalescing only distinct non-null source notes. Four note states assert exact retained/concatenated value, target aliasID501 and ownership, RESTRICTED visibility; delete source alias only; no unnecessary former alias creation; MERGE audit. |
| `anExistingFormerNameIsRetainedWithoutCreatingAnotherAliasForTheSameName` | 1 | 484,485,486 | An already-recorded former name must not be duplicated by merge. Existing former alias object/owner/note/visibility retained; no alias save/delete; MERGE audit. |
| `unknownNamePlaceholdersDoNotBecomeSearchableFormerAliases` | 2 | 484,485,486 | Unknown-name placeholders from either identity must not become search aliases. Target ends with explicitly selected known identity/name; no former-name save for placeholder; source archived/recovery actor/MERGE audit. |
| `sharedMediaMovesOnceWhileTargetOnlyMediaAndTheRecoveryInventoryAreRetained` | 1 | 427,503,504,508,509,512 | Overlapping media membership must deduplicate source transfer without losing existing target media. Target collection exactly shared,target-only,source-only; source emptied; all file URLs unchanged; original source/target mediaID inventories retained in recovery; MERGE audit. |
| `pendingSourceConsentAndBothPendingProposalRolesAreCancelledWithoutAConsentTransfer` | 1 | 367,369,370,373,375,376,379,383,536,537,538,539,540,541,544 | Pending source link is revoked without transferring consent; only pending proposals in the same tree with source in either role are selected for cancellation. Source pending link revoked by owner/time without confirmed identity; registered target-confirmed finder never queried; actual captured Specification requires tree AND PENDING AND(subjectSource OR otherSource); both selected proposal statuses CANCELLED with payload/version preserved; exact recovery inventories; MERGE audit. Criteria proof is unit-level, not executed SQL. |
| `aSourceOrTreeVersionChangeAfterPreviewRejectsTheObsoleteCommand` | 2 | 355,356,357 | A source or tree version change invalidates a previously issued merge preview. VERSION_CONFLICT/409; fresh changed version and all other protected profile/tree fields retained; no writes/audit. |
| `losingWriteAuthorityAfterPreviewPreventsAllMergeReadsAndWrites` | 1 | 347,323,324 | A successful prior preview cannot authorize a merge after the authority boundary denies the current caller. Exact AccessDeniedException propagated; protected state unchanged and no repository/profile/audit interactions after authority denial; this is not native revocation-race evidence. |
| `restoringAnArchivedParentRechecksDatesBeforeChangingItsArchiveState` | 1 | 119,120,122 | Restoring an archived parent must revalidate current parent-child chronology. Real invariant service returns PARENT_DATE_CONFLICT/409 for parent born after child; original archive timestamp/state, relationship endpoint/version and profiles/tree retained; no writes/audit. |
| `recoveryLookupCannotRevealAMissingOrDifferentlyScopedSnapshot` | 2 | 587,588,589,592 | Recovery remains owner-gated and scoped to the requested tree for missing or foreign records. ResourceNotFoundException names MergeRecord without foreign payload; write-authority check required; exact scoped finder invoked and other-tree finder never called; snapshot/profiles retained; no writes/audit. |
| `malformedRecoveryFailsClosedWithoutDisclosingOrOverwritingTheSnapshot` | 1 | 594,598,599,600,601,602 | Malformed recovery JSON must fail closed without exposing private raw content or overwriting history. RECOVERY_UNAVAILABLE/409 and exact sanitized message; write authority checked; original before/after JSON and profile state retained; no writes/audit. |

## GenealogyImportIntegrationTest: 26 new cases

Test: `src/test/java/com/company/project/module/familytree/controller/GenealogyImportIntegrationTest.java`.

Production: `src/main/java/com/company/project/module/familytree/service/impl/GenealogyImportPlanning.java`.

| Exact new method | Cases | Production predicates | Expected business result |
|---|---:|---|---|
| `aDistinctPersonDecisionMustIdentifyTheExactDuplicatePairAndExplainIt` | 4 | 328-331 | Exactly DUPLICATE_DECISION_REQUIRED:<source>:<target>. Exactly one disclosed duplicate pair with expected IDs; 2 new and 0 reused projected people. |
| `sharedEvidenceDoesNotReplaceTheExplanationForAnAdditionalReusedIdentity` | 2 | 264-265 | Exactly IDENTITY_EVIDENCE_REQUIRED:<child>. One allowed evidence record remains; 0 new and 2 reused people. |
| `convergingDestinationAncestryCannotInventAPathToTheImportedBranchRoot` | 1 | 991;1107;1123-1130 | Exactly BRANCH_ROOT_NOT_DESCENDANT. The proposed root remains the negative source ID, with the explicitly requested existing parent branch; only the original source relation is projected. |
| `matchingRelationshipIdentityCannotOverwriteConflictingAcceptedFacts` | 3 | 852-857 | Exactly RELATIONSHIP_FACT_CONFLICT. Projection reuses exact existing relationship ID and retains its role/start/end facts. |
| `partnershipStateConflictCannotReplaceTheDestinationEpisode` | 2 | 830-857 | Exactly RELATIONSHIP_FACT_CONFLICT. Projection reuses the destination relation ID/state ENDED; source state remains ACTIVE. |
| `newPartnershipNormalizesTemporaryAndPersistedEndpointsWithoutChangingSourceFacts` | 2 | 830-835 | Preview from=-sourcePartner and to=existingTarget, no reuse, original episode retained. After approved execution endpoints are canonical positive IDs with exact canonical key, ACTIVE state and target tree. Copied description is null; provenance is import/relationship IDs. Source edge version/endpoints/private narrative unchanged; authority unchanged. |
| `nestedBranchReuseKeepsItsExistingParentNameAndRelationship` | 2 | 1042-1073; GenealogyImportWriter.java:254-275 | Preview has exact reused branch ID, source childBranch name label, preserved destination parent, no source-parent reparenting; 0 new and 2 reused people. Approved execution maps branch/relation to existing IDs; existing branch name/parent/version and relationship version unchanged; authority unchanged. |
| `anArchivedNestedDestinationBranchCannotBeReactivatedByIdentityReuse` | 1 | 1048-1049 | Exactly ARCHIVED_BRANCH_ROOT_IN_USE. Projection retains existing reuse ID and ARCHIVED status. |
| `anExistingNonRootBranchMayOnlyKeepItsCurrentParent` | 2 | 971-991 | Different parent: exactly EXISTING_BRANCH_PLACEMENT_UNCHANGED. Same parent: executable and approved import preserves branch ID, original parent and version. Both paths retain original projected parent and authority. |
| `archivedMetadataHierarchyImportsWithoutReactivatingHistoricalBranches` | 1 | 1031-1067;1107;1111 | Executable preview preserves child parentSourceId/status and parent root=0. Approved execution creates the exact parent-child branch mapping with both statuses ARCHIVED and parent root null; authority unchanged. |
| `excludingABranchRootKeepsActiveBranchConflictsVisibleAndArchivedHistoryAtSource` | 2 | 1031-1037 | ACTIVE source branch: exactly SOURCE_BRANCH_ROOT_EXCLUDED. ARCHIVED source branch: executable and import omits excluded branch mapping. Both previews share only source root and project one branch; excluded person and branch retain original version/history/status; authority unchanged. |
| `historicalSiblingOrderCannotSurviveWithoutBothDirectParentEdges` | 3 | 1164-1165;1194-1195 | Exactly SIBLING_ORDER_CONFLICT. Original sibling-order version/endpoints/provenance remain intact. |
| `convergingSiblingOrdersRemainAValidPartialOrderAndCopyEachAssertionOnce` | 1 | 1182 | Executable preview projects exactly 4 new people. Approved execution produces exactly 4 ORDER mappings with exact parent/older/younger IDs, RESTRICTED visibility and import/source-order provenance. Original source-order versions and authority unchanged. |

## EventFinanceIntegrationTest: 28 new cases

Test: `src/test/java/com/company/project/module/donation/EventFinanceIntegrationTest.java`.

Production: `src/main/java/com/company/project/module/eventfinance/service/impl/EventFinanceServiceImpl.java`.

| Exact new method | Cases | Production predicates | Expected business result |
|---|---:|---|---|
| `draftReplacementChecksEveryAssigneeBeforeRemovingExistingBudget` | 4 | 134-139; EventFinanceAccess83-88 | Missing, inactive, pending-membership or outsider assignees return INVALID_EVENT_FINANCE_REQUEST/400 before deleting any draft budget. Member writes return403. All scoped rows, versions, proof and audit remain identical. |
| `draftReplacementAllowsOwnerAndUnassignedItemsAndReplaysWithoutReplacingThemAgain` | 1 | 128-163,1052 | Current owner and null assignee are valid; budget becomes130000, budget revision advances exactly1 and plan version exactly2 because the unchanged implementation flushes the changed budget before touching and flushing the plan. Response version equals stored version; new item IDs replace old IDs. Same-key replay preserves all saved rows; member403 leaves data unchanged. |
| `creationReplayRechecksCurrentOwnerBeforeReturningItsStoredReceipt` | 1 | 86-88; access owner | Same-key create replays identical receipt without duplicate items. Ordinary member and former owner after sequential ownership revocation receive403, even with the valid original key. |
| `onlyOwnerMayUpdateAssignedWorkAndReplayCannotOverwriteLaterProgress` | 1 | 347-372 | Assignee membership cannot authorize writes. Owner advances item state/version, preserves budget and other item; replay of IN_PROGRESS after DONE returns the original receipt without resetting state; stale fresh-key command409. |
| `cancelledEventCannotChangeCollectionDeadlineOrCreateAnAuditCommand` | 1 | 248-249 | Cancelled event rejects deadline change with state409; nonowner403; complete scoped financial and authority snapshot unchanged. |
| `eventWithoutEndMayUseExplicitDeadlineAndItsReplayKeepsVersionAndAuditStable` | 1 | 243-244,255 | Explicit future deadline is permitted when event end is absent; one plan-version increment, budget items preserved; identical replay adds no history/version. |
| `openBankCampaignPreventsManualClosingWithoutChangingEitherLifecycle` | 1 | 297-303 | An OPEN bank campaign blocks manual plan closure409 while plan remains FUNDRAISING and campaign remains OPEN; nonowner403 and both attempts preserve rows. |
| `cashDecisionReplayDoesNotDuplicateItsEntryOrRewriteTheDecision` | 2 | 436-437 | CONFIRM and REJECT each replay their original command exactly; confirmation creates one receipt entry, rejection none; member denied and repeat does not mutate proof/state/history. |
| `expenseCreationReplayCannotCreateAnotherExpenseOrSwitchItsBudgetItem` | 1 | 548-549 | Expense creation replay leaves exactly one DRAFT expense; same key with a different item conflicts409 and cannot rewrite it; nonowner403. |
| `rejectedExpenseMayBeEditedAndOldEditReplayCannotResetItsLaterSubmission` | 1 | 596-597,646 REJECT | Owner rejection stores its reason; rejected expense edit returns DRAFT with selected item/payee/amount. Later replay after resubmission preserves SUBMITTED state and audit; nonowner cannot reject/edit. |
| `approvalReplayAfterPaymentDoesNotReserveFundsOrChangePaidExpenseAgain` | 1 | 639-640 | Approval replay after payment preserves PAID expense and exact rows; reserved expense amount remains0, cash available70000. |
| `invalidCashRefundPreservesReceiptProofBalancesAndCommandHistory` | 3 | 472-473,1068 | Refund before receipt or above remaining100000 returns funds409; future occurredAt returns invalid400. Proof remains unconsumed and totalRefunded0/available100000; nonowner403. |
| `cashRefundMayReturnTheEntireBalanceAtTheExactReceiptTime` | 1 | 472-473 boundary | Exact receipt time and full100000 refund are accepted; original amount/state retained, refunded amount100000, available0 and exactly two entries; nonowner403. |
| `invalidExpenseReturnPreservesPaymentProofAndFinancialHistory` | 3 | 699-700,1068 | Return before payment or above remaining30000 returns funds409; future occurredAt invalid400. Paid expense, proof, version and history unchanged; nonowner403. |
| `exactTimeFullExpenseReturnKeepsAnotherApprovedReservationIntact` | 1 | 699-700 boundary | Full30000 return at exact payment time succeeds while another approved20000 expense is unchanged; reserved20000, available80000; nonowner403. |
| `bankExpenseCannotReuseDonationRefundReferenceAndFailedAttemptLeavesProofReusable` | 1 | 899-913 | Same-clan outgoing donation-refund reference cannot be reused as expense payment409. Failure preserves all rows/proof; a fresh reference with the same proof succeeds once, bank available60000. |
| `duplicatePaymentReferenceRollsBackExpensePlanTouchAuditAndProofConsumption` | 1 | 959-962 | Duplicate CASH payment reference fails after transient in-transaction mutation; committed expense/plan/version/audit/proof rows equal snapshot. Same proof with a fresh reference succeeds, exactly3 entries and available60000. |
| `anotherEventsBudgetItemCannotBeUsedAndBothPlansRemainUnchanged` | 2 | 853-858; progress and createExpense | Cross-event budget item cannot drive expense creation or progress404; member403. Both plans and scoped rows remain identical. |
| `automaticClosureHistoryUsesSystemActorAndRepeatedProcessingAddsNoCommand` | 1 | 778-779 | Automatic closure history has exactly one system actor entry with null actorId/name. Reprocessing preserves rows; member cannot read private history403. |

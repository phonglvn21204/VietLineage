# Business decisions — BE web Batch03

Input: `f9a7d1da55c4b4b8293ef332297968d4d7e168dc`. Six added test files; all 75 methods / 160 new invocations reconciled to `batch03-focused-01` and `batch03-full-h2-01`. Existing assertions/production/POM/migrations are unchanged.

HTTP/H2 cases inspect committed data after each request. Mocked policy/repository/transaction boundaries do not establish native SQL, locking or persisted rollback. Source line pointers refer to the input production commit.

## DonationFinancialReadAndCorrectionIntegrationTest

File: `src/test/java/com/company/project/module/donation/DonationFinancialReadAndCorrectionIntegrationTest.java`. 13 methods, 18 executed cases.

### ownerCanInspectTheDonationButCannotReadAnotherDonorsTransferInstructions — 1 case(s)

Owner detail200; transfer instructions403 ACCESS_DENIED

Protected state / scope: All donation financial rows unchanged

### aLegacyDonorCannotObtainTransferInstructionsWithoutACampaign — 1 case(s)

403 ACCESS_DENIED; no payment intent

Protected state / scope: Legacy donation and journal/command/proof/refund/intent/notice rows unchanged

### decidedClaimsCannotIssueNewPaymentInstructions — 2 case(s)

409 DONATION_STATE_CONFLICT after successful or rejected review

Protected state / scope: Persisted decided status and all financial rows unchanged

### enablingLinkedPaymentsDoesNotInventAnIntentForAnOlderManualClaim — 1 case(s)

409 DONATION_STATE_CONFLICT; manual claim stays PENDING without intent

Protected state / scope: All financial rows unchanged

### aChangedLinkedEnvironmentOrAccountCannotReuseTheOriginalInstructions — 2 case(s)

409 DONATION_STATE_CONFLICT; original SANDBOX/account snapshot retained

Protected state / scope: All financial rows unchanged

### expiredInstructionsStayPendingWithoutExtendingOrReplacingTheIntent — 1 case(s)

409 DONATION_STATE_CONFLICT; claim PENDING and original expiresAt retained

Protected state / scope: All financial rows unchanged; inserted expired fixture is never rewritten

### providerReceiptConsentMustIdentifyThePersistedTransactionAndExactBankTime — 2 case(s)

400 INVALID_DONATION_REFERENCE; confirmedAmount remains100

Protected state / scope: All donation financial rows, provider-backed receipt and intent unchanged

### disablingLinkedPaymentsDoesNotEraseTheProviderBasisOfAnExistingCampaignSummary — 1 case(s)

RECORDED_RECEIPTS_NOT_BANK_BALANCE; original/net/purpose amounts100 and all refund/allocation/reservation amounts0

Protected state / scope: Summary read leaves all financial rows unchanged

### zeroOrIncreasedCorrectionNeedsOwnerAuthorityAndPreservesTheOriginalReceipt — 2 case(s)

Donor403 ACCESS_DENIED with unchanged state; owner200, version+1, declared100, confirmed requested value, original receipt100, exactlyone ADJUST with previous100

Protected state / scope: Rejected donor call changes no financial rows; successful owner call preserves original bank transaction and zero refund/reservation/allocation

### changingPurposeRejectsEitherStaleCampaignVersionWithoutAllocatingMoney — 2 case(s)

409 DONATION_VERSION_CONFLICT, allocatedAmount0

Protected state / scope: All financial rows and both campaign rows unchanged by rejected request

### choosingRefundForACancelledPurposeRecordsConsentWithoutTransferringOrReservingMoney — 1 case(s)

Owner403 unchanged; donor200 REFUND_CHOICE, SUCCESS, refundDue true, confirmed100 and refunded/reserved/allocated0

Protected state / scope: No bank transfer or refund request created; denied owner call preserves all financial rows

### missingCampaignCannotCreateADonationJournalIntentOrCommand — 1 case(s)

404 RESOURCE_NOT_FOUND

Protected state / scope: Clan donations/principal commands unchanged; no journal or intent

### ownerLedgerPaginatesBothDonorsWithoutReturningAnotherClansDonation — 1 case(s)

Two pages of size1 total2, correct donor donations/amounts, exclude other clan; member403 ACCESS_DENIED

Protected state / scope: Both donation financial snapshots unchanged after authorized and rejected reads

## DonationFinancialReplayBoundaryTest

File: `src/test/java/com/company/project/module/donation/service/impl/DonationFinancialReplayBoundaryTest.java`. 2 methods, 3 executed cases.

### creationCommittedDuringTheCampaignWaitReplaysWithoutIssuingAnotherClaimOrIntent — 1 case(s)

Return existing donation30 and CREATE_DONATION entry after current visible access check

Protected state / scope: Donation DTO unchanged; no donation/bank/refund/intent/journal/command/notice write or finance eligibility effect

### reviewCommittedDuringTheDonationWaitReplaysOnlyWithCurrentOwnerAuthority — 2 case(s)

Current owner gets existing FAILED/version1 decision; revoked owner gets ACCESS_DENIED and no journal read

Protected state / scope: Existing donation unchanged; no new financial effect

## FamilyRelationshipDecisionIntegrationTest

File: `src/test/java/com/company/project/module/familytree/controller/FamilyRelationshipDecisionIntegrationTest.java`. 14 methods, 48 executed cases.

### partnershipWarningsRespectSourceBoundsWithoutInventingExactDates — 10 case(s)

Ten documented-period cases: strict disjoint intervals suppress overlap; equal boundary, unknown/approximate bounds and intersecting intervals warn. Preserve exact source date objects in response. Owner detail agrees, reader warnings empty, outsider404; full preexisting fact/history/tree state retained and exact attributed CREATE history appended.

Protected state / scope: ['clans', 'clan_memberships', 'clan_roles', 'family_members', 'family_trees', 'family_relationships', 'modification_histories']

### canonicalEndpointPositionsStillIdentifyTheSharedPartner — 3 case(s)

All canonical endpoint positions of a shared person detect possible partnership overlap; returned from/to identifiers remain the canonical pair and private warnings are absent for readers.

Protected state / scope: ['clans', 'clan_memberships', 'clan_roles', 'family_members', 'family_trees', 'family_relationships', 'modification_histories']

### unrelatedCouplesAndParentFactsDoNotProducePartnershipWarnings — 2 case(s)

A disjoint accepted couple or nonpartnership parent fact produces no overlap warning; owner/reader read outcomes and read-only state are exact.

Protected state / scope: ['clans', 'clan_memberships', 'clan_roles', 'family_members', 'family_trees', 'family_relationships', 'modification_histories']

### unacceptedBiologicalSourceDoesNotCreateACounterpartOrBecomeReaderVisible — 3 case(s)

PROPOSED/DISPUTED/REJECTED biological source stores exactly one assertion with null canonical key, preserves its status and does not infer the second parent. Owner detail retains it; reader detail404 and reader list includes only the accepted spouse. Full protected persisted state remains unchanged during denied/read calls.

Protected state / scope: ['clans', 'clan_memberships', 'clan_roles', 'family_members', 'family_trees', 'family_relationships', 'modification_histories']

### unusualParentAgeRequiresBothSourceBoundsAndRemainsAnOwnerWarning — 6 case(s)

Certain age71 warns; ages70 and12 and year bounds allowing age70 do not. Missing lower-parent or upper-child birth bounds cannot invent certainty. Creation persists both exact parent rows without changing original birth sources; reader receives no warning.

Protected state / scope: ['clans', 'clan_memberships', 'clan_roles', 'family_members', 'family_trees', 'family_relationships', 'modification_histories']

### otherParentMustBeDistinctFromBothRecordedEndpoints — 4 case(s)

Tree and clan create reject otherParent equal to parent or child with exact BAD_REQUEST400. Denied member/outsider403 and owner400 leave complete scoped clan, membership, role, member, tree, relationship and audit rows unchanged.

Protected state / scope: ['clans', 'clan_memberships', 'clan_roles', 'family_members', 'family_trees', 'family_relationships', 'modification_histories']

### otherParentLookupCannotCrossTheAuthorizedScope — 5 case(s)

Tree scope rejects missing, other-tree and other-clan counterpart; clan scope rejects missing and other-clan counterpart with exact FamilyMember404 and no persisted mutation.

Protected state / scope: ['clans', 'clan_memberships', 'clan_roles', 'family_members', 'family_trees', 'family_relationships', 'modification_histories']

### unknownOriginCannotCreateOrReplaceARelationship — 4 case(s)

Tree/clan CREATE and PATCH with missing origin reject FamilyMember404 without replacing existing assertion, changing ownership/versions or adding history.

Protected state / scope: ['clans', 'clan_memberships', 'clan_roles', 'family_members', 'family_trees', 'family_relationships', 'modification_histories']

### acceptedPartnershipsWithOtherPeopleCannotAuthorizeTheRequestedParents — 2 case(s)

Accepted SPOUSE/PARTNER assertions involving other people, plus an unrelated parent edge, cannot authorize a biological pair; exact BAD_REQUEST400 and all protected state unchanged.

Protected state / scope: ['clans', 'clan_memberships', 'clan_roles', 'family_members', 'family_trees', 'family_relationships', 'modification_histories']

### anExistingOtherParentFactIsRetainedWithoutCreatingADuplicate — 1 case(s)

Existing invariant-validated imported biological father remains byte-for-byte equivalent in persisted row when explicit mother is added; exactly one new edge and history, exact parent identifiers/roles/source/canonical key.

Protected state / scope: ['clans', 'clan_memberships', 'clan_roles', 'family_members', 'family_trees', 'family_relationships', 'modification_histories']

### anotherChildsParentFactDoesNotSuppressTheRequiredCounterpart — 1 case(s)

Existing father assertion for another child remains unchanged and cannot suppress new counterpart; requested child has exactly mother and father with exact roles/source/canonical keys and two attributed audit rows.

Protected state / scope: ['clans', 'clan_memberships', 'clan_roles', 'family_members', 'family_trees', 'family_relationships', 'modification_histories']

### reverseCanonicalParentPairCreatesTheExactCounterpartInItsOwnTree — 2 case(s)

Reverse canonical partner order and cross-tree clan request create mother->father or unspecified->unspecified roles correctly; each parent edge belongs to its origin tree, inherits source/description/visibility, and exact pair/audit rows plus touched-tree revisions are asserted.

Protected state / scope: ['clans', 'clan_memberships', 'clan_roles', 'family_members', 'family_trees', 'family_relationships', 'modification_histories']

### automaticCounterpartFailureRollsBackThePrimaryFactAuditAndTreeChanges — 3 case(s)

After primary mother save, counterpart parent-role conflict, impossible birth order or archived counterpart aborts the HTTP transaction with exact409 code/message. Snapshot equality proves primary row, audit and touched tree updates rolled back while original committed data remains.

Protected state / scope: ['clans', 'clan_memberships', 'clan_roles', 'family_members', 'family_trees', 'family_relationships', 'modification_histories']

### aForeignClanFactCannotBeAddressedThroughAnAuthorizedClanRoute — 2 case(s)

GET for owner/reader and PATCH for owner cannot address a foreign-clan edge through authorized clan route; exact FamilyRelationship404 and unchanged original foreign and local persisted state.

Protected state / scope: ['clans', 'clan_memberships', 'clan_roles', 'family_members', 'family_trees', 'family_relationships', 'modification_histories']

## GenealogyExcelDecisionIntegrationTest

File: `src/test/java/com/company/project/module/familytree/controller/GenealogyExcelDecisionIntegrationTest.java`. 18 methods, 32 executed cases.

### unknownNamesRemainSeparateEvenWhenTheirPlaceholderMatchesAnExistingName — 1 case(s)

Two explicit unknown-name rows matching an existing placeholder append as distinct IDs; unknown flags, names and unknown birth dates persist; no account link.

Protected state / scope: Denied/preview: all columns of scoped clans/roles/memberships, trees, members, relationships, aliases, Excel receipts, modification histories unchanged. Successful append: originals/authority retained, exact counts, domain facts, attributed audit/receipt. No outer test transaction.

### mixedUnknownAndNamedRowsUseOnlyKnownNamesForClanDuplicateChecks — 1 case(s)

Mixed rows append exactly one unknown and two known profiles, preserving exact birth dates; existing same name with different date and existing unknown-name profile are unchanged.

Protected state / scope: Denied/preview: all columns of scoped clans/roles/memberships, trees, members, relationships, aliases, Excel receipts, modification histories unchanged. Successful append: originals/authority retained, exact counts, domain facts, attributed audit/receipt. No outer test transaction.

### equalFoldedNamesWithDifferentExactBirthDatesRemainDistinctWorkbookPeople — 1 case(s)

Both explicitly dated people persist separately with exact names and dates.

Protected state / scope: Denied/preview: all columns of scoped clans/roles/memberships, trees, members, relationships, aliases, Excel receipts, modification histories unchanged. Successful append: originals/authority retained, exact counts, domain facts, attributed audit/receipt. No outer test transaction.

### duplicateWorkbookKeysCannotOverwriteTheEarlierProfile — 1 case(s)

Preview and confirm each reject BAD_REQUEST400/ Duplicate member key at row3; earlier valid profile is not written or replaced.

Protected state / scope: Denied/preview: all columns of scoped clans/roles/memberships, trees, members, relationships, aliases, Excel receipts, modification histories unchanged. Successful append: originals/authority retained, exact counts, domain facts, attributed audit/receipt. No outer test transaction.

### invalidProfileSemanticsRejectTheWholeAppendBeforeAnyMemberIsWritten — 2 case(s)

Preview and confirm return BAD_REQUEST400/Invalid profile at Members row3; neither row is imported.

Protected state / scope: Denied/preview: all columns of scoped clans/roles/memberships, trees, members, relationships, aliases, Excel receipts, modification histories unchanged. Successful append: originals/authority retained, exact counts, domain facts, attributed audit/receipt. No outer test transaction.

### nonBiologicalParentImportsItsEpisodeWithoutInventingAPartner — 2 case(s)

Two people/one ACCEPTED parent relation with exact kind, episode, canonical key, direction and names; no invented partnership.

Protected state / scope: Denied/preview: all columns of scoped clans/roles/memberships, trees, members, relationships, aliases, Excel receipts, modification histories unchanged. Successful append: originals/authority retained, exact counts, domain facts, attributed audit/receipt. No outer test transaction.

### partnershipsAndNonBiologicalParentageRequireAnExplicitEpisode — 4 case(s)

Both operations reject BAD_REQUEST400/Invalid relationship at row2; zero partial append.

Protected state / scope: Denied/preview: all columns of scoped clans/roles/memberships, trees, members, relationships, aliases, Excel receipts, modification histories unchanged. Successful append: originals/authority retained, exact counts, domain facts, attributed audit/receipt. No outer test transaction.

### episodesCannotBeAttachedToBiologicalOrSiblingFacts — 2 case(s)

Both operations reject BAD_REQUEST400/Invalid relationship at row2; inapplicable episode is not silently dropped.

Protected state / scope: Denied/preview: all columns of scoped clans/roles/memberships, trees, members, relationships, aliases, Excel receipts, modification histories unchanged. Successful append: originals/authority retained, exact counts, domain facts, attributed audit/receipt. No outer test transaction.

### unconfirmedBiologicalParentRemainsUnconfirmedWithoutInventedFamilyEdges — 3 case(s)

Exactly one biological edge with original status/direction, null canonical key and episode; no second parent/partner.

Protected state / scope: Denied/preview: all columns of scoped clans/roles/memberships, trees, members, relationships, aliases, Excel receipts, modification histories unchanged. Successful append: originals/authority retained, exact counts, domain facts, attributed audit/receipt. No outer test transaction.

### unrelatedFactsCannotCompleteAnAcceptedBiologicalFamily — 4 case(s)

Each preview/confirm rejects BAD_REQUEST400/Accepted biological parent requires both explicit parents and their partnership; no append.

Protected state / scope: Denied/preview: all columns of scoped clans/roles/memberships, trees, members, relationships, aliases, Excel receipts, modification histories unchanged. Successful append: originals/authority retained, exact counts, domain facts, attributed audit/receipt. No outer test transaction.

### acceptedPartnerAndBothExplicitParentsWorkAlongsideUnrelatedPartnerships — 1 case(s)

Exactly five explicit people/five edges, including two biological parents to same child and two PARTNER edges; all ACCEPTED/no extra edge.

Protected state / scope: Denied/preview: all columns of scoped clans/roles/memberships, trees, members, relationships, aliases, Excel receipts, modification histories unchanged. Successful append: originals/authority retained, exact counts, domain facts, attributed audit/receipt. No outer test transaction.

### siblingAssertionDefaultsToAcceptedAndNormalizesActualIdsWithoutChangingItsFacts — 1 case(s)

Positive ascending endpoint IDs, correct names/canonical key, RESTRICTED visibility and stripped source note.

Protected state / scope: Denied/preview: all columns of scoped clans/roles/memberships, trees, members, relationships, aliases, Excel receipts, modification histories unchanged. Successful append: originals/authority retained, exact counts, domain facts, attributed audit/receipt. No outer test transaction.

### reversedSiblingRowsCannotCreateTheSameAssertionTwice — 1 case(s)

Preview and confirm reject BAD_REQUEST400/Duplicate relationship at row3 with no write.

Protected state / scope: Denied/preview: all columns of scoped clans/roles/memberships, trees, members, relationships, aliases, Excel receipts, modification histories unchanged. Successful append: originals/authority retained, exact counts, domain facts, attributed audit/receipt. No outer test transaction.

### completedReceiptReplayRemainsBoundToItsOriginalActorAfterOwnershipTransfer — 1 case(s)

Former owner ACCESS_DENIED403; new owner EXCEL_IMPORT_CONFLICT409/Idempotency key already used; receipt still original actor and ownership unchanged.

Protected state / scope: Denied/preview: all columns of scoped clans/roles/memberships, trees, members, relationships, aliases, Excel receipts, modification histories unchanged. Successful append: originals/authority retained, exact counts, domain facts, attributed audit/receipt. No outer test transaction.

### completedReceiptReplayRequiresTheOriginalPreviewVersion — 1 case(s)

Wrong version conflict409; correct original request returns exact first receipt; neither changes scoped state.

Protected state / scope: Denied/preview: all columns of scoped clans/roles/memberships, trees, members, relationships, aliases, Excel receipts, modification histories unchanged. Successful append: originals/authority retained, exact counts, domain facts, attributed audit/receipt. No outer test transaction.

### memberProfileManagerCannotUseOwnerOnlyExcelOperations — 4 case(s)

All four HTTP operations ACCESS_DENIED403/exact management message after positive owner preview; full scoped state unchanged.

Protected state / scope: Denied/preview: all columns of scoped clans/roles/memberships, trees, members, relationships, aliases, Excel receipts, modification histories unchanged. Successful append: originals/authority retained, exact counts, domain facts, attributed audit/receipt. No outer test transaction.

### aNewClanDuplicateAfterPreviewBlocksConfirmationWithoutCreatingAReceipt — 1 case(s)

New identical profile in another clan tree causes exact EXCEL_IMPORT_CONFLICT409; late profile retained/no receipt.

Protected state / scope: Denied/preview: all columns of scoped clans/roles/memberships, trees, members, relationships, aliases, Excel receipts, modification histories unchanged. Successful append: originals/authority retained, exact counts, domain facts, attributed audit/receipt. No outer test transaction.

### relationshipAuditFailureRollsBackFlushedMembersAliasesAndEdgesAndTheSameCommandCanRetry — 1 case(s)

Injected audit failure returns exact 409/code/message; in-transaction JDBC witnesses three members, one alias and one relationship before rejection. After request rollback all scoped rows match pre-command snapshot and no Excel receipt exists. Exact original file/version/hash/key retry commits two new named people, explicit ADOPTIVE episode, retained alias, one completed receipt and four histories.

Protected state / scope: No outer test transaction. Persisted clans/roles/memberships, trees, members, relationships, aliases, receipts and histories compare by all columns after denied command. Successful retry retains authority and original member. Fault injection verifies H2 transaction atomicity; it is not a native database constraint or lock test.

## GenealogyExcelCapacityBoundaryTest

File: `src/test/java/com/company/project/module/familytree/service/impl/GenealogyExcelCapacityBoundaryTest.java`. 8 methods, 13 executed cases.

### exportRefusesAnOverLimitVisibleMemberCountBeforeReadingAnyRelationships — 1 case(s)

Exact BadRequest member limit; verify page501/no relationships/no workbook write or mutation.

Protected state / scope: Mocked repository result census with real workbook/profile/relationship validators. No SQL/DB-lock proof. No writes/audit/flush; original tree/version/name/owner/time unchanged.

### exportAtTheMemberLimitIncludesEveryVisibleProfileWithoutAccountOrAvatarFields — 1 case(s)

Real workbook500 unique keys M1..M500/no account/tree/avatar fields; original entities retain links/no import writes.

Protected state / scope: Mocked repository result census with real workbook/profile/relationship validators. No SQL/DB-lock proof. No writes/audit/flush; original tree/version/name/owner/time unchanged.

### exportRefusesAnOverLimitRelationshipCountWithoutReturningAPartialWorkbook — 1 case(s)

Exact BadRequest relationship limit; bounded page2001/no workbook write or mutation.

Protected state / scope: Mocked repository result census with real workbook/profile/relationship validators. No SQL/DB-lock proof. No writes/audit/flush; original tree/version/name/owner/time unchanged.

### exportAtTheRelationshipLimitPreservesAllExplicitEpisodes — 1 case(s)

Real workbook2000 distinct episodes, exact endpoints/type/PROPOSED/source; no writes.

Protected state / scope: Mocked repository result census with real workbook/profile/relationship validators. No SQL/DB-lock proof. No writes/audit/flush; original tree/version/name/owner/time unchanged.

### moreThanFiveThousandPotentialMatchesRefusePreviewWithoutTryingAPartialDuplicateDecision — 1 case(s)

Exact BadRequest validation budget; setMaxResults5001/no invariant or mutation/audit.

Protected state / scope: Mocked repository result census with real workbook/profile/relationship validators. No SQL/DB-lock proof. No writes/audit/flush; original tree/version/name/owner/time unchanged.

### exactlyFiveThousandDifferentBirthMatchesPermitAReadOnlyPreview — 1 case(s)

Exact tree/version/one member/zero relationships/append warnings; query bound5001/no mutation.

Protected state / scope: Mocked repository result census with real workbook/profile/relationship validators. No SQL/DB-lock proof. No writes/audit/flush; original tree/version/name/owner/time unchanged.

### invalidConfirmationShapeStopsBeforeAuthorityOrImportLookup — 5 case(s)

Exact BadRequest Invalid confirmation before any collaborators; tree/owner preserved.

Protected state / scope: Mocked repository result census with real workbook/profile/relationship validators. No SQL/DB-lock proof. No writes/audit/flush; original tree/version/name/owner/time unchanged.

### nullOrOversizedConfirmationWorkbookStopsBeforeIdempotencyLookup — 2 case(s)

Exact BadRequest Invalid workbook before ledger/parser/mutation; tree version/name/owner/time unchanged.

Protected state / scope: Mocked repository result census with real workbook/profile/relationship validators. No SQL/DB-lock proof. No writes/audit/flush; original tree/version/name/owner/time unchanged.

## ReportServiceDecisionBoundaryTest

File: `src/test/java/com/company/project/module/moderation/service/impl/ReportServiceDecisionBoundaryTest.java`. 20 methods, 46 executed cases.

### recognizedUniqueRaceReplaysTheWinnerInANewTransactionAndProjectsCurrentVisibility — 2 case(s)

Injected uk_report_request/uk_report_open uniqueness failure requests rollback before a fresh replay and fresh current-visibility projection. Returns created=false and exact TARGET_UNAVAILABLE receipt without changing winning report/history; retained fingerprint key used; one attempted insert/admission, no history/context/audit/ledger append.

Protected state / scope: Mocked transaction/repository boundaries and retained state only; not a persisted rollback or native race proof.

### recognizedUniqueRaceWithoutTheSameRequestCannotInventAReplay — 2 case(s)

Recognized unique fault without same actor/request winner returns REPORT_ALREADY_OPEN409; two transaction-manager rollbacks, no receipt hydration, exactly one attempted insert/admission and no append/accounting.

Protected state / scope: Mocked transaction/repository boundaries and retained state only; not a persisted rollback or native race proof.

### aPrincipalRevokedAfterUniqueFailureCannotReplayOrReceiveTheWinningReceipt — 1 case(s)

Principal revalidation in unique-conflict recovery propagates the original UnauthorizedException before winner lookup/receipt; no recovery writes, accounting or private hydration.

Protected state / scope: Mocked transaction/repository boundaries and retained state only; not a persisted rollback or native race proof.

### aUniqueRaceStillRejectsAWinningRequestBoundToDifferentContent — 1 case(s)

A winning request with different retained digest returns REPORT_REQUEST_REUSED409, retains its report/history state, uses historical key and prevents receipt hydration and append/accounting.

Protected state / scope: Mocked transaction/repository boundaries and retained state only; not a persisted rollback or native race proof.

### aLostLiveReferenceIsUnavailableWithoutRetryingTheWriteOrAccounting — 5 case(s)

Injected named live website/post/tree/member/relationship FK violations map to REPORT_TARGET_UNAVAILABLE409 with exactly one attempted write and matching typed live reference. No replay, write retry, appended history/context/audit/ledger; transaction rollback callback requested.

Protected state / scope: Mocked transaction/repository boundaries and retained state only; not a persisted rollback or native race proof.

### anUnrecognizedDatabaseFailureIsPropagatedWithoutRecoveryOrWriteRetry — 5 case(s)

Unrelated unique/reference constraints, CHECK, serialization-on-write and connection failures preserve the exact original RuntimeException instead of false conflict/recovery. One write attempt, one rollback callback; no append/accounting or receipt hydration.

Protected state / scope: Mocked transaction/repository boundaries and retained state only; not a persisted rollback or native race proof.

### replayDiscoveredAfterTargetResolutionSkipsNewIntakeAndAllCaseWrites — 1 case(s)

Second replay check after target resolution recognizes concurrent same-request winner: exact existing AVAILABLE receipt, historical fingerprint key, winning state unchanged, no new intake/current-key/open-case search/admission/ledger or persistence.

Protected state / scope: Mocked transaction/repository boundaries and retained state only; not a persisted rollback or native race proof.

### invalidCurrentFingerprintKeyStopsBeforeDigestAdmissionOrPersistence — 4 case(s)

Null, empty, whitespace-bearing or65-character current key rejects REPORT_POLICY_UNAVAILABLE503 after required actor/target/intake checks and before digest, assessment, admission or persistence.

Protected state / scope: Mocked transaction/repository boundaries and retained state only; not a persisted rollback or native race proof.

### invalidPolicyDigestCannotCreateOrReplayAReport — 6 case(s)

Create and replay each reject null,63-character oruppercase digest with REPORT_POLICY_UNAVAILABLE503. Replay uses retained key, does not re-resolve target or require new intake and preserves report/history; neither route hydrates receipt or writes/accounts.

Protected state / scope: Mocked transaction/repository boundaries and retained state only; not a persisted rollback or native race proof.

### unsupportedStoredFingerprintVersionCannotBeReinterpretedUnderTheCurrentPolicy — 2 case(s)

Null orunknown stored fingerprint version fails REPORT_POLICY_UNAVAILABLE503 before policy/target resolution; original binding, state and history retained, no migration of binding or write/accounting.

Protected state / scope: Mocked transaction/repository boundaries and retained state only; not a persisted rollback or native race proof.

### scrubbedContentStaysHiddenFromBothReadersEvenWhenTheLiveTargetRemainsReadable — 2 case(s)

Reporter and reviewer with readable live target receive exact TARGET_UNAVAILABLE receipt for scrubbed report, null submitted content and review; current target rechecked and report refreshed, all object state/history unchanged and no writes/accounting.

Protected state / scope: Mocked transaction/repository boundaries and retained state only; not a persisted rollback or native race proof.

### managedQueueRedactsUnavailableTargetAndReasonWhileRetainingSelectionMetadata — 2 case(s)

Queue selected metadata remains version0/statusPENDING/count1 while current scrubbed orremoved target is redacted. Exact receipt unavailable, contentReadable=false, null selector/reason; fresh actor/reviewer checks during hydration and unchanged objects.

Protected state / scope: Mocked transaction/repository boundaries and retained state only; not a persisted rollback or native race proof.

### scrubbedReportCannotExposeHistoryOrBeReviewedDespiteMatchingTargetAccess — 3 case(s)

Readable live target does not reopen scrubbed report: history404RESOURCE_NOT_FOUND, start/conclude409REPORT_TARGET_UNAVAILABLE; version/status/private history/open-target binding unchanged, no policy action verification or writes/accounting.

Protected state / scope: Mocked transaction/repository boundaries and retained state only; not a persisted rollback or native race proof.

### reviewerRevocationBetweenPageSelectionAndHydrationPreventsQueuedContentFromEscaping — 1 case(s)

Reviewer authorization revoked after metadata selection propagates original forbidden exception before report scope/target/entity hydration; selection commits and hydration rollback callback requested, no private content or writes/accounting.

Protected state / scope: Mocked transaction/repository boundaries and retained state only; not a persisted rollback or native race proof.

### incompleteReviewHistoryCannotAuthorizeAConclusionOrRepairTheStoredReport — 1 case(s)

Injected missing REVIEW_STARTED history while report says REVIEWING returns REPORT_STATE_CONFLICT409. Current reviewer checked twice; original report/history unchanged, no repair/conclusion/action verification/write/accounting.

Protected state / scope: Mocked transaction/repository boundaries and retained state only; not a persisted rollback or native race proof.

### reviewLifecycleTimeNeverMovesBackwardsWhenStoredStateIsAheadOfTheClock — 2 case(s)

Start and reject conclusion use persisted future timestamp instead of moving lifecycle time backward. Exact status/version/reviewer/open-target handling and history timestamp/slot/version/target/owner/note/context asserted; audit contains version only. Mock flush supplies version; no native optimistic-lock or rollback claim.

Protected state / scope: Mocked transaction/repository boundaries and retained state only; not a persisted rollback or native race proof.

### hibernateSerializationFailureRetriesOnlyMetadataWithFreshRepeatableReadAndAuthorization — 2 case(s)

Own and managed metadata reads retry once for Hibernate SQLSTATE40001. Fresh REQUIRES_NEW/REPEATABLE_READ and actor/reviewer authorization each attempt, first rollback then second commit, exact empty page, no entity hydration or writes/accounting.

Protected state / scope: Mocked transaction/repository boundaries and retained state only; not a persisted rollback or native race proof.

### aDifferentFailureOnTheSecondMetadataReadIsPreservedAndNeverRetriedAgain — 2 case(s)

After first40001, a second authorization orCHECK-integrity failure is preserved as the same exception and causes no third attempt. Fresh RR/auth checks, both rollback callbacks and no hydration/writes/accounting.

Protected state / scope: Mocked transaction/repository boundaries and retained state only; not a persisted rollback or native race proof.

### repeatedHibernateSerializationFailureStopsAfterTwoReadsWithSanitizedStoreError — 1 case(s)

Two Hibernate40001 metadata failures stop at exactly two reads and return sanitized REPORT_STORE_UNAVAILABLE503 with no private SQL/content leakage; both rollback callbacks, fresh RR/auth and no hydration/writes/accounting.

Protected state / scope: Mocked transaction/repository boundaries and retained state only; not a persisted rollback or native race proof.

### aHibernateConnectionFailureOnTheFirstPageReadIsNotTreatedAsSerialization — 1 case(s)

Initial Hibernate08006 connection failure propagates unchanged after exactly one metadata read/rollback and is not retried as40001; RR/auth verified, no hydration/writes/accounting.

Protected state / scope: Mocked transaction/repository boundaries and retained state only; not a persisted rollback or native race proof.

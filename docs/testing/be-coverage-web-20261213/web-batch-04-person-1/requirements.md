# Batch 04 Person 1 — business oracles

8 new files; 70 methods; 188 runtime-mapped invocations.

Each case is mapped to executed Surefire invocations in focused-validated.json and full-validated.json. Domain JSON retains historical design/execution notes under designProvenance; currentExecutionValidation is the delivered result.

## FamilyGraphSharingDecisionIntegrationTest — 25 invocations

| Method | Invocations | Business oracle |
| --- | ---: | --- |
| `sharedGraphKeepsMemberVisibilityEvenWhenTheCallerOwnsBothClans` | 1 | Linked graph returns only the shareable focus, visible child and visible edge even when caller owns both clans; the same owner regular graph includes private parent and private relationship; shared graph is complete without leaked names. |
| `aWithheldIntermediateCannotBridgeVisibleRelativesInTheLinkedGraph` | 3 | For MERGED, ERASURE_PENDING and IDENTIFIERS_REMOVED set independently, the formerly connected intermediate and all relatives reachable only through it disappear; two visible children and their exact edges remain. All scoped rows remain unchanged by the read. |
| `everyNonShareableEndpointClosesTheLinkWithoutChangingStoredFacts` | 10 | Source and target focus crossed with RESTRICTED, ARCHIVED, MERGED, ERASURE_PENDING and IDENTIFIERS_REMOVED each close an approved link with 404 and no graph/profile details. Scoped clans, memberships, trees, profiles, relationships, orders, genealogy histories and navigation links stay unchanged. |
| `targetOwnershipLossClosesTheLinkForAnAuthorizedSourceReader` | 1 | A previously readable active link becomes 404 when its target clan loses its owner; source reader remains authorized, and scoped persisted state is unchanged after denial. |
| `currentSourceMembershipControlsAccessToAnAlreadyApprovedTarget` | 4 | Changing the source reader membership from ACTIVE to PENDING, INACTIVE, REMOVED or BANNED denies its existing linked graph while the source owner can still read it. Scoped persisted state stays unchanged. |
| `snapshotsKeepOnlyOrdersWhoseFactAndAllThreePeopleAreVisibleInScope` | 2 | Tree and clan snapshots expose exact public sibling-order tuples only when parent, older and younger profiles and the fact are visible and within scope; private endpoints/facts, archived profiles and foreign clan data are excluded. Owner snapshots include private tuples and include archived tuples only on explicit opt-in. |
| `anUnfocusedGraphReportsItsNodeBudgetAndReturnsAStablePrefix` | 1 | Node budget 2 returns the first two profiles deterministically and LIMIT_REACHED/hasMore; budget 3 returns all three and SCOPE_COMPLETE without hasMore. |
| `ancestryDirectionsDoNotTraverseSpouseOrPartnerFacts` | 2 | ANCESTORS/DESCENDANTS return exactly the corresponding parent/child and fact, excluding spouse and partner paths; FAMILY includes all four genuine relationships. |
| `aLateLinkedFocusSurvivesTheSourceNodeCapAndReportsIncompleteSource` | 1 | A required focus created after 10000 unrelated profiles survives the source node cap, retains its real incoming parent edge, and reports LIMIT_REACHED/hasMore instead of claiming a complete source. |

## MemberPrivacyRedactionDecisionIntegrationTest — 22 invocations

| Method | Invocations | Business oracle |
| --- | ---: | --- |
| `invalidSubmissionScopeDoesNotCreateRequestAuditOrMutateProfiles` | 3 | Missing tree, missing profile and a profile in another tree return RESOURCE_NOT_FOUND; every scoped profile, request, audit, relation, consent and media row remains byte-for-value unchanged. |
| `missingTreeCannotBeListedAsAnEmptySuccessfulCollection` | 1 | Listing a missing tree returns RESOURCE_NOT_FOUND, not a fabricated empty success; persisted state is unchanged. |
| `unconfirmedConsentAndLegacyUserFieldCannotAuthorizeErasure` | 2 | PENDING/REVOKED consent plus the legacy member user field cannot authorize submission; ACCESS_DENIED leaves the complete scoped snapshot unchanged. |
| `everyOpenRequestStateRejectsDuplicateWithoutReplacingTheOriginal` | 3 | PENDING/PROCESSING/REQUIRES_MANUAL_REVIEW block duplicate erasure requests; original request, reason, versions, audit and all scoped data remain unchanged. |
| `completedRemovalCannotBeSubmittedOrProcessedAgain` | 1 | Real completion prevents resubmission and repeated processing with distinct exact business codes, while retaining the fully scrubbed state. |
| `staleRequestOrMemberVersionIsRejectedBeforeAnyHoldIsWritten` | 2 | A changed request or profile rejects the stale command before writing any hold; concurrent updates and full scoped state are preserved. |
| `ownerPagesAllRequestersButSelfPagesOnlyOwnRequestsWithinTheRequestedTree` | 1 | Owner sees two exact IDs on separate pages; self sees only their own request; foreign IDs are hidden; self cannot process, and rejection preserves all rows. |
| `unsafeLegacyReferencesCommitOnlyTheHoldAndRetainForeignIdentities` | 4 | Outgoing foreign tree, incoming unscoped, incoming foreign tree and foreign-clan event require manual review; local archived/restricted/erasure hold commits, identities/references/control trees remain, storage is untouched. |
| `mergedSourceRemainsOnManualHoldWithoutScrubbingTheCanonicalProfile` | 1 | A merged source requires manual review, retains identity/aliases/merge target while held, and preserves the canonical profile exactly. |
| `completionScrubsEveryDirectIdentifierSurfaceAndKeepsUnrelatedHistoryAndBinaryAssets` | 1 | After private URL expiry and purge, scrub direct dates/names/search/evidence, rawText of both edge dates, proposal payloads/comments and unfinished statuses, local recovery snapshots, active/pending consents and member/event media joins; preserve the exact edge dates 2000-01-02 and 2010-03-04, unrelated/foreign rows, binary media and existing user accounts. Owner archived graph exposes only the redacted tombstone; reader profile access is hidden. |
| `changesDuringPurgePreventCompletionAndPreserveTheCommittedHold` | 3 | Committed request/profile/owner changes during mocked purge prevent completion by VERSION_CONFLICT or ACCESS_DENIED; compare the full post-rejection DB snapshot with the snapshot after the interleaving. Hold remains PROCESSING with identifiers intact. This proves deterministic H2 transaction behavior, not a native race. |

## FamilyGraphReadBoundaryTest — 15 invocations

| Method | Invocations | Business oracle |
| --- | ---: | --- |
| `anUnknownLinkNeverReadsClanOrTargetProfiles` | 1 | Unknown link throws the exact navigation-link 404 before any clan/profile/fact/order read. |
| `unusableLinkMetadataCannotAuthorizeAnyTargetSnapshot` | 7 | PENDING, REVOKED, missing target tree, missing target clan, ownerless target, target tree outside approved clan and focus outside approved tree all deny access before reading target profiles/facts/orders; no version/profile mutation occurs. |
| `anUnreadableSourceClanCannotUseApprovalToQueryTheTarget` | 1 | A source-clan read denial propagates without querying target facts; approval and tree revision remain unchanged. |
| `hydrationMustReconfirmTheApprovedFocusBeforeReturningOtherTargetPeople` | 2 | If hydration omits the required focus or returns that focus with identifiers removed, the whole linked graph is denied rather than returning other target people; shared read never asks for target owner privilege. |
| `sourceFactTotalsControlCompletenessWithoutDiscardingTheReturnedFacts` | 4 | Edge totals 40000/40001 and order totals 10000/10001 preserve returned nodes, edge IDs and sibling-order tuples while switching snapshot/rendered completeness only above the cap; fixed query page sizes remain 40000 and 10000. |

## FamilyAffinityDecisionBoundaryTest — 31 invocations

| Method | Invocations | Business oracle |
| --- | ---: | --- |
| `sameTemporalEpisodesRetainEachProofUntilTheExplanationBudgetIsReached` | 2 | Three recorded partnership episodes along the same family path produce one daughter-in-law relation. maxPaths=2 retains exactly two ordered episode proofs and reports truncation; maxPaths=3 retains all three and reports no truncation. Both directions preserve exact member IDs, relationship episode IDs, null common ancestor, definite temporal state, and con dâu/cha của chồng descriptions. |
| `siblingInLawOverridesApplyOnlyToTheProvenGenderAndOrder` | 3 | Recorded sibling order and genders select exactly OLDER_SISTER_HUSBAND/WIFE_YOUNGER_BROTHER, YOUNGER_SISTER_HUSBAND/WIFE_OLDER_BROTHER, or YOUNGER_BROTHER_WIFE/HUSBAND_OLDER_SISTER. Custom address terms change calls only; structural kinship descriptions and exact proof IDs remain intact in both directions. |
| `sameGenderOrUnknownSiblingGenderKeepsTheRecordedFamilyDescription` | 4 | Same-gender partnerships and unspecified sibling gender retain the recorded spouse and seniority description, ignoring incompatible brother-wife/sister-husband custom addresses. Explicit UNKNOWN and OTHER gender become người lớn hơn (chưa rõ giới tính) and phối ngẫu (chưa rõ giới tính). Both directional proof chains remain exact and definite. |
| `unknownPartnerGenderDoesNotTurnSiblingIntoWifeOrHusband` | 2 | Unknown or OTHER partner gender produces phối ngẫu (chưa rõ giới tính) of the recorded older brother/sister and ignores marriage-only address overrides. Reverse description still uses the known sibling gender, em của chồng or em của vợ, with the same exact evidence chain. |
| `anUnmarriedPartnershipDoesNotUseMarriageOnlySiblingOverrides` | 1 | A PARTNER relationship yields bạn đời của anh / em của bạn đời even when OLDER_BROTHER_WIFE and HUSBAND_YOUNGER_SISTER overrides exist; it does not describe the couple as married. Both calls and descriptions preserve those terms and both proof directions remain exact. |
| `unprovenOrConflictingSeniorityRetainsItsReasonAndDoesNotUseCustomTerms` | 2 | Without order evidence, descriptions say người cùng cha (chưa rõ thứ bậc); contradictory recorded order and non-overlapping birth dates say người cùng cha (thứ bậc mâu thuẫn). Neither chooses an older/younger marriage address even when all relevant overrides exist. Both direction labels, temporal state and exact member/edge provenance are asserted. |
| `aGrandparentRoleIsNotInventedForLegacyMissingParentRoles` | 4 | A biological grandchild spouse remains cháu dâu, but an absent/UNSPECIFIED role at either generation retains cha/mẹ at that exact step rather than inventing ông/bà or paternal/maternal side. Both directions preserve explicit cha/mẹ của cha or cha của cha/mẹ descriptions and exact three-edge provenance. |
| `knownMaternalGrandparentRolesUseTheCorrectSideWithoutChangingProof` | 2 | Recorded parent roles identify the grandmother and the correct paternal or maternal side while the spouse remains cháu dâu. Both directional labels and all member/relationship IDs are exact; no gender is inferred from node names. |
| `adoptiveOrLegalStepsRemainExplicitInsteadOfBecomingABiologicalGrandchild` | 6 | An adoptive or legal parentage at either generation prevents a biological-grandchild shorthand or GRANDDAUGHTER_IN_LAW override. Both directions retain every con nuôi/cha nuôi/mẹ nuôi or legal parentage qualifier at its recorded step, exact member/edge IDs and POSSIBLY_ACTIVE temporal qualification for undated nonbiological parent episodes. |
| `anUnmarriedGrandchildPathIgnoresMarriageSpecificGrandchildOverrides` | 1 | A biological grandchild PARTNER is bạn đời của cháu / ông ngoại của bạn đời, ignoring both grandchild-in-law custom addresses. Calls, descriptions, definite temporal state and both exact proof directions are asserted. |
| `aProvenGrandchildSpouseUsesOnlyTheAppropriateCustomTerm` | 2 | The proven spouse gender chooses exactly the custom cháu dâu or cháu rể call. Structural description remains cháu dâu/cháu rể and the opposite direction remains ông ngoại của chồng/vợ. Both proof chains and temporal state are preserved. |
| `exactTraversalBudgetSeparatesFoundAffinityFromIncompleteSearch` | 2 | At the last available traversal state the calculator still finds the daughter-in-law, supplies its exact two-edge proof and reports a complete search. One additional unrelated child exhausts the 5000-state budget before the spouse path; the empty result is explicitly limited so callers cannot conclude that no relation exists. |

## GuestWebsiteResourceDecisionIntegrationTest — 17 invocations

| Method | Invocations | Business oracle |
| --- | ---: | --- |
| `everyPrivacyOrLifecycleFlagHidesProfileAndIncidentEdgesFromGuest` | 4 | Archived/pending/erased/merged member and incident accepted edge disappear; visible survivor remains; member detail 404 and scoped persisted state unchanged. |
| `guestMemberShowsOnlySharedAliasesAndDoesNotExposeAccountOrPrivateSources` | 1 | Guest receives exact reviewed public profile/shared alias; restricted alias, source notes and account fields absent; database unchanged. |
| `completedPrivacyProcessingRemovesPreviouslyVisibleGuestProfileAndAliases` | 1 | Positive guest alias read -> actual privacy process COMPLETED/direct identifiers removed/names deleted -> guest 404 and empty graph; subsequent reads cannot mutate post-erasure state. |
| `memberDetailCannotEscapeTheExplicitlySelectedTree` | 2 | Missing or other-tree member detail denies 404; selected-clan data and version/history rows unchanged. |
| `retainedSelectionCannotGrantDeletedOrForeignResources` | 4 | Legacy selection of deleted/foreign tree or album returns empty list and detail404; no storage access; scoped DB unchanged. |
| `albumImageUsesUploaderBoundSigningAndNeverReturnsAnUnsignedFileUrl` | 4 | Uploader present/null crossed with signed/null result preserves exact image/caption/page; signed URL or null only, no raw URL or uploader leakage; DB unchanged. |
| `albumPagingCountsOnlyImagesAndDoesNotSignVideoOrDocumentAssets` | 1 | 25 images page24+1, page10000 empty, total25/pages2; video/document never counted or signed, exact image ID union and 25 calls; DB unchanged. |

## WebsitePostMediaDecisionIntegrationTest — 14 invocations

| Method | Invocations | Business oracle |
| --- | ---: | --- |
| `guestAttachmentMembershipIsSpecificToTheRequestedPostEvenWithinOneAlbum` | 1 | Both posts download own assets successfully; cross-post downloads404 despite common album, no additional signing, exact persisted post/link/asset/upload/grant/audit rows unchanged. |
| `previouslySharedAttachmentCannotFallBackToAnUnboundOrUnsignedStorageUrl` | 5 | Positive download then album removed/foreign/null URL/blank URL/no signature denies404; retained post link unchanged; no raw URL; no signing for invalid binding and exact whole scoped state preserved. |
| `revocationStopsSubsequentGuestFileSigningWhileKeepingPostAndGrantHistory` | 3 | Successful protected attachment download precedes code revoke/post hide/or valid unpublish -> PATCH PRIVATE -> republish transition. Private transition asserts PRIVATE and isPublished true. Subsequent download404 with no new signer call; historical grant and post links retained and post-revocation rows unchanged. |
| `rejectedAttachmentReplacementKeepsOriginalPostLinksAssetsVersionAndAudit` | 4 | Foreign clan/null size/HTML MIME/blank URL replacement rejects400; all original and candidate media rows, post content/version/link IDs and audit rows exactly unchanged. |
| `missingAssetAfterLinkDeleteAndFlushRollsBackPostAndLinksBeforeSuccessfulRetry` | 1 | Inside injected lookup assert flushed new title/body/version+1/null cover and zero old links; missing asset400 rolls all scoped rows back; retry same version succeeds with only new link, version+1 and exactly one update audit. |

## GuestWebsiteResourcesDecisionBoundaryTest — 24 invocations

| Method | Invocations | Business oracle |
| --- | ---: | --- |
| `guestGraphReportsTruncationOnlyAfterTheNodeOrEdgeBudgetIsExceeded` | 6 | Zero/exact/over node and edge limits produce exact capped IDs and edges, current tree/version, query caps and LIMIT_REACHED only beyond budget. |
| `absentOrNonArrayLegacySelectionDoesNotImplicitlyShareAnyTree` | 5 | Null or absent/null/object/empty guestTreeIds produces empty list with no tree lookup. |
| `corruptStoredSelectionIsNotFoundInsteadOfOpeningTheClan` | 2 | Corrupt stored selection denies 404 and performs no resource lookup. |
| `legacyMixedSelectionAcceptsOnlyPositiveIntegerIdsAndStillChecksTheirClan` | 1 | Only positive integral same-clan tree 31 is returned; foreign/missing excluded; decimal 1.5 never coerced to lookup 1. |
| `retainedTreeSelectionCannotOpenDeletedOrForeignTree` | 2 | Deleted/foreign selected tree denies graph 404 before member/edge/file queries. |
| `outOfRangeAlbumPageCannotReachResourceOrFileLookup` | 2 | Page -1 and 10001 deny 404 before authorization/resource/storage calls. |
| `revokedWebsiteAccessStopsEveryGuestResourceBeforeAnyResourceLookup` | 6 | Denied website authority terminates all six resource routes before repositories/entity manager/storage. |

## PostMediaDecisionBoundaryTest — 40 invocations

| Method | Invocations | Business oracle |
| --- | ---: | --- |
| `invalidDownloadIdentityNeverReachesStorageOrRepositories` | 3 | Null, zero and negative asset IDs yield RESOURCE_NOT_FOUND/404 before repository/storage access. |
| `downloadRejectsUnboundOrForeignLegacyFilesWithoutSigning` | 6 | Missing asset, album, clan, foreign clan, null and blank URL all deny 404 and never sign. |
| `verifiedWebsiteUploadUsesItsSealedObjectAndRequestedDisposition` | 2 | Verified website upload resolves exact sealed key/content type; inline true/false are passed through and exact signed response returned. |
| `clanAlbumDownloadBindsTheOriginalUploaderIncludingLegacyNull` | 2 | Legacy album target signs exact source URL with original uploader or null uploader and returns exact signed result. |
| `absentAlbumSignatureNeverFallsBackToTheStoredPublicLookingUrl` | 1 | Null signing result is 404; never returns stored raw URL. |
| `missingDownloadTargetCannotProduceAnUnsignedFallback` | 1 | Null target is 404 without touching storage. |
| `attachingLegacyAssetRequiresValidMetadataAndCurrentClanBinding` | 10 | Missing asset, null/zero/oversize length, unsupported MIME, and five ownership/URL faults reject attachment with WEBSITE_INVALID_REQUEST/400 without link writes. |
| `blockCannotMisrepresentAnotherMediaKind` | 2 | VIDEO cannot expose IMAGE and FILE cannot expose VIDEO; invalid request/400 and no persisted links/signing. |
| `malformedStoredBlocksFailAsStateConflictWithoutSigning` | 3 | Corrupt/non-array/unknown-type stored blocks yield WEBSITE_STATE_CONFLICT/409 with no storage access. |
| `legacyTextContentPreservesItsContentAndHasNoInventedMedia` | 3 | Null/empty/whitespace legacy blocks preserve text for management and reader; null blocks/cover and zero media lookup. |
| `hydrationKeepsBlockOrderAndUsesVerifiedMetadataWithoutLeakingObjectKeys` | 1 | Exact ordered TEXT/album IMAGE/verified PDF/missing attachment projection; verified metadata wins; absent metadata null; entire response excludes source/sealed markers. |
| `invalidAssetIdentityCannotBecomePostMembership` | 3 | Null/zero/negative ID never becomes attachment membership and no database fallback is used. |
| `retainedPostLinkIsCheckedForTheExactPostAndAsset` | 2 | Fallback membership true/false matches repository lookup of exact post+asset pair. |
| `replacingAttachmentsDeduplicatesCoverAndBlocksWithoutDroppingDistinctFiles` | 1 | Delete and flush precede recreation; cover/duplicate blocks produce exact unique ordered links with same post. |

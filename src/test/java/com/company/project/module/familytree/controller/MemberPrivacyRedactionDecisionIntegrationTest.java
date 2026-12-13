package com.company.project.module.familytree.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.company.project.module.clan.enums.MembershipStatus;
import com.company.project.module.event.entity.Event;
import com.company.project.module.event.repository.EventRepository;
import com.company.project.module.familytree.GenealogyTestFixture;
import com.company.project.module.familytree.entity.ChangeProposal;
import com.company.project.module.familytree.entity.ChangeReview;
import com.company.project.module.familytree.entity.FamilyMember;
import com.company.project.module.familytree.entity.FamilyRelationship;
import com.company.project.module.familytree.entity.FamilyTree;
import com.company.project.module.familytree.entity.GenealogyDate;
import com.company.project.module.familytree.entity.MemberAccountLink;
import com.company.project.module.familytree.entity.MemberMergeRecord;
import com.company.project.module.familytree.entity.MemberName;
import com.company.project.module.familytree.entity.SourceEvidence;
import com.company.project.module.familytree.enums.AccountLinkStatus;
import com.company.project.module.familytree.enums.ChangeProposalStatus;
import com.company.project.module.familytree.enums.Gender;
import com.company.project.module.familytree.enums.GenealogyVisibility;
import com.company.project.module.familytree.enums.LifeStatus;
import com.company.project.module.familytree.enums.PrivacyRequestStatus;
import com.company.project.module.familytree.enums.ProposalAction;
import com.company.project.module.familytree.enums.RelationshipStatus;
import com.company.project.module.familytree.enums.RelationshipType;
import com.company.project.module.familytree.enums.ReviewDecision;
import com.company.project.module.familytree.repository.ChangeProposalRepository;
import com.company.project.module.familytree.repository.ChangeReviewRepository;
import com.company.project.module.familytree.repository.FamilyRelationshipRepository;
import com.company.project.module.familytree.repository.MemberAccountLinkRepository;
import com.company.project.module.familytree.repository.MemberMergeRecordRepository;
import com.company.project.module.familytree.repository.MemberNameRepository;
import com.company.project.module.familytree.repository.MemberPrivacyRequestRepository;
import com.company.project.module.familytree.repository.SourceEvidenceRepository;
import com.company.project.module.familytree.service.EvidenceFileStorage;
import com.company.project.module.media.entity.MediaAsset;
import com.company.project.module.media.enums.MediaType;
import com.company.project.module.media.repository.MediaAssetRepository;
import com.company.project.module.user.entity.User;
import com.fasterxml.jackson.databind.JsonNode;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.autoconfigure.web.servlet.MockMvcPrint;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

@SpringBootTest
@AutoConfigureMockMvc(print = MockMvcPrint.NONE)
class MemberPrivacyRedactionDecisionIntegrationTest extends GenealogyTestFixture {
    private static final String REDACTED = "Thông tin định danh đã được gỡ";
    private static final String PRIVATE = "Synthetic identifying source";
    @Autowired MemberPrivacyRequestRepository requests;
    @Autowired MemberNameRepository names;
    @Autowired SourceEvidenceRepository evidence;
    @Autowired FamilyRelationshipRepository edges;
    @Autowired MemberAccountLinkRepository links;
    @Autowired ChangeProposalRepository proposals;
    @Autowired ChangeReviewRepository reviews;
    @Autowired MemberMergeRecordRepository merges;
    @Autowired EventRepository events;
    @Autowired MediaAssetRepository media;
    @Autowired JdbcTemplate jdbc;
    @Autowired TransactionTemplate tx;
    @MockBean EvidenceFileStorage files;
    private User owner;
    private User reader;
    private User outsider;
    private FamilyTree tree;
    private FamilyTree foreignTree;
    private FamilyMember subject;
    private FamilyMember control;
    private FamilyMember foreignMember;

    @BeforeEach
    void setup() {
        owner = newUser();
        reader = newUser();
        outsider = newUser();
        tree = newTree(newClan(owner));
        membership(reader, tree.getClan(), MembershipStatus.ACTIVE);
        foreignTree = newTree(newClan(outsider));
        subject = newMember(tree, "Synthetic private subject");
        control = newMember(tree, "Synthetic retained profile");
        foreignMember = newMember(foreignTree, "Synthetic foreign profile");
        assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isFalse();
    }

    @ParameterizedTest
    @ValueSource(strings = {"missing-tree", "missing-member", "foreign-member"})
    void invalidSubmissionScopeDoesNotCreateRequestAuditOrMutateProfiles(String scope) throws Exception {
        long treeId = scope.equals("missing-tree") ? Long.MAX_VALUE : tree.getId();
        long memberId = switch (scope) {
            case "missing-member" -> Long.MAX_VALUE;
            case "foreign-member" -> foreignMember.getId();
            default -> subject.getId();
        };
        var before = protectedState();
        submit(owner, treeId, memberId).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.errorCode").value("RESOURCE_NOT_FOUND"));
        assertThat(protectedState()).isEqualTo(before);
        verifyNoInteractions(files);
    }

    @Test
    void missingTreeCannotBeListedAsAnEmptySuccessfulCollection() throws Exception {
        var before = protectedState();
        mvc.perform(get(base(Long.MAX_VALUE)).header("Authorization", bearer(owner)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.errorCode").value("RESOURCE_NOT_FOUND"));
        assertThat(protectedState()).isEqualTo(before);
    }

    @ParameterizedTest
    @EnumSource(value = AccountLinkStatus.class, names = {"PENDING", "REVOKED"})
    void unconfirmedConsentAndLegacyUserFieldCannotAuthorizeErasure(AccountLinkStatus linkStatus)
            throws Exception {
        link(subject, reader, linkStatus);
        tx.executeWithoutResult(s -> members.findById(subject.getId()).orElseThrow().setUser(reader));
        var before = protectedState();
        submit(reader, tree.getId(), subject.getId()).andExpect(status().isForbidden())
                .andExpect(jsonPath("$.errorCode").value("ACCESS_DENIED"));
        assertThat(protectedState()).isEqualTo(before);
        verifyNoInteractions(files);
    }

    @ParameterizedTest
    @EnumSource(value = PrivacyRequestStatus.class,
            names = {"PENDING", "PROCESSING", "REQUIRES_MANUAL_REVIEW"})
    void everyOpenRequestStateRejectsDuplicateWithoutReplacingTheOriginal(PrivacyRequestStatus state)
            throws Exception {
        var original = created(owner, subject);
        tx.executeWithoutResult(s -> requests.findById(original.path("id").asLong())
                .orElseThrow().setStatus(state));
        var before = protectedState();
        submit(owner, tree.getId(), subject.getId()).andExpect(status().isConflict())
                .andExpect(jsonPath("$.errorCode").value("PRIVACY_REQUEST_EXISTS"));
        assertThat(protectedState()).isEqualTo(before);
        assertThat(requests.findById(original.path("id").asLong()).orElseThrow().getStatus()).isEqualTo(state);
        verifyNoInteractions(files);
    }

    @Test
    void completedRemovalCannotBeSubmittedOrProcessedAgain() throws Exception {
        var completed = data(process(created(owner, subject), owner).andExpect(status().isOk()));
        assertThat(completed.path("status").asText()).isEqualTo("COMPLETED");
        var before = protectedState();
        submit(owner, tree.getId(), subject.getId()).andExpect(status().isConflict())
                .andExpect(jsonPath("$.errorCode").value("PRIVACY_REQUEST_EXISTS"));
        assertThat(protectedState()).isEqualTo(before);
        process(completed, owner).andExpect(status().isConflict())
                .andExpect(jsonPath("$.errorCode").value("PRIVACY_ALREADY_COMPLETED"));
        assertThat(protectedState()).isEqualTo(before);
        verifyNoInteractions(files);
    }

    @ParameterizedTest
    @ValueSource(strings = {"request", "member"})
    void staleRequestOrMemberVersionIsRejectedBeforeAnyHoldIsWritten(String changed) throws Exception {
        var request = created(owner, subject);
        tx.executeWithoutResult(s -> {
            if (changed.equals("request")) {
                requests.findById(request.path("id").asLong()).orElseThrow().setReason("New consent context");
            } else {
                members.findById(subject.getId()).orElseThrow().setBiography("New identifying biography");
            }
        });
        var before = protectedState();
        process(request, owner).andExpect(status().isConflict())
                .andExpect(jsonPath("$.errorCode").value("VERSION_CONFLICT"));
        assertThat(protectedState()).isEqualTo(before);
        var fresh = members.findById(subject.getId()).orElseThrow();
        assertThat(fresh.isArchived()).isFalse();
        assertThat(fresh.isErasurePending()).isFalse();
        verifyNoInteractions(files);
    }

    @Test
    void ownerPagesAllRequestersButSelfPagesOnlyOwnRequestsWithinTheRequestedTree() throws Exception {
        var first = created(owner, subject);
        link(control, reader, AccountLinkStatus.CONFIRMED);
        var second = created(reader, control);
        var foreign = created(outsider, foreignMember);
        var before = protectedState();
        for (int page = 0; page < 2; page++) {
            var result = data(mvc.perform(get(base(tree.getId())).header("Authorization", bearer(owner))
                            .param("page", String.valueOf(page)).param("size", "1"))
                    .andExpect(status().isOk()));
            assertThat(result.path("totalElements").asInt()).isEqualTo(2);
            assertThat(result.path("content")).hasSize(1);
            assertThat(result.at("/content/0/id").asLong()).isEqualTo((page == 0 ? first : second).path("id").asLong());
        }
        var self = data(mvc.perform(get(base(tree.getId())).header("Authorization", bearer(reader)))
                .andExpect(status().isOk()));
        assertThat(self.path("totalElements").asInt()).isEqualTo(1);
        assertThat(self.path("content")).hasSize(1);
        assertThat(self.at("/content/0/id").asLong()).isEqualTo(second.path("id").asLong());
        mvc.perform(get(base(tree.getId()) + "/" + first.path("id").asLong())
                        .header("Authorization", bearer(reader)))
                .andExpect(status().isNotFound());
        mvc.perform(get(base(tree.getId()) + "/" + foreign.path("id").asLong())
                        .header("Authorization", bearer(owner)))
                .andExpect(status().isNotFound());
        assertThat(protectedState()).isEqualTo(before);
        process(second, reader).andExpect(status().isForbidden())
                .andExpect(jsonPath("$.errorCode").value("ACCESS_DENIED"));
        assertThat(protectedState()).isEqualTo(before);
        verifyNoInteractions(files);
    }

    @ParameterizedTest
    @ValueSource(strings = {"outgoing-foreign-tree", "incoming-unscoped", "incoming-foreign-tree", "foreign-event"})
    void unsafeLegacyReferencesCommitOnlyTheHoldAndRetainForeignIdentities(String unsafe)
            throws Exception {
        if (unsafe.equals("foreign-event")) {
            event(foreignTree, subject, PRIVATE);
        } else {
            boolean outgoing = unsafe.startsWith("outgoing");
            edge(outgoing ? subject : foreignMember, outgoing ? foreignMember : subject,
                    unsafe.equals("incoming-unscoped") ? null : foreignTree);
        }
        alias(subject, PRIVATE);
        var request = created(owner, subject);
        var before = protectedState();
        var held = data(process(request, owner).andExpect(status().isOk()));
        assertThat(held.path("status").asText()).isEqualTo("REQUIRES_MANUAL_REVIEW");
        assertThat(held.path("scope").asText()).isEqualTo("DIRECT_IDENTIFIERS");
        var fresh = members.findById(subject.getId()).orElseThrow();
        assertThat(fresh.isArchived()).isTrue();
        assertThat(fresh.isErasurePending()).isTrue();
        assertThat(fresh.isDirectIdentifiersRemoved()).isFalse();
        assertThat(fresh.getVisibility()).isEqualTo(GenealogyVisibility.RESTRICTED);
        assertThat(fresh.getFullName()).isEqualTo(subject.getFullName());
        assertThat(fresh.getArchivedAt()).isNotNull();
        var after = protectedState();
        for (String unchanged : List.of("names", "evidence", "relationships", "events", "proposals", "reviews",
                "merges", "links", "histories", "memberMedia", "eventMedia", "media", "users", "memberships", "clans")) {
            assertThat(after.get(unchanged)).as(unchanged).isEqualTo(before.get(unchanged));
        }
        assertThat(members.findById(foreignMember.getId()).orElseThrow().getVersion()).isEqualTo(foreignMember.getVersion());
        assertThat(members.findById(foreignMember.getId()).orElseThrow().getFullName()).isEqualTo(foreignMember.getFullName());
        assertThat(trees.findById(foreignTree.getId()).orElseThrow().getVersion()).isEqualTo(foreignTree.getVersion());
        verifyNoInteractions(files);
    }

    @Test
    void mergedSourceRemainsOnManualHoldWithoutScrubbingTheCanonicalProfile() throws Exception {
        tx.executeWithoutResult(s -> members.findById(subject.getId()).orElseThrow().setMergedInto(control));
        alias(subject, PRIVATE);
        var request = created(owner, subject);
        var retained = jdbc.queryForMap("select * from family_members where id=?", control.getId());
        var held = data(process(request, owner).andExpect(status().isOk()));
        assertThat(held.path("status").asText()).isEqualTo("REQUIRES_MANUAL_REVIEW");
        var source = members.findById(subject.getId()).orElseThrow();
        assertThat(source.getMergedInto().getId()).isEqualTo(control.getId());
        assertThat(source.getFullName()).isEqualTo(subject.getFullName());
        assertThat(source.isErasurePending()).isTrue();
        assertThat(source.isDirectIdentifiersRemoved()).isFalse();
        assertThat(jdbc.queryForObject("select count(*) from member_names where member_id=?", Long.class, subject.getId())).isEqualTo(1);
        assertThat(jdbc.queryForMap("select * from family_members where id=?", control.getId())).isEqualTo(retained);
        verifyNoInteractions(files);
    }

    @Test
    void completionScrubsEveryDirectIdentifierSurfaceAndKeepsUnrelatedHistoryAndBinaryAssets()
            throws Exception {
        seedIdentifiers();
        alias(subject, PRIVATE);
        var localAlias = alias(control, "Retained alias");
        var source = privateEvidence("evidence-pending");
        var legacy = evidence.saveAndFlush(SourceEvidence.builder().familyMember(subject).title(PRIVATE)
                .description(PRIVATE).sourceType("LETTER").sourceUrl("https://example.test/source")
                .fileUrl("https://example.test/legacy-file").visibility(GenealogyVisibility.MEMBERS_ONLY).build());
        var retainedEvidence = evidence.saveAndFlush(SourceEvidence.builder().familyMember(control)
                .title("Retained document").description("Retained source").build());
        var incoming = edge(control, subject, tree);
        var outgoing = edge(subject, control, tree);
        var extra = newMember(tree, "Synthetic unaffected peer");
        var retainedEdge = edge(control, extra, tree);
        var incident = new ArrayList<ChangeProposal>();
        for (var state : ChangeProposalStatus.values()) {
            incident.add(proposal(tree, subject, control, ProposalAction.PATCH_MEMBER, state));
        }
        incident.add(proposal(tree, control, subject, ProposalAction.CREATE_RELATIONSHIP, ChangeProposalStatus.APPROVED));
        incident.add(proposal(tree, null, null, null, ChangeProposalStatus.REJECTED));
        var retainedProposal = proposal(tree, control, extra, ProposalAction.PATCH_MEMBER, ChangeProposalStatus.PENDING);
        var foreignProposal = proposal(foreignTree, foreignMember, null, null, ChangeProposalStatus.DRAFT);
        var scopedMerge = merge(tree, control, extra);
        var foreignMerge = merge(foreignTree, foreignMember, newMember(foreignTree, "Retained foreign canonical profile"));
        var confirmed = link(subject, reader, AccountLinkStatus.CONFIRMED);
        var pending = link(subject, outsider, AccountLinkStatus.PENDING);
        var revoked = link(subject, owner, AccountLinkStatus.REVOKED);
        var picture = media.saveAndFlush(MediaAsset.builder().uploader(owner).mediaType(MediaType.IMAGE)
                .fileUrl("https://example.test/retained-binary.jpg").caption("Retained external media").build());
        var affectedEvent = event(tree, subject, PRIVATE);
        var retainedEvent = event(tree, control, "Retained event");
        tx.executeWithoutResult(s -> {
            members.findById(subject.getId()).orElseThrow().getMediaAssets().add(picture);
            members.findById(control.getId()).orElseThrow().getMediaAssets().add(picture);
            events.findById(affectedEvent.getId()).orElseThrow().getMediaAssets().add(picture);
            events.findById(retainedEvent.getId()).orElseThrow().getMediaAssets().add(picture);
        });
        var retainedRows = List.of(row("change_proposals", retainedProposal.getId()), row("change_proposals", foreignProposal.getId()),
                row("member_merge_records", foreignMerge.getId()), row("family_relationships", retainedEdge.getId()),
                row("source_evidences", retainedEvidence.getId()), row("member_names", localAlias.getId()),
                row("member_account_links", revoked.getId()), row("media_assets", picture.getId()),
                row("events", retainedEvent.getId()), row("family_members", control.getId()), row("users", reader.getId()));
        var retainedReviews = jdbc.queryForList("select * from change_reviews where proposal_id in (?, ?) order by id",
                retainedProposal.getId(), foreignProposal.getId());
        var original = created(owner, subject);
        var held = data(process(original, owner).andExpect(status().isOk()));
        assertThat(held.path("status").asText()).isEqualTo("PROCESSING");
        assertThat(held.path("purgeNotBefore").isNull()).isFalse();
        verifyNoInteractions(files);
        expirePurgeWindow(original.path("id").asLong());
        var completed = data(process(current(original.path("id").asLong()), owner).andExpect(status().isOk()));
        assertThat(completed.path("status").asText()).isEqualTo("COMPLETED");
        assertThat(completed.path("scope").asText()).isEqualTo("DIRECT_IDENTIFIERS");
        assertThat(completed.path("externalCopiesAttested").asBoolean()).isTrue();
        assertThat(completed.path("completedAt").isNull()).isFalse();
        verify(files).purgeEvidence(source.getId());
        verifyNoMoreInteractions(files);
        assertScrubbedMember();
        assertThat(jdbc.queryForObject("select count(*) from member_names where member_id=?", Long.class, subject.getId())).isZero();
        for (var originalSource : List.of(source, legacy)) {
            var fresh = evidence.findById(originalSource.getId()).orElseThrow();
            assertThat(fresh.getTitle()).isEqualTo(REDACTED);
            assertThat(fresh.getVisibility()).isEqualTo(GenealogyVisibility.RESTRICTED);
            assertThat(fresh.getDescription()).isNull();
            assertThat(fresh.getSourceType()).isNull();
            assertThat(fresh.getSourceUrl()).isNull();
            assertThat(fresh.getFileUrl()).isNull();
            assertThat(fresh.getPrivateObjectKey()).isNull();
            assertThat(fresh.getFileSize()).isNull();
            assertThat(fresh.getFileContentType()).isNull();
            assertThat(fresh.getFileVerifiedAt()).isNull();
        }
        for (var originalEdge : List.of(incoming, outgoing)) {
            var fresh = edges.findById(originalEdge.getId()).orElseThrow();
            assertThat(fresh.getSourceNote()).isEqualTo(REDACTED);
            assertThat(fresh.getDescription()).isNull();
            assertThat(fresh.getVisibility()).isEqualTo(GenealogyVisibility.RESTRICTED);
            assertThat(fresh.getValidFrom().getRawText()).isNull();
            assertThat(fresh.getValidUntil().getRawText()).isNull();
            assertThat(fresh.getValidFrom().exactSolarDate()).isEqualTo(LocalDate.of(2000, 1, 2));
            assertThat(fresh.getValidUntil().exactSolarDate()).isEqualTo(LocalDate.of(2010, 3, 4));
            assertThat(fresh.getFromMember().getId()).isEqualTo(originalEdge.getFromMember().getId());
            assertThat(fresh.getToMember().getId()).isEqualTo(originalEdge.getToMember().getId());
        }
        for (var originalProposal : incident) {
            var fresh = proposals.findById(originalProposal.getId()).orElseThrow();
            assertThat(fresh.getTitle()).isEqualTo(REDACTED);
            assertThat(fresh.getDescription()).isNull();
            assertThat(fresh.getPayloadJson()).isNull();
            var expected = List.of(ChangeProposalStatus.DRAFT, ChangeProposalStatus.PENDING).contains(originalProposal.getStatus())
                    ? ChangeProposalStatus.CANCELLED : originalProposal.getStatus();
            assertThat(fresh.getStatus()).isEqualTo(expected);
            assertThat(jdbc.queryForList("select comment from change_reviews where proposal_id=?", String.class, fresh.getId()))
                    .containsExactly((String) null);
        }
        var scrubbedMerge = merges.findById(scopedMerge.getId()).orElseThrow();
        assertThat(scrubbedMerge.getBeforeJson()).isNull();
        assertThat(scrubbedMerge.getAfterJson()).isNull();
        for (var originalLink : List.of(confirmed, pending)) {
            var fresh = links.findById(originalLink.getId()).orElseThrow();
            assertThat(fresh.getStatus()).isEqualTo(AccountLinkStatus.REVOKED);
            assertThat(fresh.getConfirmedUser()).isNull();
            assertThat(fresh.getConfirmedMember()).isNull();
            assertThat(fresh.getRevokedAt()).isNotNull();
            assertThat(fresh.getRevokedBy().getId()).isEqualTo(owner.getId());
        }
        assertThat(jdbc.queryForObject("select count(*) from family_member_media where family_member_id=?", Long.class, subject.getId())).isZero();
        assertThat(jdbc.queryForObject("select count(*) from event_media where event_id=?", Long.class, affectedEvent.getId())).isZero();
        assertThat(jdbc.queryForList("select media_asset_id from family_member_media where family_member_id=?", Long.class, control.getId()))
                .containsExactly(picture.getId());
        assertThat(jdbc.queryForList("select media_asset_id from event_media where event_id=?", Long.class, retainedEvent.getId()))
                .containsExactly(picture.getId());
        var scrubbedEvent = events.findById(affectedEvent.getId()).orElseThrow();
        assertThat(scrubbedEvent.getName()).isEqualTo(REDACTED);
        assertThat(scrubbedEvent.getDescription()).isNull();
        assertThat(scrubbedEvent.getRelatedMember().getId()).isEqualTo(subject.getId());
        assertThat(requests.findById(original.path("id").asLong()).orElseThrow().getReason()).isEqualTo(REDACTED);
        assertThat(List.of(row("change_proposals", retainedProposal.getId()), row("change_proposals", foreignProposal.getId()),
                row("member_merge_records", foreignMerge.getId()), row("family_relationships", retainedEdge.getId()),
                row("source_evidences", retainedEvidence.getId()), row("member_names", localAlias.getId()),
                row("member_account_links", revoked.getId()), row("media_assets", picture.getId()),
                row("events", retainedEvent.getId()), row("family_members", control.getId()), row("users", reader.getId())))
                .isEqualTo(retainedRows);
        assertThat(jdbc.queryForList("select * from change_reviews where proposal_id in (?, ?) order by id",
                retainedProposal.getId(), foreignProposal.getId())).isEqualTo(retainedReviews);
        var graph = data(mvc.perform(get("/api/v1/family-trees/" + tree.getId() + "/graph")
                        .header("Authorization", bearer(owner)).param("includeArchived", "true"))
                .andExpect(status().isOk()));
        var tombstones = new ArrayList<JsonNode>();
        graph.path("nodes").forEach(node -> {
            if (node.path("id").asLong() == subject.getId()) {
                tombstones.add(node);
            }
        });
        assertThat(tombstones).singleElement().satisfies(node -> {
            assertThat(node.path("fullName").asText()).isEqualTo("Hồ sơ đã khử thông tin định danh");
            assertThat(node.path("gender").asText()).isEqualTo("UNKNOWN");
            assertThat(node.path("lifeStatus").asText()).isEqualTo("UNKNOWN");
            assertThat(node.path("birthYear").isNull()).isTrue();
            assertThat(node.path("avatarUrl").isNull()).isTrue();
        });
        assertThat(graph.toString()).doesNotContain(subject.getFullName(), PRIVATE, "private-avatar.jpg");
        mvc.perform(get("/api/v1/family-members/" + subject.getId()).header("Authorization", bearer(reader)))
                .andExpect(status().isNotFound());
    }

    @ParameterizedTest
    @ValueSource(strings = {"request", "member", "owner"})
    void changesDuringPurgePreventCompletionAndPreserveTheCommittedHold(String changed) throws Exception {
        alias(subject, PRIVATE);
        var source = privateEvidence("evidence");
        var request = created(owner, subject);
        process(request, owner).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("PROCESSING"));
        expirePurgeWindow(request.path("id").asLong());
        var ready = current(request.path("id").asLong());
        var afterInterleaving = new AtomicReference<Map<String, List<Map<String, Object>>>>();
        // Deterministic service-boundary interleaving in committed transactions, not a native race.
        doAnswer(invocation -> {
            assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isFalse();
            assertThat(members.findById(subject.getId()).orElseThrow().isErasurePending()).isTrue();
            tx.executeWithoutResult(s -> {
                switch (changed) {
                    case "request" -> requests.findById(request.path("id").asLong()).orElseThrow().setReason("Concurrent consent update");
                    case "member" -> members.findById(subject.getId()).orElseThrow().setBiography("Concurrent identity update");
                    case "owner" -> clans.findById(tree.getClan().getId()).orElseThrow().setOwner(outsider);
                    default -> throw new IllegalArgumentException(changed);
                }
            });
            afterInterleaving.set(protectedState());
            return null;
        }).when(files).purgeEvidence(source.getId());
        process(ready, owner).andExpect(status().is(changed.equals("owner") ? 403 : 409))
                .andExpect(jsonPath("$.errorCode").value(changed.equals("owner") ? "ACCESS_DENIED" : "VERSION_CONFLICT"));
        verify(files).purgeEvidence(source.getId());
        verifyNoMoreInteractions(files);
        assertThat(afterInterleaving.get()).isNotNull();
        assertThat(protectedState()).isEqualTo(afterInterleaving.get());
        var fresh = members.findById(subject.getId()).orElseThrow();
        assertThat(fresh.getFullName()).isEqualTo(subject.getFullName());
        assertThat(fresh.isErasurePending()).isTrue();
        assertThat(fresh.isDirectIdentifiersRemoved()).isFalse();
        assertThat(requests.findById(request.path("id").asLong()).orElseThrow().getStatus())
                .isEqualTo(PrivacyRequestStatus.PROCESSING);
        assertThat(evidence.findById(source.getId()).orElseThrow().getTitle()).isEqualTo(PRIVATE);
    }

    private void seedIdentifiers() {
        tx.executeWithoutResult(s -> {
            var member = members.findById(subject.getId()).orElseThrow();
            member.setGender(Gender.FEMALE);
            member.setBirthDate(date(1980, 1, 2));
            member.setDeathDate(date(2020, 3, 4));
            member.setDeathAnniversary(date(2020, 3, 4));
            member.setDateOfBirth(LocalDate.of(1980, 1, 2));
            member.setDateOfDeath(LocalDate.of(2020, 3, 4));
            member.setLifeStatus(LifeStatus.DECEASED);
            member.setHometown(PRIVATE);
            member.setBiography(PRIVATE);
            member.setAvatarUrl("https://example.test/private-avatar.jpg");
            member.setGenerationLevel(4);
            member.setUser(reader);
        });
    }

    private void assertScrubbedMember() {
        var member = members.findById(subject.getId()).orElseThrow();
        assertThat(member.isArchived()).isTrue();
        assertThat(member.isErasurePending()).isFalse();
        assertThat(member.isDirectIdentifiersRemoved()).isTrue();
        assertThat(member.getIdentifiersRemovedAt()).isNotNull();
        assertThat(member.isUnknownName()).isTrue();
        assertThat(member.getFullName()).isEqualTo("Hồ sơ đã khử thông tin định danh");
        assertThat(member.getNormalizedName()).doesNotContain("private subject");
        assertThat(member.getFoldedName()).doesNotContain("private subject");
        assertThat(member.getGender()).isEqualTo(Gender.UNKNOWN);
        assertThat(member.getLifeStatus()).isEqualTo(LifeStatus.UNKNOWN);
        assertThat(member.getBirthDate()).isNull();
        assertThat(member.getDeathDate()).isNull();
        assertThat(member.getDeathAnniversary()).isNull();
        assertThat(member.getDateOfBirth()).isNull();
        assertThat(member.getDateOfDeath()).isNull();
        assertThat(member.getHometown()).isNull();
        assertThat(member.getNormalizedHometown()).isEmpty();
        assertThat(member.getBiography()).isNull();
        assertThat(member.getAvatarUrl()).isNull();
        assertThat(member.getGenerationLevel()).isNull();
        assertThat(member.getUser()).isNull();
    }

    private GenealogyDate date(int year, int month, int day) {
        var value = GenealogyDate.exact(LocalDate.of(year, month, day));
        value.setRawText(PRIVATE);
        return value;
    }

    private MemberName alias(FamilyMember member, String text) {
        return names.saveAndFlush(MemberName.builder().member(member).value(text)
                .normalizedValue(text.toLowerCase(Locale.ROOT)).visibility(GenealogyVisibility.MEMBERS_ONLY).build());
    }

    private SourceEvidence privateEvidence(String prefix) {
        var source = evidence.saveAndFlush(SourceEvidence.builder().familyMember(subject).title(PRIVATE)
                .description(PRIVATE).sourceUrl("https://example.test/private-source").sourceType("DOCUMENT")
                .fileUrl("https://example.test/private-copy").fileSize(321L).fileContentType("application/pdf")
                .fileVerifiedAt(LocalDateTime.now()).build());
        source.setPrivateObjectKey(prefix + "/" + source.getId() + "/" + UUID.randomUUID() + ".pdf");
        return evidence.saveAndFlush(source);
    }

    private FamilyRelationship edge(FamilyMember from, FamilyMember to, FamilyTree scope) {
        return edges.saveAndFlush(FamilyRelationship.builder().familyTree(scope).fromMember(from).toMember(to)
                .relationshipType(RelationshipType.SPOUSE).status(RelationshipStatus.DISPUTED)
                .sourceNote(PRIVATE).description(PRIVATE).visibility(GenealogyVisibility.MEMBERS_ONLY)
                .validFrom(date(2000, 1, 2)).validUntil(date(2010, 3, 4)).build());
    }

    private ChangeProposal proposal(FamilyTree scope, FamilyMember subjectMember, FamilyMember other,
            ProposalAction action, ChangeProposalStatus state) {
        var proposal = proposals.saveAndFlush(ChangeProposal.builder().familyTree(scope).proposer(owner)
                .subjectMember(subjectMember).otherMember(other).action(action).status(state)
                .title(PRIVATE).description(PRIVATE).payloadJson("{\"fullName\":\"Synthetic identifier\"}").build());
        reviews.saveAndFlush(ChangeReview.builder().proposal(proposal).reviewer(owner)
                .decision(ReviewDecision.REQUEST_CHANGES).comment(PRIVATE).build());
        return proposal;
    }

    private MemberMergeRecord merge(FamilyTree scope, FamilyMember from, FamilyMember to) {
        return merges.saveAndFlush(MemberMergeRecord.builder().familyTree(scope).sourceMember(from)
                .targetMember(to).actor(owner).beforeJson("{\"before\":\"identifier\"}")
                .afterJson("{\"after\":\"identifier\"}").build());
    }

    private MemberAccountLink link(FamilyMember member, User target, AccountLinkStatus state) {
        return links.saveAndFlush(MemberAccountLink.builder().familyTree(member.getFamilyTree()).member(member)
                .targetUser(target).proposedBy(owner).status(state)
                .confirmedMember(state == AccountLinkStatus.CONFIRMED ? member : null)
                .confirmedUser(state == AccountLinkStatus.CONFIRMED ? target : null).build());
    }

    private Event event(FamilyTree scope, FamilyMember related, String title) {
        return events.saveAndFlush(Event.builder().clan(scope.getClan()).relatedMember(related)
                .name(title).description(title).build());
    }

    private void expirePurgeWindow(long requestId) {
        tx.executeWithoutResult(s -> requests.findById(requestId).orElseThrow()
                .setPurgeNotBefore(LocalDateTime.now().minusMinutes(1)));
    }

    private ResultActions submit(User actor, long treeId, long memberId) throws Exception {
        return mvc.perform(post(base(treeId)).header("Authorization", bearer(actor)).contentType("application/json")
                .content(json.writeValueAsString(Map.of("memberId", memberId, "reason", PRIVATE))));
    }

    private JsonNode created(User actor, FamilyMember member) throws Exception {
        return data(submit(actor, member.getFamilyTree().getId(), member.getId()).andExpect(status().isCreated()));
    }

    private ResultActions process(JsonNode request, User actor) throws Exception {
        return mvc.perform(post(base(tree.getId()) + "/" + request.path("id").asLong() + "/process")
                .header("Authorization", bearer(actor)).contentType("application/json")
                .content(json.writeValueAsString(Map.of("expectedVersion", request.path("version").asLong(),
                        "expectedMemberVersion", request.path("memberVersion").asLong(),
                        "externalCopiesHandled", true, "confirmation", "REMOVE_DIRECT_IDENTIFIERS"))));
    }

    private JsonNode current(long id) throws Exception {
        return data(mvc.perform(get(base(tree.getId()) + "/" + id).header("Authorization", bearer(owner)))
                .andExpect(status().isOk()));
    }

    private JsonNode data(ResultActions action) throws Exception {
        return json.readTree(action.andReturn().getResponse().getContentAsByteArray()).path("data");
    }

    private String base(long treeId) {
        return "/api/v1/family-trees/" + treeId + "/privacy-requests";
    }

    private Map<String, Object> row(String table, long id) {
        return jdbc.queryForMap("select * from " + table + " where id=?", id);
    }

    private Map<String, List<Map<String, Object>>> protectedState() {
        Map<String, List<Map<String, Object>>> state = new LinkedHashMap<>();
        String memberIds = "select id from family_members where family_tree_id in (?, ?)";
        String proposalIds = "select id from change_proposals where family_tree_id in (?, ?)";
        String eventIds = "select id from events where related_member_id in (" + memberIds + ")";
        for (String table : List.of("family_members", "member_privacy_requests", "member_account_links", "change_proposals", "member_merge_records", "modification_histories")) {
            String key = switch (table) {
                case "family_members" -> "members";
                case "member_privacy_requests" -> "requests";
                case "member_account_links" -> "links";
                case "change_proposals" -> "proposals";
                case "member_merge_records" -> "merges";
                default -> "histories";
            };
            state.put(key, scoped("select * from " + table + " where family_tree_id in (?, ?) order by id"));
        }
        state.put("trees", scoped("select * from family_trees where id in (?, ?) order by id"));
        state.put("clans", jdbc.queryForList("select * from clans where id in (?, ?) order by id", tree.getClan().getId(), foreignTree.getClan().getId()));
        state.put("memberships", jdbc.queryForList("select * from clan_memberships where clan_id in (?, ?) order by id", tree.getClan().getId(), foreignTree.getClan().getId()));
        state.put("users", jdbc.queryForList("select * from users where id in (?, ?, ?) order by id", owner.getId(), reader.getId(), outsider.getId()));
        state.put("names", scoped("select * from member_names where member_id in (" + memberIds + ") order by id"));
        state.put("evidence", scoped("select * from source_evidences where family_member_id in (" + memberIds + ") order by id"));
        state.put("relationships", jdbc.queryForList("select * from family_relationships where from_member_id in (" + memberIds
                + ") or to_member_id in (" + memberIds + ") order by id", tree.getId(), foreignTree.getId(), tree.getId(), foreignTree.getId()));
        state.put("reviews", scoped("select * from change_reviews where proposal_id in (" + proposalIds + ") order by id"));
        state.put("events", scoped("select * from events where related_member_id in (" + memberIds + ") order by id"));
        state.put("memberMedia", scoped("select * from family_member_media where family_member_id in (" + memberIds + ") order by family_member_id, media_asset_id"));
        state.put("eventMedia", scoped("select * from event_media where event_id in (" + eventIds + ") order by event_id, media_asset_id"));
        state.put("media", jdbc.queryForList("select * from media_assets where uploader_id=? order by id", owner.getId()));
        return state;
    }

    private List<Map<String, Object>> scoped(String sql) {
        return jdbc.queryForList(sql, tree.getId(), foreignTree.getId());
    }
}

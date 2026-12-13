package com.company.project.module.familytree.service.impl;

import com.company.project.common.exception.ResourceNotFoundException;
import com.company.project.module.clan.entity.Clan;
import com.company.project.module.clan.repository.ClanHeritageProfileRepository;
import com.company.project.module.clan.service.ClanAuthorization;
import com.company.project.module.event.entity.Event;
import com.company.project.module.familytree.dto.request.MemberMergeRequest;
import com.company.project.module.familytree.dto.response.MemberMergePreviewResponse;
import com.company.project.module.familytree.entity.ChangeProposal;
import com.company.project.module.familytree.entity.FamilyMember;
import com.company.project.module.familytree.entity.FamilyRelationship;
import com.company.project.module.familytree.entity.FamilyTree;
import com.company.project.module.familytree.entity.GenealogyDate;
import com.company.project.module.familytree.entity.MemberAccountLink;
import com.company.project.module.familytree.entity.MemberMergeRecord;
import com.company.project.module.familytree.entity.MemberName;
import com.company.project.module.familytree.entity.SiblingOrderAssertion;
import com.company.project.module.familytree.enums.AccountLinkStatus;
import com.company.project.module.familytree.enums.ChangeProposalStatus;
import com.company.project.module.familytree.enums.Gender;
import com.company.project.module.familytree.enums.GenealogyVisibility;
import com.company.project.module.familytree.enums.LifeStatus;
import com.company.project.module.familytree.enums.ParentageKind;
import com.company.project.module.familytree.enums.ParentRole;
import com.company.project.module.familytree.enums.PartnershipState;
import com.company.project.module.familytree.enums.ProposalAction;
import com.company.project.module.familytree.enums.RelationshipStatus;
import com.company.project.module.familytree.enums.RelationshipType;
import com.company.project.module.familytree.exception.GenealogyException;
import com.company.project.module.familytree.mapper.FamilyMemberMapper;
import com.company.project.module.familytree.mapper.FamilyRelationshipMapper;
import com.company.project.module.familytree.repository.ChangeProposalRepository;
import com.company.project.module.familytree.repository.FamilyBranchRepository;
import com.company.project.module.familytree.repository.FamilyMemberRepository;
import com.company.project.module.familytree.repository.FamilyRelationshipRepository;
import com.company.project.module.familytree.repository.MemberAccountLinkRepository;
import com.company.project.module.familytree.repository.MemberMergeRecordRepository;
import com.company.project.module.familytree.repository.MemberNameRepository;
import com.company.project.module.familytree.repository.SiblingOrderAssertionRepository;
import com.company.project.module.familytree.repository.SourceEvidenceRepository;
import com.company.project.module.familytree.service.FamilyMemberService;
import com.company.project.module.familytree.support.FamilyTreeAuthorization;
import com.company.project.module.familytree.support.GenealogyAudit;
import com.company.project.module.familytree.support.kinship.VietnamConsanguinityChecker;
import com.company.project.module.familytree.support.VietnameseNameNormalizer;
import com.company.project.module.familytree.validator.MemberProfileValidator;
import com.company.project.module.media.entity.MediaAsset;
import com.company.project.module.user.entity.User;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.CriteriaQuery;
import jakarta.persistence.criteria.Path;
import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.criteria.Root;
import jakarta.validation.Validation;
import jakarta.validation.ValidatorFactory;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mapstruct.factory.Mappers;
import org.mockito.ArgumentCaptor;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.AccessDeniedException;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Business decisions complement MemberLifecycleIntegrationTest's HTTP and persistence coverage.
 * Repository and authority boundaries are mocked; profile, mapping and graph rules are real.
 * These tests do not establish database locking, transaction rollback or native concurrency.
 */
class MemberLifecycleDecisionBoundaryTest {
    private static final long TREE_ID = 100L;
    private static final LocalDateTime ORIGINAL_TIME = LocalDateTime.of(2026, 12, 1, 8, 0);
    private static final ValidatorFactory VALIDATORS = Validation.buildDefaultValidatorFactory();

    private final FamilyTreeAuthorization auth = mock(FamilyTreeAuthorization.class);
    private final ClanAuthorization caller = mock(ClanAuthorization.class);
    private final ClanHeritageProfileRepository heritage = mock(ClanHeritageProfileRepository.class);
    private final FamilyBranchRepository branches = mock(FamilyBranchRepository.class);
    private final FamilyMemberRepository members = mock(FamilyMemberRepository.class);
    private final FamilyRelationshipRepository edges = mock(FamilyRelationshipRepository.class);
    private final SiblingOrderAssertionRepository orders = mock(SiblingOrderAssertionRepository.class);
    private final MemberNameRepository names = mock(MemberNameRepository.class);
    private final SourceEvidenceRepository evidence = mock(SourceEvidenceRepository.class);
    private final MemberAccountLinkRepository links = mock(MemberAccountLinkRepository.class);
    private final ChangeProposalRepository proposals = mock(ChangeProposalRepository.class);
    private final MemberMergeRecordRepository recoveries = mock(MemberMergeRecordRepository.class);
    private final FamilyMemberService profiles = mock(FamilyMemberService.class);
    private final GenealogyAudit audit = mock(GenealogyAudit.class);
    private final VietnamConsanguinityChecker consanguinity = mock(VietnamConsanguinityChecker.class);
    private final FamilyMemberMapper memberMapper = Mappers.getMapper(FamilyMemberMapper.class);
    private final FamilyRelationshipMapper edgeMapper = Mappers.getMapper(FamilyRelationshipMapper.class);
    private final ObjectMapper json = new ObjectMapper().findAndRegisterModules();
    private final FamilyRelationshipInvariantServiceImpl invariants =
            new FamilyRelationshipInvariantServiceImpl(edges, consanguinity);
    private final MemberLifecycleServiceImpl service = new MemberLifecycleServiceImpl(
            auth, caller, heritage, branches, members, edges, orders, names, evidence, links,
            proposals, recoveries, profiles, memberMapper, edgeMapper, invariants,
            new MemberProfileValidator(VALIDATORS.getValidator()), audit, consanguinity, json);

    private final User owner = User.builder().id(900L).build();
    private final Clan clan = Clan.builder().id(200L).owner(owner).build();
    private final FamilyTree tree = FamilyTree.builder().id(TREE_ID).clan(clan).version(13L).build();
    private final List<FamilyRelationship> relationshipRows = new ArrayList<>();
    private final List<SiblingOrderAssertion> orderRows = new ArrayList<>();
    private final List<MemberAccountLink> confirmedLinks = new ArrayList<>();
    private final List<MemberAccountLink> pendingLinks = new ArrayList<>();
    private final List<ChangeProposal> affectedProposals = new ArrayList<>();
    private FamilyMember source;
    private FamilyMember target;
    private MemberMergeRecord savedRecord;

    @BeforeEach
    void setup() {
        when(consanguinity.assessRelationships(anyList(), anyLong(), anyLong()))
                .thenReturn(new VietnamConsanguinityChecker.Result("UNDETERMINED", null, List.of(), List.of(), false));
        source = person(10L, "Source");
        target = person(30L, "Target");
        source.setVersion(7L);
        target.setVersion(11L);
        tree.setUpdatedAt(ORIGINAL_TIME);
        when(auth.readTree(TREE_ID)).thenReturn(tree);
        when(auth.lockTreeForWrite(TREE_ID)).thenReturn(tree);
        when(caller.caller()).thenReturn(owner);
        when(members.findByIdAndFamilyTreeId(source.getId(), TREE_ID)).thenReturn(Optional.of(source));
        when(members.findByIdAndFamilyTreeId(target.getId(), TREE_ID)).thenReturn(Optional.of(target));
        when(profiles.getMemberById(source.getId())).thenAnswer(call -> memberMapper.toResponse(source));
        when(profiles.getMemberById(target.getId())).thenAnswer(call -> memberMapper.toResponse(target));
        when(edges.findAll(any(Specification.class), any(Pageable.class)))
                .thenAnswer(call -> new PageImpl<>(List.copyOf(relationshipRows)));
        when(orders.findAll(any(Specification.class), any(Pageable.class)))
                .thenAnswer(call -> new PageImpl<>(List.copyOf(orderRows)));
        when(edges.findByFamilyTreeClanIdAndStatus(clan.getId(), RelationshipStatus.ACCEPTED))
                .thenAnswer(call -> List.copyOf(relationshipRows));
        when(links.findByMemberIdAndStatus(source.getId(), AccountLinkStatus.CONFIRMED))
                .thenAnswer(call -> new ArrayList<>(confirmedLinks));
        when(links.findByMemberIdAndStatus(source.getId(), AccountLinkStatus.PENDING))
                .thenAnswer(call -> new ArrayList<>(pendingLinks));
        when(proposals.findAll(any(Specification.class)))
                .thenAnswer(call -> List.copyOf(affectedProposals));
        when(names.save(any(MemberName.class))).thenAnswer(call -> call.getArgument(0));
        when(recoveries.saveAndFlush(any(MemberMergeRecord.class))).thenAnswer(call -> {
            savedRecord = call.getArgument(0);
            savedRecord.setId(700L);
            return savedRecord;
        });
    }

    @AfterAll
    static void closeValidationFactory() {
        VALIDATORS.close();
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void repeatingTheCurrentArchiveStateDoesNotMutateOrAudit(boolean archived) {
        source.setArchived(archived);
        source.setArchivedAt(archived ? ORIGINAL_TIME : null);
        JsonNode before = protectedProfiles();

        conflict("MEMBER_STATE_UNCHANGED",
                () -> service.archive(TREE_ID, source.getId(), source.getVersion(), archived));

        assertThat(protectedProfiles()).isEqualTo(before);
        verify(auth).lockTreeForWrite(TREE_ID);
        assertNoWrites();
    }

    @ParameterizedTest
    @ValueSource(strings = {"source-archived", "target-archived", "source-merged", "target-merged"})
    void inactiveOrLegacyMergedIdentitiesCannotEnterMergePlanning(String state) {
        FamilyMember unavailable = state.startsWith("source") ? source : target;
        if (state.endsWith("archived")) {
            unavailable.setArchived(true);
            unavailable.setArchivedAt(ORIGINAL_TIME);
        } else {
            // A legacy tombstone marker must remain authoritative even if its archive flag is absent.
            unavailable.setMergedInto(person(80L, "Existing survivor"));
        }
        JsonNode before = protectedProfiles();

        conflict("MEMBER_INACTIVE", () -> service.merge(TREE_ID, request(Set.of())));

        assertThat(protectedProfiles()).isEqualTo(before);
        verifyNoInteractions(edges, orders, names, heritage, branches);
        assertNoWrites();
    }

    @ParameterizedTest
    @CsvSource({"birthDate,true", "birthDate,false", "deathDate,true", "deathDate,false"})
    void choosingADateMovesOrClearsItsStructuredAndLegacyFormsTogether(String field, boolean known)
            throws Exception {
        dates(source, LocalDate.of(1900, 1, 2), LocalDate.of(1970, 3, 4));
        dates(target, LocalDate.of(1910, 5, 6), LocalDate.of(1980, 7, 8));
        if (!known) {
            if (field.equals("birthDate")) {
                source.setBirthDate(null);
                source.setDateOfBirth(null);
            } else {
                source.setDeathDate(null);
                source.setDateOfDeath(null);
            }
        }
        LocalDate chosen = field.equals("birthDate") ? source.getDateOfBirth() : source.getDateOfDeath();
        LocalDate retained = field.equals("birthDate") ? target.getDateOfDeath() : target.getDateOfBirth();
        JsonNode before = protectedProfiles();

        var preview = preview(Set.of(field));

        assertThat(preview.conflicts()).isEmpty();
        if (field.equals("birthDate")) {
            assertThat(preview.projectedTarget().getDateOfBirth()).isEqualTo(chosen);
        } else {
            assertThat(preview.projectedTarget().getDateOfDeath()).isEqualTo(chosen);
        }
        assertThat(protectedProfiles()).isEqualTo(before);
        assertNoWrites();

        service.merge(TREE_ID, request(preview, Set.of(field)));

        GenealogyDate structured = field.equals("birthDate") ? target.getBirthDate() : target.getDeathDate();
        assertThat(structured == null ? null : structured.exactSolarDate()).isEqualTo(chosen);
        assertThat(field.equals("birthDate") ? target.getDateOfBirth() : target.getDateOfDeath())
                .isEqualTo(chosen);
        assertThat(field.equals("birthDate") ? target.getDateOfDeath() : target.getDateOfBirth())
                .isEqualTo(retained);
        JsonNode recovered = json.readTree(savedRecord.getBeforeJson());
        JsonNode expectedBefore = json.readTree(before.toString());
        assertThat(recovered.path("source")).isEqualTo(expectedBefore.path("source"));
        assertThat(recovered.path("target")).isEqualTo(expectedBefore.path("target"));
        assertMergedWithAudit();
    }

    @ParameterizedTest
    @ValueSource(strings = {"birthDate", "deathDate"})
    void individuallyValidProfilesCannotBeCombinedIntoImpossibleDates(String field) {
        if (field.equals("birthDate")) {
            dates(source, LocalDate.of(2000, 1, 1), LocalDate.of(2020, 1, 1));
            dates(target, LocalDate.of(1900, 1, 1), LocalDate.of(1950, 1, 1));
        } else {
            dates(source, LocalDate.of(1900, 1, 1), LocalDate.of(1950, 1, 1));
            dates(target, LocalDate.of(2000, 1, 1), LocalDate.of(2020, 1, 1));
        }
        JsonNode before = protectedProfiles();
        var preview = preview(Set.of(field));

        assertThat(preview.conflicts()).containsExactly("PROFILE_INVALID");
        conflict("PROFILE_INVALID", () -> service.merge(TREE_ID, request(preview, Set.of(field))));

        assertThat(protectedProfiles()).isEqualTo(before);
        assertNoWrites();
    }

    @Test
    void aTargetBranchRootIsProtectedEvenWhenTheSourceIsNotARoot() {
        when(branches.existsByRootMemberId(target.getId())).thenReturn(true);
        JsonNode before = protectedProfiles();
        var preview = preview(Set.of());

        assertThat(preview.conflicts()).containsExactly("BRANCH_ROOT_IN_USE");
        conflict("BRANCH_ROOT_IN_USE", () -> service.merge(TREE_ID, request(preview, Set.of())));

        assertThat(protectedProfiles()).isEqualTo(before);
        assertNoWrites();
    }

    @ParameterizedTest
    @ValueSource(strings = {"relationships", "orders"})
    void anOverLimitInventoryCannotAuthorizeAPartialMerge(String inventory) {
        if (inventory.equals("relationships")) {
            when(edges.findAll(any(Specification.class), any(Pageable.class)))
                    .thenReturn(new PageImpl<>(List.of(), PageRequest.of(0, 20_000), 20_001));
        } else {
            when(orders.findAll(any(Specification.class), any(Pageable.class)))
                    .thenReturn(new PageImpl<>(List.of(), PageRequest.of(0, 10_000), 10_001));
        }
        JsonNode before = protectedProfiles();

        conflict("MERGE_LIMIT_REACHED", () -> service.merge(TREE_ID, request(Set.of())));

        assertThat(protectedProfiles()).isEqualTo(before);
        assertNoWrites();
    }

    @ParameterizedTest
    @CsvSource({"outgoing,missing-tree", "outgoing,foreign-clan", "incoming,missing-tree", "incoming,foreign-clan"})
    void unscopedOrForeignLegacyRelationshipsRequireReviewWithoutRewiring(String direction, String defect) {
        var other = person(60L, "Legacy endpoint");
        var legacy = relationship(400L, direction.equals("outgoing") ? source : other,
                direction.equals("outgoing") ? other : source, RelationshipType.GUARDIAN);
        FamilyTree legacyTree = defect.equals("missing-tree") ? null : FamilyTree.builder()
                .id(101L).clan(Clan.builder().id(201L).build()).build();
        legacy.setFamilyTree(legacyTree);
        if (direction.equals("outgoing")) {
            source.getOutgoingRelationships().add(legacy);
        } else {
            source.getIncomingRelationships().add(legacy);
        }
        JsonNode before = protectedProfiles();
        FamilyMember originalFrom = legacy.getFromMember();
        FamilyMember originalTo = legacy.getToMember();
        var preview = preview(Set.of());

        assertThat(preview.conflicts()).containsExactly("MERGE_LEGACY_RELATIONSHIP_REQUIRES_REVIEW");
        conflict("MERGE_LEGACY_RELATIONSHIP_REQUIRES_REVIEW",
                () -> service.merge(TREE_ID, request(preview, Set.of())));

        assertThat(legacy.getFromMember()).isSameAs(originalFrom);
        assertThat(legacy.getToMember()).isSameAs(originalTo);
        assertThat(legacy.getFamilyTree()).isSameAs(legacyTree);
        assertThat(legacy.getVersion()).isEqualTo(4L);
        assertThat(protectedProfiles()).isEqualTo(before);
        assertNoWrites();
    }

    @Test
    void anEventFromAnotherClanCannotBeRetargetedByTheMerge() {
        var event = Event.builder().id(450L).version(5L).name("Private foreign event")
                .clan(Clan.builder().id(201L).build()).relatedMember(source).build();
        source.getRelatedEvents().add(event);
        JsonNode before = protectedProfiles();
        var preview = preview(Set.of());

        assertThat(preview.referenceCounts()).containsEntry("events", 1L);
        assertThat(preview.conflicts()).containsExactly("MERGE_FOREIGN_EVENT_REFERENCE");
        conflict("MERGE_FOREIGN_EVENT_REFERENCE",
                () -> service.merge(TREE_ID, request(preview, Set.of())));

        assertThat(event.getRelatedMember()).isSameAs(source);
        assertThat(event.getClan().getId()).isEqualTo(201L);
        assertThat(event.getName()).isEqualTo("Private foreign event");
        assertThat(event.getVersion()).isEqualTo(5L);
        assertThat(protectedProfiles()).isEqualTo(before);
        assertNoWrites();
    }

    @ParameterizedTest
    @ValueSource(strings = {"self", "cycle"})
    void collapsingIdentitiesCannotCreateSelfOrderingOrAnOrderCycle(String conflictType) {
        var parent = person(60L, "Parent");
        var other = person(70L, "Other child");
        if (conflictType.equals("self")) {
            orderRows.add(order(500L, parent, source, target, GenealogyVisibility.MEMBERS_ONLY));
        } else {
            orderRows.add(order(500L, parent, source, other, GenealogyVisibility.MEMBERS_ONLY));
            orderRows.add(order(501L, parent, other, target, GenealogyVisibility.MEMBERS_ONLY));
        }
        addAcceptedParentsForOriginalOrders();
        JsonNode before = protectedProfiles();
        JsonNode originalRelationships = json.valueToTree(
                relationshipRows.stream().map(edgeMapper::toResponse).toList());
        var originalOlder = orderRows.stream().map(SiblingOrderAssertion::getOlderMember).toList();
        var originalYounger = orderRows.stream().map(SiblingOrderAssertion::getYoungerMember).toList();
        var preview = preview(Set.of());

        assertThat(preview.conflicts()).containsExactly("MERGE_ORDER_CONFLICT");
        conflict("MERGE_ORDER_CONFLICT", () -> service.merge(TREE_ID, request(preview, Set.of())));

        assertThat(orderRows.stream().map(SiblingOrderAssertion::getOlderMember).toList())
                .containsExactlyElementsOf(originalOlder);
        assertThat(orderRows.stream().map(SiblingOrderAssertion::getYoungerMember).toList())
                .containsExactlyElementsOf(originalYounger);
        assertThat(orderRows).allSatisfy(row -> assertThat(row.getVersion()).isEqualTo(3L));
        JsonNode currentRelationships = json.valueToTree(
                relationshipRows.stream().map(edgeMapper::toResponse).toList());
        assertThat(currentRelationships).isEqualTo(originalRelationships);
        assertThat(protectedProfiles()).isEqualTo(before);
        assertNoWrites();
    }

    @ParameterizedTest
    @ValueSource(strings = {"parent", "older", "younger"})
    void duplicateOrdersKeepOneRowAndTheStrictestVisibilityForEveryReboundRole(String role)
            throws Exception {
        var parent = person(60L, "Parent");
        var older = person(70L, "Older");
        var younger = person(80L, "Younger");
        var sourceOrder = order(500L, role.equals("parent") ? source : parent,
                role.equals("older") ? source : older, role.equals("younger") ? source : younger,
                GenealogyVisibility.MEMBERS_ONLY);
        var targetOrder = order(501L, role.equals("parent") ? target : parent,
                role.equals("older") ? target : older, role.equals("younger") ? target : younger,
                GenealogyVisibility.RESTRICTED);
        orderRows.addAll(List.of(sourceOrder, targetOrder));
        addAcceptedParentsForOriginalOrders();
        var preview = preview(Set.of());

        assertThat(preview.conflicts()).isEmpty();
        assertThat(preview.referenceCounts()).containsEntry("siblingOrders", 1L);
        service.merge(TREE_ID, request(preview, Set.of()));

        assertThat(sourceOrder.getParent()).isSameAs(role.equals("parent") ? target : parent);
        assertThat(sourceOrder.getOlderMember()).isSameAs(role.equals("older") ? target : older);
        assertThat(sourceOrder.getYoungerMember()).isSameAs(role.equals("younger") ? target : younger);
        assertThat(sourceOrder.getVisibility()).isEqualTo(GenealogyVisibility.RESTRICTED);
        assertThat(sourceOrder.getSourceNote()).isEqualTo("Order source 500");
        verify(orders).deleteAll(List.of(targetOrder));
        verify(orders).flush();
        JsonNode savedOrders = json.readTree(savedRecord.getBeforeJson()).path("orders");
        assertThat(savedOrders.findValuesAsText("id")).containsExactly("500", "501");
        assertThat(savedOrders.findValuesAsText("sourceNote"))
                .containsExactly("Order source 500", "Order source 501");
        assertMergedWithAudit();
    }

    @Test
    void independentParentGroupsAndConvergingOrderPathsRemainValidAfterRebinding() {
        var parentA = person(60L, "Parent A");
        var parentB = person(61L, "Parent B");
        var first = person(70L, "First");
        var second = person(71L, "Second");
        var third = person(72L, "Third");
        var fourth = person(73L, "Fourth");
        orderRows.add(order(500L, parentA, source, second, GenealogyVisibility.MEMBERS_ONLY));
        orderRows.add(order(501L, parentA, source, third, GenealogyVisibility.MEMBERS_ONLY));
        orderRows.add(order(502L, parentA, second, fourth, GenealogyVisibility.MEMBERS_ONLY));
        orderRows.add(order(503L, parentA, third, fourth, GenealogyVisibility.MEMBERS_ONLY));
        orderRows.add(order(504L, parentB, fourth, first, GenealogyVisibility.MEMBERS_ONLY));
        orderRows.add(order(505L, parentB, first, source, GenealogyVisibility.MEMBERS_ONLY));
        addAcceptedParentsForOriginalOrders();
        var preview = preview(Set.of());

        assertThat(preview.conflicts()).isEmpty();
        assertThat(preview.referenceCounts()).containsEntry("siblingOrders", 3L);
        service.merge(TREE_ID, request(preview, Set.of()));

        assertThat(orderRows.get(0).getOlderMember()).isSameAs(target);
        assertThat(orderRows.get(1).getOlderMember()).isSameAs(target);
        assertThat(orderRows.get(5).getYoungerMember()).isSameAs(target);
        assertThat(orderRows.get(4).getParent()).isSameAs(parentB);
        assertThat(orderRows.get(4).getOlderMember()).isSameAs(fourth);
        assertThat(orderRows.get(4).getYoungerMember()).isSameAs(first);
        verify(orders).deleteAll(List.of());
        assertMergedWithAudit();
    }

    @ParameterizedTest
    @EnumSource(value = RelationshipType.class, names = {"SPOUSE", "PARTNER", "SIBLING_ASSERTION"})
    void replacementReordersSymmetricRelationshipEndpointsWithoutLosingProvenance(RelationshipType type) {
        var other = person(20L, "Existing counterpart");
        var original = relationship(400L, source, other, type);
        original.setVisibility(GenealogyVisibility.RESTRICTED);
        relationshipRows.add(original);
        source.getOutgoingRelationships().add(original);
        var preview = preview(Set.of());

        assertThat(preview.conflicts()).isEmpty();
        assertThat(preview.referenceCounts()).containsEntry("relationships", 1L);
        assertThat(original.getFromMember()).isSameAs(source);
        assertThat(original.getToMember()).isSameAs(other);
        service.merge(TREE_ID, request(preview, Set.of()));

        assertThat(original.getFromMember()).isSameAs(other);
        assertThat(original.getToMember()).isSameAs(target);
        assertThat(original.getStatus()).isEqualTo(RelationshipStatus.ACCEPTED);
        assertThat(original.getSourceNote()).isEqualTo("Relationship source 400");
        assertThat(original.getVisibility()).isEqualTo(GenealogyVisibility.RESTRICTED);
        assertThat(original.getCanonicalKey()).isEqualTo(type + ":20:30"
                + (type == RelationshipType.SIBLING_ASSERTION ? "" : ":episode-one"));
        assertMergedWithAudit();
    }

    @ParameterizedTest
    @EnumSource(value = RelationshipStatus.class, names = {"PROPOSED", "DISPUTED", "REJECTED"})
    void unconfirmedSourceAssertionsKeepTheirStatusWhenReboundBesideAcceptedFacts(RelationshipStatus status) {
        var parent = person(20L, "Existing parent");
        var unconfirmed = relationship(400L, parent, source, RelationshipType.PARENT_CHILD);
        unconfirmed.setStatus(status);
        unconfirmed.setCanonicalKey(null);
        unconfirmed.setVisibility(GenealogyVisibility.RESTRICTED);
        var accepted = relationship(401L, parent, target, RelationshipType.PARENT_CHILD);
        relationshipRows.addAll(List.of(unconfirmed, accepted));
        source.getIncomingRelationships().add(unconfirmed);
        var preview = preview(Set.of());

        assertThat(preview.conflicts()).isEmpty();
        assertThat(preview.referenceCounts()).containsEntry("relationships", 1L);
        service.merge(TREE_ID, request(preview, Set.of()));

        assertThat(unconfirmed.getFromMember()).isSameAs(parent);
        assertThat(unconfirmed.getToMember()).isSameAs(target);
        assertThat(unconfirmed.getStatus()).isEqualTo(status);
        assertThat(unconfirmed.getCanonicalKey()).isNull();
        assertThat(unconfirmed.getSourceNote()).isEqualTo("Relationship source 400");
        assertThat(unconfirmed.getVisibility()).isEqualTo(GenealogyVisibility.RESTRICTED);
        assertThat(accepted.getStatus()).isEqualTo(RelationshipStatus.ACCEPTED);
        assertThat(accepted.getCanonicalKey()).isEqualTo("PARENT_CHILD:20:30:BIOLOGICAL");
        assertThat(accepted.getSourceNote()).isEqualTo("Relationship source 401");
        assertMergedWithAudit();
    }

    @Test
    void unrelatedRelationshipsInTheClanDoNotChangeTheirTreeOrProvenance() {
        var otherTree = FamilyTree.builder().id(101L).clan(clan).version(17L).build();
        otherTree.setUpdatedAt(ORIGINAL_TIME);
        var first = person(60L, "Unrelated first");
        var second = person(70L, "Unrelated second");
        first.setFamilyTree(otherTree);
        second.setFamilyTree(otherTree);
        var unrelated = relationship(400L, first, second, RelationshipType.SPOUSE);
        unrelated.setFamilyTree(otherTree);
        var targetChild = person(80L, "Target child");
        var retained = relationship(401L, target, targetChild, RelationshipType.PARENT_CHILD);
        relationshipRows.addAll(List.of(unrelated, retained));
        String unrelatedKey = unrelated.getCanonicalKey();

        service.merge(TREE_ID, request(Set.of()));

        assertThat(unrelated.getFromMember()).isSameAs(first);
        assertThat(unrelated.getToMember()).isSameAs(second);
        assertThat(unrelated.getFamilyTree()).isSameAs(otherTree);
        assertThat(unrelated.getCanonicalKey()).isEqualTo(unrelatedKey);
        assertThat(unrelated.getSourceNote()).isEqualTo("Relationship source 400");
        assertThat(unrelated.getVersion()).isEqualTo(4L);
        assertThat(otherTree.getVersion()).isEqualTo(17L);
        assertThat(otherTree.getUpdatedAt()).isEqualTo(ORIGINAL_TIME);
        assertThat(retained.getFromMember()).isSameAs(target);
        assertThat(retained.getToMember()).isSameAs(targetChild);
        assertMergedWithAudit();
    }

    @ParameterizedTest
    @ValueSource(strings = {"no-source-note", "same-note", "no-target-note", "different-notes"})
    void duplicateAliasesKeepTheTargetIdentityAndAllDistinctSourceNotes(String notes) {
        source.setFullName("Same person");
        target.setFullName("Same person");
        String sourceNote = notes.equals("no-source-note") ? null : "Source provenance";
        String targetNote = notes.equals("no-target-note") ? null
                : notes.equals("same-note") ? "Source provenance" : "Target provenance";
        var sourceAlias = alias(500L, source, "Shared alias", "ALIAS", sourceNote,
                GenealogyVisibility.RESTRICTED);
        var targetAlias = alias(501L, target, "Shared alias", "ALIAS", targetNote,
                GenealogyVisibility.MEMBERS_ONLY);
        source.getNames().add(sourceAlias);
        target.getNames().add(targetAlias);

        service.merge(TREE_ID, request(Set.of()));

        String expectedNote = switch (notes) {
            case "no-source-note" -> "Target provenance";
            case "same-note", "no-target-note" -> "Source provenance";
            default -> "Target provenance\nSource provenance";
        };
        assertThat(targetAlias.getId()).isEqualTo(501L);
        assertThat(targetAlias.getMember()).isSameAs(target);
        assertThat(targetAlias.getSourceNote()).isEqualTo(expectedNote);
        assertThat(targetAlias.getVisibility()).isEqualTo(GenealogyVisibility.RESTRICTED);
        assertThat(targetAlias.getNormalizedValue()).isEqualTo("shared alias");
        verify(names).delete(sourceAlias);
        verify(names, never()).delete(targetAlias);
        verify(names, never()).save(any(MemberName.class));
        assertMergedWithAudit();
    }

    @Test
    void anExistingFormerNameIsRetainedWithoutCreatingAnotherAliasForTheSameName() {
        var former = alias(500L, target, source.getFullName(), "FORMER", "Earlier name provenance",
                GenealogyVisibility.RESTRICTED);
        target.getNames().add(former);

        service.merge(TREE_ID, request(Set.of()));

        assertThat(target.getNames()).containsExactly(former);
        assertThat(former.getMember()).isSameAs(target);
        assertThat(former.getSourceNote()).isEqualTo("Earlier name provenance");
        assertThat(former.getVisibility()).isEqualTo(GenealogyVisibility.RESTRICTED);
        verify(names, never()).save(any(MemberName.class));
        verify(names, never()).delete(any(MemberName.class));
        assertMergedWithAudit();
    }

    @ParameterizedTest
    @ValueSource(strings = {"source", "target"})
    void unknownNamePlaceholdersDoNotBecomeSearchableFormerAliases(String unknown) {
        FamilyMember unidentified = unknown.equals("source") ? source : target;
        unidentified.setUnknownName(true);
        unidentified.setFullName("Unidentified person");
        Set<String> preferred = unknown.equals("target") ? Set.of("fullName", "unknownName") : Set.of();

        service.merge(TREE_ID, request(preferred));

        assertThat(target.getFullName()).isEqualTo(unknown.equals("target") ? "Source" : "Target");
        assertThat(target.isUnknownName()).isFalse();
        verify(names, never()).save(any(MemberName.class));
        assertMergedWithAudit();
    }

    @Test
    void sharedMediaMovesOnceWhileTargetOnlyMediaAndTheRecoveryInventoryAreRetained() throws Exception {
        var shared = media(500L);
        var sourceOnly = media(501L);
        var targetOnly = media(502L);
        source.getMediaAssets().addAll(List.of(shared, sourceOnly));
        target.getMediaAssets().addAll(List.of(shared, targetOnly));
        var preview = preview(Set.of());

        assertThat(preview.referenceCounts()).containsEntry("media", 2L);
        service.merge(TREE_ID, request(preview, Set.of()));

        assertThat(source.getMediaAssets()).isEmpty();
        assertThat(target.getMediaAssets()).containsExactly(shared, targetOnly, sourceOnly);
        assertThat(shared.getFileUrl()).isEqualTo("https://fixture.invalid/media/500");
        assertThat(sourceOnly.getFileUrl()).isEqualTo("https://fixture.invalid/media/501");
        assertThat(targetOnly.getFileUrl()).isEqualTo("https://fixture.invalid/media/502");
        JsonNode before = json.readTree(savedRecord.getBeforeJson());
        assertThat(before.path("mediaIds").toString()).isEqualTo("[500,501]");
        assertThat(before.path("targetMediaIds").toString()).isEqualTo("[500,502]");
        assertMergedWithAudit();
    }

    @Test
    void pendingSourceConsentAndBothPendingProposalRolesAreCancelledWithoutAConsentTransfer() throws Exception {
        var user = User.builder().id(901L).build();
        var pending = MemberAccountLink.builder().id(500L).familyTree(tree).member(source)
                .targetUser(user).proposedBy(owner).status(AccountLinkStatus.PENDING).build();
        var targetConsent = MemberAccountLink.builder().id(501L).familyTree(tree).member(target)
                .targetUser(user).confirmedUser(user).confirmedMember(target)
                .proposedBy(owner).status(AccountLinkStatus.CONFIRMED).build();
        when(links.findByMemberIdAndStatus(target.getId(), AccountLinkStatus.CONFIRMED))
                .thenReturn(new ArrayList<>(List.of(targetConsent)));
        pendingLinks.add(pending);
        var subjectProposal = proposal(600L, source, target, ChangeProposalStatus.PENDING);
        var otherProposal = proposal(601L, target, source, ChangeProposalStatus.PENDING);
        affectedProposals.addAll(List.of(subjectProposal, otherProposal));
        var preview = preview(Set.of());

        assertThat(preview.consentRevocationRequired()).isFalse();
        service.merge(TREE_ID, request(preview, Set.of()));

        assertThat(pending.getStatus()).isEqualTo(AccountLinkStatus.REVOKED);
        assertThat(pending.getRevokedBy()).isSameAs(owner);
        assertThat(pending.getRevokedAt()).isNotNull();
        assertThat(pending.getConfirmedMember()).isNull();
        assertThat(pending.getConfirmedUser()).isNull();
        assertThat(pending.getMember()).isSameAs(source);
        assertThat(targetConsent.getStatus()).isEqualTo(AccountLinkStatus.CONFIRMED);
        assertThat(targetConsent.getConfirmedMember()).isSameAs(target);
        assertThat(targetConsent.getConfirmedUser()).isSameAs(user);
        assertThat(subjectProposal.getStatus()).isEqualTo(ChangeProposalStatus.CANCELLED);
        assertThat(otherProposal.getStatus()).isEqualTo(ChangeProposalStatus.CANCELLED);
        assertThat(subjectProposal.getVersion()).isEqualTo(2L);
        assertThat(otherProposal.getVersion()).isEqualTo(2L);
        assertThat(subjectProposal.getPayloadJson()).isEqualTo("{\"hometown\":\"Proposed value\"}");
        assertThat(otherProposal.getPayloadJson()).isEqualTo("{\"hometown\":\"Proposed value\"}");
        JsonNode before = json.readTree(savedRecord.getBeforeJson());
        assertThat(before.path("accountLinkIds").toString()).isEqualTo("[500]");
        assertThat(before.path("proposalIds").toString()).isEqualTo("[600,601]");
        verify(links).findByMemberIdAndStatus(source.getId(), AccountLinkStatus.PENDING);
        verify(links, never()).findByMemberIdAndStatus(eq(target.getId()), any(AccountLinkStatus.class));
        verify(links, never()).save(any(MemberAccountLink.class));
        assertProposalSelectionRequiresPendingSourceInThisTree();
        assertMergedWithAudit();
    }

    @ParameterizedTest
    @ValueSource(strings = {"source", "tree"})
    void aSourceOrTreeVersionChangeAfterPreviewRejectsTheObsoleteCommand(String changed) {
        var preview = preview(Set.of());
        if (changed.equals("source")) {
            source.setVersion(source.getVersion() + 1);
        } else {
            tree.setVersion(tree.getVersion() + 1);
        }
        JsonNode before = protectedProfiles();

        conflict("VERSION_CONFLICT", () -> service.merge(TREE_ID, request(preview, Set.of())));

        assertThat(protectedProfiles()).isEqualTo(before);
        assertNoWrites();
    }

    @Test
    void losingWriteAuthorityAfterPreviewPreventsAllMergeReadsAndWrites() {
        var preview = preview(Set.of());
        JsonNode before = protectedProfiles();
        clearInvocations(members, edges, orders, names, evidence, links, proposals, recoveries, profiles, audit);
        doThrow(new AccessDeniedException("Only the current clan owner may write"))
                .when(auth).lockTreeForWrite(TREE_ID);

        assertThatThrownBy(() -> service.merge(TREE_ID, request(preview, Set.of())))
                .isInstanceOf(AccessDeniedException.class)
                .hasMessage("Only the current clan owner may write");

        assertThat(protectedProfiles()).isEqualTo(before);
        verifyNoInteractions(members, edges, orders, names, evidence, links, proposals, recoveries, profiles, audit);
    }

    @Test
    void restoringAnArchivedParentRechecksDatesBeforeChangingItsArchiveState() {
        source.setArchived(true);
        source.setArchivedAt(ORIGINAL_TIME);
        source.setDateOfBirth(LocalDate.of(2000, 1, 1));
        var child = person(70L, "Earlier child");
        child.setDateOfBirth(LocalDate.of(1990, 1, 1));
        var original = relationship(400L, source, child, RelationshipType.PARENT_CHILD);
        relationshipRows.add(original);
        JsonNode before = protectedProfiles();

        conflict("PARENT_DATE_CONFLICT",
                () -> service.archive(TREE_ID, source.getId(), source.getVersion(), false));

        assertThat(protectedProfiles()).isEqualTo(before);
        assertThat(original.getFromMember()).isSameAs(source);
        assertThat(original.getToMember()).isSameAs(child);
        assertThat(original.getVersion()).isEqualTo(4L);
        assertNoWrites();
    }

    @ParameterizedTest
    @ValueSource(strings = {"absent", "other-tree"})
    void recoveryLookupCannotRevealAMissingOrDifferentlyScopedSnapshot(String state) {
        var otherTree = FamilyTree.builder().id(101L).clan(clan).build();
        var otherSource = person(80L, "Foreign source");
        var otherTarget = person(81L, "Foreign target");
        otherSource.setFamilyTree(otherTree);
        otherTarget.setFamilyTree(otherTree);
        var record = MemberMergeRecord.builder().id(700L).familyTree(otherTree)
                .sourceMember(otherSource).targetMember(otherTarget).actor(owner)
                .beforeJson("{\"privateValue\":\"different tree snapshot\"}").afterJson("{}").build();
        when(recoveries.findByIdAndFamilyTreeId(700L, TREE_ID)).thenReturn(Optional.empty());
        if (state.equals("other-tree")) {
            when(recoveries.findByIdAndFamilyTreeId(700L, otherTree.getId())).thenReturn(Optional.of(record));
        }
        JsonNode before = protectedProfiles();

        assertThatThrownBy(() -> service.recovery(TREE_ID, 700L))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessageContaining("MergeRecord")
                .hasMessageNotContaining("different tree snapshot");

        verify(auth).requireWrite(clan);
        verify(recoveries).findByIdAndFamilyTreeId(700L, TREE_ID);
        verify(recoveries, never()).findByIdAndFamilyTreeId(700L, otherTree.getId());
        assertThat(record.getBeforeJson()).isEqualTo("{\"privateValue\":\"different tree snapshot\"}");
        assertThat(protectedProfiles()).isEqualTo(before);
        assertNoWrites();
    }

    @Test
    void malformedRecoveryFailsClosedWithoutDisclosingOrOverwritingTheSnapshot() {
        String retained = "{\"privateValue\":\"synthetic private marker\",";
        var record = MemberMergeRecord.builder().id(700L).familyTree(tree)
                .sourceMember(source).targetMember(target).actor(owner)
                .beforeJson(retained).afterJson("{\"sourceVersion\":8}").build();
        when(recoveries.findByIdAndFamilyTreeId(700L, TREE_ID)).thenReturn(Optional.of(record));
        JsonNode before = protectedProfiles();

        assertThatThrownBy(() -> service.recovery(TREE_ID, 700L))
                .isInstanceOfSatisfying(GenealogyException.class, error -> {
                    assertThat(error.getErrorCode()).isEqualTo("RECOVERY_UNAVAILABLE");
                    assertThat(error.getHttpStatus()).isEqualTo(HttpStatus.CONFLICT);
                    assertThat(error.getMessage()).isEqualTo("Recovery snapshot is unavailable");
                    assertThat(error.getMessage()).doesNotContain("synthetic private marker");
                });

        verify(auth).requireWrite(clan);
        assertThat(record.getBeforeJson()).isEqualTo(retained);
        assertThat(record.getAfterJson()).isEqualTo("{\"sourceVersion\":8}");
        assertThat(protectedProfiles()).isEqualTo(before);
        assertNoWrites();
    }

    private FamilyMember person(long id, String name) {
        var member = FamilyMember.builder().id(id).familyTree(tree).fullName(name)
                .gender(Gender.UNKNOWN).lifeStatus(LifeStatus.UNKNOWN)
                .visibility(GenealogyVisibility.MEMBERS_ONLY).biography("Retained biography " + id)
                .hometown("Retained hometown " + id).build();
        member.setUpdatedAt(ORIGINAL_TIME);
        return member;
    }

    private void dates(FamilyMember member, LocalDate birth, LocalDate death) {
        member.setBirthDate(GenealogyDate.exact(birth));
        member.setDateOfBirth(birth);
        member.setDeathDate(GenealogyDate.exact(death));
        member.setDateOfDeath(death);
        member.setLifeStatus(LifeStatus.DECEASED);
    }

    private FamilyRelationship relationship(long id, FamilyMember from, FamilyMember to, RelationshipType type) {
        var relationship = FamilyRelationship.builder().id(id).version(4L).familyTree(from.getFamilyTree())
                .fromMember(from).toMember(to).relationshipType(type).status(RelationshipStatus.ACCEPTED)
                .sourceNote("Relationship source " + id).visibility(GenealogyVisibility.MEMBERS_ONLY).build();
        if (type == RelationshipType.PARENT_CHILD) {
            relationship.setParentageKind(ParentageKind.BIOLOGICAL);
            relationship.setParentRole(ParentRole.FATHER);
        }
        if (RelationshipType.isPartnership(type)) {
            relationship.setPartnershipState(PartnershipState.ACTIVE);
            relationship.setEpisode("episode-one");
        }
        relationship.setCanonicalKey(invariants.canonicalKey(relationship));
        return relationship;
    }

    private SiblingOrderAssertion order(long id, FamilyMember parent, FamilyMember older,
            FamilyMember younger, GenealogyVisibility visibility) {
        return SiblingOrderAssertion.builder().id(id).version(3L).parent(parent).olderMember(older)
                .youngerMember(younger).sourceNote("Order source " + id).visibility(visibility).build();
    }

    private void addAcceptedParentsForOriginalOrders() {
        Set<String> pairs = new HashSet<>();
        for (var row : orderRows) {
            for (var child : List.of(row.getOlderMember(), row.getYoungerMember())) {
                String pair = row.getParent().getId() + ":" + child.getId();
                if (pairs.add(pair)) {
                    var edge = relationship(9_000L + relationshipRows.size(), row.getParent(), child,
                            RelationshipType.PARENT_CHILD);
                    // Both families can have an adoptive parent without competing biological FATHER roles.
                    edge.setParentageKind(ParentageKind.ADOPTIVE);
                    edge.setParentRole(ParentRole.UNSPECIFIED);
                    edge.setEpisode("order-family");
                    edge.setCanonicalKey(invariants.canonicalKey(edge));
                    relationshipRows.add(edge);
                    row.getParent().getOutgoingRelationships().add(edge);
                    child.getIncomingRelationships().add(edge);
                }
            }
        }
        invariants.validateAll(relationshipRows);
    }

    private MemberName alias(long id, FamilyMember member, String value, String type, String note,
            GenealogyVisibility visibility) {
        return MemberName.builder().id(id).member(member).value(value).nameType(type)
                .normalizedValue(VietnameseNameNormalizer.search(value))
                .sourceNote(note).visibility(visibility).build();
    }

    private MediaAsset media(long id) {
        return MediaAsset.builder().id(id).fileUrl("https://fixture.invalid/media/" + id).build();
    }

    private ChangeProposal proposal(long id, FamilyMember subject, FamilyMember other, ChangeProposalStatus status) {
        return ChangeProposal.builder().id(id).version(2L).familyTree(tree).proposer(owner)
                .subjectMember(subject).otherMember(other).action(ProposalAction.PATCH_MEMBER)
                .targetId(subject.getId()).title("Retained proposal " + id)
                .payloadJson("{\"hometown\":\"Proposed value\"}").status(status).build();
    }

    @SuppressWarnings("unchecked")
    private void assertProposalSelectionRequiresPendingSourceInThisTree() {
        ArgumentCaptor<Specification<ChangeProposal>> selection = ArgumentCaptor.forClass(Specification.class);
        verify(proposals).findAll(selection.capture());
        Root<ChangeProposal> root = mock(Root.class);
        CriteriaQuery<ChangeProposal> query = mock(CriteriaQuery.class);
        CriteriaBuilder criteria = mock(CriteriaBuilder.class);
        Path<Object> treePath = mock(Path.class);
        Path<Object> treeId = mock(Path.class);
        Path<Object> status = mock(Path.class);
        Path<Object> subjectPath = mock(Path.class);
        Path<Object> subjectId = mock(Path.class);
        Path<Object> otherPath = mock(Path.class);
        Path<Object> otherId = mock(Path.class);
        when(root.get("familyTree")).thenReturn(treePath);
        when(treePath.get("id")).thenReturn(treeId);
        when(root.get("status")).thenReturn(status);
        when(root.get("subjectMember")).thenReturn(subjectPath);
        when(subjectPath.get("id")).thenReturn(subjectId);
        when(root.get("otherMember")).thenReturn(otherPath);
        when(otherPath.get("id")).thenReturn(otherId);
        Predicate sameTree = mock(Predicate.class);
        Predicate pending = mock(Predicate.class);
        Predicate sourceIsSubject = mock(Predicate.class);
        Predicate sourceIsOther = mock(Predicate.class);
        Predicate eitherSourceRole = mock(Predicate.class);
        Predicate eligible = mock(Predicate.class);
        when(criteria.equal(treeId, TREE_ID)).thenReturn(sameTree);
        when(criteria.equal(status, ChangeProposalStatus.PENDING)).thenReturn(pending);
        when(criteria.equal(subjectId, source.getId())).thenReturn(sourceIsSubject);
        when(criteria.equal(otherId, source.getId())).thenReturn(sourceIsOther);
        when(criteria.or(sourceIsSubject, sourceIsOther)).thenReturn(eitherSourceRole);
        when(criteria.and(sameTree, pending, eitherSourceRole)).thenReturn(eligible);

        // Evaluate the actual service specification, including the guard excluding approved proposals.
        assertThat(selection.getValue().toPredicate(root, query, criteria)).isSameAs(eligible);
        verify(criteria).equal(treeId, TREE_ID);
        verify(criteria).equal(status, ChangeProposalStatus.PENDING);
        verify(criteria).equal(subjectId, source.getId());
        verify(criteria).equal(otherId, source.getId());
        verify(criteria).or(sourceIsSubject, sourceIsOther);
        verify(criteria).and(sameTree, pending, eitherSourceRole);
    }

    private MemberMergePreviewResponse preview(Set<String> preferred) {
        return service.preview(TREE_ID, source.getId(), target.getId(), preferred);
    }

    private MemberMergeRequest request(Set<String> preferred) {
        var request = new MemberMergeRequest();
        request.setSourceMemberId(source.getId());
        request.setTargetMemberId(target.getId());
        request.setExpectedTreeVersion(tree.getVersion());
        request.setExpectedSourceVersion(source.getVersion());
        request.setExpectedTargetVersion(target.getVersion());
        request.setPreferSourceFields(preferred);
        return request;
    }

    private MemberMergeRequest request(MemberMergePreviewResponse preview, Set<String> preferred) {
        var request = request(preferred);
        request.setExpectedTreeVersion(preview.treeVersion());
        request.setExpectedSourceVersion(preview.source().getVersion());
        request.setExpectedTargetVersion(preview.target().getVersion());
        return request;
    }

    private JsonNode protectedProfiles() {
        var state = json.createObjectNode();
        state.set("source", json.valueToTree(memberMapper.toResponse(source)));
        state.set("target", json.valueToTree(memberMapper.toResponse(target)));
        state.put("sourceUpdatedAt", source.getUpdatedAt().toString());
        state.put("targetUpdatedAt", target.getUpdatedAt().toString());
        state.put("sourceArchivedAt", source.getArchivedAt() == null ? null : source.getArchivedAt().toString());
        state.put("targetArchivedAt", target.getArchivedAt() == null ? null : target.getArchivedAt().toString());
        state.put("treeVersion", tree.getVersion());
        state.put("treeUpdatedAt", tree.getUpdatedAt().toString());
        return state;
    }

    private void assertNoWrites() {
        verify(members, never()).flush();
        verify(edges, never()).flush();
        verify(orders, never()).deleteAll(any());
        verify(orders, never()).flush();
        verify(names, never()).delete(any(MemberName.class));
        verify(names, never()).save(any(MemberName.class));
        verify(recoveries, never()).saveAndFlush(any(MemberMergeRecord.class));
        verifyNoInteractions(audit, evidence);
    }

    private void assertMergedWithAudit() {
        assertThat(source.isArchived()).isTrue();
        assertThat(source.getMergedInto()).isSameAs(target);
        assertThat(target.isArchived()).isFalse();
        assertThat(savedRecord.getSourceMember()).isSameAs(source);
        assertThat(savedRecord.getTargetMember()).isSameAs(target);
        assertThat(savedRecord.getActor()).isSameAs(owner);
        verify(auth).lockTreeForWrite(TREE_ID);
        verify(members).flush();
        verify(audit).record(tree, "MERGE", "MEMBER", source.getId(), 7L, source.getVersion());
    }

    private void conflict(String code, Runnable action) {
        assertThatThrownBy(action::run).isInstanceOfSatisfying(GenealogyException.class, error -> {
            assertThat(error.getErrorCode()).isEqualTo(code);
            assertThat(error.getHttpStatus()).isEqualTo(HttpStatus.CONFLICT);
        });
    }
}

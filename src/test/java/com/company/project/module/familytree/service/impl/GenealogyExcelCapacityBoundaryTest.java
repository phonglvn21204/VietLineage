package com.company.project.module.familytree.service.impl;

import com.company.project.common.exception.BadRequestException;
import com.company.project.module.clan.entity.Clan;
import com.company.project.module.clan.service.ClanAuthorization;
import com.company.project.module.familytree.entity.FamilyMember;
import com.company.project.module.familytree.entity.FamilyRelationship;
import com.company.project.module.familytree.entity.FamilyTree;
import com.company.project.module.familytree.enums.GenealogyVisibility;
import com.company.project.module.familytree.enums.PartnershipState;
import com.company.project.module.familytree.enums.RelationshipStatus;
import com.company.project.module.familytree.enums.RelationshipType;
import com.company.project.module.familytree.repository.FamilyMemberRepository;
import com.company.project.module.familytree.repository.FamilyRelationshipRepository;
import com.company.project.module.familytree.repository.GenealogyExcelImportRepository;
import com.company.project.module.familytree.repository.MemberNameRepository;
import com.company.project.module.familytree.service.FamilyMemberService;
import com.company.project.module.familytree.service.FamilyRelationshipInvariantService;
import com.company.project.module.familytree.support.FamilyTreeAuthorization;
import com.company.project.module.familytree.support.GenealogyAudit;
import com.company.project.module.familytree.support.GenealogyExcelWorkbook;
import com.company.project.module.familytree.support.GenealogyImportProfiles;
import com.company.project.module.familytree.support.VietnameseNameNormalizer;
import com.company.project.module.familytree.validator.MemberProfileValidator;
import com.company.project.module.familytree.validator.RelationshipRequestValidator;
import com.company.project.module.subscription.service.SubscriptionEntitlementService;
import com.company.project.module.user.entity.User;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.persistence.EntityManager;
import jakarta.persistence.TypedQuery;
import jakarta.validation.Validation;
import jakarta.validation.ValidatorFactory;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class GenealogyExcelCapacityBoundaryTest {
    private static final ValidatorFactory VALIDATORS = Validation.buildDefaultValidatorFactory();
    private static final String HASH = "a".repeat(64);
    private static final String KEY = "synthetic-excel-key-01";
    private final ObjectMapper json = new ObjectMapper().findAndRegisterModules();
    private final FamilyTreeAuthorization authorization = mock(FamilyTreeAuthorization.class);
    private final ClanAuthorization caller = mock(ClanAuthorization.class);
    private final GenealogyExcelWorkbook workbook = spy(new GenealogyExcelWorkbook(json));
    private final MemberNameRepository names = mock(MemberNameRepository.class);
    private final GenealogyImportProfiles profiles = new GenealogyImportProfiles(names,
            new MemberProfileValidator(VALIDATORS.getValidator()), json);
    private final FamilyMemberRepository members = mock(FamilyMemberRepository.class);
    private final FamilyRelationshipRepository relationships = mock(FamilyRelationshipRepository.class);
    private final FamilyMemberService memberService = mock(FamilyMemberService.class);
    private final FamilyRelationshipInvariantService invariants = mock(FamilyRelationshipInvariantService.class);
    private final SubscriptionEntitlementService entitlements = mock(SubscriptionEntitlementService.class);
    private final GenealogyExcelImportRepository imports = mock(GenealogyExcelImportRepository.class);
    private final GenealogyAudit audit = mock(GenealogyAudit.class);
    private final EntityManager em = mock(EntityManager.class);
    private final User owner = User.builder().id(11L).build();
    private final Clan clan = Clan.builder().id(22L).owner(owner).build();
    private final FamilyTree tree = FamilyTree.builder().id(33L).clan(clan).name("Synthetic tree").version(7L).build();
    private final GenealogyExcelServiceImpl service = new GenealogyExcelServiceImpl(authorization, caller, workbook,
            profiles, members, relationships, memberService, invariants,
            new RelationshipRequestValidator(VALIDATORS.getValidator()), entitlements, imports, audit, json, em);

    @AfterAll
    static void closeValidators() {
        VALIDATORS.close();
    }

    @Test
    void exportRefusesAnOverLimitVisibleMemberCountBeforeReadingAnyRelationships() {
        ownerRead();
        var page = PageRequest.of(0, GenealogyExcelWorkbook.MAX_MEMBERS + 1, Sort.by("id"));
        when(members.findAll(anySpecification(), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(person(1)), page, GenealogyExcelWorkbook.MAX_MEMBERS + 1));

        assertThatThrownBy(() -> service.export(tree.getId())).isInstanceOf(BadRequestException.class)
                .hasMessage("Tree exceeds workbook member limit");

        verify(members).findAll(anySpecification(), eq(page));
        verify(workbook, never()).write(anyMap(), anyList());
        verifyNoInteractions(relationships, names, memberService, invariants, entitlements, imports, audit, em);
        assertTreeUnchanged();
    }

    @Test
    void exportAtTheMemberLimitIncludesEveryVisibleProfileWithoutAccountOrAvatarFields() {
        ownerRead();
        List<FamilyMember> visible = new ArrayList<>();
        for (int i = 1; i <= GenealogyExcelWorkbook.MAX_MEMBERS; i++) {
            FamilyMember person = person(i);
            person.setUser(owner);
            person.setAvatarUrl("https://example.test/private-avatar-" + i);
            visible.add(person);
        }
        var page = PageRequest.of(0, GenealogyExcelWorkbook.MAX_MEMBERS + 1, Sort.by("id"));
        when(members.findAll(anySpecification(), any(Pageable.class))).thenReturn(new PageImpl<>(visible, page, visible.size()));
        when(relationships.findAll(anyRelationshipSpecification(), any(Pageable.class))).thenReturn(Page.empty());

        var result = service.export(tree.getId());
        var parsed = workbook.read(Base64.getDecoder().decode(result.base64()));

        assertThat(result.filename()).isEqualTo("vietlineage-tree-33.xlsx");
        assertThat(parsed.members()).hasSize(500);
        assertThat(parsed.members().get(0).key()).isEqualTo("M1");
        assertThat(parsed.members().get(499).key()).isEqualTo("M500");
        assertThat(parsed.members()).extracting(GenealogyExcelWorkbook.MemberRow::key).doesNotHaveDuplicates();
        assertThat(parsed.members()).allSatisfy(row -> {
            assertThat(row.profile().has("userId")).isFalse();
            assertThat(row.profile().has("familyTreeId")).isFalse();
            assertThat(row.profile().has("avatarUrl")).isFalse();
        });
        assertThat(parsed.relations()).isEmpty();
        assertThat(visible).allSatisfy(person -> {
            assertThat(person.getUser()).isSameAs(owner);
            assertThat(person.getAvatarUrl()).isEqualTo("https://example.test/private-avatar-" + person.getId());
        });
        verifyNoInteractions(memberService, imports, audit, em, entitlements);
        assertTreeUnchanged();
    }

    @Test
    void exportRefusesAnOverLimitRelationshipCountWithoutReturningAPartialWorkbook() {
        ownerRead();
        FamilyMember first = person(1);
        FamilyMember second = person(2);
        when(members.findAll(anySpecification(), any(Pageable.class))).thenReturn(new PageImpl<>(List.of(first, second)));
        var page = PageRequest.of(0, GenealogyExcelWorkbook.MAX_EDGES + 1, Sort.by("id"));
        when(relationships.findAll(anyRelationshipSpecification(), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(partnership(first, second, 1)), page, GenealogyExcelWorkbook.MAX_EDGES + 1));

        assertThatThrownBy(() -> service.export(tree.getId())).isInstanceOf(BadRequestException.class)
                .hasMessage("Tree exceeds workbook relationship limit");

        verify(relationships).findAll(anyRelationshipSpecification(), eq(page));
        verify(workbook, never()).write(anyMap(), anyList());
        verifyNoInteractions(memberService, invariants, imports, audit, em, entitlements);
        assertTreeUnchanged();
    }

    @Test
    void exportAtTheRelationshipLimitPreservesAllExplicitEpisodes() {
        ownerRead();
        FamilyMember first = person(1);
        FamilyMember second = person(2);
        when(members.findAll(anySpecification(), any(Pageable.class))).thenReturn(new PageImpl<>(List.of(first, second)));
        List<FamilyRelationship> edges = new ArrayList<>();
        for (int i = 1; i <= GenealogyExcelWorkbook.MAX_EDGES; i++) {
            edges.add(partnership(first, second, i));
        }
        var page = PageRequest.of(0, GenealogyExcelWorkbook.MAX_EDGES + 1, Sort.by("id"));
        when(relationships.findAll(anyRelationshipSpecification(), any(Pageable.class)))
                .thenReturn(new PageImpl<>(edges, page, edges.size()));

        var parsed = workbook.read(Base64.getDecoder().decode(service.export(tree.getId()).base64()));

        assertThat(parsed.members()).hasSize(2);
        assertThat(parsed.relations()).hasSize(2000);
        assertThat(parsed.relations().get(0).facts().path("episode").asText()).isEqualTo("EPISODE-1");
        assertThat(parsed.relations().get(1999).facts().path("episode").asText()).isEqualTo("EPISODE-2000");
        assertThat(parsed.relations()).extracting(row -> row.facts().path("episode").asText()).doesNotHaveDuplicates();
        assertThat(parsed.relations()).allSatisfy(row -> {
            assertThat(row.from()).isEqualTo("M1");
            assertThat(row.to()).isEqualTo("M2");
            assertThat(row.facts().path("relationshipType").asText()).isEqualTo("SPOUSE");
            assertThat(row.facts().path("status").asText()).isEqualTo("PROPOSED");
            assertThat(row.facts().path("sourceNote").asText()).isEqualTo("Synthetic episode source");
        });
        verifyNoInteractions(memberService, imports, audit, em, entitlements);
        assertTreeUnchanged();
    }

    @Test
    void moreThanFiveThousandPotentialMatchesRefusePreviewWithoutTryingAPartialDuplicateDecision() {
        TypedQuery<FamilyMember> candidates = duplicateCandidates(5001);
        byte[] bytes = incomingProfile();

        assertThatThrownBy(() -> service.preview(tree.getId(), bytes)).isInstanceOf(BadRequestException.class)
                .hasMessage("Too many potential duplicates to validate");

        verify(candidates).setMaxResults(5001);
        verifyNoInteractions(memberService, relationships, invariants, audit);
        verify(imports, never()).saveAndFlush(any());
        verify(em, never()).flush();
        assertTreeUnchanged();
    }

    @Test
    void exactlyFiveThousandDifferentBirthMatchesPermitAReadOnlyPreview() {
        TypedQuery<FamilyMember> candidates = duplicateCandidates(5000);
        byte[] bytes = incomingProfile();

        var result = service.preview(tree.getId(), bytes);

        assertThat(result.treeId()).isEqualTo(tree.getId());
        assertThat(result.treeVersion()).isEqualTo(7L);
        assertThat(result.members()).isEqualTo(1);
        assertThat(result.relationships()).isZero();
        assertThat(result.warnings()).containsExactly(
                "Append only: every row creates a new member or relationship.",
                "Only relationships between workbook members are accepted.",
                "Review the file locally; account links, branches, media and evidence attachments are not imported.");
        verify(candidates).setMaxResults(5001);
        verifyNoInteractions(memberService, relationships, audit);
        verify(imports, never()).saveAndFlush(any());
        verify(em, never()).flush();
        assertTreeUnchanged();
    }

    @ParameterizedTest
    @MethodSource("invalidConfirmations")
    void invalidConfirmationShapeStopsBeforeAuthorityOrImportLookup(long version, String hash, String key) {
        assertThatThrownBy(() -> service.confirm(tree.getId(), new byte[]{1}, version, hash, key))
                .isInstanceOf(BadRequestException.class).hasMessage("Invalid confirmation");

        verifyNoInteractions(authorization, caller, workbook, members, relationships, names, memberService,
                invariants, entitlements, imports, audit, em);
        assertTreeUnchanged();
    }

    @ParameterizedTest
    @MethodSource("invalidWorkbooks")
    void nullOrOversizedConfirmationWorkbookStopsBeforeIdempotencyLookup(byte[] bytes) {
        when(authorization.lockTreeForWrite(tree.getId())).thenReturn(tree);
        when(caller.caller()).thenReturn(owner);

        assertThatThrownBy(() -> service.confirm(tree.getId(), bytes, tree.getVersion(), HASH, KEY))
                .isInstanceOf(BadRequestException.class).hasMessage("Invalid workbook");

        verify(authorization).lockTreeForWrite(tree.getId());
        verifyNoInteractions(workbook, members, relationships, names, memberService, invariants,
                entitlements, imports, audit, em);
        assertTreeUnchanged();
    }

    private static Stream<Arguments> invalidConfirmations() {
        return Stream.of(Arguments.of(-1L, HASH, KEY), Arguments.of(7L, null, KEY),
                Arguments.of(7L, "A".repeat(64), KEY), Arguments.of(7L, HASH, null),
                Arguments.of(7L, HASH, "invalid/key/format"));
    }

    private static Stream<Arguments> invalidWorkbooks() {
        return Stream.of(Arguments.of((Object) null),
                Arguments.of((Object) new byte[GenealogyExcelWorkbook.MAX_FILE_BYTES + 1]));
    }

    private void ownerRead() {
        when(caller.caller()).thenReturn(owner);
        when(caller.callerId()).thenReturn(owner.getId());
        when(authorization.readTree(tree.getId())).thenReturn(tree);
    }

    @SuppressWarnings("unchecked")
    private TypedQuery<FamilyMember> duplicateCandidates(int count) {
        ownerRead();
        when(entitlements.memberLimitForImport(clan.getId())).thenReturn(100000);
        TypedQuery<FamilyMember> query = mock(TypedQuery.class);
        when(em.createQuery(anyString(), eq(FamilyMember.class))).thenReturn(query);
        when(query.setParameter(eq("clan"), eq(clan.getId()))).thenReturn(query);
        when(query.setParameter(eq("names"), any())).thenReturn(query);
        when(query.setMaxResults(5001)).thenReturn(query);
        List<FamilyMember> existing = new ArrayList<>();
        for (int i = 1; i <= count; i++) {
            FamilyMember candidate = person(i);
            candidate.setFullName("Synthetic matching name");
            candidate.setNormalizedName(VietnameseNameNormalizer.search(candidate.getFullName()));
            candidate.setDateOfBirth(LocalDate.of(1970, 1, 1));
            existing.add(candidate);
        }
        when(query.getResultList()).thenReturn(existing);
        return query;
    }

    private byte[] incomingProfile() {
        return new GenealogyExcelWorkbook(json).write(Map.of("NEW", json.createObjectNode()
                .put("fullName", "Synthetic matching name").put("birthDate", "1980-01-01")), List.of());
    }

    private FamilyMember person(long id) {
        return FamilyMember.builder().id(id).familyTree(tree).fullName("Synthetic profile " + id).build();
    }

    private FamilyRelationship partnership(FamilyMember from, FamilyMember to, long episode) {
        return FamilyRelationship.builder().id(episode).familyTree(tree).fromMember(from).toMember(to)
                .relationshipType(RelationshipType.SPOUSE).status(RelationshipStatus.PROPOSED)
                .partnershipState(PartnershipState.ACTIVE).episode("EPISODE-" + episode)
                .visibility(GenealogyVisibility.MEMBERS_ONLY).sourceNote("Synthetic episode source").build();
    }

    private void assertTreeUnchanged() {
        assertThat(tree.getVersion()).isEqualTo(7L);
        assertThat(tree.getName()).isEqualTo("Synthetic tree");
        assertThat(tree.getUpdatedAt()).isNull();
        assertThat(tree.getClan()).isSameAs(clan);
        assertThat(clan.getOwner()).isSameAs(owner);
    }

    private static Specification<FamilyMember> anySpecification() {
        return any();
    }

    private static Specification<FamilyRelationship> anyRelationshipSpecification() {
        return any();
    }
}

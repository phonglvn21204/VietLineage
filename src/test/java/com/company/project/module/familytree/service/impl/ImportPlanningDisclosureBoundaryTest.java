package com.company.project.module.familytree.service.impl;

import com.company.project.module.clan.entity.Clan;
import com.company.project.module.clan.entity.ClanCommitteeTerm;
import com.company.project.module.clan.enums.ClanTermStatus;
import com.company.project.module.familytree.entity.FamilyMember;
import com.company.project.module.familytree.entity.FamilyTree;
import com.company.project.module.familytree.entity.GenealogyImport;
import com.company.project.module.familytree.entity.SourceEvidence;
import com.company.project.module.familytree.service.FamilyRelationshipInvariantService;
import com.company.project.module.familytree.support.GenealogyImportAccess;
import com.company.project.module.familytree.support.GenealogyImportInventory;
import com.company.project.module.familytree.support.GenealogyImportProfiles;
import com.company.project.module.familytree.support.kinship.VietnamConsanguinityChecker;
import com.company.project.module.subscription.service.SubscriptionEntitlementService;
import com.company.project.module.user.entity.User;
import com.company.project.module.website.entity.ClanWebsite;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.persistence.EntityManager;
import jakarta.persistence.TypedQuery;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anySet;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.RETURNS_SELF;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** Preview privacy/dependency decisions with mocked inventory; does not grant execution or prove locking. */
class ImportPlanningDisclosureBoundaryTest {
    private final ObjectMapper json = new ObjectMapper().findAndRegisterModules();
    private final GenealogyImportInventory inventory = mock(GenealogyImportInventory.class);
    private final GenealogyImportAccess access = mock(GenealogyImportAccess.class);
    private final GenealogyImportProfiles profiles = mock(GenealogyImportProfiles.class);
    private final EntityManager em = mock(EntityManager.class);
    private final GenealogyImportPlanning planner = new GenealogyImportPlanning(inventory, access, profiles,
            mock(FamilyRelationshipInvariantService.class), mock(VietnamConsanguinityChecker.class),
            mock(SubscriptionEntitlementService.class), em, json);
    private final Map<String, List<Object>> dependencies = new HashMap<>();
    private final Clan sourceClan = Clan.builder().id(10L).owner(User.builder().id(11L).build()).build();
    private final Clan targetClan = Clan.builder().id(20L).owner(User.builder().id(21L).build()).build();
    private final FamilyTree sourceTree = FamilyTree.builder().id(100L).clan(sourceClan).build();
    private final FamilyMember member = FamilyMember.builder().id(1L).familyTree(sourceTree).fullName("Synthetic").build();
    private final GenealogyImport request = new GenealogyImport();

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setup() {
        request.setId(2L);
        request.setSourceClanId(10L);
        request.setTargetClanId(20L);
        request.setSourceTreeId(100L);
        request.setStatus("INVITED");
        request.setSourceDisclosureJson("{\"fields\":[\"fullName\"],\"evidenceIds\":[5]}");
        when(inventory.scope(eq(request), any())).thenReturn(new GenealogyImportInventory.Scope(
                List.of(member), List.of(), List.of(), List.of(), Set.of(1L)));
        when(inventory.dependencies(anySet())).thenAnswer(call -> call.<Set<Long>>getArgument(0).contains(1L)
                ? dependencies : Map.of());
        when(inventory.fact(any())).thenAnswer(call -> call.getArgument(0) instanceof Map<?, ?> fact
                ? fact : Map.of("id", 1L));
        when(inventory.hash(any())).thenReturn("a".repeat(64));
        when(profiles.disclosed(any(), anySet())).thenReturn(json.createObjectNode().put("id", 1));
        when(access.clan(10L)).thenReturn(sourceClan);
        when(access.clan(20L)).thenReturn(targetClan);
        when(access.tree(100L)).thenReturn(sourceTree);
        TypedQuery<Object> query = mock(TypedQuery.class, RETURNS_SELF);
        when(query.getResultList()).thenReturn(List.of());
        when(em.createQuery(anyString(), eq(Object.class))).thenReturn(query);
        TypedQuery<ClanWebsite> websites = mock(TypedQuery.class, RETURNS_SELF);
        when(websites.getResultList()).thenReturn(List.of());
        when(em.createQuery(anyString(), eq(ClanWebsite.class))).thenReturn(websites);
    }

    @ParameterizedTest
    @CsvSource({"PENDING,true", "DRAFT,true", "APPROVED,false", "REJECTED,false", "CANCELLED,false"})
    void onlyOpenProposalStatesRequireResolution(String status, boolean blocked) {
        dependencies.put("ChangeProposal", List.of(Map.of("id", 3L, "status", status)));
        assertBlocker("OPEN_CHANGE_PROPOSALS", blocked);
    }

    @ParameterizedTest
    @CsvSource({"PENDING,true", "PROCESSING,true", "REQUIRES_MANUAL_REVIEW,true", "COMPLETED,false"})
    void privacyRequestsRemainBlockingUntilCompletion(String status, boolean blocked) {
        dependencies.put("MemberPrivacyRequest", List.of(Map.of("id", 3L, "status", status)));
        assertBlocker("OPEN_PRIVACY_REQUESTS", blocked);
    }

    @ParameterizedTest
    @CsvSource({"REVOKED,60,false", "ACTIVE,-60,false", "ACTIVE,60,true"})
    void onlyLiveNavigationLinksRequireResolution(String status, long offset, boolean blocked) {
        dependencies.put("TreeNavigationLink", List.of(Map.of("id", 3L, "status", status,
                "expiresAt", Instant.now().plusSeconds(offset))));
        assertBlocker("NAVIGATION_LINK_REQUIRES_RESOLUTION", blocked);
    }

    @ParameterizedTest
    @CsvSource({"PAST,absent,false", "CURRENT,absent,true", "CURRENT,past,false", "CURRENT,future,true"})
    void historicalCommitteeMembershipDoesNotBlockButCurrentResponsibilityDoes(ClanTermStatus status, String end, boolean blocked) {
        var fact = new HashMap<String, Object>();
        fact.put("id", 3L);
        fact.put("term", 4L);
        fact.put("endDate", end.equals("absent") ? null : LocalDate.now().plusDays(end.equals("past") ? -2 : 2));
        var term = new ClanCommitteeTerm();
        term.setStatus(status);
        when(em.find(ClanCommitteeTerm.class, 4L)).thenReturn(term);
        dependencies.put("ClanCommitteeMembership", List.of(fact));
        assertBlocker("COMMITTEE_REFERENCE_REQUIRES_RESOLUTION", blocked);
    }

    @ParameterizedTest
    @CsvSource({"CANCELLED,future,false", "PUBLISHED,absent,true", "PUBLISHED,past,false", "PUBLISHED,future,true"})
    void cancelledAndConcludedEventsCanRemainAtSource(String status, String end, boolean blocked) {
        var fact = new HashMap<String, Object>();
        fact.put("id", 3L);
        fact.put("status", status);
        fact.put("endTime", end.equals("absent") ? null : LocalDateTime.now().plusDays(end.equals("past") ? -2 : 2));
        dependencies.put("Event", List.of(fact));
        assertBlocker("EVENT_REFERENCE_REQUIRES_RESOLUTION", blocked);
    }

    @ParameterizedTest
    @ValueSource(strings = {"unshared", "privacy", "removed", "archived", "merged"})
    void privateOrUnavailableEvidenceCannotEnterTheComparison(String excluded) {
        var evidence = proof();
        if (excluded.equals("unshared")) {
            request.setSourceDisclosureJson("{\"fields\":[\"fullName\"],\"evidenceIds\":[]}");
        } else {
            unavailable(excluded);
        }
        dependencies.put("SourceEvidence", List.of(evidence));
        var result = planner.build(request).preview();
        assertThat(result.evidence()).isZero();
        assertThat(result.comparison().path("evidence")).isEmpty();
        assertThat(result.comparison().toString()).doesNotContain("Private citation", "synthetic-private-key");
    }

    @ParameterizedTest
    @ValueSource(strings = {"none", "private", "legacy"})
    void evidenceReportsWhetherFilesStayAtSourceWithoutDisclosingAStorageKey(String file) {
        var evidence = proof();
        evidence.setPrivateObjectKey(file.equals("private") ? "synthetic-private-key" : null);
        evidence.setFileUrl(file.equals("legacy") ? "https://synthetic.invalid/legacy-private-file" : null);
        dependencies.put("SourceEvidence", List.of(evidence));
        var result = planner.build(request).preview();
        assertThat(result.evidence()).isEqualTo(1);
        var metadata = result.comparison().path("evidence").get(0);
        assertThat(metadata.path("privateFileKeptAtSource").asBoolean()).isEqualTo(!file.equals("none"));
        assertThat(metadata.toString()).doesNotContain("synthetic-private-key", "legacy-private-file", "privateObjectKey", "fileUrl");
    }

    private SourceEvidence proof() {
        return SourceEvidence.builder().id(5L).familyMember(member).title("Private citation")
                .sourceType("DOCUMENT").privateObjectKey("synthetic-private-key").build();
    }

    private void unavailable(String state) {
        switch (state) {
            case "privacy" -> member.setErasurePending(true);
            case "removed" -> member.setDirectIdentifiersRemoved(true);
            case "archived" -> member.setArchived(true);
            case "merged" -> member.setMergedInto(FamilyMember.builder().id(99L).build());
            default -> throw new IllegalArgumentException(state);
        }
    }

    private void assertBlocker(String code, boolean expected) {
        var result = planner.build(request).preview();
        assertThat(result.executable()).isFalse();
        assertThat(result.blockers().contains(code)).isEqualTo(expected);
        assertThat(result.projection().path("members")).isEmpty();
    }
}

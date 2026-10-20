package com.company.project.module.familytree.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.company.project.module.clan.enums.MembershipStatus;
import com.company.project.module.familytree.GenealogyTestFixture;
import com.company.project.module.familytree.entity.FamilyMember;
import com.company.project.module.familytree.entity.FamilyRelationship;
import com.company.project.module.familytree.entity.FamilyTree;
import com.company.project.module.familytree.entity.MemberName;
import com.company.project.module.familytree.enums.GenealogyVisibility;
import com.company.project.module.familytree.enums.ParentRole;
import com.company.project.module.familytree.enums.ParentageKind;
import com.company.project.module.familytree.enums.PartnershipState;
import com.company.project.module.familytree.enums.RelationshipStatus;
import com.company.project.module.familytree.enums.RelationshipType;
import com.company.project.module.familytree.repository.FamilyRelationshipRepository;
import com.company.project.module.familytree.repository.MemberNameRepository;
import com.company.project.module.familytree.service.EvidenceFileStorage;
import com.company.project.module.familytree.service.FamilyRelationshipInvariantService;
import com.company.project.module.familytree.support.VietnameseNameNormalizer;
import com.company.project.module.user.entity.User;
import com.company.project.module.user.enums.UserStatus;
import com.fasterxml.jackson.databind.JsonNode;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;

@SpringBootTest
@AutoConfigureMockMvc
class MemberDuplicateIntegrationTest extends GenealogyTestFixture {
    @Autowired MemberNameRepository names;
    @Autowired FamilyRelationshipRepository edges;
    @Autowired FamilyRelationshipInvariantService edgeInvariants;
    @Autowired JdbcTemplate jdbc;
    @MockBean EvidenceFileStorage files;
    private User owner;
    private User reader;
    private FamilyTree tree;
    private FamilyMember source;

    @BeforeEach
    void setup() {
        owner = newUser();
        reader = newUser();
        var clan = newClan(owner);
        membership(reader, clan, MembershipStatus.ACTIVE);
        tree = newTree(clan);
        source = born(tree, "Test An");
    }

    @Test
    void ownerGetsExplainedVersionedSuggestionsWithoutPrivateAccountOrEvidenceData() throws Exception {
        var candidate = born(tree, "test an");
        candidate.setBiography("not-for-duplicate-response");
        candidate.setUser(reader);
        candidate = members.saveAndFlush(candidate);
        var result = query(source, owner).andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", containsString("no-store")))
                .andExpect(jsonPath("$.data.detectionMethod").value("EXACT_NORMALIZED_NAME_CONTEXT_V1"))
                .andExpect(jsonPath("$.data.sourceVersion").value(source.getVersion()))
                .andExpect(jsonPath("$.data.totalCandidates").value(1))
                .andExpect(jsonPath("$.data.candidates[0].memberId").value(candidate.getId()))
                .andExpect(jsonPath("$.data.candidates[0].version").value(candidate.getVersion()))
                .andExpect(jsonPath("$.data.candidates[0].rankingScore").value(80))
                .andExpect(jsonPath("$.data.candidates[0].biography").doesNotExist())
                .andExpect(jsonPath("$.data.candidates[0].userId").doesNotExist())
                .andReturn().getResponse().getContentAsString();
        assertThat(result).contains("BIRTH_DATE_MATCH", "MANUAL_REVIEW_REQUIRED")
                .doesNotContain("not-for-duplicate-response", reader.getEmail(), "password", "sourceNote");
    }

    @Test
    void sameNameAloneSameSurnameAndSelfNeverGenerateSuggestions() throws Exception {
        newMember(tree, "Test An");
        born(tree, "Test Binh");
        query(source, owner).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalCandidates").value(0));
    }

    @Test
    void aliasesAreDeduplicatedAndBothPrimaryToAliasAndAliasToAliasWork() throws Exception {
        var first = born(tree, "Test Binh");
        alias(first, "Test An");
        alias(first, "TEST AN");
        var second = born(tree, "Test Chi");
        alias(source, "Test alias");
        alias(second, "Test alias");
        query(source, owner).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalCandidates").value(2))
                .andExpect(jsonPath("$.data.candidates[0].signals[0]").value("ALIAS_NAME_MATCH"));
    }

    @Test
    void rankingIsGlobalBeforeTheLimitAndTiesAreOrderedById() throws Exception {
        var weak = born(tree, "Test Binh");
        alias(weak, "Test An");
        var first = born(tree, "Test An");
        var second = born(tree, "Test An");
        for (int attempt = 0; attempt < 2; attempt++) {
            mvc.perform(get(route(source)).header("Authorization", bearer(owner)).param("limit", "2"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.totalCandidates").value(3))
                    .andExpect(jsonPath("$.data.hasMore").value(true))
                    .andExpect(jsonPath("$.data.candidates.length()").value(2))
                    .andExpect(jsonPath("$.data.candidates[0].memberId").value(first.getId()))
                    .andExpect(jsonPath("$.data.candidates[1].memberId").value(second.getId()));
        }
    }

    @Test
    void sharedAcceptedParentCanCorroborateNameButDisputedParentCannot() throws Exception {
        source.setDateOfBirth(null);
        source = members.saveAndFlush(source);
        var candidate = newMember(tree, "Test An");
        var parent = newMember(tree, "Test Parent");
        parent(parent, source, RelationshipStatus.ACCEPTED);
        var other = parent(parent, candidate, RelationshipStatus.DISPUTED);
        query(source, owner).andExpect(jsonPath("$.data.totalCandidates").value(0));
        other.setStatus(RelationshipStatus.ACCEPTED);
        other.setCanonicalKey(edgeInvariants.canonicalKey(other));
        edges.saveAndFlush(other);
        var body = data(query(source, owner).andExpect(status().isOk()));
        assertThat(body.at("/candidates/0/signals").toString()).contains("SHARED_PARENT");
        assertThat(body.at("/candidates/0/warnings").toString()).contains("SHARED_FAMILY_IS_NOT_IDENTITY");
    }

    @Test
    void acceptedPartnershipWorksInBothCanonicalDirections() throws Exception {
        source.setDateOfBirth(null);
        source = members.saveAndFlush(source);
        var partner = newMember(tree, "Test Partner");
        var candidate = newMember(tree, "Test An");
        partnership(source, partner);
        partnership(candidate, partner);
        assertThat(data(query(source, owner).andExpect(status().isOk()))
                .at("/candidates/0/signals").toString()).contains("SHARED_PARTNER");
    }

    @Test
    void otherTreesIncludingSameClanNeverContributeCandidates() throws Exception {
        born(newTree(tree.getClan()), "Test An");
        born(newTree(newClan(owner)), "Test An");
        query(source, owner).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalCandidates").value(0));
        var foreign = born(newTree(tree.getClan()), "Test An");
        mvc.perform(get(route(foreign)).header("Authorization", bearer(owner)))
                .andExpect(status().isNotFound());
    }

    @ParameterizedTest
    @ValueSource(strings = {"archived", "merged", "hold", "erased", "unknown"})
    void ineligibleProfilesAreExcludedAsSourceCandidateAndFamilyContext(String state) throws Exception {
        var candidate = born(tree, "Test An");
        switch (state) {
            case "archived" -> candidate.setArchived(true);
            case "merged" -> candidate.setMergedInto(source);
            case "hold" -> candidate.setErasurePending(true);
            case "erased" -> candidate.setDirectIdentifiersRemoved(true);
            case "unknown" -> candidate.setUnknownName(true);
            default -> throw new IllegalArgumentException(state);
        }
        candidate = members.saveAndFlush(candidate);
        query(source, owner).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalCandidates").value(0));
        query(candidate, owner).andExpect(status().isNotFound());
        var other = newMember(tree, "Test An");
        parent(candidate, source, RelationshipStatus.ACCEPTED);
        parent(candidate, other, RelationshipStatus.ACCEPTED);
        query(source, owner).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalCandidates").value(0));
    }

    @Test
    void restrictedProfilesAndAliasesAreOwnerOnlyNotAReaderBackdoor() throws Exception {
        var candidate = born(tree, "Test Binh");
        candidate.setVisibility(GenealogyVisibility.RESTRICTED);
        candidate = members.saveAndFlush(candidate);
        alias(candidate, "Test An");
        query(source, owner).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalCandidates").value(1));
        var denied = query(source, reader).andExpect(status().isForbidden())
                .andReturn().getResponse().getContentAsString();
        assertThat(denied).doesNotContain("Test Binh", "totalCandidates", "signals");
    }

    @Test
    void jwtActiveUserAndPersistedOwnershipAreRequired() throws Exception {
        mvc.perform(get(route(source))).andExpect(status().isUnauthorized());
        mvc.perform(get(route(source)).header("Authorization", "Bearer invalid-token"))
                .andExpect(status().isUnauthorized());
        query(source, newUser()).andExpect(status().isNotFound());
        owner.setStatus(UserStatus.INACTIVE);
        users.saveAndFlush(owner);
        query(source, owner).andExpect(status().isUnauthorized());
    }

    @ParameterizedTest
    @ValueSource(strings = {"0", "51", "-1", "invalid", "2147483648"})
    void invalidLimitsReturn400(String limit) throws Exception {
        mvc.perform(get(route(source)).header("Authorization", bearer(owner)).param("limit", limit))
                .andExpect(status().isBadRequest());
    }

    @Test
    void unsupportedScopeAndRoleParametersCannotExpandAccess() throws Exception {
        mvc.perform(get(route(source)).header("Authorization", bearer(owner)).param("includeArchived", "true"))
                .andExpect(status().isBadRequest());
        mvc.perform(get(route(source)).header("Authorization", bearer(reader)).param("role", "OWNER"))
                .andExpect(status().isBadRequest());
    }

    @Test
    @Transactional(isolation = Isolation.REPEATABLE_READ)
    void actualDatabaseMemberBudgetReturnsConflictNotTruncatedSuccess() throws Exception {
        // Roll back this bulk-only fixture instead of polluting other integration workloads.
        List<Object[]> rows = IntStream.range(0, 10_000)
                .mapToObj(i -> new Object[] {tree.getId(), "Test budget " + i}).toList();
        jdbc.batchUpdate("""
                insert into family_members
                (family_tree_id, full_name, version, life_status, visibility, archived,
                 unknown_name, erasure_pending, direct_identifiers_removed, created_at, updated_at)
                values (?, ?, 0, 'UNKNOWN', 'MEMBERS_ONLY', false, false, false, false,
                        current_timestamp, current_timestamp)
                """, rows);
        query(source, owner).andExpect(status().isConflict())
                .andExpect(jsonPath("$.errorCode").value("DUPLICATE_SCAN_LIMIT_REACHED"))
                .andExpect(jsonPath("$.data").doesNotExist());
    }

    @Test
    void getIsReadOnlyAndDoesNotPersistSuggestionsChangeVersionsOrCreateAudit() throws Exception {
        var candidate = born(tree, "Test An");
        long suggestionsBefore = count("duplicate_suggestions");
        long auditsBefore = count("audit_logs");
        long relationshipsBefore = count("family_relationships");
        query(source, owner).andExpect(status().isOk());
        query(source, owner).andExpect(status().isOk());
        assertThat(count("duplicate_suggestions")).isEqualTo(suggestionsBefore);
        assertThat(count("audit_logs")).isEqualTo(auditsBefore);
        assertThat(count("family_relationships")).isEqualTo(relationshipsBefore);
        assertThat(members.findById(candidate.getId()).orElseThrow().getVersion()).isEqualTo(candidate.getVersion());
        assertThat(members.findById(source.getId()).orElseThrow().getVersion()).isEqualTo(source.getVersion());
        assertThat(trees.findById(tree.getId()).orElseThrow().getVersion()).isEqualTo(tree.getVersion());
        verifyNoInteractions(files);
    }

    @Test
    void existingMergeFlowRemainsExplicitAndMergedSourceCannotReappear() throws Exception {
        var candidate = born(tree, "Test An");
        query(source, owner).andExpect(jsonPath("$.data.totalCandidates").value(1));
        var preview = data(mvc.perform(get(base() + "/merge-preview")
                .header("Authorization", bearer(owner))
                .param("sourceMemberId", candidate.getId().toString())
                .param("targetMemberId", source.getId().toString())).andExpect(status().isOk()));
        mvc.perform(post(base() + "/merge").header("Authorization", bearer(owner))
                .contentType("application/json").content(json.writeValueAsString(Map.of(
                        "sourceMemberId", candidate.getId(), "targetMemberId", source.getId(),
                        "expectedTreeVersion", preview.get("treeVersion").asLong(),
                        "expectedSourceVersion", preview.at("/source/version").asLong(),
                        "expectedTargetVersion", preview.at("/target/version").asLong()))))
                .andExpect(status().isOk());
        query(source, owner).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalCandidates").value(0));
        query(candidate, owner).andExpect(status().isNotFound());
        assertThat(members.findById(candidate.getId()).orElseThrow().getMergedInto().getId())
                .isEqualTo(source.getId());
    }

    @Test
    void realPrivacyHoldAndErasureRemoveCandidatesWithoutRestoringData() throws Exception {
        var candidate = born(tree, "Test An");
        alias(candidate, "Test Alias");
        query(source, owner).andExpect(jsonPath("$.data.totalCandidates").value(1));
        var request = data(mvc.perform(post(base() + "/privacy-requests")
                .header("Authorization", bearer(owner)).contentType("application/json")
                .content(json.writeValueAsString(Map.of("memberId", candidate.getId(), "reason", "Test removal"))))
                .andExpect(status().isCreated()));
        var held = processPrivacy(request, false);
        assertThat(members.findById(candidate.getId()).orElseThrow().isErasurePending()).isTrue();
        query(source, owner).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalCandidates").value(0));
        query(candidate, owner).andExpect(status().isNotFound());
        processPrivacy(held, true);
        assertThat(members.findById(candidate.getId()).orElseThrow().isDirectIdentifiersRemoved()).isTrue();
        query(source, owner).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalCandidates").value(0));
        verifyNoInteractions(files);
    }

    private long count(String table) {
        return jdbc.queryForObject("select count(*) from " + table, Long.class);
    }

    private JsonNode processPrivacy(JsonNode request, boolean handled) throws Exception {
        return data(mvc.perform(post(base() + "/privacy-requests/" + request.get("id").asLong() + "/process")
                .header("Authorization", bearer(owner)).contentType("application/json")
                .content(json.writeValueAsString(Map.of("expectedVersion", request.get("version").asLong(),
                        "expectedMemberVersion", request.get("memberVersion").asLong(),
                        "externalCopiesHandled", handled, "confirmation", "REMOVE_DIRECT_IDENTIFIERS"))))
                .andExpect(status().isOk()));
    }

    private void alias(FamilyMember member, String name) {
        names.saveAndFlush(MemberName.builder().member(member).value(name)
                .normalizedValue(VietnameseNameNormalizer.search(name))
                .visibility(GenealogyVisibility.RESTRICTED).build());
    }

    private FamilyMember born(FamilyTree familyTree, String name) {
        var member = newMember(familyTree, name);
        member.setDateOfBirth(LocalDate.of(1900, 7, 1));
        return members.saveAndFlush(member);
    }

    private FamilyRelationship parent(FamilyMember parent, FamilyMember child, RelationshipStatus state) {
        var edge = FamilyRelationship.builder().familyTree(tree).fromMember(parent)
                .toMember(child).relationshipType(RelationshipType.PARENT_CHILD)
                .parentageKind(ParentageKind.BIOLOGICAL).parentRole(ParentRole.FATHER)
                .status(state).sourceNote("Test fixture").build();
        if (state == RelationshipStatus.ACCEPTED) {
            edge.setCanonicalKey(edgeInvariants.canonicalKey(edge));
        }
        return edges.saveAndFlush(edge);
    }

    private void partnership(FamilyMember first, FamilyMember second) {
        var edge = FamilyRelationship.builder().familyTree(tree)
                .fromMember(first.getId() < second.getId() ? first : second)
                .toMember(first.getId() < second.getId() ? second : first)
                .relationshipType(RelationshipType.SPOUSE).status(RelationshipStatus.ACCEPTED)
                .partnershipState(PartnershipState.ACTIVE).episode("fixture")
                .sourceNote("Test fixture").build();
        edge.setCanonicalKey(edgeInvariants.canonicalKey(edge));
        edges.saveAndFlush(edge);
    }

    private String base() {
        return "/api/v1/family-trees/" + tree.getId();
    }

    private String route(FamilyMember member) {
        return base() + "/members/" + member.getId() + "/duplicate-candidates";
    }

    private ResultActions query(FamilyMember member, User user) throws Exception {
        return mvc.perform(get(route(member)).header("Authorization", bearer(user)));
    }

    private JsonNode data(ResultActions result) throws Exception {
        return json.readTree(result.andReturn().getResponse().getContentAsByteArray()).get("data");
    }
}

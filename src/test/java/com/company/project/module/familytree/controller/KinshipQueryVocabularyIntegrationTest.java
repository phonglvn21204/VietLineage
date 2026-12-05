package com.company.project.module.familytree.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.company.project.module.clan.enums.MembershipStatus;
import com.company.project.module.familytree.GenealogyTestFixture;
import com.company.project.module.familytree.entity.FamilyMember;
import com.company.project.module.familytree.entity.FamilyRelationship;
import com.company.project.module.familytree.entity.FamilyTree;
import com.company.project.module.familytree.enums.Gender;
import com.company.project.module.familytree.enums.GenealogyVisibility;
import com.company.project.module.familytree.enums.KinshipJuniorAddress;
import com.company.project.module.familytree.enums.KinshipPolicy;
import com.company.project.module.familytree.enums.KinshipTerm;
import com.company.project.module.familytree.enums.KinshipVocabulary;
import com.company.project.module.familytree.enums.ParentRole;
import com.company.project.module.familytree.enums.ParentageKind;
import com.company.project.module.familytree.enums.PartnershipState;
import com.company.project.module.familytree.enums.RelationshipStatus;
import com.company.project.module.familytree.enums.RelationshipType;
import com.company.project.module.familytree.repository.FamilyRelationshipRepository;
import com.company.project.module.user.entity.User;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

@SpringBootTest
@AutoConfigureMockMvc
class KinshipQueryVocabularyIntegrationTest extends GenealogyTestFixture {
    @Autowired private FamilyRelationshipRepository relationships;

    private User reader;
    private FamilyTree tree;
    private FamilyMember child;
    private FamilyMember aunt;
    private FamilyMember spouse;

    @BeforeEach
    void setup() {
        var owner = newUser();
        reader = newUser();
        var clan = newClan(owner);
        membership(reader, clan, MembershipStatus.ACTIVE);
        tree = newTree(clan);
        tree.setKinshipPolicy(KinshipPolicy.PARENT_ORDER);
        tree = trees.saveAndFlush(tree);
        var grandparent = newMember(tree, "Grandparent");
        var mother = newMember(tree, "Mother");
        mother.setDateOfBirth(LocalDate.of(1980, 1, 1));
        mother = members.saveAndFlush(mother);
        aunt = newMember(tree, "Older maternal sister");
        aunt.setGender(Gender.FEMALE);
        aunt.setDateOfBirth(LocalDate.of(1970, 1, 1));
        aunt = members.saveAndFlush(aunt);
        child = newMember(tree, "Child");
        parent(grandparent, mother, ParentRole.FATHER);
        parent(grandparent, aunt, ParentRole.FATHER);
        parent(mother, child, ParentRole.MOTHER);
        spouse = newMember(tree, "Aunt's spouse");
        spouse.setGender(Gender.MALE);
        spouse = members.saveAndFlush(spouse);
        relationships.saveAndFlush(
                FamilyRelationship.builder()
                        .familyTree(tree)
                        .fromMember(aunt)
                        .toMember(spouse)
                        .relationshipType(RelationshipType.SPOUSE)
                        .partnershipState(PartnershipState.ACTIVE)
                        .episode("query-fixture")
                        .status(RelationshipStatus.ACCEPTED)
                        .sourceNote("fixture")
                        .canonicalKey(
                                "SPOUSE:" + aunt.getId() + ":" + spouse.getId() + ":query-fixture")
                        .build());
    }

    @Test
    void fathersBrotherWithoutDatesShowsAlternativesUntilSeniorityIsKnown() throws Exception {
        var grandmother = newMember(tree, "Paternal grandmother");
        var father = newMember(tree, "Father without birth date");
        var uncle = newMember(tree, "Father's brother without birth date");
        uncle.setGender(Gender.MALE);
        uncle = members.saveAndFlush(uncle);
        var nephew = newMember(tree, "Child of father");
        parent(grandmother, father, ParentRole.MOTHER);
        parent(grandmother, uncle, ParentRole.MOTHER);
        parent(father, nephew, ParentRole.FATHER);

        var result = read(query(nephew, uncle)).path("relations").get(0);
        assertThat(result.path("fromCallsTo").asText())
                .isEqualTo("bác hoặc chú (người nam cùng thế hệ (chưa rõ thứ bậc) của cha)");
        assertThat(result.path("fromToDescription").asText()).isEqualTo("người nam cùng thế hệ (chưa rõ thứ bậc) của cha");
        assertThat(result.path("toCallsFrom").asText()).isEqualTo("cháu");
        assertThat(result.path("missingFacts").toString()).contains("PARENT_SIBLING_ORDER_UNAVAILABLE");
        assertThat(result.path("paths").get(0).path("edgeIds").size()).isEqualTo(3);
        var reverse = read(query(uncle, nephew)).path("relations").get(0);
        assertThat(reverse.path("toCallsFrom")).isEqualTo(result.path("fromCallsTo"));
        assertThat(reverse.path("fromCallsTo").asText()).isEqualTo("cháu");

        father.setDateOfBirth(LocalDate.of(1980, 1, 1));
        members.saveAndFlush(father);
        uncle.setDateOfBirth(LocalDate.of(1970, 1, 1));
        uncle = members.saveAndFlush(uncle);
        var older = read(query(nephew, uncle)).path("relations").get(0);
        assertThat(older.path("fromCallsTo").asText()).isEqualTo("bác (anh của cha)");
        assertThat(older.path("missingFacts").toString()).doesNotContain("PARENT_SIBLING_ORDER_UNAVAILABLE");
        uncle.setDateOfBirth(LocalDate.of(1990, 1, 1));
        members.saveAndFlush(uncle);
        assertThat(read(query(nephew, uncle)).path("relations").get(0).path("fromCallsTo").asText())
                .isEqualTo("chú (em của cha)");
    }

    @ParameterizedTest
    @CsvSource({"NORTHERN, bác", "CENTRAL, dì", "SOUTHERN, dì"})
    void regionalQueryChangesOnlyAddressesOnSameTree(String vocabulary, String title)
            throws Exception {
        var before = read(query(child, aunt));
        var selected =
                read(
                        query(child, aunt)
                                .param("kinshipVocabulary", vocabulary)
                                .param("kinshipJuniorAddress", "CON"));
        assertThat(selected.path("kinshipVocabulary").asText()).isEqualTo(vocabulary);
        assertThat(selected.path("kinshipJuniorAddress").asText()).isEqualTo("CON");
        assertThat(selected.path("ruleSetVersion").asText())
                .isEqualTo("vn-parent_order-" + vocabulary.toLowerCase(Locale.ROOT) + "-con-v5");
        assertThat(selected.path("relations").get(0).path("fromCallsTo").asText())
                .isEqualTo(title + " (chị của mẹ)");
        assertThat(selected.path("relations").get(0).path("toCallsFrom").asText()).isEqualTo("con");
        assertSameFacts(before, selected);
        assertThat(read(query(child, aunt))).isEqualTo(before);
    }

    @ParameterizedTest
    @CsvSource({"NORTHERN, cụ ông nội", "CENTRAL, cụ ông nội", "SOUTHERN, ông cố nội"})
    void fatherOfPaternalGrandmotherHasGreatGrandparentAddress(String vocabulary, String title)
            throws Exception {
        tree.setKinshipPolicy(KinshipPolicy.DESCRIPTIVE);
        tree = trees.saveAndFlush(tree);
        var greatGrandfather = newMember(tree, "Great-grandfather");
        var grandmother = newMember(tree, "Paternal grandmother");
        var father = newMember(tree, "Father");
        var greatGrandchild = newMember(tree, "Great-grandchild");
        parent(greatGrandfather, grandmother, ParentRole.FATHER);
        parent(grandmother, father, ParentRole.MOTHER);
        parent(father, greatGrandchild, ParentRole.FATHER);
        var baseline = read(query(greatGrandchild, greatGrandfather));

        var selected = read(query(greatGrandchild, greatGrandfather)
                .param("kinshipVocabulary", vocabulary).param("kinshipJuniorAddress", "CON"));
        var relation = selected.path("relations").get(0);
        assertThat(selected.path("status").asText()).isEqualTo("RESOLVED");
        assertThat(relation.path("fromCallsTo").asText()).isEqualTo(title);
        assertThat(relation.path("toCallsFrom").asText()).isEqualTo("chắt");
        assertThat(relation.path("fromToDescription").asText()).isEqualTo("tổ tiên cách 3 thế hệ");
        assertThat(relation.path("toFromDescription").asText()).isEqualTo("hậu duệ cách 3 thế hệ");
        assertThat(relation.path("fromUp").asInt()).isEqualTo(3);
        assertThat(relation.path("toUp").asInt()).isZero();
        assertThat(relation.path("paths").get(0).path("edgeIds").size()).isEqualTo(3);
        assertSameFacts(baseline, selected);

        var reverse = read(query(greatGrandfather, greatGrandchild)
                .param("kinshipVocabulary", vocabulary)).path("relations").get(0);
        assertThat(reverse.path("fromCallsTo").asText()).isEqualTo("chắt");
        assertThat(reverse.path("toCallsFrom").asText()).isEqualTo(title);
        assertThat(reverse.path("fromToDescription")).isEqualTo(relation.path("toFromDescription"));
        assertThat(reverse.path("toFromDescription")).isEqualTo(relation.path("fromToDescription"));
        assertThat(read(query(greatGrandchild, greatGrandfather))).isEqualTo(baseline);
    }

    @ParameterizedTest
    @CsvSource({
        "4, NORTHERN, kỵ ông nội, chút",
        "4, SOUTHERN, ông sơ nội, chút",
        "5, NORTHERN, tổ tiên bên nội, chít",
        "5, SOUTHERN, tổ tiên bên nội, chít"
    })
    void fourAndFiveGenerationApiPreservesPathsScopeAndQuerySettings(
            int depth, String vocabulary, String elderTitle, String juniorTitle) throws Exception {
        List<FamilyMember> line = new ArrayList<>();
        for (int i = 0; i <= depth; i++) {
            line.add(newMember(tree, "Generation " + i));
            if (i > 0) {
                parent(line.get(i - 1), line.get(i), ParentRole.FATHER);
            }
        }
        var ancestor = line.get(0);
        var descendant = line.get(depth);
        var baseline = read(query(descendant, ancestor));
        var selected = read(query(descendant, ancestor).param("kinshipVocabulary", vocabulary));
        var relation = selected.path("relations").get(0);
        assertThat(relation.path("fromCallsTo").asText()).isEqualTo(elderTitle);
        assertThat(relation.path("toCallsFrom").asText()).isEqualTo(juniorTitle);
        assertThat(relation.path("fromToDescription").asText())
                .isEqualTo("tổ tiên cách " + depth + " thế hệ");
        assertThat(relation.path("paths").get(0).path("edgeIds").size()).isEqualTo(depth);
        assertSameFacts(baseline, selected);
        var reverse = read(query(ancestor, descendant).param("kinshipVocabulary", vocabulary))
                .path("relations").get(0);
        assertThat(reverse.path("fromCallsTo").asText()).isEqualTo(juniorTitle);
        assertThat(reverse.path("toCallsFrom").asText()).isEqualTo(elderTitle);
        assertThat(read(query(descendant, ancestor))).isEqualTo(baseline);
        assertThat(read(query(descendant, ancestor).param("maxDepth", Integer.toString(depth - 1)))
                .path("status").asText()).isEqualTo("SEARCH_LIMIT_REACHED");

        line.get(2).setVisibility(GenealogyVisibility.RESTRICTED);
        members.saveAndFlush(line.get(2));
        var hidden = read(query(descendant, ancestor));
        assertThat(hidden.path("status").asText()).isEqualTo("UNDETERMINED");
        assertThat(hidden.path("relations").isEmpty()).isTrue();
    }

    @Test
    void distantCousinAddressPreservesDescriptionAcrossRegionalQueries() throws Exception {
        var root = newMember(tree, "Common ancestor");
        var olderBranch = newMember(tree, "Older branch");
        var youngerBranch = newMember(tree, "Younger branch");
        olderBranch.setDateOfBirth(LocalDate.of(1940, 1, 1));
        youngerBranch.setDateOfBirth(LocalDate.of(1950, 1, 1));
        members.saveAllAndFlush(List.of(olderBranch, youngerBranch));
        parent(root, olderBranch, ParentRole.FATHER);
        parent(root, youngerBranch, ParentRole.FATHER);
        var relative = newMember(tree, "Collateral elder");
        relative.setGender(Gender.MALE);
        members.saveAndFlush(relative);
        parent(olderBranch, relative, ParentRole.FATHER);
        var descendant = youngerBranch;
        for (int i = 0; i < 4; i++) {
            var next = newMember(tree, "Younger descendant " + i);
            parent(descendant, next, ParentRole.FATHER);
            descendant = next;
        }
        var baseline = read(query(descendant, relative));
        var selected = read(query(descendant, relative).param("kinshipVocabulary", "SOUTHERN"));
        var relation = selected.path("relations").get(0);
        assertThat(relation.path("type").asText()).isEqualTo("COUSINS");
        assertThat(relation.path("fromCallsTo").asText())
                .isEqualTo("ông cố họ (anh họ của cụ ông nội)");
        assertThat(relation.path("toCallsFrom").asText()).isEqualTo("chắt họ");
        assertThat(relation.path("fromUp").asInt()).isEqualTo(5);
        assertThat(relation.path("toUp").asInt()).isEqualTo(2);
        assertThat(relation.path("cousinDegree").asInt()).isEqualTo(1);
        assertThat(relation.path("removed").asInt()).isEqualTo(3);
        assertSameFacts(baseline, selected);
        var reverse = read(query(relative, descendant).param("kinshipVocabulary", "SOUTHERN"))
                .path("relations").get(0);
        assertThat(reverse.path("fromCallsTo")).isEqualTo(relation.path("toCallsFrom"));
        assertThat(reverse.path("toCallsFrom")).isEqualTo(relation.path("fromCallsTo"));
    }

    @Test
    void omittedParameterIndependentlyFallsBackToStoredSetting() throws Exception {
        tree.setKinshipVocabulary(KinshipVocabulary.SOUTHERN);
        tree.setKinshipJuniorAddress(KinshipJuniorAddress.CON);
        tree = trees.saveAndFlush(tree);
        var baseline = read(query(child, aunt));
        var vocabularyOnly = read(query(child, aunt).param("kinshipVocabulary", "NORTHERN"));
        assertThat(vocabularyOnly.path("kinshipJuniorAddress").asText()).isEqualTo("CON");
        assertThat(vocabularyOnly.path("relations").get(0).path("fromCallsTo").asText())
                .isEqualTo("bác (chị của mẹ)");
        var juniorOnly = read(query(child, aunt).param("kinshipJuniorAddress", "CHAU"));
        assertThat(juniorOnly.path("kinshipVocabulary").asText()).isEqualTo("SOUTHERN");
        assertThat(juniorOnly.path("relations").get(0).path("toCallsFrom").asText())
                .isEqualTo("cháu");
        assertThat(read(query(child, aunt))).isEqualTo(baseline);
    }

    @Test
    void familyAffinityUsesSelectedVocabularyInBothDirections() throws Exception {
        var baseline = read(query(child, spouse).param("mode", "FAMILY"));
        var selected =
                read(
                        query(child, spouse)
                                .param("mode", "FAMILY")
                                .param("kinshipVocabulary", "SOUTHERN")
                                .param("kinshipJuniorAddress", "CON"));
        assertThat(selected.path("relations").get(0).path("type").asText()).isEqualTo("AFFINITY");
        assertThat(selected.path("relations").get(0).path("basis").asText())
                .isEqualTo("FAMILY_PATH");
        assertThat(selected.path("relations").get(0).path("fromCallsTo").asText())
                .startsWith("dượng (");
        assertThat(selected.path("relations").get(0).path("toCallsFrom").asText()).isEqualTo("con");
        assertSameFacts(baseline, selected);
        var reverse =
                read(
                        query(spouse, child)
                                .param("mode", "FAMILY")
                                .param("kinshipVocabulary", "SOUTHERN")
                                .param("kinshipJuniorAddress", "CON"));
        assertThat(reverse.path("relations").get(0).path("fromCallsTo").asText()).isEqualTo("con");
        assertThat(reverse.path("relations").get(0).path("toCallsFrom"))
                .isEqualTo(selected.path("relations").get(0).path("fromCallsTo"));
        assertThat(
                        read(query(child, spouse).param("kinshipVocabulary", "SOUTHERN"))
                                .path("relations")
                                .get(0).path("fromCallsTo"))
                .isEqualTo(selected.path("relations").get(0).path("fromCallsTo"));
        assertThat(read(query(child, spouse).param("mode", "FAMILY"))).isEqualTo(baseline);
    }

    @Test
    void familyCustomTitleStillTakesPrecedenceOverRegionalPreset() throws Exception {
        tree.setKinshipTermOverrides(Map.of(KinshipTerm.MATERNAL_OLDER_SISTER, "dì Hai"));
        tree = trees.saveAndFlush(tree);
        var selected = read(query(child, aunt).param("kinshipVocabulary", "NORTHERN"));
        assertThat(selected.path("relations").get(0).path("fromCallsTo").asText())
                .isEqualTo("dì Hai (chị của mẹ)");
    }

    @Test
    void descriptivePolicyStillReturnsDescriptions() throws Exception {
        tree.setKinshipPolicy(KinshipPolicy.DESCRIPTIVE);
        tree = trees.saveAndFlush(tree);
        var baseline = read(query(child, aunt));
        var selected =
                read(
                        query(child, aunt)
                                .param("kinshipVocabulary", "SOUTHERN")
                                .param("kinshipJuniorAddress", "CON"));
        assertThat(selected.path("relations")).isEqualTo(baseline.path("relations"));
        assertThat(selected.path("kinshipVocabulary").asText()).isEqualTo("SOUTHERN");
        assertThat(selected.path("kinshipJuniorAddress").asText()).isEqualTo("CON");
    }

    @ParameterizedTest
    @CsvSource(
            value = {
                "kinshipVocabulary|UNKNOWN",
                "kinshipJuniorAddress|UNKNOWN",
                "kinshipVocabulary|",
                "kinshipJuniorAddress|",
                "kinshipVocabulary|   ",
                "kinshipJuniorAddress|   ",
                "kinshipVocabulary|1",
                "kinshipJuniorAddress|true",
                "vocabulary|SOUTHERN"
            },
            delimiter = '|',
            emptyValue = "",
            nullValues = "<null>")
    void invalidOrUnknownParameterIsRejected(String key, String value) throws Exception {
        var baseline = read(query(child, aunt));
        mvc.perform(query(child, aunt).param(key, value == null ? "" : value))
                .andExpect(status().isBadRequest());
        assertThat(read(query(child, aunt))).isEqualTo(baseline);
    }

    @Test
    void queryOptionsCannotBypassTreeAuthorization() throws Exception {
        mvc.perform(
                        get("/api/v1/family-trees/" + tree.getId() + "/kinship")
                                .header("Authorization", bearer(newUser()))
                                .param("fromMemberId", child.getId().toString())
                                .param("toMemberId", aunt.getId().toString())
                                .param("kinshipVocabulary", "SOUTHERN"))
                .andExpect(status().isNotFound());
    }

    @Test
    void clanQueryFindsRelationInAnotherTreeAndReturnsItsOrigin() throws Exception {
        var other = newTree(tree.getClan());
        var father = newMember(other, "Father in second tree");
        var son = newMember(other, "Son in second tree");
        parent(father, son, ParentRole.FATHER);
        var result = read(clanQuery(son, father));
        assertThat(result.path("clanId").asLong()).isEqualTo(tree.getClan().getId());
        assertThat(result.path("settingsTreeId").asLong()).isEqualTo(tree.getId());
        assertThat(result.has("graphVersion")).isFalse();
        assertThat(result.path("relations").get(0).path("fromCallsTo").asText()).isEqualTo("cha");
        assertThat(result.path("memberTreeIds").path(father.getId().toString()).asLong())
                .isEqualTo(other.getId());
        assertThat(result.path("pathTrees").size()).isEqualTo(1);
        assertThat(result.path("pathNodes").size()).isEqualTo(2);
        assertThat(read(clanQuery(father, son)).path("relations").get(0).path("fromCallsTo").asText())
                .isEqualTo("con");
        mvc.perform(query(son, father)).andExpect(status().isNotFound());
    }

    @Test
    void unrelatedTreesStayUndeterminedWithOnlyRequestedProfiles() throws Exception {
        var other = newTree(tree.getClan());
        var sameName = newMember(other, child.getFullName());
        var result = read(clanQuery(child, sameName));
        assertThat(result.path("status").asText()).isEqualTo("UNDETERMINED");
        assertThat(result.path("relations")).isEmpty();
        assertThat(result.path("pathNodes").size()).isEqualTo(2);
        assertThat(result.path("pathTrees").size()).isEqualTo(2);
        assertThat(result.path("memberTreeIds").size()).isEqualTo(2);
    }

    @Test
    void clanQueryCannotTraverseHiddenIntermediateProfile() throws Exception {
        var other = newTree(tree.getClan());
        var grandparent = newMember(other, "Grandparent");
        var hidden = newMember(other, "Hidden parent");
        var descendant = newMember(other, "Descendant");
        parent(grandparent, hidden, ParentRole.FATHER);
        parent(hidden, descendant, ParentRole.FATHER);
        hidden.setVisibility(GenealogyVisibility.RESTRICTED);
        members.saveAndFlush(hidden);
        var result = read(clanQuery(descendant, grandparent));
        assertThat(result.path("status").asText()).isEqualTo("UNDETERMINED");
        assertThat(result.path("pathNodes").size()).isEqualTo(2);
        assertThat(result.path("memberTreeIds").has(hidden.getId().toString())).isFalse();
        mvc.perform(clanQuery(descendant, hidden)).andExpect(status().isNotFound());
    }

    @Test
    void clanQueryRejectsForeignEndpointsAndUnrelatedSettingsTree() throws Exception {
        var other = newTree(newClan(newUser()));
        var foreign = newMember(other, "Foreign endpoint");
        mvc.perform(clanQuery(child, foreign)).andExpect(status().isNotFound());
        mvc.perform(clanQuery(child, aunt).with(request -> {
                    request.setParameter("settingsTreeId", other.getId().toString());
                    return request;
                }))
                .andExpect(status().isNotFound());
        mvc.perform(get("/api/v1/clans/" + other.getClan().getId() + "/kinship")
                .header("Authorization", bearer(reader))
                .param("settingsTreeId", tree.getId().toString())
                .param("fromMemberId", child.getId().toString())
                .param("toMemberId", aunt.getId().toString())).andExpect(status().isNotFound());
    }

    @Test
    void clanQueryRequiresCurrentMembership() throws Exception {
        mvc.perform(get("/api/v1/clans/" + tree.getClan().getId() + "/kinship")
                .header("Authorization", bearer(newUser()))
                .param("settingsTreeId", tree.getId().toString())
                .param("fromMemberId", child.getId().toString())
                .param("toMemberId", aunt.getId().toString())).andExpect(status().isNotFound());
    }

    @ParameterizedTest
    @CsvSource({"maxDepth, 41", "maxPaths, 21", "settingsTreeId, 0", "kinshipVocabulary, UNKNOWN", "linkedClanId, 1"})
    void clanQueryRejectsInvalidAndUnsupportedOptions(String name, String value) throws Exception {
        mvc.perform(clanQuery(child, aunt).with(request -> {
            request.setParameter(name, value);
            return request;
        })).andExpect(status().isBadRequest());
    }

    @Test
    void clanQueryKeepsVocabularyOverrideReadOnly() throws Exception {
        var before = read(clanQuery(child, aunt));
        var selected = read(clanQuery(child, aunt).param("kinshipVocabulary", "SOUTHERN"));
        assertThat(selected.path("relations").get(0).path("fromCallsTo").asText())
                .isEqualTo("dì (chị của mẹ)");
        assertSameFacts(before, selected);
        assertThat(read(clanQuery(child, aunt))).isEqualTo(before);
    }

    private MockHttpServletRequestBuilder clanQuery(FamilyMember from, FamilyMember to) {
        return get("/api/v1/clans/" + tree.getClan().getId() + "/kinship")
                .header("Authorization", bearer(reader))
                .param("settingsTreeId", tree.getId().toString())
                .param("fromMemberId", from.getId().toString())
                .param("toMemberId", to.getId().toString());
    }

    private MockHttpServletRequestBuilder query(FamilyMember from, FamilyMember to) {
        return get("/api/v1/family-trees/" + tree.getId() + "/kinship")
                .header("Authorization", bearer(reader))
                .param("fromMemberId", from.getId().toString())
                .param("toMemberId", to.getId().toString());
    }

    private JsonNode read(MockHttpServletRequestBuilder request) throws Exception {
        return json.readTree(
                        mvc.perform(request)
                                .andExpect(status().isOk())
                                .andReturn()
                                .getResponse()
                                .getContentAsByteArray())
                .path("data");
    }

    private void assertSameFacts(JsonNode before, JsonNode selected) {
        var expected = before.deepCopy();
        var actual = selected.deepCopy();
        for (var response : List.of(expected, actual)) {
            ((ObjectNode) response)
                    .remove(List.of("kinshipVocabulary", "kinshipJuniorAddress", "ruleSetVersion"));
            for (var relation : response.path("relations")) {
                ((ObjectNode) relation).remove(List.of("fromCallsTo", "toCallsFrom"));
            }
        }
        assertThat(actual).isEqualTo(expected);
    }

    private void parent(FamilyMember parent, FamilyMember child, ParentRole role) {
        relationships.saveAndFlush(
                FamilyRelationship.builder()
                        .familyTree(parent.getFamilyTree())
                        .fromMember(parent)
                        .toMember(child)
                        .relationshipType(RelationshipType.PARENT_CHILD)
                        .parentageKind(ParentageKind.BIOLOGICAL)
                        .parentRole(role)
                        .status(RelationshipStatus.ACCEPTED)
                        .sourceNote("fixture")
                        .canonicalKey(
                                "PARENT_CHILD:"
                                        + parent.getId()
                                        + ":"
                                        + child.getId()
                                        + ":BIOLOGICAL")
                        .build());
    }
}

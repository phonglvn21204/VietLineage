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
                .isEqualTo("vn-parent_order-" + vocabulary.toLowerCase(Locale.ROOT) + "-con-v2");
        assertThat(selected.path("relations").get(0).path("fromCallsTo").asText())
                .isEqualTo(title + " (chị của mẹ)");
        assertThat(selected.path("relations").get(0).path("toCallsFrom").asText()).isEqualTo("con");
        assertSameFacts(before, selected);
        assertThat(read(query(child, aunt))).isEqualTo(before);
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
                                .isEmpty())
                .isTrue();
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
                        .familyTree(tree)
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

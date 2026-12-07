package com.company.project.module.familytree.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.company.project.module.clan.enums.MembershipStatus;
import com.company.project.module.familytree.GenealogyTestFixture;
import com.company.project.module.familytree.entity.FamilyMember;
import com.company.project.module.familytree.entity.FamilyRelationship;
import com.company.project.module.familytree.entity.FamilyTree;
import com.company.project.module.familytree.enums.Gender;
import com.company.project.module.familytree.enums.KinshipTerm;
import com.company.project.module.familytree.enums.ParentRole;
import com.company.project.module.familytree.enums.ParentageKind;
import com.company.project.module.familytree.enums.RelationshipStatus;
import com.company.project.module.familytree.enums.RelationshipType;
import com.company.project.module.familytree.repository.FamilyRelationshipRepository;
import com.company.project.module.user.entity.User;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.ResultActions;

import java.time.LocalDate;
import java.util.Map;
import java.util.stream.Stream;

@SpringBootTest
@AutoConfigureMockMvc
class KinshipVocabularySettingsIntegrationTest extends GenealogyTestFixture {
    @Autowired private JdbcTemplate jdbc;
    @Autowired private FamilyRelationshipRepository relationships;

    private User owner;
    private User reader;
    private FamilyTree tree;
    private FamilyMember member;

    @BeforeEach
    void setup() {
        owner = newUser();
        reader = newUser();
        var clan = newClan(owner);
        membership(reader, clan, MembershipStatus.ACTIVE);
        tree = newTree(clan);
        member = newMember(tree, "Existing member");
    }

    @Test
    void createAndReadPreserveDefaults() throws Exception {
        mvc.perform(
                        post("/api/v1/family-trees")
                                .header("Authorization", bearer(owner))
                                .contentType("application/json")
                                .content(
                                        json.writeValueAsString(
                                                Map.of(
                                                        "clanId",
                                                        tree.getClan().getId(),
                                                        "name",
                                                        "Another genealogy"))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.kinshipVocabulary").value("NORTHERN"))
                .andExpect(jsonPath("$.data.kinshipJuniorAddress").value("CHAU"))
                .andExpect(jsonPath("$.data.kinshipTermOverrides").isEmpty());
        read(reader)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.kinshipVocabulary").value("NORTHERN"))
                .andExpect(jsonPath("$.data.kinshipJuniorAddress").value("CHAU"))
                .andExpect(jsonPath("$.data.kinshipTermOverrides").isEmpty());
    }

    @Test
    void settingsPersistReadBackOmittedValuesAndClearOverrides() throws Exception {
        long memberCount = members.count();
        long membershipCount = memberships.count();
        update(
                        owner,
                        "{\"expectedVersion\":0,\"kinshipPolicy\":\"PARENT_ORDER\","
                                + "\"kinshipVocabulary\":\"CENTRAL\",\"kinshipJuniorAddress\":\"CON\","
                                + "\"kinshipTermOverrides\":{\"PATERNAL_OLDER_SISTER\":\"o\","
                                + "\"PATERNAL_OLDER_SISTER_SPOUSE\":\"dượng\"}}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.version").value(1))
                .andExpect(jsonPath("$.data.kinshipVocabulary").value("CENTRAL"))
                .andExpect(jsonPath("$.data.kinshipJuniorAddress").value("CON"))
                .andExpect(
                        jsonPath("$.data.kinshipTermOverrides.PATERNAL_OLDER_SISTER").value("o"));
        assertThat(overrideCount()).isEqualTo(2);
        read(reader)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.kinshipVocabulary").value("CENTRAL"))
                .andExpect(
                        jsonPath("$.data.kinshipTermOverrides.PATERNAL_OLDER_SISTER").value("o"));

        update(owner, "{\"expectedVersion\":1,\"kinshipJuniorAddress\":\"CHAU\"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.version").value(2))
                .andExpect(jsonPath("$.data.kinshipVocabulary").value("CENTRAL"))
                .andExpect(jsonPath("$.data.kinshipPolicy").value("PARENT_ORDER"))
                .andExpect(
                        jsonPath("$.data.kinshipTermOverrides.PATERNAL_OLDER_SISTER").value("o"));
        update(owner, "{\"expectedVersion\":2,\"kinshipTermOverrides\":{}}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.version").value(3))
                .andExpect(jsonPath("$.data.kinshipTermOverrides").isEmpty());
        read(owner)
                .andExpect(jsonPath("$.data.kinshipVocabulary").value("CENTRAL"))
                .andExpect(jsonPath("$.data.kinshipJuniorAddress").value("CHAU"))
                .andExpect(jsonPath("$.data.kinshipTermOverrides").isEmpty());
        assertThat(overrideCount()).isZero();
        assertThat(members.count()).isEqualTo(memberCount);
        assertThat(members.findByIdAndFamilyTreeId(member.getId(), tree.getId()))
                .get()
                .extracting(FamilyMember::getFullName)
                .isEqualTo("Existing member");
        assertThat(
                        jdbc.queryForObject(
                                "select count(*) from family_relationships where family_tree_id = ?",
                                Integer.class,
                                tree.getId()))
                .isZero();
        assertThat(memberships.count()).isEqualTo(membershipCount);
        assertThat(memberships.findByUserIdAndClanId(reader.getId(), tree.getClan().getId()))
                .get()
                .extracting(m -> m.getStatus())
                .isEqualTo(MembershipStatus.ACTIVE);
    }

    @ParameterizedTest
    @MethodSource("invalidChanges")
    void invalidSettingsAreRejectedAtomically(String change) throws Exception {
        update(owner, "{\"expectedVersion\":0,\"kinshipPolicy\":\"PARENT_ORDER\"," + change + "}")
                .andExpect(status().isBadRequest());
        read(owner)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.version").value(0))
                .andExpect(jsonPath("$.data.kinshipPolicy").value("PARENT_ORDER"))
                .andExpect(jsonPath("$.data.kinshipVocabulary").value("NORTHERN"))
                .andExpect(jsonPath("$.data.kinshipJuniorAddress").value("CHAU"))
                .andExpect(jsonPath("$.data.kinshipTermOverrides").isEmpty());
        assertThat(overrideCount()).isZero();
    }

    @Test
    void nonOwnerCannotChangeVocabularyOrOverrides() throws Exception {
        update(
                        reader,
                        "{\"expectedVersion\":0,\"kinshipVocabulary\":\"SOUTHERN\","
                                + "\"kinshipTermOverrides\":{\"MATERNAL_OLDER_BROTHER\":\"cậu\"}}")
                .andExpect(status().isForbidden());
        read(owner)
                .andExpect(jsonPath("$.data.version").value(0))
                .andExpect(jsonPath("$.data.kinshipVocabulary").value("NORTHERN"))
                .andExpect(jsonPath("$.data.kinshipTermOverrides").isEmpty());
    }

    @Test
    void staleVersionDoesNotOverwriteCurrentSettings() throws Exception {
        update(owner, "{\"expectedVersion\":0,\"kinshipVocabulary\":\"SOUTHERN\"}")
                .andExpect(status().isOk());
        update(
                        owner,
                        "{\"expectedVersion\":0,\"kinshipVocabulary\":\"CENTRAL\","
                                + "\"kinshipJuniorAddress\":\"CON\","
                                + "\"kinshipTermOverrides\":{\"MATERNAL_OLDER_BROTHER\":\"cậu\"}}")
                .andExpect(status().isConflict());
        read(owner)
                .andExpect(jsonPath("$.data.version").value(1))
                .andExpect(jsonPath("$.data.kinshipVocabulary").value("SOUTHERN"))
                .andExpect(jsonPath("$.data.kinshipJuniorAddress").value("CHAU"))
                .andExpect(jsonPath("$.data.kinshipTermOverrides").isEmpty());
    }

    @Test
    void persistedSettingsDriveKinshipSnapshotDescriptionsAndBothDirections() throws Exception {
        var grandparent = newMember(tree, "Grandparent");
        var mother = newMember(tree, "Mother");
        mother.setGender(Gender.FEMALE);
        mother.setDateOfBirth(LocalDate.of(1980, 1, 1));
        mother = members.saveAndFlush(mother);
        var uncle = newMember(tree, "Uncle");
        uncle.setGender(Gender.MALE);
        uncle.setDateOfBirth(LocalDate.of(1970, 1, 1));
        uncle = members.saveAndFlush(uncle);
        parent(grandparent, mother, ParentRole.FATHER);
        parent(grandparent, uncle, ParentRole.FATHER);
        parent(mother, member, ParentRole.MOTHER);

        update(
                        owner,
                        json.writeValueAsString(
                                Map.of(
                                        "expectedVersion",
                                        0,
                                        "kinshipPolicy",
                                        "PARENT_ORDER",
                                        "kinshipVocabulary",
                                        "SOUTHERN",
                                        "kinshipJuniorAddress",
                                        "CON",
                                        "kinshipTermOverrides",
                                        Map.of("MATERNAL_OLDER_BROTHER", "cậu Hai"))))
                .andExpect(status().isOk());

        kinship(member, uncle)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("RESOLVED"))
                .andExpect(jsonPath("$.data.graphVersion").value(1))
                .andExpect(
                        jsonPath("$.data.ruleSetVersion").value("vn-parent_order-southern-con-v6"))
                .andExpect(jsonPath("$.data.kinshipVocabulary").value("SOUTHERN"))
                .andExpect(jsonPath("$.data.kinshipJuniorAddress").value("CON"))
                .andExpect(jsonPath("$.data.relations[0].basis").value("BIOLOGICAL"))
                .andExpect(jsonPath("$.data.relations[0].fromSide").value("MATERNAL"))
                .andExpect(
                        jsonPath("$.data.relations[0].fromCallsTo").value("cậu Hai (anh của mẹ)"))
                .andExpect(jsonPath("$.data.relations[0].toCallsFrom").value("con"))
                .andExpect(jsonPath("$.data.relations[0].fromToDescription").value("anh của mẹ"))
                .andExpect(jsonPath("$.data.relations[0].toFromDescription").value("cháu"))
                .andExpect(jsonPath("$.data.relations[0].paths[0].edgeIds.length()").value(3));
        kinship(uncle, member)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.relations[0].fromCallsTo").value("con"))
                .andExpect(
                        jsonPath("$.data.relations[0].toCallsFrom").value("cậu Hai (anh của mẹ)"))
                .andExpect(jsonPath("$.data.relations[0].fromToDescription").value("cháu"))
                .andExpect(jsonPath("$.data.relations[0].toFromDescription").value("anh của mẹ"));
    }

    @Test
    void allExpandedTermsPersistAndCanBeCleared() throws Exception {
        var terms = new java.util.LinkedHashMap<String, String>();
        for (KinshipTerm term : KinshipTerm.values()) terms.put(term.name(), "Cách gọi riêng");
        assertThat(terms).hasSize(65);
        update(owner, json.writeValueAsString(Map.of("expectedVersion", 0, "kinshipTermOverrides", terms)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.kinshipTermOverrides.FATHER").value("Cách gọi riêng"));
        assertThat(overrideCount()).isEqualTo(65);
        read(owner).andExpect(jsonPath("$.data.kinshipTermOverrides.WIFE_YOUNGER_SISTER").value("Cách gọi riêng"));
        update(owner, "{\"expectedVersion\":1,\"kinshipTermOverrides\":{}}").andExpect(status().isOk());
        assertThat(overrideCount()).isZero();
    }

    @Test
    void parentAndChildCustomWordsReachBothQueryDirectionsWithoutChangingProof() throws Exception {
        var father = newMember(tree, "Father");
        father.setGender(Gender.MALE);
        members.saveAndFlush(father);
        member.setGender(Gender.FEMALE);
        members.saveAndFlush(member);
        parent(father, member, ParentRole.FATHER);
        update(owner, json.writeValueAsString(Map.of("expectedVersion", 0,
                "kinshipTermOverrides", Map.of("FATHER", "ba", "DAUGHTER", "con gái yêu"))))
                .andExpect(status().isOk());
        kinship(member, father).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.relations[0].fromCallsTo").value("ba"))
                .andExpect(jsonPath("$.data.relations[0].toCallsFrom").value("con gái yêu"))
                .andExpect(jsonPath("$.data.relations[0].fromToDescription").value("cha"));
        kinship(father, member).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.relations[0].fromCallsTo").value("con gái yêu"))
                .andExpect(jsonPath("$.data.relations[0].toCallsFrom").value("ba"));
        update(reader, "{\"expectedVersion\":1,\"kinshipTermOverrides\":{\"FATHER\":\"khác\"}}")
                .andExpect(status().isForbidden());
        update(owner, "{\"expectedVersion\":0,\"kinshipTermOverrides\":{}}").andExpect(status().isConflict());
    }


    private static Stream<String> invalidChanges() {
        return Stream.of(
                "\"kinshipVocabulary\":null",
                "\"kinshipJuniorAddress\":null",
                "\"kinshipTermOverrides\":null",
                "\"kinshipVocabulary\":\"UNKNOWN\"",
                "\"kinshipJuniorAddress\":\"UNKNOWN\"",
                "\"kinshipVocabulary\":0",
                "\"kinshipJuniorAddress\":1",
                "\"kinshipVocabulary\":\"1\"",
                "\"kinshipJuniorAddress\":\"0\"",
                "\"kinshipVocabulary\":true",
                "\"kinshipJuniorAddress\":false",
                "\"kinshipTermOverrides\":false",
                "\"kinshipTermOverrides\":{\"UNKNOWN\":\"bác\"}",
                "\"kinshipTermOverrides\":{\"PATERNAL_OLDER_SISTER\":\" \"}",
                "\"kinshipTermOverrides\":{\"PATERNAL_OLDER_SISTER\":null}",
                "\"kinshipTermOverrides\":{\"PATERNAL_OLDER_SISTER\":99}",
                "\"kinshipTermOverrides\":{\"PATERNAL_OLDER_SISTER\":true}",
                "\"kinshipTermOverrides\":{\"PATERNAL_OLDER_SISTER\":\"<o>\"}",
                "\"kinshipTermOverrides\":{\"PATERNAL_OLDER_SISTER\":\"o\\n\"}",
                "\"kinshipTermOverrides\":{\"PATERNAL_OLDER_SISTER\":\"" + "a".repeat(41) + "\"}");
    }

    private ResultActions update(User user, String body) throws Exception {
        return mvc.perform(
                patch("/api/v1/family-trees/" + tree.getId() + "/settings")
                        .header("Authorization", bearer(user))
                        .contentType("application/json")
                        .content(body));
    }

    private ResultActions read(User user) throws Exception {
        return mvc.perform(
                get("/api/v1/family-trees/" + tree.getId()).header("Authorization", bearer(user)));
    }

    private int overrideCount() {
        return jdbc.queryForObject(
                "select count(*) from family_tree_kinship_terms where tree_id = ?",
                Integer.class,
                tree.getId());
    }

    private ResultActions kinship(FamilyMember from, FamilyMember to) throws Exception {
        return mvc.perform(
                get("/api/v1/family-trees/" + tree.getId() + "/kinship")
                        .header("Authorization", bearer(reader))
                        .param("fromMemberId", from.getId().toString())
                        .param("toMemberId", to.getId().toString())
                        .param("mode", "BLOOD"));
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

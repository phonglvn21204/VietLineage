package com.company.project.module.familytree.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.company.project.module.clan.enums.MembershipStatus;
import com.company.project.module.familytree.GenealogyTestFixture;
import com.company.project.module.familytree.entity.FamilyMember;
import com.company.project.module.familytree.entity.FamilyRelationship;
import com.company.project.module.familytree.entity.FamilyTree;
import com.company.project.module.familytree.enums.GenealogyVisibility;
import com.company.project.module.familytree.enums.ParentRole;
import com.company.project.module.familytree.enums.ParentageKind;
import com.company.project.module.familytree.enums.RelationshipStatus;
import com.company.project.module.familytree.enums.RelationshipType;
import com.company.project.module.familytree.repository.FamilyRelationshipRepository;
import com.company.project.module.user.entity.User;
import com.fasterxml.jackson.databind.JsonNode;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.LinkedHashMap;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;

@SpringBootTest
@AutoConfigureMockMvc
class ConsanguinityIntegrationTest extends GenealogyTestFixture {
    @Autowired FamilyRelationshipRepository relationships;
    private User owner, reader;
    private FamilyTree tree;

    @BeforeEach
    void setup() {
        owner = newUser();
        reader = newUser();
        var clan = newClan(owner);
        membership(reader, clan, MembershipStatus.ACTIVE);
        tree = newTree(clan);
    }

    @Test
    void blocksCurrentCousinPartnershipAndExplainsEvidence() throws Exception {
        var ancestor = newMember(tree, "Ancestor");
        var first = newMember(tree, "First child");
        var second = newMember(tree, "Second child");
        var cousinA = newMember(tree, "Cousin A");
        var cousinB = newMember(tree, "Cousin B");
        parent(ancestor, first);
        parent(ancestor, second);
        parent(first, cousinA);
        parent(second, cousinB);
        var assessment = assess(reader, cousinA, cousinB);
        assertThat(assessment.path("status").asText()).isEqualTo("PROHIBITED_THREE_GENERATIONS");
        assertThat(assessment.path("commonAncestorId").asLong()).isEqualTo(ancestor.getId());
        assertThat(assessment.path("fromPath").size()).isEqualTo(3);
        var response = mvc.perform(post(route("/relationships"))
                .header("Authorization", bearer(owner)).contentType("application/json")
                .content(json.writeValueAsString(partnership(cousinA, cousinB, "ACTIVE"))))
                .andExpect(status().isConflict()).andReturn().getResponse();
        assertThat(response.getContentAsString(StandardCharsets.UTF_8)).contains("CONSANGUINITY_PROHIBITED");
    }

    @Test
    void historicalPartnershipIsRecordedWithWarning() throws Exception {
        var parent = newMember(tree, "Parent");
        var child = newMember(tree, "Child");
        parent(parent, child);
        var response = mvc.perform(post(route("/relationships"))
                .header("Authorization", bearer(owner)).contentType("application/json")
                .content(json.writeValueAsString(historicalPartnership(parent, child))))
                .andExpect(status().isCreated()).andReturn().getResponse();
        assertThat(json.readTree(response.getContentAsString(StandardCharsets.UTF_8))
                .path("data").path("warnings").toString()).contains("PROHIBITED_DIRECT_BLOOD");
    }

    @Test
    void endedLabelWithoutPastEndDateCannotBypassGuard() throws Exception {
        var parent = newMember(tree, "Parent");
        var child = newMember(tree, "Child");
        parent(parent, child);
        mvc.perform(post(route("/relationships"))
                .header("Authorization", bearer(owner)).contentType("application/json")
                .content(json.writeValueAsString(partnership(parent, child, "ENDED"))))
                .andExpect(status().isConflict());
    }

    @Test
    void hiddenBiologicalProofIsNotRevealedToReader() throws Exception {
        var parent = newMember(tree, "Hidden parent");
        var first = newMember(tree, "First");
        var second = newMember(tree, "Second");
        parent(parent, first);
        parent(parent, second);
        parent.setVisibility(GenealogyVisibility.RESTRICTED);
        members.saveAndFlush(parent);
        assertThat(assess(reader, first, second).path("status").asText()).isEqualTo("UNDETERMINED");
        assertThat(assess(owner, first, second).path("status").asText())
                .isEqualTo("PROHIBITED_THREE_GENERATIONS");
    }

    @Test
    void acceptedSiblingAssertionRequiresReviewBeforeNewPartnership() throws Exception {
        var first = newMember(tree, "First");
        var second = newMember(tree, "Second");
        relationships.saveAndFlush(FamilyRelationship.builder().familyTree(tree)
                .fromMember(first).toMember(second)
                .relationshipType(RelationshipType.SIBLING_ASSERTION)
                .status(RelationshipStatus.ACCEPTED).sourceNote("Family register assertion")
                .canonicalKey("SIBLING_ASSERTION:" + first.getId() + ":" + second.getId())
                .build());
        assertThat(assess(owner, first, second).path("status").asText())
                .isEqualTo("REVIEW_REQUIRED_ASSERTION");
        var response = mvc.perform(post(route("/relationships"))
                .header("Authorization", bearer(owner)).contentType("application/json")
                .content(json.writeValueAsString(partnership(first, second, "ACTIVE"))))
                .andExpect(status().isConflict()).andReturn().getResponse();
        assertThat(response.getContentAsString(StandardCharsets.UTF_8)).contains("CONSANGUINITY_REVIEW_REQUIRED");
    }

    private Map<String, Object> historicalPartnership(FamilyMember from, FamilyMember to) {
        var data = new LinkedHashMap<>(partnership(from, to, "ACTIVE"));
        data.put("historicalRecordReason", "Owner attests this event occurred; register page 10");
        return data;
    }

    @Test
    void changingPartnershipEndpointsIsBlockedAndRollsBack() throws Exception {
        var first = newMember(tree, "First");
        var second = newMember(tree, "Second");
        var child = newMember(tree, "Child");
        parent(first, child);
        var created = create(partnership(first, second, "ACTIVE"));
        mvc.perform(patch(route("/relationships/" + created.path("id").asLong()))
                .header("Authorization", bearer(owner)).contentType("application/json")
                .content(json.writeValueAsString(Map.of("expectedVersion", created.path("version").asLong(),
                        "toMemberId", child.getId())))).andExpect(status().isConflict());
        var unchanged = relationships.findById(created.path("id").asLong()).orElseThrow();
        assertThat(unchanged.getToMember().getId()).isEqualTo(second.getId());
    }

    @Test
    void proposalCanBeRecordedButAcceptanceAndRestoreMustValidate() throws Exception {
        var first = newMember(tree, "First");
        var second = newMember(tree, "Second");
        parent(first, second);
        var payload = new LinkedHashMap<>(partnership(first, second, "ACTIVE"));
        payload.put("status", "PROPOSED");
        var draft = create(payload);
        assertThat(draft.path("warnings").toString()).contains("PROHIBITED_DIRECT_BLOOD");
        mvc.perform(patch(route("/relationships/" + draft.path("id").asLong()))
                .header("Authorization", bearer(owner)).contentType("application/json")
                .content("{\"expectedVersion\":0,\"status\":\"ACCEPTED\"}"))
                .andExpect(status().isConflict());
        var edge = relationships.findById(draft.path("id").asLong()).orElseThrow();
        edge.setStatus(RelationshipStatus.DISPUTED);
        relationships.saveAndFlush(edge);
        mvc.perform(patch(route("/relationships/" + edge.getId()))
                .header("Authorization", bearer(owner)).contentType("application/json")
                .content(json.writeValueAsString(Map.of("expectedVersion", edge.getVersion(), "status", "ACCEPTED"))))
                .andExpect(status().isConflict());
    }

    @Test
    void addingParentageWarnsButDoesNotDestroyRecordedPartnershipAndMetadataRemainsEditable() throws Exception {
        var first = newMember(tree, "First");
        var second = newMember(tree, "Second");
        var spouse = create(partnership(first, second, "ACTIVE"));
        var parentResponse = create(Map.of("fromMemberId", first.getId(), "toMemberId", second.getId(),
                "relationshipType", "PARENT_CHILD", "parentageKind", "ADOPTIVE", "parentRole", "FATHER",
                "sourceNote", "Adoption register", "episode", "adoption-1"));
        assertThat(parentResponse.path("affectedPartnerships").toString())
                .contains("PROHIBITED_ADOPTIVE_PARENT", spouse.path("id").asText());
        var updated = mvc.perform(patch(route("/relationships/" + spouse.path("id").asLong()))
                .header("Authorization", bearer(owner)).contentType("application/json")
                .content("{\"expectedVersion\":0,\"description\":\"Corrected register note\"}"))
                .andExpect(status().isOk()).andReturn().getResponse();
        assertThat(updated.getContentAsString()).contains("PROHIBITED_ADOPTIVE_PARENT");
        var listed = mvc.perform(get(route("/relationships")).header("Authorization", bearer(owner)))
                .andExpect(status().isOk()).andReturn().getResponse();
        assertThat(listed.getContentAsString()).contains("PROHIBITED_ADOPTIVE_PARENT");
    }

    @Test
    void datesAndEndedStateDoNotGrantHistoricalException() throws Exception {
        var first = newMember(tree, "First");
        var second = newMember(tree, "Second");
        parent(first, second);
        var data = new LinkedHashMap<>(partnership(first, second, "ENDED"));
        data.put("validUntil", Map.of("calendar", "SOLAR", "precision", "DAY",
                "qualifier", "EXACT", "year", 1990, "month", 1, "day", 1));
        mvc.perform(post(route("/relationships")).header("Authorization", bearer(owner))
                .contentType("application/json").content(json.writeValueAsString(data)))
                .andExpect(status().isConflict());
    }

    @Test
    void changingHistoricalPairRequiresExplicitReattestation() throws Exception {
        var first = newMember(tree, "First");
        var second = newMember(tree, "Second");
        var third = newMember(tree, "Third");
        parent(first, second);
        parent(first, third);
        var created = create(historicalPartnership(first, second));
        mvc.perform(patch(route("/relationships/" + created.path("id").asLong()))
                .header("Authorization", bearer(owner)).contentType("application/json")
                .content(json.writeValueAsString(Map.of("expectedVersion", 0, "toMemberId", third.getId()))))
                .andExpect(status().isConflict());
        mvc.perform(patch(route("/relationships/" + created.path("id").asLong()))
                .header("Authorization", bearer(owner)).contentType("application/json")
                .content(json.writeValueAsString(Map.of("expectedVersion", 0, "toMemberId", third.getId(),
                        "historicalRecordReason", "Owner confirms corrected historical identity"))))
                .andExpect(status().isOk());
        var read = mvc.perform(get(route("/relationships/" + created.path("id").asLong()))
                .header("Authorization", bearer(reader))).andExpect(status().isOk()).andReturn().getResponse();
        assertThat(read.getContentAsString()).doesNotContain("Owner confirms corrected historical identity");
    }

    private JsonNode create(Map<String, Object> payload) throws Exception {
        return json.readTree(mvc.perform(post(route("/relationships"))
                .header("Authorization", bearer(owner)).contentType("application/json")
                .content(json.writeValueAsString(payload))).andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString()).path("data");
    }

    private Map<String, Object> partnership(FamilyMember from, FamilyMember to, String state) {
        return Map.of("fromMemberId", from.getId(), "toMemberId", to.getId(),
                "relationshipType", "SPOUSE", "partnershipState", state,
                "sourceNote", "Historical or current source");
    }

    private JsonNode assess(User actor, FamilyMember from, FamilyMember to) throws Exception {
        return json.readTree(mvc.perform(get(route("/consanguinity"))
                .param("fromMemberId", from.getId().toString())
                .param("toMemberId", to.getId().toString())
                .header("Authorization", bearer(actor)))
                .andExpect(status().isOk()).andReturn().getResponse()
                .getContentAsString(StandardCharsets.UTF_8)).path("data");
    }

    private String route(String suffix) {
        return "/api/v1/family-trees/" + tree.getId() + suffix;
    }

    private void parent(FamilyMember from, FamilyMember to) {
        relationships.saveAndFlush(FamilyRelationship.builder().familyTree(tree)
                .fromMember(from).toMember(to).relationshipType(RelationshipType.PARENT_CHILD)
                .parentageKind(ParentageKind.BIOLOGICAL).parentRole(ParentRole.FATHER)
                .status(RelationshipStatus.ACCEPTED).sourceNote("Family register")
                .canonicalKey("PARENT_CHILD:" + from.getId() + ":" + to.getId() + ":BIOLOGICAL")
                .build());
    }
}

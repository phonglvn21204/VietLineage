package com.company.project.module.familytree.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.company.project.module.clan.enums.MembershipStatus;
import com.company.project.module.familytree.GenealogyTestFixture;
import com.company.project.module.familytree.entity.FamilyMember;
import com.company.project.module.familytree.entity.FamilyRelationship;
import com.company.project.module.familytree.entity.FamilyTree;
import com.company.project.module.familytree.enums.Gender;
import com.company.project.module.familytree.enums.GenealogyVisibility;
import com.company.project.module.familytree.enums.ParentRole;
import com.company.project.module.familytree.enums.ParentageKind;
import com.company.project.module.familytree.enums.RelationshipStatus;
import com.company.project.module.familytree.enums.RelationshipType;
import com.company.project.module.familytree.repository.FamilyRelationshipRepository;
import com.company.project.module.user.entity.User;
import com.fasterxml.jackson.databind.JsonNode;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.List;
import java.util.stream.StreamSupport;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;

@SpringBootTest
@AutoConfigureMockMvc
class ArchivedGraphConnectorIntegrationTest extends GenealogyTestFixture {
    @Autowired FamilyRelationshipRepository relationships;
    private User owner, reader;
    private FamilyTree tree;
    private FamilyMember root, middle, child;

    @BeforeEach
    void setup() {
        owner = newUser();
        reader = newUser();
        var clan = newClan(owner);
        membership(reader, clan, MembershipStatus.ACTIVE);
        tree = newTree(clan);
        root = newMember(tree, "Root");
        middle = newMember(tree, "Private archived name");
        middle.setGender(Gender.MALE);
        middle.setDateOfBirth(LocalDate.of(1950, 2, 3));
        middle.setAvatarUrl("https://example.test/private-archived.jpg");
        middle.setArchived(true);
        middle = members.saveAndFlush(middle);
        child = newMember(tree, "Child");
        parent(root, middle);
        parent(middle, child);
    }

    @Test
    void wholeTreeKeepsRealEdgesAndRedactsConnectorForOwnerAndReader() throws Exception {
        for (User actor : List.of(owner, reader)) {
            var data = graph(actor, "");
            assertThat(ids(data, "nodes")).containsExactly(root.getId(), middle.getId(), child.getId());
            assertThat(ids(data, "edges")).hasSize(2);
            assertRedacted(node(data, middle));
            assertThat(data.toString()).doesNotContain("Private archived name", "private-archived.jpg", "1950");
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"ANCESTORS", "DESCENDANTS", "FAMILY"})
    void focusedTraversalCrossesArchivedNodeWithoutInventingAnEdge(String direction) throws Exception {
        long focus = direction.equals("ANCESTORS") ? child.getId() : root.getId();
        var data = graph(reader, "?focusMemberId=" + focus + "&direction=" + direction + "&depth=2");
        assertThat(ids(data, "nodes")).containsExactlyInAnyOrder(root.getId(), middle.getId(), child.getId());
        assertThat(ids(data, "edges")).hasSize(2);
        assertRedacted(node(data, middle));
        assertThat(data.path("edges").findValues("fromMemberId").stream().map(JsonNode::longValue))
                .containsExactlyInAnyOrder(root.getId(), middle.getId());
        assertRedacted(node(graph(reader, "?focusMemberId=" + middle.getId() + "&depth=0"), middle));
    }

    @Test
    void restrictedConnectorRemainsHiddenOutsideOwnerScope() throws Exception {
        middle.setVisibility(GenealogyVisibility.RESTRICTED);
        middle = members.saveAndFlush(middle);
        var data = graph(reader, "?focusMemberId=" + root.getId() + "&direction=DESCENDANTS&depth=3");
        assertThat(ids(data, "nodes")).containsExactly(root.getId());
        assertThat(ids(data, "edges")).isEmpty();
        assertThat(data.path("hasMore").booleanValue()).isFalse();
        mvc.perform(get(route() + "?focusMemberId=" + middle.getId()).header("Authorization", bearer(reader)))
                .andExpect(status().isNotFound());
        assertRedacted(node(graph(owner, ""), middle));
    }

    @ParameterizedTest
    @ValueSource(strings = {"erasure", "removed", "merged"})
    void privacyRemovedAndMergedProfilesNeverBridgeEvenForOwner(String reason) throws Exception {
        if (reason.equals("erasure")) {
            middle.setErasurePending(true);
        } else if (reason.equals("removed")) {
            middle.setDirectIdentifiersRemoved(true);
        } else {
            middle.setMergedInto(root);
        }
        middle = members.saveAndFlush(middle);
        for (User actor : List.of(owner, reader)) {
            assertThat(ids(graph(actor, ""), "nodes")).doesNotContain(middle.getId());
            var focused = graph(actor, "?focusMemberId=" + root.getId() + "&direction=DESCENDANTS&depth=3");
            assertThat(ids(focused, "nodes")).containsExactly(root.getId());
            assertThat(ids(focused, "edges")).isEmpty();
            mvc.perform(get(route() + "?focusMemberId=" + middle.getId()).header("Authorization", bearer(actor)))
                    .andExpect(status().isNotFound());
        }
    }

    @Test
    void limitsRemainExplicitAndIncludeArchivedDoesNotRevealPrivateGraphFields() throws Exception {
        var limited = graph(reader, "?maxNodes=2&maxEdges=1");
        assertThat(ids(limited, "nodes")).hasSize(2);
        assertThat(limited.path("limitReached").booleanValue()).isTrue();
        assertRedacted(node(limited, middle));
        assertRedacted(node(graph(owner, "?includeArchived=true"), middle));
        mvc.perform(get(route()).param("includeArchived", "true").header("Authorization", bearer(reader)))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/family-members/" + middle.getId()).header("Authorization", bearer(reader)))
                .andExpect(status().isNotFound());
        mvc.perform(get("/api/v1/family-trees/" + tree.getId() + "/kinship")
                .param("fromMemberId", middle.getId().toString()).param("toMemberId", child.getId().toString())
                .header("Authorization", bearer(reader))).andExpect(status().isNotFound());
    }

    @Test
    void restoringProfileUpdatesVersionAndBothGraphFormatsWithoutChangingEdges() throws Exception {
        var before = graph(owner, "");
        mvc.perform(post("/api/v1/family-trees/" + tree.getId() + "/members/" + middle.getId() + "/restore")
                .header("Authorization", bearer(owner)).contentType(MediaType.APPLICATION_JSON)
                .content("{\"expectedVersion\":" + middle.getVersion() + "}"))
                .andExpect(status().isOk());
        var restored = graph(reader, "");
        assertThat(restored.path("version").longValue()).isGreaterThan(before.path("version").longValue());
        assertThat(ids(restored, "edges")).isEqualTo(ids(before, "edges"));
        assertThat(node(restored, middle).path("fullName").asText()).isEqualTo("Private archived name");
        assertThat(node(restored, middle).path("archived").booleanValue()).isFalse();
        var branch = json.readTree(mvc.perform(get("/api/v1/family-trees/" + tree.getId() + "/branch-graph")
                .header("Authorization", bearer(reader))).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8)).path("data").path("graph");
        assertThat(node(branch, middle)).isEqualTo(node(restored, middle));
    }

    private void assertRedacted(JsonNode node) {
        assertThat(node.path("fullName").asText()).isEqualTo("Hồ sơ đã lưu trữ");
        assertThat(node.path("archived").booleanValue()).isTrue();
        for (String field : List.of("gender", "lifeStatus", "birthYear", "earliestBirth", "latestBirth",
                "earliestDeath", "latestDeath", "mergedIntoId", "avatarUrl")) {
            assertThat(node.path(field).isNull()).as(field).isTrue();
        }
    }

    private JsonNode graph(User actor, String query) throws Exception {
        return json.readTree(mvc.perform(get(route() + query).header("Authorization", bearer(actor)))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8))
                .path("data");
    }

    private List<Long> ids(JsonNode data, String field) {
        return StreamSupport.stream(data.path(field).spliterator(), false).map(n -> n.path("id").longValue()).toList();
    }

    private JsonNode node(JsonNode data, FamilyMember member) {
        return StreamSupport.stream(data.path("nodes").spliterator(), false)
                .filter(n -> n.path("id").longValue() == member.getId()).findFirst().orElseThrow();
    }

    private String route() {
        return "/api/v1/family-trees/" + tree.getId() + "/graph";
    }

    private void parent(FamilyMember from, FamilyMember to) {
        relationships.saveAndFlush(FamilyRelationship.builder().familyTree(tree).fromMember(from).toMember(to)
                .relationshipType(RelationshipType.PARENT_CHILD).parentageKind(ParentageKind.BIOLOGICAL)
                .parentRole(ParentRole.FATHER).status(RelationshipStatus.ACCEPTED)
                .sourceNote("Synthetic archived test")
                .canonicalKey("PARENT_CHILD:" + from.getId() + ":" + to.getId() + ":BIOLOGICAL").build());
    }
}

package com.company.project.module.familytree.controller;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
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
import com.company.project.module.familytree.enums.ParentRole;
import com.company.project.module.familytree.enums.ParentageKind;
import com.company.project.module.familytree.enums.RelationshipStatus;
import com.company.project.module.familytree.enums.RelationshipType;
import com.company.project.module.familytree.repository.FamilyRelationshipRepository;
import com.company.project.module.user.entity.User;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.ResultActions;

import java.util.Map;

@SpringBootTest
@AutoConfigureMockMvc
class SiblingOrderIntegrationTest extends GenealogyTestFixture {
    @Autowired FamilyRelationshipRepository relationships;
    User owner, reader;
    FamilyTree tree;
    FamilyMember p, a, b;

    @BeforeEach
    void setup() {
        owner = newUser();
        reader = newUser();
        var clan = newClan(owner);
        membership(reader, clan, MembershipStatus.ACTIVE);
        tree = newTree(clan);
        p = newMember(tree, "Parent");
        a = newMember(tree, "A");
        b = newMember(tree, "B");
        parent(a);
        parent(b);
    }

    @Test
    void settingsOwnerAndVersionProtected() throws Exception {
        mvc.perform(
                        patch("/api/v1/family-trees/" + tree.getId() + "/settings")
                                .header("Authorization", bearer(reader))
                                .contentType("application/json")
                                .content(
                                        "{\"expectedVersion\":0,\"kinshipPolicy\":\"PARENT_ORDER\"}"))
                .andExpect(status().isForbidden());
        mvc.perform(
                        patch("/api/v1/family-trees/" + tree.getId() + "/settings")
                                .header("Authorization", bearer(owner))
                                .contentType("application/json")
                                .content(
                                        "{\"expectedVersion\":0,\"kinshipPolicy\":\"PARENT_ORDER\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.version").value(1));
        mvc.perform(
                        patch("/api/v1/family-trees/" + tree.getId() + "/settings")
                                .header("Authorization", bearer(owner))
                                .contentType("application/json")
                                .content("{\"expectedVersion\":0,\"kinshipPolicy\":\"AGE_ORDER\"}"))
                .andExpect(status().isConflict());
    }

    @Test
    void orderHasSourceAndIsScopedToParent() throws Exception {
        create(a, b, owner, "MEMBERS_ONLY").andExpect(status().isCreated());
        mvc.perform(get(route()).header("Authorization", bearer(reader)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalElements").value(1))
                .andExpect(jsonPath("$.data.content[0].sourceNote").doesNotExist());
        create(b, a, owner, "MEMBERS_ONLY").andExpect(status().isConflict());
        create(a, b, owner, "MEMBERS_ONLY").andExpect(status().isConflict());
    }

    @Test
    void restrictedOrderDoesNotLeakIntoReaderListOrInference() throws Exception {
        create(a, b, owner, "RESTRICTED").andExpect(status().isCreated());
        mvc.perform(get(route()).header("Authorization", bearer(reader)))
                .andExpect(jsonPath("$.data.totalElements").value(0));
        mvc.perform(
                        get("/api/v1/family-trees/" + tree.getId() + "/kinship")
                                .header("Authorization", bearer(reader))
                                .param("fromMemberId", a.getId().toString())
                                .param("toMemberId", b.getId().toString()))
                .andExpect(
                        jsonPath("$.data.relations[0].fromCallsTo")
                                .value("người cùng cha/mẹ được ghi nhận"));
    }

    @Test
    void ownerOnlyAndForeignOrUnrelatedChildRejected() throws Exception {
        create(a, b, reader, "MEMBERS_ONLY").andExpect(status().isForbidden());
        create(a, newMember(tree, "Unrelated"), owner, "MEMBERS_ONLY")
                .andExpect(status().isConflict());
        create(a, newMember(newTree(newClan(owner)), "Foreign"), owner, "MEMBERS_ONLY")
                .andExpect(status().isNotFound());
    }

    @Test
    void deleteRequiresVersion() throws Exception {
        var response =
                create(a, b, owner, "MEMBERS_ONLY").andReturn().getResponse().getContentAsString();
        long id = json.readTree(response).at("/data/id").asLong();
        mvc.perform(
                        delete(route() + "/" + id)
                                .header("Authorization", bearer(owner))
                                .param("expectedVersion", "1"))
                .andExpect(status().isConflict());
        mvc.perform(
                        delete(route() + "/" + id)
                                .header("Authorization", bearer(owner))
                                .param("expectedVersion", "0"))
                .andExpect(status().isNoContent());
    }

    private String route() {
        return "/api/v1/family-trees/" + tree.getId() + "/sibling-orders";
    }

    private ResultActions create(FamilyMember x, FamilyMember y, User user, String visibility)
            throws Exception {
        return mvc.perform(
                post(route())
                        .header("Authorization", bearer(user))
                        .contentType("application/json")
                        .content(
                                json.writeValueAsString(
                                        Map.of(
                                                "parentId",
                                                p.getId(),
                                                "olderMemberId",
                                                x.getId(),
                                                "youngerMemberId",
                                                y.getId(),
                                                "sourceNote",
                                                "Nguồn gia đình",
                                                "visibility",
                                                visibility))));
    }

    private void parent(FamilyMember c) {
        relationships.saveAndFlush(
                FamilyRelationship.builder()
                        .familyTree(tree)
                        .fromMember(p)
                        .toMember(c)
                        .relationshipType(RelationshipType.PARENT_CHILD)
                        .parentageKind(ParentageKind.BIOLOGICAL)
                        .parentRole(ParentRole.FATHER)
                        .status(RelationshipStatus.ACCEPTED)
                        .sourceNote("fixture")
                        .canonicalKey("PARENT_CHILD:" + p.getId() + ":" + c.getId() + ":BIOLOGICAL")
                        .build());
    }
}

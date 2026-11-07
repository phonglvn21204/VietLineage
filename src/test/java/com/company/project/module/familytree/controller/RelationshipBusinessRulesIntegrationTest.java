package com.company.project.module.familytree.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.company.project.module.clan.enums.MembershipStatus;
import com.company.project.module.familytree.GenealogyTestFixture;
import com.company.project.module.familytree.entity.FamilyMember;
import com.company.project.module.familytree.entity.FamilyTree;
import com.company.project.module.familytree.enums.RelationshipType;
import com.company.project.module.user.entity.User;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import com.company.project.module.familytree.repository.FamilyRelationshipRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;

import java.util.HashMap;
import java.util.Map;

@SpringBootTest
@AutoConfigureMockMvc
class RelationshipBusinessRulesIntegrationTest extends GenealogyTestFixture {
    @Autowired private FamilyRelationshipRepository relationships;

    private User owner;
    private FamilyTree tree;
    private FamilyMember father, mother, child, stranger;

    @BeforeEach
    void setup() {
        owner = newUser();
        var clan = newClan(owner);
        tree = newTree(clan);
        father = newMember(tree, "Father");
        mother = newMember(tree, "Mother");
        child = newMember(tree, "Child");
        stranger = newMember(tree, "Stranger");
    }

    private String route() {
        return "/api/v1/family-trees/" + tree.getId() + "/relationships";
    }

    @Test
    void createSpouse_withoutPartnershipState_fails400() throws Exception {
        Map<String, Object> req = new HashMap<>();
        req.put("fromMemberId", father.getId());
        req.put("toMemberId", mother.getId());
        req.put("relationshipType", "SPOUSE");
        req.put("sourceNote", "Wedding register");

        mvc.perform(post(route())
                        .header("Authorization", bearer(owner))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(req)))
                .andExpect(status().isBadRequest());
    }

    @Test
    void createSpouse_withPartnershipState_success201() throws Exception {
        Map<String, Object> req = new HashMap<>();
        req.put("fromMemberId", father.getId());
        req.put("toMemberId", mother.getId());
        req.put("relationshipType", "SPOUSE");
        req.put("partnershipState", "ACTIVE");
        req.put("sourceNote", "Wedding register");

        mvc.perform(post(route())
                        .header("Authorization", bearer(owner))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(req)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.partnershipState").value("ACTIVE"));
    }

    @Test
    void createBiologicalChild_withoutOtherParentId_fails400() throws Exception {
        Map<String, Object> req = new HashMap<>();
        req.put("fromMemberId", father.getId());
        req.put("toMemberId", child.getId());
        req.put("relationshipType", "PARENT_CHILD");
        req.put("parentageKind", "BIOLOGICAL");
        req.put("parentRole", "FATHER");
        req.put("sourceNote", "Birth cert");

        mvc.perform(post(route())
                        .header("Authorization", bearer(owner))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(req)))
                .andExpect(status().isBadRequest());
    }

    @Test
    void createBiologicalChild_withoutSpouseRelation_fails400() throws Exception {
        Map<String, Object> req = new HashMap<>();
        req.put("fromMemberId", father.getId());
        req.put("toMemberId", child.getId());
        req.put("otherParentId", mother.getId()); // Mother exists but father and mother are not married yet
        req.put("relationshipType", "PARENT_CHILD");
        req.put("parentageKind", "BIOLOGICAL");
        req.put("parentRole", "FATHER");
        req.put("sourceNote", "Birth cert");

        mvc.perform(post(route())
                        .header("Authorization", bearer(owner))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(req)))
                .andExpect(status().isBadRequest());
    }

    @Test
    void createBiologicalChild_withSpouseRelation_success201_andAutoLinksBothParents() throws Exception {
        // 1. Establish spouse relation between father and mother
        Map<String, Object> spouseReq = new HashMap<>();
        spouseReq.put("fromMemberId", father.getId());
        spouseReq.put("toMemberId", mother.getId());
        spouseReq.put("relationshipType", "SPOUSE");
        spouseReq.put("partnershipState", "ACTIVE");
        spouseReq.put("sourceNote", "Marriage");
        mvc.perform(post(route())
                        .header("Authorization", bearer(owner))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(spouseReq)))
                .andExpect(status().isCreated());

        // 2. Add biological child with otherParentId = mother
        Map<String, Object> childReq = new HashMap<>();
        childReq.put("fromMemberId", father.getId());
        childReq.put("toMemberId", child.getId());
        childReq.put("otherParentId", mother.getId());
        childReq.put("relationshipType", "PARENT_CHILD");
        childReq.put("parentageKind", "BIOLOGICAL");
        childReq.put("parentRole", "FATHER");
        childReq.put("sourceNote", "Birth cert");

        mvc.perform(post(route())
                        .header("Authorization", bearer(owner))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(childReq)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.fromMemberId").value(father.getId()))
                .andExpect(jsonPath("$.data.toMemberId").value(child.getId()));

        // 3. Verify that both father-child and mother-child relations exist in repository
        var edges = relationships.findByFamilyTreeIdAndStatus(tree.getId(), com.company.project.module.familytree.enums.RelationshipStatus.ACCEPTED);
        boolean fatherChild = edges.stream().anyMatch(e -> e.getRelationshipType() == RelationshipType.PARENT_CHILD
                && e.getFromMember().getId().equals(father.getId()) && e.getToMember().getId().equals(child.getId()));
        boolean motherChild = edges.stream().anyMatch(e -> e.getRelationshipType() == RelationshipType.PARENT_CHILD
                && e.getFromMember().getId().equals(mother.getId()) && e.getToMember().getId().equals(child.getId()));

        assertThat(fatherChild).isTrue();
        assertThat(motherChild).isTrue();
    }

    @Test
    void createAdoptiveChild_withoutSpouseOrOtherParent_success201() throws Exception {
        // Con nuôi (ADOPTIVE) không bắt buộc phải có vợ chồng hay otherParentId
        Map<String, Object> req = new HashMap<>();
        req.put("fromMemberId", stranger.getId());
        req.put("toMemberId", child.getId());
        req.put("relationshipType", "PARENT_CHILD");
        req.put("parentageKind", "ADOPTIVE");
        req.put("parentRole", "FATHER");
        req.put("episode", "first-adoption");
        req.put("sourceNote", "Adoption paper");

        mvc.perform(post(route())
                        .header("Authorization", bearer(owner))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(req)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.parentageKind").value("ADOPTIVE"));
    }
}

package com.company.project.module.familytree.controller;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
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

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

@SpringBootTest
@AutoConfigureMockMvc
class FamilyMemberGraphFilterIntegrationTest extends GenealogyTestFixture {
    @Autowired FamilyRelationshipRepository edges;
    User owner, reader;
    FamilyTree tree;
    FamilyMember root, a, b, c;

    @BeforeEach
    void setup() {
        owner = newUser();
        reader = newUser();
        var clan = newClan(owner);
        membership(reader, clan, MembershipStatus.ACTIVE);
        tree = newTree(clan);
        root = newMember(tree, "Root");
        a = newMember(tree, "A");
        b = newMember(tree, "B");
        c = newMember(tree, "C");
        parent(root, a, ParentRole.FATHER);
        parent(a, b, ParentRole.FATHER);
        parent(root, c, ParentRole.FATHER);
    }

    @Test
    void descendantFilterAppliesBeforePagingAndCount() throws Exception {
        mvc.perform(
                        search().param("referenceMemberId", root.getId().toString())
                                .param("direction", "DESCENDANTS")
                                .param("size", "1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalElements").value(3))
                .andExpect(jsonPath("$.data.content.length()").value(1))
                .andExpect(jsonPath("$.data.completeness").value("SCOPE_COMPLETE"));
    }

    @Test
    void repeatedAncestorDistancesRemainVisibleInsteadOfUsingManualGeneration() throws Exception {
        parent(root, b, ParentRole.MOTHER);
        b.setGenerationLevel(99);
        members.saveAndFlush(b);
        mvc.perform(
                        search().param("rootMemberId", root.getId().toString())
                                .param("generationFrom", "2")
                                .param("generationTo", "2"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalElements").value(1))
                .andExpect(jsonPath("$.data.generationDistances['" + b.getId() + "'][0]").value(1))
                .andExpect(jsonPath("$.data.generationDistances['" + b.getId() + "'][1]").value(2));
    }

    @Test
    void hiddenIntermediateAndPrivateReferenceDoNotOpenScope() throws Exception {
        a.setVisibility(GenealogyVisibility.RESTRICTED);
        members.saveAndFlush(a);
        mvc.perform(
                        search().param("referenceMemberId", root.getId().toString())
                                .param("direction", "DESCENDANTS"))
                .andExpect(jsonPath("$.data.totalElements").value(1))
                .andExpect(jsonPath("$.data.content[0].id").value(c.getId()));
        mvc.perform(
                        search().param("referenceMemberId", a.getId().toString())
                                .param("direction", "ANCESTORS"))
                .andExpect(status().isNotFound());
    }

    @Test
    void kinshipTypeFilterUsesSameStructuralResult() throws Exception {
        mvc.perform(
                        search().param("referenceMemberId", root.getId().toString())
                                .param("relationType", "ANCESTOR"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalElements").value(1))
                .andExpect(jsonPath("$.data.content[0].id").value(b.getId()));
    }

    @Test
    void truncatedTraversalDoesNotClaimExactTotal() throws Exception {
        mvc.perform(
                        search().param("referenceMemberId", root.getId().toString())
                                .param("direction", "DESCENDANTS")
                                .param("maxDepth", "1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.completeness").value("LIMIT_REACHED"))
                .andExpect(jsonPath("$.data.totalElements").doesNotExist())
                .andExpect(jsonPath("$.data.scopedTotalElements").value(2));
    }

    @Test
    void invalidAndForeignReferenceRejected() throws Exception {
        mvc.perform(search().param("direction", "DESCENDANTS")).andExpect(status().isBadRequest());
        mvc.perform(search().param("rootMemberId", root.getId().toString()))
                .andExpect(status().isBadRequest());
        var foreign = newMember(newTree(newClan(owner)), "Foreign");
        mvc.perform(
                        search().param("referenceMemberId", foreign.getId().toString())
                                .param("direction", "DESCENDANTS"))
                .andExpect(status().isNotFound());
    }

    private MockHttpServletRequestBuilder search() {
        return get("/api/v1/family-trees/" + tree.getId() + "/members/search")
                .header("Authorization", bearer(reader));
    }

    private void parent(FamilyMember p, FamilyMember child, ParentRole role) {
        edges.saveAndFlush(
                FamilyRelationship.builder()
                        .familyTree(tree)
                        .fromMember(p)
                        .toMember(child)
                        .relationshipType(RelationshipType.PARENT_CHILD)
                        .parentageKind(ParentageKind.BIOLOGICAL)
                        .parentRole(role)
                        .status(RelationshipStatus.ACCEPTED)
                        .sourceNote("fixture")
                        .canonicalKey(
                                "PARENT_CHILD:" + p.getId() + ":" + child.getId() + ":BIOLOGICAL")
                        .build());
    }
}

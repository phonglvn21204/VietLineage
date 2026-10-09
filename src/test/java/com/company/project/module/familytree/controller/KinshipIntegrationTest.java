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
import org.springframework.test.web.servlet.ResultActions;

@SpringBootTest
@AutoConfigureMockMvc
class KinshipIntegrationTest extends GenealogyTestFixture {
    @Autowired FamilyRelationshipRepository relationships;
    private User owner, reader;
    private FamilyTree tree;
    private FamilyMember a, b, c;

    @BeforeEach
    void setup() {
        owner = newUser();
        reader = newUser();
        var clan = newClan(owner);
        tree = newTree(clan);
        membership(reader, clan, MembershipStatus.ACTIVE);
        a = newMember(tree, "A");
        b = newMember(tree, "B");
        c = newMember(tree, "C");
        parent(a, b);
        parent(b, c);
    }

    @Test
    void bothDirectionsIncludeCorrectLabelsAndSourcePath() throws Exception {
        query(a, c, reader)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("RESOLVED"))
                .andExpect(jsonPath("$.data.relations[0].type").value("ANCESTOR"))
                .andExpect(jsonPath("$.data.relations[0].fromCallsTo").value("cháu"))
                .andExpect(jsonPath("$.data.relations[0].toCallsFrom").value("ông nội"))
                .andExpect(jsonPath("$.data.relations[0].paths[0].edgeIds.length()").value(2));
        query(c, a, reader).andExpect(jsonPath("$.data.relations[0].fromCallsTo").value("ông nội"));
    }

    @Test
    void samePersonIsResolved() throws Exception {
        query(a, a, reader)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.relations[0].type").value("SAME_PERSON"));
    }

    @Test
    void hiddenIntermediateProducesUndeterminedNotAPathThroughPrivateData() throws Exception {
        b.setVisibility(GenealogyVisibility.RESTRICTED);
        members.saveAndFlush(b);
        query(a, c, reader)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("UNDETERMINED"))
                .andExpect(jsonPath("$.data.relations.length()").value(0));
        query(a, c, owner).andExpect(jsonPath("$.data.status").value("RESOLVED"));
        query(a, b, reader).andExpect(status().isNotFound());
    }

    @Test
    void depthLimitIsNotPresentedAsNoRelation() throws Exception {
        mvc.perform(
                        get(route())
                                .header("Authorization", bearer(reader))
                                .param("fromMemberId", a.getId().toString())
                                .param("toMemberId", c.getId().toString())
                                .param("maxDepth", "1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("SEARCH_LIMIT_REACHED"));
    }

    @Test
    void crossTreeOutsiderNoJwtAndInvalidQueryDenied() throws Exception {
        var foreign = newMember(newTree(newClan(reader)), "A");
        query(a, foreign, reader).andExpect(status().isNotFound());
        query(a, c, newUser()).andExpect(status().isNotFound());
        mvc.perform(
                        get(route())
                                .param("fromMemberId", a.getId().toString())
                                .param("toMemberId", c.getId().toString()))
                .andExpect(status().isUnauthorized());
        mvc.perform(
                        get(route())
                                .header("Authorization", bearer(reader))
                                .param("fromMemberId", a.getId().toString()))
                .andExpect(status().isBadRequest());
    }

    @Test
    void defaultTraversalStopsAtArchiveAndOwnerCanOptIn() throws Exception {
        b.setArchived(true);
        members.saveAndFlush(b);
        query(a, c, owner).andExpect(jsonPath("$.data.status").value("UNDETERMINED"));
        mvc.perform(
                        get(route())
                                .header("Authorization", bearer(owner))
                                .param("fromMemberId", a.getId().toString())
                                .param("toMemberId", c.getId().toString())
                                .param("includeArchived", "true"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("RESOLVED"));
    }

    private String route() {
        return "/api/v1/family-trees/" + tree.getId() + "/kinship";
    }

    private ResultActions query(FamilyMember from, FamilyMember to, User caller) throws Exception {
        return mvc.perform(
                get(route())
                        .header("Authorization", bearer(caller))
                        .param("fromMemberId", from.getId().toString())
                        .param("toMemberId", to.getId().toString()));
    }

    private void parent(FamilyMember p, FamilyMember child) {
        relationships.saveAndFlush(
                FamilyRelationship.builder()
                        .familyTree(tree)
                        .fromMember(p)
                        .toMember(child)
                        .relationshipType(RelationshipType.PARENT_CHILD)
                        .parentageKind(ParentageKind.BIOLOGICAL)
                        .parentRole(ParentRole.FATHER)
                        .status(RelationshipStatus.ACCEPTED)
                        .sourceNote("nguồn fixture")
                        .canonicalKey(
                                "PARENT_CHILD:" + p.getId() + ":" + child.getId() + ":BIOLOGICAL")
                        .build());
    }
}

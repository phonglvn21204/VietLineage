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

@SpringBootTest
@AutoConfigureMockMvc
class FamilyGraphIntegrationTest extends GenealogyTestFixture {
    @Autowired FamilyRelationshipRepository relationships;
    private User owner, reader;
    private FamilyTree tree;
    private FamilyMember root, a, b, c;

    @BeforeEach
    void setup() {
        owner = newUser();
        reader = newUser();
        var clan = newClan(owner);
        tree = newTree(clan);
        membership(reader, clan, MembershipStatus.ACTIVE);
        root = newMember(tree, "Gốc");
        a = newMember(tree, "A");
        b = newMember(tree, "B");
        c = newMember(tree, "C");
        parent(root, a, ParentRole.FATHER);
        parent(root, b, ParentRole.FATHER);
        parent(a, c, ParentRole.MOTHER);
    }

    @Test
    void focusDepthAndDirectionHaveExplicitScope() throws Exception {
        mvc.perform(
                        get(route())
                                .header("Authorization", bearer(reader))
                                .param("focusMemberId", root.getId().toString())
                                .param("direction", "DESCENDANTS")
                                .param("depth", "1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.nodes.length()").value(3))
                .andExpect(jsonPath("$.data.edges.length()").value(2))
                .andExpect(jsonPath("$.data.hasMore").value(true))
                .andExpect(jsonPath("$.data.completeness").value("SCOPE_COMPLETE"));
        mvc.perform(
                        get(route())
                                .header("Authorization", bearer(reader))
                                .param("focusMemberId", c.getId().toString())
                                .param("direction", "ANCESTORS")
                                .param("depth", "2"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.nodes.length()").value(3));
    }

    @Test
    void explicitNodeAndEdgeLimitsAreNeverSilentlyComplete() throws Exception {
        mvc.perform(
                        get(route())
                                .header("Authorization", bearer(reader))
                                .param("focusMemberId", root.getId().toString())
                                .param("maxNodes", "2"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.nodes.length()").value(2))
                .andExpect(jsonPath("$.data.limitReached").value(true));
        mvc.perform(get(route()).header("Authorization", bearer(reader)).param("maxEdges", "1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.edges.length()").value(1))
                .andExpect(jsonPath("$.data.limitReached").value(true));
    }

    @Test
    void hiddenIntermediateCannotConnectPublicEndpoints() throws Exception {
        a.setVisibility(GenealogyVisibility.RESTRICTED);
        members.saveAndFlush(a);
        mvc.perform(
                        get(route())
                                .header("Authorization", bearer(reader))
                                .param("focusMemberId", c.getId().toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.nodes.length()").value(1))
                .andExpect(jsonPath("$.data.edges.length()").value(0));
        mvc.perform(
                        get(route())
                                .header("Authorization", bearer(reader))
                                .param("focusMemberId", a.getId().toString()))
                .andExpect(status().isNotFound());
        mvc.perform(
                        get(route())
                                .header("Authorization", bearer(owner))
                                .param("focusMemberId", c.getId().toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.nodes.length()").value(4));
    }

    @Test
    void hiddenAndDisputedEdgesAreExcludedBeforeTraversal() throws Exception {
        var incoming =
                relationships.findAll().stream()
                        .filter(
                                e ->
                                        e.getFamilyTree() != null
                                                && e.getFamilyTree().getId().equals(tree.getId())
                                                && e.getToMember().getId().equals(c.getId()))
                        .findFirst()
                        .orElseThrow();
        incoming.setVisibility(GenealogyVisibility.RESTRICTED);
        relationships.saveAndFlush(incoming);
        mvc.perform(
                        get(route())
                                .header("Authorization", bearer(reader))
                                .param("focusMemberId", c.getId().toString()))
                .andExpect(jsonPath("$.data.edges.length()").value(0));
        incoming = relationships.findById(incoming.getId()).orElseThrow();
        incoming.setStatus(RelationshipStatus.DISPUTED);
        incoming.setCanonicalKey(null);
        relationships.saveAndFlush(incoming);
        mvc.perform(
                        get(route())
                                .header("Authorization", bearer(owner))
                                .param("focusMemberId", c.getId().toString()))
                .andExpect(jsonPath("$.data.edges.length()").value(0));
    }

    @Test
    void archiveRemainsRedactedConnectorByDefault() throws Exception {
        a.setArchived(true);
        members.saveAndFlush(a);
        mvc.perform(
                        get(route())
                                .header("Authorization", bearer(owner))
                                .param("focusMemberId", a.getId().toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.nodes[0].archived").value(true))
                .andExpect(jsonPath("$.data.nodes[0].fullName").value("Hồ sơ đã lưu trữ"));
        mvc.perform(
                        get(route())
                                .header("Authorization", bearer(reader))
                                .param("includeArchived", "true"))
                .andExpect(status().isForbidden());
        mvc.perform(
                        get(route())
                                .header("Authorization", bearer(owner))
                                .param("focusMemberId", a.getId().toString())
                                .param("includeArchived", "true"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.nodes[0].archived").value(true));
    }

    @Test
    void repeatedAncestorIsOneNodeWithBothSourcePaths() throws Exception {
        parent(b, c, ParentRole.FATHER);
        mvc.perform(
                        get(route())
                                .header("Authorization", bearer(reader))
                                .param("focusMemberId", c.getId().toString())
                                .param("direction", "ANCESTORS"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.nodes.length()").value(4))
                .andExpect(jsonPath("$.data.edges.length()").value(4));
    }

    @Test
    void snapshotDoesNotReturnAccountsBiographyOrSourceText() throws Exception {
        mvc.perform(get(route()).header("Authorization", bearer(reader)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.nodes[0].userId").doesNotExist())
                .andExpect(jsonPath("$.data.nodes[0].biography").doesNotExist())
                .andExpect(jsonPath("$.data.edges[0].sourceNote").doesNotExist());
    }

    @Test
    void noJwtOutsiderForeignFocusAndInvalidParametersAreDenied() throws Exception {
        mvc.perform(get(route())).andExpect(status().isUnauthorized());
        mvc.perform(get(route()).header("Authorization", bearer(newUser())))
                .andExpect(status().isNotFound());
        var foreign = newMember(newTree(newClan(reader)), "ngoài cây");
        mvc.perform(
                        get(route())
                                .header("Authorization", bearer(reader))
                                .param("focusMemberId", foreign.getId().toString()))
                .andExpect(status().isNotFound());
        mvc.perform(get(route()).header("Authorization", bearer(reader)).param("maxNodes", "0"))
                .andExpect(status().isBadRequest());
        mvc.perform(get(route()).header("Authorization", bearer(reader)).param("branchId", "1"))
                .andExpect(status().isBadRequest());
    }

    private String route() {
        return "/api/v1/family-trees/" + tree.getId() + "/graph";
    }

    private void parent(FamilyMember p, FamilyMember child, ParentRole role) {
        relationships.saveAndFlush(
                FamilyRelationship.builder()
                        .familyTree(tree)
                        .fromMember(p)
                        .toMember(child)
                        .relationshipType(RelationshipType.PARENT_CHILD)
                        .parentageKind(ParentageKind.BIOLOGICAL)
                        .parentRole(role)
                        .status(RelationshipStatus.ACCEPTED)
                        .sourceNote("nguồn fixture")
                        .canonicalKey(
                                "PARENT_CHILD:" + p.getId() + ":" + child.getId() + ":BIOLOGICAL")
                        .build());
    }
}

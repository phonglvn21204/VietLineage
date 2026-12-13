package com.company.project.module.familytree.controller;

import com.company.project.module.clan.enums.MembershipStatus;
import com.company.project.module.familytree.GenealogyTestFixture;
import com.company.project.module.familytree.entity.FamilyBranch;
import com.company.project.module.familytree.entity.FamilyMember;
import com.company.project.module.familytree.entity.FamilyRelationship;
import com.company.project.module.familytree.entity.FamilyTree;
import com.company.project.module.familytree.enums.GenealogyVisibility;
import com.company.project.module.familytree.enums.ParentageKind;
import com.company.project.module.familytree.enums.ParentRole;
import com.company.project.module.familytree.enums.RelationshipStatus;
import com.company.project.module.familytree.enums.RelationshipType;
import com.company.project.module.familytree.repository.FamilyBranchRepository;
import com.company.project.module.familytree.repository.FamilyRelationshipRepository;
import com.company.project.module.user.entity.User;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import java.util.Map;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class BranchManagementIntegrationTest extends GenealogyTestFixture {
    @Autowired FamilyBranchRepository branches;
    @Autowired FamilyRelationshipRepository relationships;
    User owner, head;
    FamilyTree tree;
    FamilyMember root, child, nested, outsider;
    FamilyBranch branch;
    String base;

    @BeforeEach
    void setupBranch() {
        owner = newUser();
        head = newUser();
        var clan = newClan(owner);
        membership(head, clan, MembershipStatus.ACTIVE);
        tree = newTree(clan);
        root = newMember(tree, "Root");
        child = newMember(tree, "Child");
        nested = newMember(tree, "Nested");
        outsider = newMember(tree, "Outside");
        edge(root, child);
        edge(child, nested);
        branch = branch(root, head);
        branch(nested, newUser());
        base = "/api/v1/family-trees/" + tree.getId() + "/branches/" + branch.getId();
    }

    @Test
    void branchHeadCannotAttestHistoricalPartnershipException() throws Exception {
        mvc.perform(post(base + "/relationships").header("Authorization", bearer(head))
                .contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(Map.of("fromMemberId", root.getId(), "toMemberId", child.getId(),
                        "relationshipType", "SPOUSE", "partnershipState", "ACTIVE",
                        "sourceNote", "Synthetic source", "historicalRecordReason", "Requires owner attestation"))))
                .andExpect(status().isForbidden());
    }

    @Test
    void headEditsOnlyOwnExclusiveScope() throws Exception {
        edit(child, 200);
        edit(nested, 403);
        edit(outsider, 403);
        mvc.perform(patch("/api/v1/family-members/" + root.getId()).header("Authorization", bearer(head))
                .contentType(MediaType.APPLICATION_JSON).content("{\"expectedVersion\":0,\"fullName\":\"Denied\"}"))
                .andExpect(status().isForbidden());
    }

    @Test
    void overlapAndRestrictedProfilesAreNotWritable() throws Exception {
        branch(outsider, newUser());
        edge(outsider, child);
        edit(child, 403);
        root.setVisibility(GenealogyVisibility.RESTRICTED);
        members.saveAndFlush(root);
        edit(root, 403);
    }

    @Test
    void archivedConnectorPreservesDescendantScopeButCannotBeEdited() throws Exception {
        child.setArchived(true);
        members.saveAndFlush(child);
        edit(child, 403);
        FamilyMember descendant = newMember(tree, "Descendant");
        edge(child, descendant);
        edit(descendant, 200);
    }

    @Test
    void ownerRevokesGrantAndMembershipRevocationEndsAccess() throws Exception {
        mvc.perform(put(base + "/management").header("Authorization", bearer(head)).contentType(MediaType.APPLICATION_JSON)
                .content("{\"expectedVersion\":0,\"enabled\":false}")).andExpect(status().isForbidden());
        mvc.perform(put(base + "/management").header("Authorization", bearer(owner)).contentType(MediaType.APPLICATION_JSON)
                .content("{\"expectedVersion\":0,\"enabled\":false}")).andExpect(status().isOk());
        edit(child, 403);
        mvc.perform(put(base + "/management").header("Authorization", bearer(owner)).contentType(MediaType.APPLICATION_JSON)
                .content("{\"expectedVersion\":0,\"enabled\":true}")).andExpect(status().isConflict());
        var current = branches.findById(branch.getId()).orElseThrow();
        current.setManagementEnabled(true);
        branches.saveAndFlush(current);
        memberships.delete(memberships.findByUserIdAndClanId(head.getId(), tree.getClan().getId()).orElseThrow());
        edit(child, 403);
    }

    @Test
    void childAndRelationshipAreCreatedAtomicallyAndOutsideParentRollsBack() throws Exception {
        long count = members.count();
        mvc.perform(post(base + "/members").header("Authorization", bearer(head)).contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(createBody(child)))).andExpect(status().isCreated());
        assertThat(members.count()).isEqualTo(count + 1);
        mvc.perform(post(base + "/members").header("Authorization", bearer(head)).contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(createBody(outsider)))).andExpect(status().isForbidden());
        assertThat(members.count()).isEqualTo(count + 1);
    }

    @Test
    void staleProfileAndCrossBranchRelationshipCannotMutate() throws Exception {
        edit(child, 200);
        edit(child, 409);
        var payload = Map.of("fromMemberId", child.getId(), "toMemberId", outsider.getId(),
                "relationshipType", "PARENT_CHILD", "parentageKind", "ADOPTIVE", "parentRole", "UNSPECIFIED",
                "sourceNote", "Synthetic evidence");
        mvc.perform(post(base + "/relationships").header("Authorization", bearer(head)).contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(payload))).andExpect(status().isForbidden());
    }

    private Map<String, Object> createBody(FamilyMember parent) {
        return Map.of("expectedTreeVersion", trees.findById(tree.getId()).orElseThrow().getVersion(),
                "member", Map.of("familyTreeId", tree.getId(), "fullName", "New descendant"),
                "parentMemberId", parent.getId(), "parentageKind", "ADOPTIVE", "parentRole", "UNSPECIFIED",
                "sourceNote", "Synthetic evidence");
    }

    private void edit(FamilyMember member, int expected) throws Exception {
        mvc.perform(patch(base + "/members/" + member.getId()).header("Authorization", bearer(head))
                .contentType(MediaType.APPLICATION_JSON).content("{\"expectedVersion\":0,\"fullName\":\"Updated\"}"))
                .andExpect(status().is(expected));
    }

    private FamilyBranch branch(FamilyMember member, User user) {
        FamilyBranch row = new FamilyBranch();
        row.setName("Branch");
        row.setTree(tree);
        row.setRootMember(member);
        row.setHeadUser(user);
        row.setManagementEnabled(true);
        return branches.saveAndFlush(row);
    }

    private void edge(FamilyMember parent, FamilyMember childMember) {
        relationships.saveAndFlush(FamilyRelationship.builder().familyTree(tree).fromMember(parent).toMember(childMember)
                .relationshipType(RelationshipType.PARENT_CHILD).parentageKind(ParentageKind.ADOPTIVE).parentRole(ParentRole.UNSPECIFIED)
                .canonicalKey("fixture-" + java.util.UUID.randomUUID()).episode(java.util.UUID.randomUUID().toString()).sourceNote("Synthetic evidence")
                .visibility(GenealogyVisibility.MEMBERS_ONLY).status(RelationshipStatus.ACCEPTED).build());
    }
}

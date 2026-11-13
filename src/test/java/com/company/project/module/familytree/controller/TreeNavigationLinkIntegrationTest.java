package com.company.project.module.familytree.controller;

import com.company.project.module.clan.entity.Clan;
import com.company.project.module.clan.enums.MembershipStatus;
import com.company.project.module.familytree.GenealogyTestFixture;
import com.company.project.module.familytree.entity.FamilyMember;
import com.company.project.module.familytree.entity.FamilyTree;
import com.company.project.module.familytree.enums.GenealogyVisibility;
import com.company.project.module.user.entity.User;
import com.jayway.jsonpath.JsonPath;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class TreeNavigationLinkIntegrationTest extends GenealogyTestFixture {
    @Test
    void restrictedFocusCannotBeSharedAndLaterPrivacyChangeClosesAnActiveLink() throws Exception {
        User sourceOwner = newUser();
        User targetOwner = newUser();
        Clan sourceClan = newClan(sourceOwner);
        Clan targetClan = newClan(targetOwner);
        FamilyMember source = newMember(newTree(sourceClan), "Source");
        FamilyTree targetTree = newTree(targetClan);
        FamilyMember focus = newMember(targetTree, "Focus");
        String created = mvc.perform(post("/api/v1/clans/{id}/tree-navigation-links/invitations", sourceClan.getId())
                        .header("Authorization", bearer(sourceOwner)).contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("sourceMemberId", source.getId(), "label", "Other tree"))))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        String code = JsonPath.read(created, "$.data.invitationCode");
        mvc.perform(get("/api/v1/tree-navigation-links/invitations/code/{code}", code)
                        .header("Authorization", bearer(targetOwner)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.sourceMemberName").value("Source"))
                .andExpect(jsonPath("$.data.sourceClanName").value(sourceClan.getName()));
        source.setVisibility(GenealogyVisibility.RESTRICTED);
        source = members.saveAndFlush(source);
        mvc.perform(get("/api/v1/tree-navigation-links/invitations/code/{code}", code)
                        .header("Authorization", bearer(targetOwner)))
                .andExpect(status().isNotFound());
        source.setVisibility(GenealogyVisibility.MEMBERS_ONLY);
        members.saveAndFlush(source);
        String accept = json.writeValueAsString(Map.of("code", code, "targetTreeId", targetTree.getId(),
                "targetFocusMemberId", focus.getId()));
        focus.setVisibility(GenealogyVisibility.RESTRICTED);
        focus = members.saveAndFlush(focus);
        mvc.perform(post("/api/v1/clans/{id}/tree-navigation-links/invitations/accept", targetClan.getId())
                        .header("Authorization", bearer(targetOwner)).contentType(MediaType.APPLICATION_JSON)
                        .content(accept))
                .andExpect(status().isConflict());
        focus.setVisibility(GenealogyVisibility.MEMBERS_ONLY);
        focus = members.saveAndFlush(focus);
        String accepted = mvc.perform(post("/api/v1/clans/{id}/tree-navigation-links/invitations/accept", targetClan.getId())
                        .header("Authorization", bearer(targetOwner)).contentType(MediaType.APPLICATION_JSON)
                        .content(accept))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        Integer linkId = JsonPath.read(accepted, "$.data.id");

        mvc.perform(get("/api/v1/clans/{id}/tree-navigation-links/received", targetClan.getId())
                        .header("Authorization", bearer(targetOwner)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].id").value(linkId));
        focus.setVisibility(GenealogyVisibility.RESTRICTED);
        members.saveAndFlush(focus);
        mvc.perform(get("/api/v1/tree-navigation-links/{id}/graph", linkId)
                        .header("Authorization", bearer(sourceOwner)))
                .andExpect(status().isNotFound());
    }

    @Test
    void approvedLinkOpensOnlyItsTargetTreeForSourceClanAndRevocationClosesIt() throws Exception {
        User sourceOwner = newUser();
        User sourceMemberUser = newUser();
        User targetOwner = newUser();
        User outsider = newUser();
        Clan sourceClan = newClan(sourceOwner);
        Clan targetClan = newClan(targetOwner);
        membership(sourceMemberUser, sourceClan, MembershipStatus.ACTIVE);
        FamilyTree sourceTree = newTree(sourceClan);
        FamilyTree targetTree = newTree(targetClan);
        FamilyTree otherTree = newTree(targetClan);
        FamilyMember source = newMember(sourceTree, "Source member");
        FamilyMember focus = newMember(targetTree, "Target focus");
        FamilyMember restricted = newMember(targetTree, "Private member");
        restricted.setVisibility(GenealogyVisibility.RESTRICTED);
        members.saveAndFlush(restricted);
        newMember(otherTree, "Other tree member");

        String created = mvc.perform(post("/api/v1/clans/{id}/tree-navigation-links/invitations", sourceClan.getId())
                        .header("Authorization", bearer(sourceOwner))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("sourceMemberId", source.getId(),
                                "label", "Xem gia phả bên kia"))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.invitationCode").isNotEmpty())
                .andReturn().getResponse().getContentAsString();
        String code = JsonPath.read(created, "$.data.invitationCode");

        String accepted = mvc.perform(post("/api/v1/clans/{id}/tree-navigation-links/invitations/accept", targetClan.getId())
                        .header("Authorization", bearer(targetOwner))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("code", code, "targetTreeId", targetTree.getId(),
                                "targetFocusMemberId", focus.getId()))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("ACTIVE"))
                .andReturn().getResponse().getContentAsString();
        Integer linkId = JsonPath.read(accepted, "$.data.id");

        mvc.perform(get("/api/v1/family-trees/{id}/navigation-links", sourceTree.getId())
                        .param("memberIds", source.getId().toString())
                        .header("Authorization", bearer(sourceMemberUser)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].id").value(linkId));
        mvc.perform(get("/api/v1/tree-navigation-links/{id}/graph", linkId)
                        .header("Authorization", bearer(sourceMemberUser)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.targetTreeId").value(targetTree.getId()))
                .andExpect(jsonPath("$.data.graph.focusMemberId").value(focus.getId()))
                .andExpect(jsonPath("$.data.graph.nodes[0].id").value(focus.getId()))
                .andExpect(jsonPath("$.data.graph.nodes.length()").value(1));
        mvc.perform(post("/api/v1/clans/{id}/transfer-ownership", sourceClan.getId())
                        .header("Authorization", bearer(sourceOwner))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("newOwnerUserId", sourceMemberUser.getId()))))
                .andExpect(status().isOk());
        mvc.perform(get("/api/v1/tree-navigation-links/{id}/graph", linkId)
                        .header("Authorization", bearer(sourceMemberUser)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.targetTreeId").value(targetTree.getId()));
        mvc.perform(get("/api/v1/tree-navigation-links/{id}/graph", linkId)
                        .header("Authorization", bearer(outsider)))
                .andExpect(status().isNotFound());
        mvc.perform(get("/api/v1/family-trees/{id}/graph", targetTree.getId())
                        .header("Authorization", bearer(sourceMemberUser)))
                .andExpect(status().isNotFound());
        mvc.perform(get("/api/v1/family-trees/{id}/graph", otherTree.getId())
                        .header("Authorization", bearer(sourceMemberUser)))
                .andExpect(status().isNotFound());

        mvc.perform(post("/api/v1/clans/{clanId}/tree-navigation-links/{linkId}/revoke",
                        targetClan.getId(), linkId).header("Authorization", bearer(targetOwner)))
                .andExpect(status().isNoContent());
        mvc.perform(get("/api/v1/tree-navigation-links/{id}/graph", linkId)
                        .header("Authorization", bearer(sourceMemberUser)))
                .andExpect(status().isNotFound());
    }
}

package com.company.project.module.familytree.controller;

import com.company.project.module.clan.entity.Clan;
import com.company.project.module.clan.enums.MembershipStatus;
import com.company.project.module.familytree.GenealogyTestFixture;
import com.company.project.module.familytree.dto.request.CreateGenealogyLinkRequest;
import com.company.project.module.familytree.dto.request.GenealogyLinkDecisionRequest;
import com.company.project.module.familytree.entity.FamilyMember;
import com.company.project.module.familytree.entity.FamilyTree;
import com.company.project.module.familytree.enums.ClanSharingGrantStatus;
import com.company.project.module.familytree.enums.GenealogyLinkStatus;
import com.company.project.module.familytree.enums.ParentRole;
import com.company.project.module.familytree.enums.ParentageKind;
import com.company.project.module.familytree.enums.RelationshipType;
import com.company.project.module.familytree.repository.ClanSharingGrantRepository;
import com.company.project.module.familytree.repository.GenealogyLinkRequestRepository;
import com.company.project.module.user.entity.User;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class GenealogyLinkIntegrationTest extends GenealogyTestFixture {
    @Autowired private GenealogyLinkRequestRepository linkRepository;
    @Autowired private ClanSharingGrantRepository sharingGrantRepository;

    private User ownerLe, ownerTran, memberLe;
    private Clan clanLe, clanTran;
    private FamilyTree treeLe, treeTran;
    private FamilyMember leVanA, tranThiB;

    @BeforeEach
    void setupClans() {
        ownerLe = newUser();
        ownerTran = newUser();
        memberLe = newUser();

        clanLe = newClan(ownerLe);
        clanTran = newClan(ownerTran);

        membership(memberLe, clanLe, MembershipStatus.ACTIVE);

        treeLe = newTree(clanLe);
        treeTran = newTree(clanTran);

        leVanA = newMember(treeLe, "Lê Văn A");
        tranThiB = newMember(treeTran, "Trần Thị B");
    }

    @Test
    void ownerCanProposeCrossClanLink() throws Exception {
        CreateGenealogyLinkRequest req = CreateGenealogyLinkRequest.builder()
                .targetClanId(clanTran.getId())
                .sourceMemberId(leVanA.getId())
                .targetMemberId(tranThiB.getId())
                .relationshipType(RelationshipType.SPOUSE)
                .note("Hôn nhân giữa Lê Văn A và Trần Thị B")
                .build();

        String res = mvc.perform(post("/api/v1/clans/" + clanLe.getId() + "/genealogy-link-requests")
                        .header("Authorization", bearer(ownerLe))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(req)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.status").value("PENDING"))
                .andExpect(jsonPath("$.data.sourceClanId").value(clanLe.getId()))
                .andExpect(jsonPath("$.data.targetClanId").value(clanTran.getId()))
                .andExpect(jsonPath("$.data.sourceMemberId").value(leVanA.getId()))
                .andExpect(jsonPath("$.data.targetMemberId").value(tranThiB.getId()))
                .andExpect(jsonPath("$.data.relationshipType").value("SPOUSE"))
                .andReturn().getResponse().getContentAsString();

        Long id = json.readTree(res).path("data").path("id").asLong();
        assertThat(linkRepository.findById(id)).isPresent();
    }

    @Test
    void proposeRejectsSameClanOrCrossTreeWithinClan() throws Exception {
        CreateGenealogyLinkRequest req = CreateGenealogyLinkRequest.builder()
                .targetClanId(clanLe.getId())
                .sourceMemberId(leVanA.getId())
                .targetMemberId(tranThiB.getId())
                .relationshipType(RelationshipType.SPOUSE)
                .build();

        mvc.perform(post("/api/v1/clans/" + clanLe.getId() + "/genealogy-link-requests")
                        .header("Authorization", bearer(ownerLe))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(req)))
                .andExpect(status().isBadRequest());
    }

    @Test
    void nonOwnerCannotPropose() throws Exception {
        CreateGenealogyLinkRequest req = CreateGenealogyLinkRequest.builder()
                .targetClanId(clanTran.getId())
                .sourceMemberId(leVanA.getId())
                .targetMemberId(tranThiB.getId())
                .relationshipType(RelationshipType.SPOUSE)
                .build();

        mvc.perform(post("/api/v1/clans/" + clanLe.getId() + "/genealogy-link-requests")
                        .header("Authorization", bearer(memberLe))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(req)))
                .andExpect(status().isForbidden());
    }

    @Test
    void duplicateProposalIsRejected() throws Exception {
        CreateGenealogyLinkRequest req = CreateGenealogyLinkRequest.builder()
                .targetClanId(clanTran.getId())
                .sourceMemberId(leVanA.getId())
                .targetMemberId(tranThiB.getId())
                .relationshipType(RelationshipType.SPOUSE)
                .build();

        mvc.perform(post("/api/v1/clans/" + clanLe.getId() + "/genealogy-link-requests")
                        .header("Authorization", bearer(ownerLe))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(req)))
                .andExpect(status().isCreated());

        mvc.perform(post("/api/v1/clans/" + clanLe.getId() + "/genealogy-link-requests")
                        .header("Authorization", bearer(ownerLe))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(req)))
                .andExpect(status().isConflict());
    }

    @Test
    void targetOwnerAcceptsAndActivatesMutualSharingGrants() throws Exception {
        CreateGenealogyLinkRequest req = CreateGenealogyLinkRequest.builder()
                .targetClanId(clanTran.getId())
                .sourceMemberId(leVanA.getId())
                .targetMemberId(tranThiB.getId())
                .relationshipType(RelationshipType.SPOUSE)
                .build();

        String res = mvc.perform(post("/api/v1/clans/" + clanLe.getId() + "/genealogy-link-requests")
                        .header("Authorization", bearer(ownerLe))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(req)))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();

        Long requestId = json.readTree(res).path("data").path("id").asLong();

        // Non-target owner cannot decide
        GenealogyLinkDecisionRequest decision = GenealogyLinkDecisionRequest.builder()
                .action("ACCEPT")
                .note("Đồng thuận liên kết")
                .build();

        mvc.perform(post("/api/v1/clans/" + clanTran.getId() + "/genealogy-link-requests/" + requestId + "/decision")
                        .header("Authorization", bearer(ownerLe))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(decision)))
                .andExpect(status().isForbidden());

        // Target clan owner accepts
        mvc.perform(post("/api/v1/clans/" + clanTran.getId() + "/genealogy-link-requests/" + requestId + "/decision")
                        .header("Authorization", bearer(ownerTran))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(decision)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("ACCEPTED"))
                .andExpect(jsonPath("$.data.decidedById").value(ownerTran.getId()));

        assertThat(sharingGrantRepository.hasActiveGrant(clanLe.getId(), clanTran.getId())).isTrue();
        assertThat(sharingGrantRepository.hasActiveGrant(clanTran.getId(), clanLe.getId())).isTrue();
    }

    @Test
    void targetOwnerCanReject() throws Exception {
        CreateGenealogyLinkRequest req = CreateGenealogyLinkRequest.builder()
                .targetClanId(clanTran.getId())
                .sourceMemberId(leVanA.getId())
                .targetMemberId(tranThiB.getId())
                .relationshipType(RelationshipType.SPOUSE)
                .build();

        String res = mvc.perform(post("/api/v1/clans/" + clanLe.getId() + "/genealogy-link-requests")
                        .header("Authorization", bearer(ownerLe))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(req)))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();

        Long requestId = json.readTree(res).path("data").path("id").asLong();

        GenealogyLinkDecisionRequest decision = GenealogyLinkDecisionRequest.builder()
                .action("REJECT")
                .note("Từ chối liên kết")
                .build();

        mvc.perform(post("/api/v1/clans/" + clanTran.getId() + "/genealogy-link-requests/" + requestId + "/decision")
                        .header("Authorization", bearer(ownerTran))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(decision)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("REJECTED"));

        assertThat(sharingGrantRepository.hasActiveGrant(clanLe.getId(), clanTran.getId())).isFalse();
    }

    @Test
    void sourceOwnerCanCancel() throws Exception {
        CreateGenealogyLinkRequest req = CreateGenealogyLinkRequest.builder()
                .targetClanId(clanTran.getId())
                .sourceMemberId(leVanA.getId())
                .targetMemberId(tranThiB.getId())
                .relationshipType(RelationshipType.SPOUSE)
                .build();

        String res = mvc.perform(post("/api/v1/clans/" + clanLe.getId() + "/genealogy-link-requests")
                        .header("Authorization", bearer(ownerLe))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(req)))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();

        Long requestId = json.readTree(res).path("data").path("id").asLong();

        mvc.perform(post("/api/v1/clans/" + clanLe.getId() + "/genealogy-link-requests/" + requestId + "/cancel")
                        .header("Authorization", bearer(ownerLe)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("CANCELLED"));
    }

    @Test
    void ownerCanRevokeSharingGrant() throws Exception {
        CreateGenealogyLinkRequest req = CreateGenealogyLinkRequest.builder()
                .targetClanId(clanTran.getId())
                .sourceMemberId(leVanA.getId())
                .targetMemberId(tranThiB.getId())
                .relationshipType(RelationshipType.SPOUSE)
                .build();

        String res = mvc.perform(post("/api/v1/clans/" + clanLe.getId() + "/genealogy-link-requests")
                        .header("Authorization", bearer(ownerLe))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(req)))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();

        Long requestId = json.readTree(res).path("data").path("id").asLong();

        GenealogyLinkDecisionRequest decision = GenealogyLinkDecisionRequest.builder()
                .action("ACCEPT")
                .build();

        mvc.perform(post("/api/v1/clans/" + clanTran.getId() + "/genealogy-link-requests/" + requestId + "/decision")
                        .header("Authorization", bearer(ownerTran))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(decision)))
                .andExpect(status().isOk());

        assertThat(sharingGrantRepository.hasActiveGrant(clanLe.getId(), clanTran.getId())).isTrue();

        mvc.perform(delete("/api/v1/clans/" + clanLe.getId() + "/genealogy-link-requests/" + requestId + "/sharing-grant")
                        .header("Authorization", bearer(ownerLe)))
                .andExpect(status().isNoContent());

        assertThat(sharingGrantRepository.hasActiveGrant(clanLe.getId(), clanTran.getId())).isFalse();
    }
}

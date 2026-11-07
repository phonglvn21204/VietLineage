package com.company.project.module.familytree.controller;

import com.company.project.module.clan.entity.Clan;
import com.company.project.module.clan.enums.MembershipStatus;
import com.company.project.module.familytree.GenealogyTestFixture;
import com.company.project.module.familytree.dto.request.AcceptGenealogyLinkInvitationRequest;
import com.company.project.module.familytree.dto.request.CreateGenealogyLinkInvitationRequest;
import com.company.project.module.familytree.entity.FamilyMember;
import com.company.project.module.familytree.entity.FamilyTree;
import com.company.project.module.familytree.entity.GenealogyLinkInvitation;
import com.company.project.module.familytree.enums.ClanSharingGrantStatus;
import com.company.project.module.familytree.enums.Gender;
import com.company.project.module.familytree.enums.GenealogyLinkInvitationStatus;
import com.company.project.module.familytree.enums.GenealogyLinkStatus;
import com.company.project.module.familytree.enums.RelationshipType;
import com.company.project.module.familytree.repository.ClanSharingGrantRepository;
import com.company.project.module.familytree.repository.GenealogyLinkInvitationRepository;
import com.company.project.module.familytree.repository.GenealogyLinkRequestRepository;
import com.company.project.module.user.entity.User;
import com.jayway.jsonpath.JsonPath;
import java.time.LocalDateTime;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class GenealogyLinkInvitationIntegrationTest extends GenealogyTestFixture {

    @Autowired
    private GenealogyLinkInvitationRepository invitationRepository;

    @Autowired
    private GenealogyLinkRequestRepository linkRepository;

    @Autowired
    private ClanSharingGrantRepository sharingGrantRepository;

    private User ownerTran;
    private User ownerLe;
    private User outsider;
    private Clan clanTran;
    private Clan clanLe;
    private Clan clanNguyen;
    private FamilyTree treeTran;
    private FamilyTree treeLe;
    private FamilyTree treeNguyen;
    private FamilyMember tranThiB;
    private FamilyMember leVanA;
    private FamilyMember nguyenVanC;

    @BeforeEach
    void setupClans() {
        ownerTran = newUser();
        ownerLe = newUser();
        outsider = newUser();

        clanTran = newClan(ownerTran);
        clanLe = newClan(ownerLe);
        clanNguyen = newClan(newUser());

        treeTran = newTree(clanTran);
        treeLe = newTree(clanLe);
        treeNguyen = newTree(clanNguyen);

        tranThiB = newMember(treeTran, "Trần Thị B");
        tranThiB.setGender(Gender.FEMALE);
        members.saveAndFlush(tranThiB);

        leVanA = newMember(treeLe, "Lê Văn A");
        leVanA.setGender(Gender.MALE);
        members.saveAndFlush(leVanA);

        nguyenVanC = newMember(treeNguyen, "Nguyễn Văn C");
        nguyenVanC.setGender(Gender.MALE);
        members.saveAndFlush(nguyenVanC);
    }

    @Test
    void ownerCanCreateInvitation_andGetPreviewByCode() throws Exception {
        CreateGenealogyLinkInvitationRequest req = CreateGenealogyLinkInvitationRequest.builder()
                .memberId(tranThiB.getId())
                .relationshipType(RelationshipType.SPOUSE)
                .note("Mời kết nối quan hệ thông gia")
                .expiresInDays(7)
                .build();

        String res = mvc.perform(post("/api/v1/clans/" + clanTran.getId() + "/genealogy-link-invitations")
                        .header("Authorization", bearer(ownerTran))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(req)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.code").isNotEmpty())
                .andExpect(jsonPath("$.data.status").value("PENDING"))
                .andExpect(jsonPath("$.data.clanId").value(clanTran.getId()))
                .andExpect(jsonPath("$.data.clanName").value(clanTran.getName()))
                .andExpect(jsonPath("$.data.memberId").value(tranThiB.getId()))
                .andExpect(jsonPath("$.data.memberName").value("Trần Thị B"))
                .andExpect(jsonPath("$.data.relationshipType").value("SPOUSE"))
                .andReturn().getResponse().getContentAsString();

        String code = JsonPath.read(res, "$.data.code");
        assertThat(code).startsWith("GLK-");

        // Preview by code (global endpoint)
        mvc.perform(get("/api/v1/genealogy-link-invitations/code/" + code)
                        .header("Authorization", bearer(ownerLe)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.code").value(code))
                .andExpect(jsonPath("$.data.inviterClanId").value(clanTran.getId()))
                .andExpect(jsonPath("$.data.inviterMemberId").value(tranThiB.getId()))
                .andExpect(jsonPath("$.data.inviterMemberName").value("Trần Thị B"))
                .andExpect(jsonPath("$.data.inviterMemberGender").value("FEMALE"))
                .andExpect(jsonPath("$.data.relationshipType").value("SPOUSE"))
                .andExpect(jsonPath("$.data.expired").value(false));

        // Preview by code (in clan endpoint)
        mvc.perform(get("/api/v1/clans/" + clanLe.getId() + "/genealogy-link-invitations/preview")
                        .param("code", code)
                        .header("Authorization", bearer(ownerLe)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.code").value(code));
    }

    @Test
    void partnerClanOwnerCanAcceptInvitation_activatesLinkAndGrantsSharing() throws Exception {
        // Step 1: Clan Tran creates invitation
        CreateGenealogyLinkInvitationRequest createReq = CreateGenealogyLinkInvitationRequest.builder()
                .memberId(tranThiB.getId())
                .relationshipType(RelationshipType.SPOUSE)
                .note("Gả con gái Trần Thị B")
                .expiresInDays(5)
                .build();

        String createRes = mvc.perform(post("/api/v1/clans/" + clanTran.getId() + "/genealogy-link-invitations")
                        .header("Authorization", bearer(ownerTran))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(createReq)))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();

        String code = JsonPath.read(createRes, "$.data.code");

        // Step 2: Clan Le accepts invitation with member Lê Văn A
        AcceptGenealogyLinkInvitationRequest acceptReq = AcceptGenealogyLinkInvitationRequest.builder()
                .inviteCode(code)
                .myMemberId(leVanA.getId())
                .note("Đón dâu về họ Lê")
                .build();

        mvc.perform(post("/api/v1/clans/" + clanLe.getId() + "/genealogy-link-invitations/accept")
                        .header("Authorization", bearer(ownerLe))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(acceptReq)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("ACCEPTED"))
                .andExpect(jsonPath("$.data.acceptedClanId").value(clanLe.getId()))
                .andExpect(jsonPath("$.data.acceptedMemberId").value(leVanA.getId()))
                .andExpect(jsonPath("$.data.acceptedMemberName").value("Lê Văn A"))
                .andExpect(jsonPath("$.data.linkRequestId").isNotEmpty());

        // Step 3: Verify link request and mutual grants in DB
        GenealogyLinkInvitation updatedInv = invitationRepository.findByCode(code).orElseThrow();
        assertThat(updatedInv.getStatus()).isEqualTo(GenealogyLinkInvitationStatus.ACCEPTED);
        assertThat(updatedInv.getLinkRequest()).isNotNull();
        Long linkId = updatedInv.getLinkRequest().getId();
        var linkReq = linkRepository.findById(linkId).orElseThrow();
        assertThat(linkReq.getStatus()).isEqualTo(GenealogyLinkStatus.ACCEPTED);
        assertThat(linkReq.getSourceClan().getId()).isEqualTo(clanTran.getId());
        assertThat(linkReq.getTargetClan().getId()).isEqualTo(clanLe.getId());

        assertThat(sharingGrantRepository.hasActiveGrant(clanTran.getId(), clanLe.getId())).isTrue();
        assertThat(sharingGrantRepository.hasActiveGrant(clanLe.getId(), clanTran.getId())).isTrue();

        // Step 4: Cross-clan tree query works with linkedClanId
        mvc.perform(get("/api/v1/clans/" + clanLe.getId() + "/kinship")
                        .param("settingsTreeId", treeLe.getId().toString())
                        .param("fromMemberId", leVanA.getId().toString())
                        .param("toMemberId", tranThiB.getId().toString())
                        .param("linkedClanId", clanTran.getId().toString())
                        .header("Authorization", bearer(ownerLe)))
                .andExpect(status().isOk());
    }

    @Test
    void cannotAcceptInvitation_whenExpired() throws Exception {
        GenealogyLinkInvitation inv = invitationRepository.saveAndFlush(GenealogyLinkInvitation.builder()
                .code("GLK-EXPIRED01")
                .clan(clanTran)
                .member(tranThiB)
                .createdBy(ownerTran)
                .relationshipType(RelationshipType.SPOUSE)
                .status(GenealogyLinkInvitationStatus.PENDING)
                .revision(1L)
                .expiresAt(LocalDateTime.now().minusDays(1))
                .build());

        AcceptGenealogyLinkInvitationRequest acceptReq = AcceptGenealogyLinkInvitationRequest.builder()
                .inviteCode("GLK-EXPIRED01")
                .myMemberId(leVanA.getId())
                .build();

        mvc.perform(post("/api/v1/clans/" + clanLe.getId() + "/genealogy-link-invitations/accept")
                        .header("Authorization", bearer(ownerLe))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(acceptReq)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Invitation has expired"));
    }

    @Test
    void cannotAcceptOwnClanInvitation() throws Exception {
        CreateGenealogyLinkInvitationRequest createReq = CreateGenealogyLinkInvitationRequest.builder()
                .memberId(tranThiB.getId())
                .relationshipType(RelationshipType.SPOUSE)
                .build();

        String createRes = mvc.perform(post("/api/v1/clans/" + clanTran.getId() + "/genealogy-link-invitations")
                        .header("Authorization", bearer(ownerTran))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(createReq)))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();

        String code = JsonPath.read(createRes, "$.data.code");

        AcceptGenealogyLinkInvitationRequest acceptReq = AcceptGenealogyLinkInvitationRequest.builder()
                .inviteCode(code)
                .myMemberId(tranThiB.getId())
                .build();

        mvc.perform(post("/api/v1/clans/" + clanTran.getId() + "/genealogy-link-invitations/accept")
                        .header("Authorization", bearer(ownerTran))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(acceptReq)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Cannot accept an invitation created by your own clan"));
    }

    @Test
    void cannotAccept_withMemberNotBelongingToClan() throws Exception {
        CreateGenealogyLinkInvitationRequest createReq = CreateGenealogyLinkInvitationRequest.builder()
                .memberId(tranThiB.getId())
                .relationshipType(RelationshipType.SPOUSE)
                .build();

        String createRes = mvc.perform(post("/api/v1/clans/" + clanTran.getId() + "/genealogy-link-invitations")
                        .header("Authorization", bearer(ownerTran))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(createReq)))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();

        String code = JsonPath.read(createRes, "$.data.code");

        // Clan Le tries to accept using Nguyen Van C (from clan Nguyen)
        AcceptGenealogyLinkInvitationRequest acceptReq = AcceptGenealogyLinkInvitationRequest.builder()
                .inviteCode(code)
                .myMemberId(nguyenVanC.getId())
                .build();

        mvc.perform(post("/api/v1/clans/" + clanLe.getId() + "/genealogy-link-invitations/accept")
                        .header("Authorization", bearer(ownerLe))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(acceptReq)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Selected member does not belong to your clan"));
    }

    @Test
    void cannotAcceptTwice() throws Exception {
        CreateGenealogyLinkInvitationRequest createReq = CreateGenealogyLinkInvitationRequest.builder()
                .memberId(tranThiB.getId())
                .relationshipType(RelationshipType.SPOUSE)
                .build();

        String createRes = mvc.perform(post("/api/v1/clans/" + clanTran.getId() + "/genealogy-link-invitations")
                        .header("Authorization", bearer(ownerTran))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(createReq)))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();

        String code = JsonPath.read(createRes, "$.data.code");

        AcceptGenealogyLinkInvitationRequest acceptReq = AcceptGenealogyLinkInvitationRequest.builder()
                .inviteCode(code)
                .myMemberId(leVanA.getId())
                .build();

        mvc.perform(post("/api/v1/clans/" + clanLe.getId() + "/genealogy-link-invitations/accept")
                        .header("Authorization", bearer(ownerLe))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(acceptReq)))
                .andExpect(status().isOk());

        // Try accepting again
        mvc.perform(post("/api/v1/clans/" + clanLe.getId() + "/genealogy-link-invitations/accept")
                        .header("Authorization", bearer(ownerLe))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(acceptReq)))
                .andExpect(status().isBadRequest());
    }

    @Test
    void ownerCanCancelPendingInvitation() throws Exception {
        CreateGenealogyLinkInvitationRequest createReq = CreateGenealogyLinkInvitationRequest.builder()
                .memberId(tranThiB.getId())
                .relationshipType(RelationshipType.SPOUSE)
                .build();

        String createRes = mvc.perform(post("/api/v1/clans/" + clanTran.getId() + "/genealogy-link-invitations")
                        .header("Authorization", bearer(ownerTran))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(createReq)))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();

        Number invId = JsonPath.read(createRes, "$.data.id");
        String code = JsonPath.read(createRes, "$.data.code");

        // Cancel
        mvc.perform(post("/api/v1/clans/" + clanTran.getId() + "/genealogy-link-invitations/" + invId + "/cancel")
                        .header("Authorization", bearer(ownerTran)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("CANCELLED"));

        // Accepter tries to accept cancelled invitation
        AcceptGenealogyLinkInvitationRequest acceptReq = AcceptGenealogyLinkInvitationRequest.builder()
                .inviteCode(code)
                .myMemberId(leVanA.getId())
                .build();

        mvc.perform(post("/api/v1/clans/" + clanLe.getId() + "/genealogy-link-invitations/accept")
                        .header("Authorization", bearer(ownerLe))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(acceptReq)))
                .andExpect(status().isBadRequest());
    }

    @Test
    void listInvitations_supportsPagination() throws Exception {
        CreateGenealogyLinkInvitationRequest req1 = CreateGenealogyLinkInvitationRequest.builder()
                .memberId(tranThiB.getId())
                .relationshipType(RelationshipType.SPOUSE)
                .build();

        mvc.perform(post("/api/v1/clans/" + clanTran.getId() + "/genealogy-link-invitations")
                        .header("Authorization", bearer(ownerTran))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(req1)))
                .andExpect(status().isCreated());

        mvc.perform(get("/api/v1/clans/" + clanTran.getId() + "/genealogy-link-invitations")
                        .param("status", "PENDING")
                        .param("page", "0")
                        .param("size", "10")
                        .header("Authorization", bearer(ownerTran)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content").isArray())
                .andExpect(jsonPath("$.data.totalElements").value(1));
    }
}

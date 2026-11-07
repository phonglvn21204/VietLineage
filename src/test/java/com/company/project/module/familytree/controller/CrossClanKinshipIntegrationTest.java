package com.company.project.module.familytree.controller;

import com.company.project.module.clan.entity.Clan;
import com.company.project.module.clan.enums.MembershipStatus;
import com.company.project.module.familytree.GenealogyTestFixture;
import com.company.project.module.familytree.dto.request.CreateGenealogyLinkRequest;
import com.company.project.module.familytree.dto.request.GenealogyLinkDecisionRequest;
import com.company.project.module.familytree.entity.FamilyMember;
import com.company.project.module.familytree.entity.FamilyRelationship;
import com.company.project.module.familytree.entity.FamilyTree;
import com.company.project.module.familytree.enums.Gender;
import com.company.project.module.familytree.enums.ParentRole;
import com.company.project.module.familytree.enums.ParentageKind;
import com.company.project.module.familytree.enums.RelationshipStatus;
import com.company.project.module.familytree.enums.RelationshipType;
import com.company.project.module.familytree.repository.ClanSharingGrantRepository;
import com.company.project.module.familytree.repository.FamilyRelationshipRepository;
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
class CrossClanKinshipIntegrationTest extends GenealogyTestFixture {
    @Autowired private FamilyRelationshipRepository relationships;
    @Autowired private GenealogyLinkRequestRepository linkRepository;
    @Autowired private ClanSharingGrantRepository sharingGrantRepository;

    private User ownerLe, ownerTran, memberLe;
    private Clan clanLe, clanTran;
    private FamilyTree treeLe, treeTran;
    private FamilyMember leCu, leCha, tranMe, tranCon;
    private Long linkRequestId;

    @BeforeEach
    void setupCrossClanData() throws Exception {
        ownerLe = newUser();
        ownerTran = newUser();
        memberLe = newUser();

        clanLe = newClan(ownerLe);
        clanTran = newClan(ownerTran);

        membership(memberLe, clanLe, MembershipStatus.ACTIVE);

        treeLe = newTree(clanLe);
        treeTran = newTree(clanTran);

        // Clan Lê: LeCu (Father) -> LeCha (Son)
        leCu = newMember(treeLe, "Lê Cụ");
        leCu.setGender(Gender.MALE);
        leCu = members.saveAndFlush(leCu);

        leCha = newMember(treeLe, "Lê Cha");
        leCha.setGender(Gender.MALE);
        leCha = members.saveAndFlush(leCha);

        relationships.saveAndFlush(
                FamilyRelationship.builder()
                        .familyTree(treeLe)
                        .fromMember(leCu)
                        .toMember(leCha)
                        .relationshipType(RelationshipType.PARENT_CHILD)
                        .parentageKind(ParentageKind.BIOLOGICAL)
                        .parentRole(ParentRole.FATHER)
                        .status(RelationshipStatus.ACCEPTED)
                        .canonicalKey("PARENT_CHILD:" + leCu.getId() + ":" + leCha.getId() + ":BIOLOGICAL")
                        .build());

        // Clan Trần: TranMe (Mother) -> TranCon (Daughter)
        tranMe = newMember(treeTran, "Trần Mẹ");
        tranMe.setGender(Gender.FEMALE);
        tranMe = members.saveAndFlush(tranMe);

        tranCon = newMember(treeTran, "Trần Con");
        tranCon.setGender(Gender.FEMALE);
        tranCon = members.saveAndFlush(tranCon);

        relationships.saveAndFlush(
                FamilyRelationship.builder()
                        .familyTree(treeTran)
                        .fromMember(tranMe)
                        .toMember(tranCon)
                        .relationshipType(RelationshipType.PARENT_CHILD)
                        .parentageKind(ParentageKind.BIOLOGICAL)
                        .parentRole(ParentRole.MOTHER)
                        .status(RelationshipStatus.ACCEPTED)
                        .canonicalKey("PARENT_CHILD:" + tranMe.getId() + ":" + tranCon.getId() + ":BIOLOGICAL")
                        .build());

        // Propose link: LeCha (Clan Lê) <-> TranMe (Clan Trần) are SPOUSE
        CreateGenealogyLinkRequest req = CreateGenealogyLinkRequest.builder()
                .targetClanId(clanTran.getId())
                .sourceMemberId(leCha.getId())
                .targetMemberId(tranMe.getId())
                .relationshipType(RelationshipType.SPOUSE)
                .build();

        String res = mvc.perform(post("/api/v1/clans/" + clanLe.getId() + "/genealogy-link-requests")
                        .header("Authorization", bearer(ownerLe))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(req)))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();

        linkRequestId = json.readTree(res).path("data").path("id").asLong();

        // Target ownerTran accepts
        GenealogyLinkDecisionRequest decision = GenealogyLinkDecisionRequest.builder()
                .action("ACCEPT")
                .build();

        mvc.perform(post("/api/v1/clans/" + clanTran.getId() + "/genealogy-link-requests/" + linkRequestId + "/decision")
                        .header("Authorization", bearer(ownerTran))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(decision)))
                .andExpect(status().isOk());
    }

    @Test
    void crossClanKinshipDirectSpouseResolved() throws Exception {
        mvc.perform(get("/api/v1/clans/" + clanLe.getId() + "/kinship")
                        .header("Authorization", bearer(memberLe))
                        .param("settingsTreeId", treeLe.getId().toString())
                        .param("fromMemberId", leCha.getId().toString())
                        .param("toMemberId", tranMe.getId().toString())
                        .param("linkedClanId", clanTran.getId().toString())
                        .param("mode", "FAMILY"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("RESOLVED"))
                .andExpect(jsonPath("$.data.linkedClanId").value(clanTran.getId()))
                .andExpect(jsonPath("$.data.relations[0].type").value("PARTNERSHIP"))
                .andExpect(jsonPath("$.data.relations[0].fromCallsTo").value("vợ"))
                .andExpect(jsonPath("$.data.relations[0].toCallsFrom").value("chồng"))
                .andExpect(jsonPath("$.data.memberTreeIds." + leCha.getId()).value(treeLe.getId()))
                .andExpect(jsonPath("$.data.memberTreeIds." + tranMe.getId()).value(treeTran.getId()));
    }

    @Test
    void crossClanKinshipDaughterInLawResolved() throws Exception {
        // LeCu is father of LeCha; LeCha is husband of TranMe -> TranMe is con dâu of LeCu
        mvc.perform(get("/api/v1/clans/" + clanLe.getId() + "/kinship")
                        .header("Authorization", bearer(memberLe))
                        .param("settingsTreeId", treeLe.getId().toString())
                        .param("fromMemberId", leCu.getId().toString())
                        .param("toMemberId", tranMe.getId().toString())
                        .param("linkedClanId", clanTran.getId().toString())
                        .param("mode", "FAMILY"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("RESOLVED"))
                .andExpect(jsonPath("$.data.relations[0].type").value("AFFINITY"))
                .andExpect(jsonPath("$.data.relations[0].fromCallsTo").value("con dâu"))
                .andExpect(jsonPath("$.data.relations[0].toCallsFrom").value("bố chồng"))
                .andExpect(jsonPath("$.data.memberTreeIds." + leCu.getId()).value(treeLe.getId()))
                .andExpect(jsonPath("$.data.memberTreeIds." + tranMe.getId()).value(treeTran.getId()));
    }

    @Test
    void unlinkedClanQueryDenied() throws Exception {
        Clan unlinkedClan = newClan(newUser());

        mvc.perform(get("/api/v1/clans/" + clanLe.getId() + "/kinship")
                        .header("Authorization", bearer(memberLe))
                        .param("settingsTreeId", treeLe.getId().toString())
                        .param("fromMemberId", leCu.getId().toString())
                        .param("toMemberId", tranMe.getId().toString())
                        .param("linkedClanId", unlinkedClan.getId().toString())
                        .param("mode", "FAMILY"))
                .andExpect(status().isForbidden());
    }

    @Test
    void revokedSharingGrantDeniesCrossClanKinship() throws Exception {
        // Revoke grant
        mvc.perform(delete("/api/v1/clans/" + clanLe.getId() + "/genealogy-link-requests/" + linkRequestId + "/sharing-grant")
                        .header("Authorization", bearer(ownerLe)))
                .andExpect(status().isNoContent());

        // Now lookup across the clans is denied
        mvc.perform(get("/api/v1/clans/" + clanLe.getId() + "/kinship")
                        .header("Authorization", bearer(memberLe))
                        .param("settingsTreeId", treeLe.getId().toString())
                        .param("fromMemberId", leCu.getId().toString())
                        .param("toMemberId", tranMe.getId().toString())
                        .param("linkedClanId", clanTran.getId().toString())
                        .param("mode", "FAMILY"))
                .andExpect(status().isForbidden());
    }

    @Test
    void queryWithoutLinkedClanParamDoesNotFindForeignMember() throws Exception {
        // Without linkedClanId, querying a member belonging to Clan Trần in Clan Lê returns 404
        mvc.perform(get("/api/v1/clans/" + clanLe.getId() + "/kinship")
                        .header("Authorization", bearer(memberLe))
                        .param("settingsTreeId", treeLe.getId().toString())
                        .param("fromMemberId", leCu.getId().toString())
                        .param("toMemberId", tranMe.getId().toString())
                        .param("mode", "FAMILY"))
                .andExpect(status().isNotFound());
    }
}

package com.company.project.module.familytree.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.company.project.module.clan.entity.Clan;
import com.company.project.module.clan.enums.MembershipStatus;
import com.company.project.module.familytree.GenealogyTestFixture;
import com.company.project.module.familytree.entity.FamilyMember;
import com.company.project.module.familytree.entity.FamilyTree;
import com.company.project.module.familytree.entity.SourceEvidence;
import com.company.project.module.user.entity.User;

import jakarta.persistence.EntityManager;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.Map;

@SpringBootTest
@AutoConfigureMockMvc
class FamilyTreeSecurityIntegrationTest extends GenealogyTestFixture {
    @Autowired private EntityManager em;
    @Autowired private TransactionTemplate tx;
    private User owner, reader, stranger, banned;
    private Clan clan;
    private FamilyTree tree;
    private FamilyMember member;

    @BeforeEach
    void setup() {
        owner = newUser();
        reader = newUser();
        stranger = newUser();
        banned = newUser();
        clan = newClan(owner);
        tree = newTree(clan);
        member = newMember(tree, "Nguyễn Văn An");
        membership(reader, clan, MembershipStatus.ACTIVE);
        membership(banned, clan, MembershipStatus.BANNED);
    }

    @Test
    void noJwtCannotReadOrCreate() throws Exception {
        mvc.perform(get("/api/v1/family-trees/{id}", tree.getId()))
                .andExpect(status().isUnauthorized());
        mvc.perform(
                        post("/api/v1/family-members")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(
                                        json.writeValueAsString(
                                                Map.of(
                                                        "familyTreeId",
                                                        tree.getId(),
                                                        "fullName",
                                                        "Test member"))))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void ownerAndActiveMemberReadLegacyEndpoints() throws Exception {
        for (User actor : new User[] {owner, reader}) {
            mvc.perform(
                            get("/api/v1/family-trees/{id}", tree.getId())
                                    .header("Authorization", bearer(actor)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.id").value(tree.getId()));
            mvc.perform(
                            get("/api/v1/family-members/{id}", member.getId())
                                    .header("Authorization", bearer(actor)))
                    .andExpect(status().isOk());
            mvc.perform(
                            get("/api/v1/family-members")
                                    .param("familyTreeId", tree.getId().toString())
                                    .header("Authorization", bearer(actor)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.totalElements").value(1));
        }
    }

    @Test
    void outsiderAndBannedCannotReadAnyLegacyRoute() throws Exception {
        for (User actor : new User[] {stranger, banned}) {
            mvc.perform(
                            get("/api/v1/family-trees/{id}", tree.getId())
                                    .header("Authorization", bearer(actor)))
                    .andExpect(status().isNotFound());
            mvc.perform(
                            get("/api/v1/family-members/{id}", member.getId())
                                    .header("Authorization", bearer(actor)))
                    .andExpect(status().isNotFound());
            mvc.perform(
                            get("/api/v1/family-trees")
                                    .param("clanId", clan.getId().toString())
                                    .header("Authorization", bearer(actor)))
                    .andExpect(status().isNotFound());
            mvc.perform(
                            get("/api/v1/family-members")
                                    .param("familyTreeId", tree.getId().toString())
                                    .header("Authorization", bearer(actor)))
                    .andExpect(status().isNotFound());
        }
    }

    @Test
    void memberCannotWriteEvenWithActiveMembership() throws Exception {
        mvc.perform(
                        post("/api/v1/family-trees")
                                .header("Authorization", bearer(reader))
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(
                                        json.writeValueAsString(
                                                Map.of(
                                                        "clanId",
                                                        clan.getId(),
                                                        "name",
                                                        "Forged tree"))))
                .andExpect(status().isForbidden());
        mvc.perform(
                        post("/api/v1/family-members")
                                .header("Authorization", bearer(reader))
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(
                                        json.writeValueAsString(
                                                Map.of(
                                                        "familyTreeId",
                                                        tree.getId(),
                                                        "fullName",
                                                        "Forged member"))))
                .andExpect(status().isForbidden());
        mvc.perform(
                        delete("/api/v1/family-members/{id}", member.getId())
                                .header("Authorization", bearer(reader)))
                .andExpect(status().isForbidden());
        assertThat(members.findById(member.getId())).isPresent();
    }

    @Test
    void ownerCreatesTreeAndMemberButCannotAssignAnotherAccount() throws Exception {
        mvc.perform(
                        post("/api/v1/family-trees")
                                .header("Authorization", bearer(owner))
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(
                                        json.writeValueAsString(
                                                Map.of(
                                                        "clanId",
                                                        clan.getId(),
                                                        "name",
                                                        "New genealogy"))))
                .andExpect(status().isCreated());
        mvc.perform(
                        post("/api/v1/family-members")
                                .header("Authorization", bearer(owner))
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(
                                        json.writeValueAsString(
                                                Map.of(
                                                        "familyTreeId",
                                                        tree.getId(),
                                                        "fullName",
                                                        "New person"))))
                .andExpect(status().isCreated());
        mvc.perform(
                        post("/api/v1/family-members")
                                .header("Authorization", bearer(owner))
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(
                                        json.writeValueAsString(
                                                Map.of(
                                                        "familyTreeId",
                                                        tree.getId(),
                                                        "fullName",
                                                        "Takeover",
                                                        "userId",
                                                        stranger.getId()))))
                .andExpect(status().isBadRequest());
    }

    @Test
    void legacyClanWithNullOwnerFailsClosed() throws Exception {
        Clan legacy = newClan(null);
        FamilyTree oldTree = newTree(legacy);
        membership(reader, legacy, MembershipStatus.ACTIVE);
        mvc.perform(
                        get("/api/v1/family-trees/{id}", oldTree.getId())
                                .header("Authorization", bearer(reader)))
                .andExpect(status().isNotFound());
        mvc.perform(
                        delete("/api/v1/family-trees/{id}", oldTree.getId())
                                .header("Authorization", bearer(reader)))
                .andExpect(status().isForbidden());
    }

    @Test
    void differentClanOwnerCannotModifyTreeOrMember() throws Exception {
        newClan(stranger);
        mvc.perform(
                        delete("/api/v1/family-trees/{id}", tree.getId())
                                .header("Authorization", bearer(stranger)))
                .andExpect(status().isForbidden());
        mvc.perform(
                        delete("/api/v1/family-members/{id}", member.getId())
                                .header("Authorization", bearer(stranger)))
                .andExpect(status().isForbidden());
    }

    @Test
    void referencedTreeAndMemberCannotBeHardDeleted() throws Exception {
        mvc.perform(
                        delete("/api/v1/family-trees/{id}", tree.getId())
                                .header("Authorization", bearer(owner)))
                .andExpect(status().isConflict());
        tx.executeWithoutResult(
                s ->
                        em.persist(
                                SourceEvidence.builder()
                                        .familyMember(
                                                em.getReference(FamilyMember.class, member.getId()))
                                        .title("Fixture evidence")
                                        .build()));
        mvc.perform(
                        delete("/api/v1/family-members/{id}", member.getId())
                                .header("Authorization", bearer(owner)))
                .andExpect(status().isConflict());
        assertThat(members.findById(member.getId())).isPresent();
    }

    @Test
    void ownerDeletesUnreferencedMemberButTreeRetainsAudit() throws Exception {
        mvc.perform(
                        delete("/api/v1/family-members/{id}", member.getId())
                                .header("Authorization", bearer(owner)))
                .andExpect(status().isNoContent());
        mvc.perform(
                        delete("/api/v1/family-trees/{id}", tree.getId())
                                .header("Authorization", bearer(owner)))
                .andExpect(status().isConflict());
        var empty = newTree(clan);
        mvc.perform(
                        delete("/api/v1/family-trees/{id}", empty.getId())
                                .header("Authorization", bearer(owner)))
                .andExpect(status().isNoContent());
    }

    @Test
    void badPagingIs400() throws Exception {
        for (String size : new String[] {"0", "101", "-1"}) {
            mvc.perform(
                            get("/api/v1/family-members")
                                    .param("familyTreeId", tree.getId().toString())
                                    .param("size", size)
                                    .header("Authorization", bearer(owner)))
                    .andExpect(status().isBadRequest());
        }
        mvc.perform(
                        get("/api/v1/family-trees")
                                .param("clanId", clan.getId().toString())
                                .param("page", "-1")
                                .header("Authorization", bearer(owner)))
                .andExpect(status().isBadRequest());
    }
}

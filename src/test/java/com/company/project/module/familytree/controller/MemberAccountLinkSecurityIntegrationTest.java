package com.company.project.module.familytree.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.company.project.module.clan.enums.MembershipStatus;
import com.company.project.module.familytree.GenealogyTestFixture;
import com.company.project.module.familytree.entity.FamilyMember;
import com.company.project.module.familytree.entity.FamilyTree;
import com.company.project.module.familytree.enums.AccountLinkStatus;
import com.company.project.module.familytree.enums.GenealogyVisibility;
import com.company.project.module.familytree.repository.MemberAccountLinkRepository;
import com.company.project.module.user.entity.User;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.ResultActions;

import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

@SpringBootTest
@AutoConfigureMockMvc
class MemberAccountLinkSecurityIntegrationTest extends GenealogyTestFixture {
    @Autowired MemberAccountLinkRepository links;
    User owner, target, reader;
    FamilyTree tree;
    FamilyMember m;

    @BeforeEach
    void setup() {
        owner = newUser();
        target = newUser();
        reader = newUser();
        var clan = newClan(owner);
        tree = newTree(clan);
        m = newMember(tree, "Person");
        membership(target, clan, MembershipStatus.ACTIVE);
        membership(reader, clan, MembershipStatus.ACTIVE);
    }

    @Test
    void ownerCannotConfirmAndTargetMustConsent() throws Exception {
        long id = propose(m, target, owner);
        action(id, "confirm", owner, 0).andExpect(status().isForbidden());
        action(id, "confirm", target, 0)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("CONFIRMED"));
        action(id, "confirm", target, 0).andExpect(status().isConflict());
        mvc.perform(
                        get("/api/v1/family-members/" + m.getId())
                                .header("Authorization", bearer(target)))
                .andExpect(jsonPath("$.data.userId").doesNotExist());
    }

    @Test
    void listAndDetailsAreOwnerOrTargetOnly() throws Exception {
        long id = propose(m, target, owner);
        mvc.perform(get(route()).header("Authorization", bearer(target)))
                .andExpect(jsonPath("$.data.totalElements").value(1));
        mvc.perform(get(route()).header("Authorization", bearer(reader)))
                .andExpect(jsonPath("$.data.totalElements").value(0));
        mvc.perform(get(route() + "/" + id).header("Authorization", bearer(reader)))
                .andExpect(status().isNotFound());
    }

    @Test
    void oneConfirmedSelfProfilePerTreeAndRevokeReleasesIt() throws Exception {
        long id = propose(m, target, owner);
        var second = newMember(tree, "Second");
        long id2 = propose(second, target, owner);
        action(id, "confirm", target, 0).andExpect(status().isOk());
        action(id2, "confirm", target, 0).andExpect(status().isConflict());
        action(id, "revoke", target, 1).andExpect(status().isOk());
        action(id2, "confirm", target, 0).andExpect(status().isOk());
    }

    @Test
    void membershipRevocationBlocksConsentButAllowsOwnWithdrawal() throws Exception {
        long id = propose(m, target, owner);
        action(id, "confirm", target, 0).andExpect(status().isOk());
        var membership =
                memberships
                        .findByUserIdAndClanId(target.getId(), tree.getClan().getId())
                        .orElseThrow();
        membership.setStatus(MembershipStatus.BANNED);
        memberships.saveAndFlush(membership);
        mvc.perform(get(route() + "/" + id).header("Authorization", bearer(target)))
                .andExpect(status().isNotFound());
        action(id, "revoke", target, 1).andExpect(status().isOk());
    }

    @Test
    void staleVersionPrivateMemberAndOutsiderDenied() throws Exception {
        m.setVisibility(GenealogyVisibility.RESTRICTED);
        m = members.saveAndFlush(m);
        proposeRequest(m, target, owner).andExpect(status().isConflict());
        m.setVisibility(GenealogyVisibility.MEMBERS_ONLY);
        m = members.saveAndFlush(m);
        proposeRequest(m, newUser(), owner).andExpect(status().isConflict());
        proposeRequest(m, target, reader).andExpect(status().isForbidden());
        long id = propose(m, target, owner);
        action(id, "confirm", target, 99).andExpect(status().isConflict());
    }

    @Test
    void legacyUserDoesNotImplyConsent() throws Exception {
        m.setUser(target);
        members.saveAndFlush(m);
        mvc.perform(
                        get("/api/v1/family-members/" + m.getId())
                                .header("Authorization", bearer(owner)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.userId").doesNotExist());
        assertThat(links.findByMemberIdAndStatus(m.getId(), AccountLinkStatus.CONFIRMED)).isEmpty();
    }

    @Test
    void twoConcurrentConfirmationsHaveOneWinner() throws Exception {
        long id = propose(m, target, owner);
        long second = propose(newMember(tree, "Second"), target, owner);
        var gate = new CountDownLatch(1);
        var executor = Executors.newFixedThreadPool(2);
        try {
            var a =
                    executor.submit(
                            () -> {
                                gate.await();
                                return action(id, "confirm", target, 0)
                                        .andReturn()
                                        .getResponse()
                                        .getStatus();
                            });
            var b =
                    executor.submit(
                            () -> {
                                gate.await();
                                return action(second, "confirm", target, 0)
                                        .andReturn()
                                        .getResponse()
                                        .getStatus();
                            });
            gate.countDown();
            assertThat(List.of(a.get(30, TimeUnit.SECONDS), b.get(30, TimeUnit.SECONDS)))
                    .containsExactlyInAnyOrder(200, 409);
        } finally {
            executor.shutdownNow();
        }
    }

    private String route() {
        return "/api/v1/family-trees/" + tree.getId() + "/account-links";
    }

    private ResultActions proposeRequest(FamilyMember member, User to, User by) throws Exception {
        return mvc.perform(
                post(route())
                        .header("Authorization", bearer(by))
                        .contentType("application/json")
                        .content(
                                json.writeValueAsString(
                                        Map.of(
                                                "memberId",
                                                member.getId(),
                                                "targetUserId",
                                                to.getId()))));
    }

    private long propose(FamilyMember member, User to, User by) throws Exception {
        return json.readTree(
                        proposeRequest(member, to, by)
                                .andExpect(status().isCreated())
                                .andReturn()
                                .getResponse()
                                .getContentAsString())
                .at("/data/id")
                .asLong();
    }

    private ResultActions action(long id, String action, User by, long version) throws Exception {
        return mvc.perform(
                post(route() + "/" + id + "/" + action)
                        .header("Authorization", bearer(by))
                        .contentType("application/json")
                        .content("{\"expectedVersion\":" + version + "}"));
    }
}

package com.company.project.module.familytree.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.company.project.module.clan.enums.MembershipStatus;
import com.company.project.module.familytree.GenealogyTestFixture;
import com.company.project.module.familytree.entity.FamilyMember;
import com.company.project.module.familytree.entity.FamilyTree;
import com.company.project.module.familytree.enums.ChangeProposalStatus;
import com.company.project.module.familytree.enums.GenealogyVisibility;
import com.company.project.module.familytree.repository.ChangeProposalRepository;
import com.company.project.module.user.entity.User;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.ResultActions;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

@SpringBootTest
@AutoConfigureMockMvc
class ChangeProposalIntegrationTest extends GenealogyTestFixture {
    @Autowired ChangeProposalRepository proposals;
    User owner, reader, another;
    FamilyTree tree;
    FamilyMember a, b;

    @BeforeEach
    void setup() {
        owner = newUser();
        reader = newUser();
        another = newUser();
        var clan = newClan(owner);
        membership(reader, clan, MembershipStatus.ACTIVE);
        membership(another, clan, MembershipStatus.ACTIVE);
        tree = newTree(clan);
        a = newMember(tree, "A");
        b = newMember(tree, "B");
    }

    @Test
    void partnershipProposalIsRecheckedAtApprovalAgainstAdoptionEvidence() throws Exception {
        mvc.perform(post(base() + "/relationships").header("Authorization", bearer(owner))
                .contentType("application/json").content(json.writeValueAsString(Map.of(
                        "fromMemberId", a.getId(), "toMemberId", b.getId(),
                        "relationshipType", "PARENT_CHILD", "parentageKind", "ADOPTIVE",
                        "parentRole", "FATHER", "sourceNote", "Adoption register"))))
                .andExpect(status().isCreated());
        long id = propose("CREATE_RELATIONSHIP", null, Map.of(
                "fromMemberId", a.getId(), "toMemberId", b.getId(),
                "relationshipType", "SPOUSE", "partnershipState", "ACTIVE",
                "sourceNote", "Proposed partnership"));
        review(id, owner, "APPROVED").andExpect(status().isConflict());
        assertThat(proposals.findById(id).orElseThrow().getStatus()).isEqualTo(ChangeProposalStatus.PENDING);
    }

    @Test
    void memberChangeWaitsForOwnerAndAuditHasNoCopiedName() throws Exception {
        long id =
                propose(
                        "PATCH_MEMBER",
                        a.getId(),
                        Map.of("expectedVersion", 0, "fullName", "Tên mới"));
        assertThat(members.findById(a.getId()).orElseThrow().getFullName()).isEqualTo("A");
        review(id, reader, "APPROVED").andExpect(status().isForbidden());
        review(id, owner, "APPROVED")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("APPROVED"));
        assertThat(members.findById(a.getId()).orElseThrow().getFullName()).isEqualTo("Tên mới");
        var history =
                mvc.perform(get(base() + "/history").header("Authorization", bearer(owner)))
                        .andExpect(status().isOk())
                        .andReturn()
                        .getResponse()
                        .getContentAsString();
        assertThat(history).doesNotContain("Tên mới");
        mvc.perform(get(base() + "/history").header("Authorization", bearer(reader)))
                .andExpect(status().isForbidden());
    }

    @Test
    void staleApprovalRollsBackReviewAndProfile() throws Exception {
        long id =
                propose(
                        "PATCH_MEMBER",
                        a.getId(),
                        Map.of("expectedVersion", 0, "fullName", "Stale"));
        mvc.perform(
                        patch("/api/v1/family-members/" + a.getId())
                                .header("Authorization", bearer(owner))
                                .contentType("application/json")
                                .content("{\"expectedVersion\":0,\"fullName\":\"Fresh\"}"))
                .andExpect(status().isOk());
        review(id, owner, "APPROVED").andExpect(status().isConflict());
        assertThat(proposals.findById(id).orElseThrow().getStatus())
                .isEqualTo(ChangeProposalStatus.PENDING);
        assertThat(members.findById(a.getId()).orElseThrow().getFullName()).isEqualTo("Fresh");
    }

    @Test
    void cycleRecheckedAtApprovalAndRejectionDoesNotApply() throws Exception {
        var otherParent = newMember(tree, "Other parent");
        for (var subject : List.of(a, b)) {
            mvc.perform(
                            post(base() + "/relationships")
                                    .header("Authorization", bearer(owner))
                                    .contentType("application/json")
                                    .content(
                                            json.writeValueAsString(
                                                    Map.of(
                                                            "fromMemberId",
                                                            subject.getId(),
                                                            "toMemberId",
                                                            otherParent.getId(),
                                                            "relationshipType",
                                                            "SPOUSE",
                                                            "partnershipState",
                                                            "ACTIVE",
                                                            "sourceNote",
                                                            "Hôn phối"))))
                    .andExpect(status().isCreated());
        }
        var payload =
                Map.of(
                        "fromMemberId",
                        a.getId(),
                        "toMemberId",
                        b.getId(),
                        "relationshipType",
                        "PARENT_CHILD",
                        "parentageKind",
                        "BIOLOGICAL",
                        "parentRole",
                        "FATHER",
                        "otherParentId",
                        otherParent.getId(),
                        "sourceNote",
                        "Nguồn");
        long id = propose("CREATE_RELATIONSHIP", null, payload);
        var reverse = new LinkedHashMap<String, Object>(payload);
        reverse.put("fromMemberId", b.getId());
        reverse.put("toMemberId", a.getId());
        mvc.perform(
                        post(base() + "/relationships")
                                .header("Authorization", bearer(owner))
                                .contentType("application/json")
                                .content(json.writeValueAsString(reverse)))
                .andExpect(status().isCreated());
        review(id, owner, "APPROVED").andExpect(status().isConflict());
        review(id, owner, "REJECTED")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("REJECTED"));
        review(id, owner, "APPROVED").andExpect(status().isConflict());
    }

    @Test
    void payloadAndCountsScopedToProposerAndCurrentVisibility() throws Exception {
        long id =
                propose("PATCH_MEMBER", a.getId(), Map.of("expectedVersion", 0, "fullName", "New"));
        mvc.perform(get(base() + "/proposals").header("Authorization", bearer(reader)))
                .andExpect(jsonPath("$.data.totalElements").value(1))
                .andExpect(jsonPath("$.data.content[0].payloadJson").doesNotExist());
        mvc.perform(get(base() + "/proposals/" + id).header("Authorization", bearer(another)))
                .andExpect(status().isNotFound());
        a.setVisibility(GenealogyVisibility.RESTRICTED);
        members.saveAndFlush(a);
        mvc.perform(get(base() + "/proposals").header("Authorization", bearer(reader)))
                .andExpect(jsonPath("$.data.totalElements").value(0));
        mvc.perform(get(base() + "/proposals/" + id).header("Authorization", bearer(reader)))
                .andExpect(status().isNotFound());
    }

    @Test
    void payloadAllowlistAndScopeRejectAccountHijacking() throws Exception {
        request("PATCH_MEMBER", a.getId(), Map.of("expectedVersion", 0, "userId", reader.getId()))
                .andExpect(status().isBadRequest());
        var foreign = newMember(newTree(newClan(owner)), "Foreign");
        request("PATCH_MEMBER", foreign.getId(), Map.of("expectedVersion", 0, "fullName", "New"))
                .andExpect(status().isNotFound());
        request(
                        "CREATE_RELATIONSHIP",
                        null,
                        Map.of(
                                "fromMemberId",
                                a.getId(),
                                "toMemberId",
                                b.getId(),
                                "relationshipType",
                                "SPOUSE",
                                "sourceNote",
                                "Nguồn",
                                "status",
                                "ACCEPTED"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void doubleApprovalHasOneWinner() throws Exception {
        long id =
                propose(
                        "PATCH_MEMBER",
                        a.getId(),
                        Map.of("expectedVersion", 0, "fullName", "Approved"));
        var gate = new CountDownLatch(1);
        var pool = Executors.newFixedThreadPool(2);
        try {
            var x =
                    pool.submit(
                            () -> {
                                gate.await();
                                return review(id, owner, "APPROVED")
                                        .andReturn()
                                        .getResponse()
                                        .getStatus();
                            });
            var y =
                    pool.submit(
                            () -> {
                                gate.await();
                                return review(id, owner, "APPROVED")
                                        .andReturn()
                                        .getResponse()
                                        .getStatus();
                            });
            gate.countDown();
            assertThat(List.of(x.get(30, TimeUnit.SECONDS), y.get(30, TimeUnit.SECONDS)))
                    .containsExactlyInAnyOrder(200, 409);
        } finally {
            pool.shutdownNow();
        }
    }

    private String base() {
        return "/api/v1/family-trees/" + tree.getId();
    }

    private ResultActions request(String action, Long target, Object payload) throws Exception {
        var body = new LinkedHashMap<String, Object>();
        body.put("action", action);
        body.put("targetId", target);
        body.put("title", "Đề nghị sửa");
        body.put("payload", payload);
        return mvc.perform(
                post(base() + "/proposals")
                        .header("Authorization", bearer(reader))
                        .contentType("application/json")
                        .content(json.writeValueAsString(body)));
    }

    private long propose(String action, Long target, Object payload) throws Exception {
        return json.readTree(
                        request(action, target, payload)
                                .andExpect(status().isCreated())
                                .andReturn()
                                .getResponse()
                                .getContentAsString())
                .at("/data/id")
                .asLong();
    }

    private ResultActions review(long id, User actor, String decision) throws Exception {
        return mvc.perform(
                post(base() + "/proposals/" + id + "/review")
                        .header("Authorization", bearer(actor))
                        .contentType("application/json")
                        .content(
                                json.writeValueAsString(
                                        Map.of(
                                                "expectedVersion",
                                                0,
                                                "decision",
                                                decision,
                                                "comment",
                                                "Đã đối chiếu nguồn"))));
    }
}

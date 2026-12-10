package com.company.project.module.familytree.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.from;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.company.project.module.clan.enums.MembershipStatus;
import com.company.project.module.familytree.GenealogyTestFixture;
import com.company.project.module.familytree.entity.ChangeProposal;
import com.company.project.module.familytree.entity.FamilyMember;
import com.company.project.module.familytree.entity.FamilyTree;
import com.company.project.module.familytree.enums.ChangeProposalStatus;
import com.company.project.module.familytree.enums.ProposalAction;
import com.company.project.module.familytree.repository.ChangeProposalRepository;
import com.company.project.module.user.entity.User;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.ResultActions;

import java.util.List;
import java.util.Map;

@SpringBootTest
@AutoConfigureMockMvc
class GenealogyApiFlowIntegrationTest extends GenealogyTestFixture {
    @Autowired ChangeProposalRepository proposals;
    User owner, reader;
    FamilyTree tree;
    FamilyMember parent, child;

    @BeforeEach
    void setup() {
        owner = newUser();
        reader = newUser();
        var clan = newClan(owner);
        membership(reader, clan, MembershipStatus.ACTIVE);
        tree = newTree(clan);
        parent = newMember(tree, "Nguyễn Văn Ánh");
        child = newMember(tree, "Nguyễn Văn B");
    }

    @Test
    void searchSelectProposeApproveKinshipAndVisibilityChangeFlow() throws Exception {
        var search =
                json.readTree(
                        mvc.perform(
                                        get(base() + "/members/search")
                                                .header("Authorization", bearer(reader))
                                                .param("q", "nguyen van b"))
                                .andExpect(status().isOk())
                                .andReturn()
                                .getResponse()
                                .getContentAsString());
        assertThat(search.at("/data/content/0/id").asLong()).isEqualTo(child.getId());
        kinship(parent, child).andExpect(jsonPath("$.data.status").value("UNDETERMINED"));
        var mother = newMember(tree, "Nguyễn Thị Mẹ");
        mvc.perform(
                        post(base() + "/relationships")
                                .header("Authorization", bearer(owner))
                                .contentType("application/json")
                                .content(
                                        json.writeValueAsString(
                                                Map.of(
                                                        "fromMemberId",
                                                        parent.getId(),
                                                        "toMemberId",
                                                        mother.getId(),
                                                        "relationshipType",
                                                        "SPOUSE",
                                                        "partnershipState",
                                                        "ACTIVE",
                                                        "sourceNote",
                                                        "Hôn phối"))))
                .andExpect(status().isCreated());
        var proposal =
                json.readTree(
                        mvc.perform(
                                        post(base() + "/proposals")
                                                .header("Authorization", bearer(reader))
                                                .contentType("application/json")
                                                .content(
                                                        json.writeValueAsString(
                                                                Map.of(
                                                                        "action",
                                                                        "CREATE_RELATIONSHIP",
                                                                        "title",
                                                                        "Nguồn gia đình",
                                                                        "payload",
                                                                        Map.of(
                                                                                "fromMemberId",
                                                                                parent.getId(),
                                                                                "toMemberId",
                                                                                child.getId(),
                                                                                "relationshipType",
                                                                                "PARENT_CHILD",
                                                                                "parentageKind",
                                                                                "BIOLOGICAL",
                                                                                "parentRole",
                                                                                "FATHER",
                                                                                "otherParentId",
                                                                                mother.getId(),
                                                                                "sourceNote",
                                                                                "Đã đối chiếu")))))
                                .andExpect(status().isCreated())
                                .andReturn()
                                .getResponse()
                                .getContentAsString());
        kinship(parent, child).andExpect(jsonPath("$.data.status").value("UNDETERMINED"));
        mvc.perform(
                        post(base() + "/proposals/" + proposal.at("/data/id").asLong() + "/review")
                                .header("Authorization", bearer(owner))
                                .contentType("application/json")
                                .content(
                                        "{\"expectedVersion\":0,\"decision\":\"APPROVED\",\"comment\":\"Nguồn đã xác minh\"}"))
                .andExpect(status().isOk());
        kinship(parent, child)
                .andExpect(jsonPath("$.data.relations[0].type").value("PARENT"))
                .andExpect(jsonPath("$.data.relations[0].fromCallsTo").value("con"));
        kinship(child, parent)
                .andExpect(jsonPath("$.data.relations[0].type").value("CHILD"))
                .andExpect(jsonPath("$.data.relations[0].fromCallsTo").value("cha"));
        mvc.perform(
                        patch("/api/v1/family-members/" + parent.getId())
                                .header("Authorization", bearer(owner))
                                .contentType("application/json")
                                .content("{\"expectedVersion\":0,\"visibility\":\"RESTRICTED\"}"))
                .andExpect(status().isOk());
        kinship(parent, child).andExpect(status().isNotFound());
        mvc.perform(
                        get(base() + "/members/search")
                                .header("Authorization", bearer(reader))
                                .param("q", "nguyen van anh"))
                .andExpect(jsonPath("$.data.totalElements").value(0));
    }

    @Test
    void openApiIncludesTheCompleteBackendFlowAndBearerScheme() throws Exception {
        var spec =
                json.readTree(
                        mvc.perform(get("/v3/api-docs"))
                                .andExpect(status().isOk())
                                .andReturn()
                                .getResponse()
                                .getContentAsString());
        assertThat(spec.at("/components/securitySchemes/bearerAuth/scheme").asText())
                .isEqualTo("bearer");
        assertThat(spec.get("security").toString()).contains("bearerAuth");
        var paths = spec.get("paths");
        for (String suffix :
                List.of(
                        "/members/search",
                        "/members/suggestions",
                        "/graph",
                        "/kinship",
                        "/relationships",
                        "/settings",
                        "/sibling-orders",
                        "/account-links",
                        "/evidence",
                        "/proposals",
                        "/merge",
                        "/merge-preview",
                        "/privacy-requests")) {
            assertThat(
                            paths.has(
                                    "/api/v1/family-trees/"
                                            + (suffix.equals("/settings") ? "{id}" : "{treeId}")
                                            + suffix))
                    .as(suffix)
                    .isTrue();
        }
        // The branch graph and succession modules are implemented, not placeholders.
        var branches = paths.path("/api/v1/family-trees/{treeId}/branches");
        assertThat(branches.has("get")).isTrue();
        assertThat(branches.has("post")).isTrue();
        assertThat(paths.path("/api/v1/family-trees/{treeId}/branches/{branchId}").has("patch")).isTrue();
        assertThat(paths.path("/api/v1/family-trees/{treeId}/branch-graph").has("get")).isTrue();
        assertThat(paths.path("/api/v1/family-trees/{treeId}/branch-graph/members/{memberId}/expand")
                .has("get")).isTrue();
        assertThat(paths.path("/api/v1/clans/{clanId}/succession/branch-heads/{branchId}").has("put"))
                .isTrue();
    }

    @Test
    void approvalRechecksStoredMemberTargetScope() throws Exception {
        var foreign = newMember(newTree(newClan(owner)), "Foreign");
        var p =
                proposals.saveAndFlush(
                        ChangeProposal.builder()
                                .familyTree(tree)
                                .subjectMember(parent)
                                .proposer(reader)
                                .action(ProposalAction.PATCH_MEMBER)
                                .targetId(foreign.getId())
                                .title("Malformed legacy proposal")
                                .payloadJson(
                                        "{\"expectedVersion\":0,\"fullName\":\"Must not write\"}")
                                .status(ChangeProposalStatus.PENDING)
                                .build());
        mvc.perform(
                        post(base() + "/proposals/" + p.getId() + "/review")
                                .header("Authorization", bearer(owner))
                                .contentType("application/json")
                                .content(
                                        "{\"expectedVersion\":0,\"decision\":\"APPROVED\",\"comment\":\"Review\"}"))
                .andExpect(status().isNotFound());
        assertThat(members.findById(foreign.getId()).orElseThrow().getFullName())
                .isEqualTo("Foreign");
    }

    private String base() {
        return "/api/v1/family-trees/" + tree.getId();
    }

    private ResultActions kinship(FamilyMember from, FamilyMember to) throws Exception {
        return mvc.perform(
                get(base() + "/kinship")
                        .header("Authorization", bearer(reader))
                        .param("fromMemberId", from.getId().toString())
                        .param("toMemberId", to.getId().toString()));
    }
}

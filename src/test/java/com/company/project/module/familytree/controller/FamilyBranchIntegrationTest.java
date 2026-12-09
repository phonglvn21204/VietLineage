package com.company.project.module.familytree.controller;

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
import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import java.util.List;
import java.util.Map;
import java.util.stream.StreamSupport;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasItem;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class FamilyBranchIntegrationTest extends GenealogyTestFixture {
    @Autowired FamilyRelationshipRepository relationships;
    User owner, reader;
    FamilyTree tree;
    FamilyMember root, a, b, c, d, spouse, spouseParent;

    @BeforeEach
    void setup() {
        owner = newUser();
        reader = newUser();
        var clan = newClan(owner);
        membership(reader, clan, MembershipStatus.ACTIVE);
        tree = newTree(clan);
        root = newMember(tree, "Thủy tổ");
        a = newMember(tree, "Ông A");
        b = newMember(tree, "Ông B");
        c = newMember(tree, "Con A");
        d = newMember(tree, "Cháu A");
        spouse = newMember(tree, "Phối ngẫu A");
        spouseParent = newMember(tree, "Cha phối ngẫu A");
        edge(root, a, true);
        edge(root, b, true);
        edge(a, c, true);
        edge(c, d, true);
        edge(spouseParent, spouse, true);
        edge(a, spouse, false);
    }

    @Test
    void overviewCollapsesBranchesAndExpansionStopsAtNestedBranch() throws Exception {
        long first = create(a, null);
        long nested = create(c, first);
        JsonNode overview = graph("/branch-graph?focusMemberId=" + root.getId() + "&depth=10", reader);
        assertThat(ids(overview)).contains(root.getId(), a.getId(), b.getId()).doesNotContain(c.getId(), d.getId());
        assertThat(overview.path("branches").get(0).path("collapsed").booleanValue()).isTrue();
        JsonNode expanded = graph("/branches/" + first + "/graph?depth=10", reader);
        assertThat(ids(expanded)).containsExactlyInAnyOrder(a.getId(), c.getId(), spouse.getId());
        assertThat(ids(expanded)).doesNotContain(root.getId(), b.getId(), d.getId(), spouseParent.getId());
        assertThat(expanded.path("branches").findValuesAsText("branchId")).contains(Long.toString(nested));
        assertThat(ids(graph("/branches/" + nested + "/graph?depth=10", reader)))
                .containsExactlyInAnyOrder(c.getId(), d.getId());
    }

    @Test
    void branchHierarchyAndDuplicateRootsAreValidatedBeforeMutation() throws Exception {
        long first = create(a, null);
        long nested = create(c, first);
        mvc.perform(post(route("/branches")).header("Authorization", bearer(owner)).contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("name", "Trùng", "rootMemberId", a.getId()))))
                .andExpect(status().isConflict());
        mvc.perform(patch(route("/branches/" + first)).header("Authorization", bearer(owner)).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"expectedVersion\":0,\"parentBranchId\":" + nested + "}"))
                .andExpect(status().isConflict());
        mvc.perform(post(route("/branches")).header("Authorization", bearer(owner)).contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("name", "Sai gốc", "rootMemberId", b.getId(), "parentBranchId", first))))
                .andExpect(status().isConflict());
        mvc.perform(get(route("/branches/" + first)).header("Authorization", bearer(owner)))
                .andExpect(jsonPath("$.data.version").value(0)).andExpect(jsonPath("$.data.parentBranchId").doesNotExist());
    }

    @Test
    void archivedParentCannotHaveActiveChildrenAndRestoreChecksParent() throws Exception {
        long first = create(a, null);
        long nested = create(c, first);
        changeStatus(first, 0, "ARCHIVED", 409);
        changeStatus(nested, 0, "ARCHIVED", 200);
        changeStatus(first, 0, "ARCHIVED", 200);
        changeStatus(nested, 1, "ACTIVE", 409);
        mvc.perform(get(route("/branches/" + first + "/graph")).header("Authorization", bearer(owner)))
                .andExpect(status().isConflict());
    }

    @Test
    void editsAdvanceBranchAndTreeVersionsAndStalePatchCannotOverwrite() throws Exception {
        long before = trees.findById(tree.getId()).orElseThrow().getVersion();
        long branch = create(a, null);
        mvc.perform(patch(route("/branches/" + branch)).header("Authorization", bearer(owner)).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"expectedVersion\":0,\"name\":\"Chi cả\",\"description\":\"Mô tả\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.version").value(1));
        mvc.perform(patch(route("/branches/" + branch)).header("Authorization", bearer(owner)).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"expectedVersion\":0,\"name\":\"Ghi đè\"}"))
                .andExpect(status().isConflict());
        assertThat(trees.findById(tree.getId()).orElseThrow().getVersion()).isGreaterThan(before);
    }

    @Test
    void hiddenRootIsExcludedBeforePagingAndCannotBeUsedAsBridge() throws Exception {
        long hidden = create(a, null);
        create(b, null);
        a.setVisibility(GenealogyVisibility.RESTRICTED);
        members.saveAndFlush(a);
        mvc.perform(get(route("/branches")).header("Authorization", bearer(reader)))
                .andExpect(jsonPath("$.data.totalElements").value(1));
        mvc.perform(get(route("/branches/" + hidden)).header("Authorization", bearer(reader)))
                .andExpect(status().isNotFound());
        mvc.perform(get(route("/branches/" + hidden + "/graph")).header("Authorization", bearer(reader)))
                .andExpect(status().isNotFound());
        assertThat(ids(graph("/branch-graph?focusMemberId=" + root.getId(), reader)))
                .doesNotContain(a.getId(), c.getId(), d.getId());
    }

    @Test
    void privacyRemovalHidesAnchorsEvenFromOwnerAndRevokedMembershipCannotRead() throws Exception {
        long branch = create(a, null);
        a.setErasurePending(true);
        members.saveAndFlush(a);
        mvc.perform(get(route("/branches/" + branch + "/graph")).header("Authorization", bearer(owner)))
                .andExpect(status().isNotFound());
        memberships.delete(memberships.findByUserIdAndClanId(reader.getId(), tree.getClan().getId()).orElseThrow());
        mvc.perform(get(route("/branch-graph")).header("Authorization", bearer(reader))).andExpect(status().isNotFound());
    }

    @Test
    void onlyOwnerCanWriteAndReferencesMustBeInTheSameTree() throws Exception {
        FamilyMember foreign = newMember(newTree(tree.getClan()), "Khác cây");
        String body = json.writeValueAsString(Map.of("name", "Chi", "rootMemberId", foreign.getId()));
        mvc.perform(post(route("/branches")).header("Authorization", bearer(owner)).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isNotFound());
        mvc.perform(post(route("/branches")).header("Authorization", bearer(reader)).contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"Chi\"}"))
                .andExpect(status().isForbidden());
        mvc.perform(get(route("/branch-graph")).header("Authorization", bearer(newUser()))).andExpect(status().isNotFound());
    }

    @Test
    void unanchoredBranchIsStoredButNotDrawnAndPreventsTreeDeletion() throws Exception {
        FamilyTree empty = newTree(tree.getClan());
        String base = "/api/v1/family-trees/" + empty.getId();
        String body = mvc.perform(post(base + "/branches").header("Authorization", bearer(owner)).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Chưa rõ tổ chi\"}"))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        long id = json.readTree(body).path("data").path("id").longValue();
        mvc.perform(get(base + "/branch-graph").header("Authorization", bearer(reader)))
                .andExpect(jsonPath("$.data.branches.length()").value(0));
        mvc.perform(get(base + "/branches/" + id + "/graph").header("Authorization", bearer(owner))).andExpect(status().isConflict());
        mvc.perform(delete(base).header("Authorization", bearer(owner))).andExpect(status().isConflict());
    }

    @Test
    void graphLimitsAreExplicitAndUnknownParametersAndMalformedInputsFail() throws Exception {
        long branch = create(a, null);
        JsonNode limited = graph("/branches/" + branch + "/graph?maxNodes=1&depth=10", owner);
        assertThat(ids(limited)).containsExactly(a.getId());
        assertThat(limited.path("graph").path("limitReached").booleanValue()).isTrue();
        JsonNode edgeLimited = graph("/branches/" + branch + "/graph?maxEdges=1&depth=10", owner);
        assertThat(edgeLimited.path("graph").path("edges").size()).isEqualTo(1);
        assertThat(edgeLimited.path("graph").path("limitReached").booleanValue()).isTrue();
        mvc.perform(get(route("/branch-graph?includeArchived=true")).header("Authorization", bearer(owner))).andExpect(status().isBadRequest());
        mvc.perform(get(route("/branches/" + branch + "/graph?depth=21")).header("Authorization", bearer(owner))).andExpect(status().isBadRequest());
        for (String body : List.of("{\"name\":\"Chi\",\"ownerId\":1}", "{\"name\":null}", "{\"name\":\"Chi\",\"rootMemberId\":\"1\"}")) {
            mvc.perform(post(route("/branches")).header("Authorization", bearer(owner)).contentType(MediaType.APPLICATION_JSON).content(body))
                    .andExpect(status().isBadRequest());
        }
    }

    @Test
    void rootAndFounderMergeConflictsAppearInPreview() throws Exception {
        create(a, null);
        mvc.perform(get(route("/merge-preview")).header("Authorization", bearer(owner))
                        .param("sourceMemberId", a.getId().toString()).param("targetMemberId", b.getId().toString()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.conflicts", hasItem("BRANCH_ROOT_IN_USE")));
        mvc.perform(patch("/api/v1/clans/" + tree.getClan().getId() + "/heritage-profile")
                        .header("Authorization", bearer(owner)).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"expectedVersion\":0,\"founderMemberId\":" + c.getId() + "}"))
                .andExpect(status().isOk());
        mvc.perform(get(route("/merge-preview")).header("Authorization", bearer(owner))
                        .param("sourceMemberId", c.getId().toString()).param("targetMemberId", b.getId().toString()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.conflicts", hasItem("HERITAGE_FOUNDER_IN_USE")));
    }

    @Test
    void concurrentEditsCannotBothConsumeTheSameVersion() throws Exception {
        long branch = create(a, null);
        var ready = new CountDownLatch(2);
        var start = new CountDownLatch(1);
        var pool = Executors.newFixedThreadPool(2);
        try {
            var task = (Callable<Integer>) () -> {
                ready.countDown();
                if (!start.await(10, TimeUnit.SECONDS)) {
                    throw new IllegalStateException("Concurrent request did not start");
                }
                return mvc.perform(patch(route("/branches/" + branch)).header("Authorization", bearer(owner))
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"expectedVersion\":0,\"name\":\"Concurrent edit\"}"))
                        .andReturn().getResponse().getStatus();
            };
            var first = pool.submit(task);
            var second = pool.submit(task);
            assertThat(ready.await(10, TimeUnit.SECONDS)).isTrue();
            start.countDown();
            assertThat(List.of(first.get(20, TimeUnit.SECONDS), second.get(20, TimeUnit.SECONDS)))
                    .containsExactlyInAnyOrder(200, 409);
        } finally {
            start.countDown();
            pool.shutdownNow();
        }
    }

    private long create(FamilyMember anchor, Long parent) throws Exception {
        var body = json.createObjectNode().put("name", "Chi " + anchor.getFullName()).put("rootMemberId", anchor.getId());
        if (parent != null) {
            body.put("parentBranchId", parent);
        }
        String result = mvc.perform(post(route("/branches")).header("Authorization", bearer(owner)).contentType(MediaType.APPLICATION_JSON)
                        .content(body.toString())).andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return json.readTree(result).path("data").path("id").longValue();
    }

    private JsonNode graph(String suffix, User user) throws Exception {
        return json.readTree(mvc.perform(get(route(suffix)).header("Authorization", bearer(user)))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString()).path("data");
    }

    private List<Long> ids(JsonNode data) {
        return StreamSupport.stream(data.path("graph").path("nodes").spliterator(), false)
                .map(node -> node.path("id").longValue()).toList();
    }

    private void changeStatus(long id, long version, String state, int expected) throws Exception {
        mvc.perform(patch(route("/branches/" + id)).header("Authorization", bearer(owner)).contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("expectedVersion", version, "status", state))))
                .andExpect(status().is(expected));
    }

    private String route(String suffix) {
        return "/api/v1/family-trees/" + tree.getId() + suffix;
    }

    private void edge(FamilyMember from, FamilyMember to, boolean parent) {
        relationships.saveAndFlush(FamilyRelationship.builder().familyTree(tree).fromMember(from).toMember(to)
                .relationshipType(parent ? RelationshipType.PARENT_CHILD : RelationshipType.SPOUSE)
                .parentageKind(parent ? ParentageKind.BIOLOGICAL : null).parentRole(parent ? ParentRole.FATHER : null)
                .status(RelationshipStatus.ACCEPTED).visibility(GenealogyVisibility.MEMBERS_ONLY)
                .sourceNote("Synthetic branch test evidence").episode(parent ? null : "marriage-1")
                .canonicalKey("branch-" + from.getId() + "-" + to.getId()).build());
    }
}

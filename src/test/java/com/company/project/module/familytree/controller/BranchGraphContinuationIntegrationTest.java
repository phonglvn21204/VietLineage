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
import jakarta.persistence.EntityManagerFactory;
import org.hibernate.SessionFactory;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.http.MediaType;
import java.util.ArrayList;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.StreamSupport;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class BranchGraphContinuationIntegrationTest extends GenealogyTestFixture {
    @Autowired FamilyRelationshipRepository relationships;
    @Autowired JdbcTemplate jdbc;
    @Autowired EntityManagerFactory emf;
    User owner, reader;
    FamilyTree tree;
    FamilyMember root;

    @BeforeEach
    void setup() {
        owner = newUser();
        reader = newUser();
        var clan = newClan(owner);
        membership(reader, clan, MembershipStatus.ACTIVE);
        tree = newTree(clan);
        root = newMember(tree, "Root");
    }

    @Test
    void wideFamilyPaginatesEveryEdgeAndRetryIsStable() throws Exception {
        Set<Long> expected = new HashSet<>();
        for (int i = 0; i < 7; i++) {
            expected.add(edge(root, newMember(tree, "Child " + i), RelationshipType.PARENT_CHILD).getId());
        }
        var initial = graph("/branch-graph?focusMemberId=" + root.getId() + "&maxNodes=1&depth=2", reader);
        assertThat(ids(initial, "nodes")).containsExactly(root.getId());
        long cursor = continuation(initial, root).path("childrenAfterRelationshipId").longValue();
        Set<Long> seen = new HashSet<>();
        for (int page = 0; page < 4; page++) {
            String route = expansion(root, "CHILDREN", cursor, 2);
            var result = graph(route, reader);
            assertThat(graph(route, reader)).isEqualTo(result);
            assertThat(ids(result, "nodes")).contains(root.getId()).hasSizeLessThanOrEqualTo(3);
            for (Long id : ids(result, "edges")) {
                assertThat(seen.add(id)).isTrue();
            }
            JsonNode next = result.path("expansion").path("nextAfterRelationshipId");
            if (page == 3) {
                assertThat(next.isNull()).isTrue();
                assertThat(continuation(result, root).path("childrenAfterRelationshipId").isMissingNode()).isTrue();
            } else {
                assertThat(next.longValue()).isGreaterThan(cursor);
                cursor = next.longValue();
            }
        }
        assertThat(seen).isEqualTo(expected);
    }

    @Test
    void depthBoundaryReportsContinuationWithoutCallingItBudgetTruncation() throws Exception {
        var child = newMember(tree, "Child");
        var grandchild = newMember(tree, "Grandchild");
        edge(root, child, RelationshipType.PARENT_CHILD);
        edge(child, grandchild, RelationshipType.PARENT_CHILD);
        var result = graph("/branch-graph?focusMemberId=" + root.getId() + "&depth=1", reader);
        assertThat(ids(result, "nodes")).containsExactly(root.getId(), child.getId());
        assertThat(result.path("graph").path("limitReached").booleanValue()).isFalse();
        assertThat(result.path("graph").path("hasMore").booleanValue()).isTrue();
        assertThat(continuation(result, child).path("childrenAfterRelationshipId").isNumber()).isTrue();
        assertThat(ids(graph(expansion(child, "CHILDREN", 0, 10), reader), "nodes"))
                .containsExactly(child.getId(), grandchild.getId());
    }

    @Test
    void archivedMiddleProfileKeepsDescendantsConnectedAndCanBeExpanded() throws Exception {
        var middle = newMember(tree, "Private archived name");
        middle.setAvatarUrl("https://example.test/private-avatar.png");
        members.saveAndFlush(middle);
        var child = newMember(tree, "Child");
        var grandchild = newMember(tree, "Grandchild");
        var upper = edge(root, middle, RelationshipType.PARENT_CHILD);
        var lower = edge(middle, child, RelationshipType.PARENT_CHILD);
        edge(child, grandchild, RelationshipType.PARENT_CHILD);
        archive(middle);

        var result = graph("/branch-graph?focusMemberId=" + root.getId() + "&depth=3", reader);
        assertThat(ids(result, "nodes")).contains(root.getId(), middle.getId(), child.getId(), grandchild.getId());
        assertThat(ids(result, "edges")).contains(upper.getId(), lower.getId());
        JsonNode connector = node(result, middle);
        assertThat(connector.path("archived").booleanValue()).isTrue();
        assertThat(connector.path("fullName").asText()).isEqualTo("Hồ sơ đã lưu trữ");
        assertThat(connector.path("avatarUrl").isNull()).isTrue();
        assertThat(connector.path("birthYear").isNull()).isTrue();

        var limited = graph("/branch-graph?focusMemberId=" + root.getId() + "&depth=1", reader);
        assertThat(continuation(limited, middle).path("childrenAfterRelationshipId").isNumber()).isTrue();
        var next = graph(expansion(middle, "CHILDREN", 0, 1), reader);
        assertThat(ids(next, "edges")).containsExactly(lower.getId());
        assertThat(node(next, middle).path("fullName").asText()).isEqualTo("Hồ sơ đã lưu trữ");
        assertThat(ids(graph("/branch-graph?depth=3", reader), "nodes")).contains(middle.getId(), child.getId());
        assertThat(ids(graph("/branch-graph?focusMemberId=" + root.getId() + "&depth=3", owner), "edges"))
                .contains(upper.getId(), lower.getId());
    }

    @Test
    void archivedBranchRootStillOpensForOwnerAndReaderCanTraverseWithoutBranchMetadata() throws Exception {
        var middle = newMember(tree, "Archived branch root");
        var child = newMember(tree, "Child");
        edge(root, middle, RelationshipType.PARENT_CHILD);
        edge(middle, child, RelationshipType.PARENT_CHILD);
        long branchId = createBranch(middle);
        archive(middle);

        var ownerOverview = graph("/branch-graph?focusMemberId=" + root.getId() + "&depth=3", owner);
        assertThat(ids(ownerOverview, "nodes")).contains(middle.getId()).doesNotContain(child.getId());
        assertThat(ownerOverview.path("branches").findValuesAsText("branchId")).contains(Long.toString(branchId));
        assertThat(ids(graph("/branches/" + branchId + "/graph?depth=2", owner), "nodes"))
                .contains(middle.getId(), child.getId());

        var readerOverview = graph("/branch-graph?focusMemberId=" + root.getId() + "&depth=3", reader);
        assertThat(ids(readerOverview, "nodes")).contains(middle.getId(), child.getId());
        assertThat(readerOverview.path("branches")).isEmpty();
        mvc.perform(get(route("/branches/" + branchId + "/graph")).header("Authorization", bearer(reader)))
                .andExpect(status().isNotFound());
    }

    @Test
    void restrictedOrPrivacyRemovedArchivedProfileCannotBridgeForReader() throws Exception {
        var restricted = newMember(tree, "Restricted");
        var hiddenChild = newMember(tree, "Hidden child");
        edge(root, restricted, RelationshipType.PARENT_CHILD);
        edge(restricted, hiddenChild, RelationshipType.PARENT_CHILD);
        restricted.setVisibility(GenealogyVisibility.RESTRICTED);
        members.saveAndFlush(restricted);
        archive(restricted);
        var readerGraph = graph("/branch-graph?focusMemberId=" + root.getId() + "&depth=3", reader);
        assertThat(ids(readerGraph, "nodes")).doesNotContain(restricted.getId(), hiddenChild.getId());
        assertThat(continuation(readerGraph, root).isEmpty()).isTrue();
        assertThat(ids(graph("/branch-graph?focusMemberId=" + root.getId() + "&depth=3", owner), "nodes"))
                .contains(restricted.getId(), hiddenChild.getId());

        var archived = members.findById(restricted.getId()).orElseThrow();
        archived.setErasurePending(true);
        members.saveAndFlush(archived);
        assertThat(ids(graph("/branch-graph?focusMemberId=" + root.getId() + "&depth=3", owner), "nodes"))
                .doesNotContain(restricted.getId(), hiddenChild.getId());
    }

    @Test
    void memberExpansionOpensOnlySelectedBranchAndRetainsNestedMarker() throws Exception {
        var child = newMember(tree, "Nested root");
        var grandchild = newMember(tree, "Grandchild");
        edge(root, child, RelationshipType.PARENT_CHILD);
        edge(child, grandchild, RelationshipType.PARENT_CHILD);
        long branchId = createBranch(root);
        long nestedId = createBranch(child);
        var initial = graph("/branches/" + branchId + "/graph?depth=10&expectedVersion=" + version(), reader);
        assertThat(ids(initial, "nodes")).containsExactly(root.getId(), child.getId());
        assertThat(continuation(initial, child).path("childrenAfterRelationshipId").isNumber()).isTrue();
        var expanded = graph(expansion(child, "CHILDREN", 0, 5), reader);
        assertThat(expanded.path("branchId").longValue()).isEqualTo(nestedId);
        assertThat(expanded.path("branches").get(0).path("collapsed").booleanValue()).isFalse();
        assertThat(ids(expanded, "nodes")).containsExactly(child.getId(), grandchild.getId());
    }

    @Test
    void wideLayerUsesBoundedQueriesInsteadOfOneQueryPerPerson() throws Exception {
        for (int i = 0; i < 100; i++) {
            edge(root, newMember(tree, "Child " + i), RelationshipType.PARENT_CHILD);
        }
        var stats = emf.unwrap(SessionFactory.class).getStatistics();
        boolean previous = stats.isStatisticsEnabled();
        stats.setStatisticsEnabled(true);
        stats.clear();
        try {
            var result = graph("/branch-graph?focusMemberId=" + root.getId() + "&depth=1&maxNodes=200", reader);
            assertThat(ids(result, "nodes")).hasSize(101);
            assertThat(stats.getPrepareStatementCount()).isLessThan(30);
        } finally {
            stats.setStatisticsEnabled(previous);
        }
    }

    @Test
    void missingSecondParentEdgeCanBeLoadedEvenWhenBothPeopleAreAlreadyVisible() throws Exception {
        var a = newMember(tree, "A");
        var b = newMember(tree, "B");
        var child = newMember(tree, "Child");
        edge(root, a, RelationshipType.PARENT_CHILD);
        edge(root, b, RelationshipType.PARENT_CHILD);
        edge(a, child, RelationshipType.PARENT_CHILD);
        var missing = edge(b, child, RelationshipType.PARENT_CHILD, ParentRole.MOTHER);
        var result = graph("/branch-graph?focusMemberId=" + root.getId() + "&depth=2&maxEdges=3", reader);
        assertThat(ids(result, "nodes")).contains(child.getId(), b.getId());
        assertThat(ids(result, "edges")).doesNotContain(missing.getId());
        long cursor = continuation(result, b).path("childrenAfterRelationshipId").longValue();
        assertThat(ids(graph(expansion(b, "CHILDREN", cursor, 1), reader), "edges")).containsExactly(missing.getId());
    }

    @Test
    void partnerPaginationWorksBothDirectionsWithoutTraversingTheirChildren() throws Exception {
        var first = newMember(tree, "First partner");
        // PostgreSQL canonicalizes symmetric pairs by ascending member ID.
        root = newMember(tree, "Middle partner");
        var second = newMember(tree, "Second partner");
        var otherChild = newMember(tree, "Other child");
        var e1 = edge(first, root, RelationshipType.SPOUSE);
        var e2 = edge(root, second, RelationshipType.PARTNER);
        edge(second, otherChild, RelationshipType.PARENT_CHILD);
        var initial = graph("/branch-graph?focusMemberId=" + root.getId() + "&maxNodes=1", reader);
        assertThat(continuation(initial, root).path("partnersAfterRelationshipId").isNumber()).isTrue();
        var p1 = graph(expansion(root, "PARTNERS", 0, 1), reader);
        assertThat(ids(p1, "edges")).containsExactly(e1.getId());
        var p2 = graph(expansion(root, "PARTNERS", p1.path("expansion").path("nextAfterRelationshipId").longValue(), 1), reader);
        assertThat(ids(p2, "edges")).containsExactly(e2.getId());
        assertThat(ids(p2, "nodes")).doesNotContain(otherChild.getId());
    }

    @Test
    void privacyAndUnacceptedFactsDoNotLeakThroughContinuationOrPaging() throws Exception {
        var hidden = newMember(tree, "Hidden");
        hidden.setVisibility(GenealogyVisibility.RESTRICTED);
        members.saveAndFlush(hidden);
        edge(root, hidden, RelationshipType.PARENT_CHILD);
        var removed = newMember(tree, "Removed");
        removed.setDirectIdentifiersRemoved(true);
        members.saveAndFlush(removed);
        edge(root, removed, RelationshipType.PARENT_CHILD);
        var pending = edge(root, newMember(tree, "Pending"), RelationshipType.PARENT_CHILD);
        pending.setStatus(RelationshipStatus.PROPOSED);
        pending.setCanonicalKey(null);
        relationships.saveAndFlush(pending);
        var privateEdge = edge(root, newMember(tree, "Private fact"), RelationshipType.PARENT_CHILD);
        privateEdge.setVisibility(GenealogyVisibility.RESTRICTED);
        relationships.saveAndFlush(privateEdge);
        var result = graph("/branch-graph?focusMemberId=" + root.getId() + "&depth=0", reader);
        assertThat(result.path("continuations")).isEmpty();
        assertThat(ids(graph(expansion(root, "CHILDREN", 0, 1), reader), "edges")).isEmpty();
        assertThat(ids(graph(expansion(root, "CHILDREN", 0, 10), owner), "nodes"))
                .contains(hidden.getId(), privateEdge.getToMember().getId()).doesNotContain(removed.getId());
        mvc.perform(get(route(expansion(hidden, "CHILDREN", 0, 10))).header("Authorization", bearer(reader)))
                .andExpect(status().isNotFound());
    }

    @Test
    void rootsUseIndependentKeysetAndOnlyVisibleIncomingEdges() throws Exception {
        var independent = newMember(tree, "Independent");
        var hiddenParent = newMember(tree, "Hidden parent");
        hiddenParent.setVisibility(GenealogyVisibility.RESTRICTED);
        members.saveAndFlush(hiddenParent);
        var child = newMember(tree, "Visible child");
        edge(hiddenParent, child, RelationshipType.PARENT_CHILD);
        Set<Long> seen = new HashSet<>();
        long after = 0;
        for (int i = 0; i < 3; i++) {
            var result = graph("/branch-graph?depth=0&maxNodes=1&expectedVersion=" + version() + "&afterRootId=" + after, reader);
            seen.addAll(ids(result, "nodes"));
            if (i < 2) {
                assertThat(result.path("nextRootAfterId").isNumber()).isTrue();
                after = result.path("nextRootAfterId").longValue();
            } else {
                assertThat(result.path("nextRootAfterId").isNull()).isTrue();
            }
        }
        assertThat(seen).containsExactlyInAnyOrder(root.getId(), independent.getId(), child.getId());
    }

    @Test
    void staleVersionAndRevokedMembershipCannotContinue() throws Exception {
        String stale = expansion(root, "CHILDREN", 0, 10);
        tree.setName("Changed tree");
        trees.saveAndFlush(tree);
        mvc.perform(get(route(stale)).header("Authorization", bearer(reader))).andExpect(status().isConflict());
        mvc.perform(get(route("/branch-graph?expectedVersion=" + (version() - 1)))
                .header("Authorization", bearer(reader))).andExpect(status().isConflict());
        memberships.delete(memberships.findByUserIdAndClanId(reader.getId(), tree.getClan().getId()).orElseThrow());
        mvc.perform(get(route(expansion(root, "CHILDREN", 0, 10))).header("Authorization", bearer(reader)))
                .andExpect(status().isNotFound());
    }

    @Test
    void invalidCursorParametersAndForeignMemberAreRejected() throws Exception {
        for (String suffix : List.of("?limit=1", "?expectedVersion=0&limit=0", "?expectedVersion=0&limit=501",
                "?expectedVersion=0&afterRelationshipId=-1", "?expectedVersion=0&kind=ANCESTORS",
                "?expectedVersion=0&page=1")) {
            mvc.perform(get(route("/branch-graph/members/" + root.getId() + "/expand" + suffix))
                    .header("Authorization", bearer(owner))).andExpect(status().isBadRequest());
        }
        mvc.perform(get(route("/branch-graph?afterRootId=1")).header("Authorization", bearer(owner)))
                .andExpect(status().isBadRequest());
        var foreign = newMember(newTree(tree.getClan()), "Foreign");
        mvc.perform(get(route(expansion(foreign, "CHILDREN", 0, 10))).header("Authorization", bearer(owner)))
                .andExpect(status().isNotFound());
    }

    @Test
    void narrowReadBeyondOldSnapshotLimitDoesNotHydrateUnrelatedTree() throws Exception {
        List<Object[]> rows = new ArrayList<>();
        for (int i = 0; i < 10100; i++) {
            rows.add(new Object[]{tree.getId(), "Unrelated " + i});
        }
        jdbc.batchUpdate("insert into family_members(family_tree_id,full_name,visibility,created_at,updated_at) "
                + "values (?,?,'MEMBERS_ONLY',current_timestamp,current_timestamp)", rows);
        var focus = newMember(tree, "Late focus");
        var child = newMember(tree, "Late child");
        edge(focus, child, RelationshipType.PARENT_CHILD);
        var stats = emf.unwrap(SessionFactory.class).getStatistics();
        boolean previous = stats.isStatisticsEnabled();
        stats.setStatisticsEnabled(true);
        stats.clear();
        try {
            var result = graph("/branch-graph?focusMemberId=" + focus.getId() + "&depth=1&maxNodes=10", reader);
            assertThat(ids(result, "nodes")).containsExactly(focus.getId(), child.getId());
            assertThat(result.path("graph").path("limitReached").booleanValue()).isFalse();
            assertThat(stats.getEntityLoadCount()).isLessThan(40);
            assertThat(stats.getPrepareStatementCount()).isLessThan(30);
        } finally {
            stats.setStatisticsEnabled(previous);
        }
    }

    private FamilyRelationship edge(FamilyMember from, FamilyMember to, RelationshipType type) {
        return edge(from, to, type, ParentRole.FATHER);
    }

    private FamilyRelationship edge(FamilyMember from, FamilyMember to, RelationshipType type, ParentRole role) {
        return relationships.saveAndFlush(FamilyRelationship.builder().familyTree(tree).fromMember(from).toMember(to)
                .relationshipType(type).status(RelationshipStatus.ACCEPTED).visibility(GenealogyVisibility.MEMBERS_ONLY)
                .parentageKind(type == RelationshipType.PARENT_CHILD ? ParentageKind.BIOLOGICAL : null)
                .parentRole(type == RelationshipType.PARENT_CHILD ? role : null)
                .sourceNote("Synthetic scope test evidence").episode(type == RelationshipType.PARENT_CHILD ? null : "union-1")
                .canonicalKey("scope-" + from.getId() + "-" + to.getId()).build());
    }

    private long createBranch(FamilyMember member) throws Exception {
        return json.readTree(mvc.perform(post(route("/branches")).header("Authorization", bearer(owner))
                .contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"Branch\",\"rootMemberId\":" + member.getId() + "}"))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString()).path("data").path("id").longValue();
    }

    private void archive(FamilyMember member) throws Exception {
        long currentVersion = members.findById(member.getId()).orElseThrow().getVersion();
        mvc.perform(post(route("/members/" + member.getId() + "/archive"))
                .header("Authorization", bearer(owner)).contentType(MediaType.APPLICATION_JSON)
                .content("{\"expectedVersion\":" + currentVersion + "}"))
                .andExpect(status().isOk());
    }

    private JsonNode node(JsonNode result, FamilyMember member) {
        return StreamSupport.stream(result.path("graph").path("nodes").spliterator(), false)
                .filter(n -> n.path("id").longValue() == member.getId()).findFirst().orElseThrow();
    }

    private long version() {
        return trees.findById(tree.getId()).orElseThrow().getVersion();
    }

    private String expansion(FamilyMember member, String kind, long cursor, int limit) {
        return "/branch-graph/members/" + member.getId() + "/expand?expectedVersion=" + version()
                + "&kind=" + kind + "&afterRelationshipId=" + cursor + "&limit=" + limit;
    }

    private String route(String suffix) {
        return "/api/v1/family-trees/" + tree.getId() + suffix;
    }

    private JsonNode graph(String suffix, User user) throws Exception {
        return json.readTree(mvc.perform(get(route(suffix)).header("Authorization", bearer(user)))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8))
                .path("data");
    }

    private List<Long> ids(JsonNode result, String field) {
        return StreamSupport.stream(result.path("graph").path(field).spliterator(), false)
                .map(n -> n.path("id").longValue()).toList();
    }

    private JsonNode continuation(JsonNode result, FamilyMember member) {
        return StreamSupport.stream(result.path("continuations").spliterator(), false)
                .filter(n -> n.path("memberId").longValue() == member.getId()).findFirst()
                .orElse(json.createObjectNode());
    }
}

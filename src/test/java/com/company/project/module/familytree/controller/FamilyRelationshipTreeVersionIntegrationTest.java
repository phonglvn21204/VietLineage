package com.company.project.module.familytree.controller;

import com.company.project.module.clan.entity.Clan;
import com.company.project.module.clan.enums.MembershipStatus;
import com.company.project.module.familytree.GenealogyTestFixture;
import com.company.project.module.familytree.entity.FamilyMember;
import com.company.project.module.familytree.entity.FamilyTree;
import com.company.project.module.familytree.exception.GenealogyException;
import com.company.project.module.familytree.support.GenealogyAudit;
import com.company.project.module.user.entity.User;
import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedStatic;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.SpyBean;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;

import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mockStatic;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Committed HTTP writes: a tree revision cannot depend on wall-clock progress. */
@SpringBootTest
@AutoConfigureMockMvc
class FamilyRelationshipTreeVersionIntegrationTest extends GenealogyTestFixture {
    private static final LocalDateTime FIXED_TIME = LocalDateTime.of(2026, 12, 13, 1, 2, 3, 123456000);

    @Autowired
    private JdbcTemplate jdbc;
    @SpyBean
    private GenealogyAudit audit;

    private User owner;
    private User reader;
    private Clan clan;
    private FamilyTree tree;
    private FamilyTree secondTree;
    private FamilyTree untouchedTree;
    private FamilyMember a;
    private FamilyMember b;
    private FamilyMember child;
    private FamilyMember otherTreeParent;

    @BeforeEach
    void createFactsAtTheSamePersistedMicrosecond() {
        try (var ignored = fixedClock(FIXED_TIME)) {
            owner = newUser();
            reader = newUser();
            clan = newClan(owner);
            membership(reader, clan, MembershipStatus.ACTIVE);
            tree = newTree(clan);
            secondTree = newTree(clan);
            untouchedTree = newTree(clan);
            a = newMember(tree, "Recorded parent A");
            b = newMember(tree, "Recorded parent B");
            child = newMember(tree, "Recorded child");
            otherTreeParent = newMember(secondTree, "Parent in another tree");
            newMember(untouchedTree, "Unrelated recorded person");
        }
        for (FamilyTree row : List.of(tree, secondTree, untouchedTree)) {
            assertTree(row, 0, FIXED_TIME);
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"TREE", "CLAN"})
    void sameTreeCreationConsumesOneRevisionWhenUpdatedAtDoesNotChange(String scope) throws Exception {
        var before = protectedState();
        try (var ignored = fixedClock(FIXED_TIME)) {
            var created = create(route(scope), parent(a, child), owner, 201).path("data");
            assertCreatedFact(created, a, child);
            assertTree(tree, 1, FIXED_TIME);
            assertTree(secondTree, 0, FIXED_TIME);
            assertTree(untouchedTree, 0, FIXED_TIME);
            assertCreationRows(before, created.path("id").asLong());
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void crossTreeClanCreationConsumesOneRevisionOfEachEndpointTree(boolean reverseOrigin) throws Exception {
        FamilyMember from = reverseOrigin ? otherTreeParent : a;
        FamilyMember to = reverseOrigin ? child : otherTreeParent;
        var before = protectedState();
        try (var ignored = fixedClock(FIXED_TIME)) {
            var created = create(route("CLAN"), parent(from, to), owner, 201).path("data");
            assertCreatedFact(created, from, to);
            assertTree(tree, 1, FIXED_TIME);
            assertTree(secondTree, 1, FIXED_TIME);
            assertTree(untouchedTree, 0, FIXED_TIME);
            assertCreationRows(before, created.path("id").asLong());
        }
    }

    @Test
    void consecutiveCreatesAtTheSameTimestampEachInvalidateThePreviousTreeRevision() throws Exception {
        try (var ignored = fixedClock(FIXED_TIME)) {
            var beforeFirst = protectedState();
            var first = create(route("TREE"), parent(a, child), owner, 201).path("data");
            assertCreatedFact(first, a, child);
            assertTree(tree, 1, FIXED_TIME);
            assertCreationRows(beforeFirst, first.path("id").asLong());

            var beforeSecond = protectedState();
            var second = create(route("TREE"), parent(b, child), owner, 201).path("data");
            assertCreatedFact(second, b, child);
            assertTree(tree, 2, FIXED_TIME);
            assertTree(secondTree, 0, FIXED_TIME);
            assertTree(untouchedTree, 0, FIXED_TIME);
            assertCreationRows(beforeSecond, second.path("id").asLong());
        }
    }

    @Test
    void aNaturallyDirtyTimestampDoesNotCauseAnAdditionalForcedRevision() throws Exception {
        LocalDateTime later = FIXED_TIME.plusSeconds(1);
        var before = protectedState();
        try (var ignored = fixedClock(later)) {
            var created = create(route("TREE"), parent(a, child), owner, 201).path("data");
            assertCreatedFact(created, a, child);
            assertTree(tree, 1, later);
            assertTree(secondTree, 0, FIXED_TIME);
            assertTree(untouchedTree, 0, FIXED_TIME);
            assertCreationRows(before, created.path("id").asLong());
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void updateAtThePersistedTimestampConsumesOneRevisionOfEveryEndpointTree(boolean crossTree)
            throws Exception {
        String scope = crossTree ? "CLAN" : "TREE";
        FamilyMember to = crossTree ? otherTreeParent : child;
        try (var ignored = fixedClock(FIXED_TIME)) {
            var created = create(route(scope), parent(a, to), owner, 201).path("data");
            long id = created.path("id").asLong();
            assertTree(tree, 1, FIXED_TIME);
            assertTree(secondTree, crossTree ? 1 : 0, FIXED_TIME);

            var updated = update(route(scope) + "/" + id,
                    Map.of("expectedVersion", 0, "description", "Updated at the persisted timestamp"),
                    owner, 200).path("data");
            assertThat(updated.path("id").asLong()).isEqualTo(id);
            assertThat(updated.path("version").asLong()).isEqualTo(1);
            assertThat(updated.path("description").asText()).isEqualTo("Updated at the persisted timestamp");
            assertTree(tree, 2, FIXED_TIME);
            assertTree(secondTree, crossTree ? 2 : 0, FIXED_TIME);
            assertTree(untouchedTree, 0, FIXED_TIME);
            assertUpdateRows(id, "Updated at the persisted timestamp");
        }
    }

    @Test
    void updateAuditFailureRollsBackTheFlushedFactAuditAndForcedTreeRevisions() throws Exception {
        try (var ignored = fixedClock(FIXED_TIME)) {
            var created = create(route("CLAN"), parent(a, otherTreeParent), owner, 201).path("data");
            long id = created.path("id").asLong();
            assertTree(tree, 1, FIXED_TIME);
            assertTree(secondTree, 1, FIXED_TIME);

            var before = protectedState();
            AtomicReference<ObservedUpdateMutation> observed = observeUpdatedAudit(id, true);
            var denied = update(route("CLAN") + "/" + id,
                    Map.of("expectedVersion", 0, "description", "Must roll back"),
                    owner, 409);
            assertThat(denied.path("errorCode").asText()).isEqualTo("SYNTHETIC_AUDIT_FAILURE");
            assertThat(denied.path("message").asText()).isEqualTo("Synthetic audit failure after persistence");
            assertThat(denied.path("data").isMissingNode()).isTrue();

            assertThat(protectedState()).isEqualTo(before);
            ObservedUpdateMutation mutation = observed.get();
            assertThat(mutation).as("in-transaction update evidence before rejection").isNotNull();
            assertThat(mutation.relationshipId()).isEqualTo(id);
            assertThat(mutation.relationshipVersion()).isEqualTo(1);
            assertThat(mutation.description()).isEqualTo("Must roll back");
            assertThat(mutation.firstTreeVersion()).isEqualTo(2);
            assertThat(mutation.secondTreeVersion()).isEqualTo(2);
            assertThat(mutation.historyCount()).isEqualTo(before.get("histories").size() + 1);
        }
    }

    @Test
    void anUnauthorizedCreatePreservesTreeRevisionsAndEveryScopedRow() throws Exception {
        var before = protectedState();
        try (var ignored = fixedClock(FIXED_TIME)) {
            var denied = create(route("CLAN"), parent(a, otherTreeParent), reader, 403);
            assertThat(denied.path("errorCode").asText()).isEqualTo("ACCESS_DENIED");
            assertThat(denied.path("data").isMissingNode()).isTrue();
        }
        assertThat(protectedState()).isEqualTo(before);
    }

    @Test
    void aLaterCounterpartFailureRollsBackThePrimaryFactAuditAndForcedTreeRevision() throws Exception {
        try (var ignored = fixedClock(FIXED_TIME)) {
            Map<String, Object> partnership = new LinkedHashMap<>();
            partnership.put("fromMemberId", a.getId());
            partnership.put("toMemberId", b.getId());
            partnership.put("relationshipType", "SPOUSE");
            partnership.put("partnershipState", "ACTIVE");
            partnership.put("episode", "recorded-parent-pair");
            partnership.put("sourceNote", "Recorded family source");
            create(route("TREE"), partnership, owner, 201);
            a.setArchived(true);
            a = members.saveAndFlush(a);

            var before = protectedState();
            long previousVersion = treeVersion(tree);
            AtomicReference<ObservedMutation> observed = observeCreatedAudit(false);
            Map<String, Object> body = parent(b, child);
            body.put("parentageKind", "BIOLOGICAL");
            body.put("parentRole", "MOTHER");
            body.put("otherParentId", a.getId());
            var denied = create(route("TREE"), body, owner, 409);
            assertThat(denied.path("errorCode").asText()).isEqualTo("MEMBER_ARCHIVED");
            assertThat(denied.path("message").asText()).isEqualTo("Relationship endpoint is archived");
            assertThat(denied.path("data").isMissingNode()).isTrue();
            assertThat(protectedState()).isEqualTo(before);
            assertObservedWrite(observed.get(), previousVersion + 1,
                    before.get("relationships").size() + 1, before.get("histories").size() + 1);
        }
    }

    @Test
    void anAuditFailureRollsBackTheAlreadyFlushedFactAndTreeRevision() throws Exception {
        var before = protectedState();
        AtomicReference<ObservedMutation> observed = observeCreatedAudit(true);
        try (var ignored = fixedClock(FIXED_TIME)) {
            var denied = create(route("TREE"), parent(a, child), owner, 409);
            assertThat(denied.path("errorCode").asText()).isEqualTo("SYNTHETIC_AUDIT_FAILURE");
            assertThat(denied.path("message").asText()).isEqualTo("Synthetic audit failure after persistence");
            assertThat(denied.path("data").isMissingNode()).isTrue();
        }
        assertThat(protectedState()).isEqualTo(before);
        assertObservedWrite(observed.get(), 1, 1, 1);
    }

    private AtomicReference<ObservedUpdateMutation> observeUpdatedAudit(long expectedId, boolean failAfterWrite) {
        AtomicReference<ObservedUpdateMutation> observed = new AtomicReference<>();
        doAnswer(invocation -> {
            invocation.callRealMethod();
            Long relationshipId = invocation.getArgument(3);
            var row = jdbc.queryForMap("select * from family_relationships where id=?", relationshipId);
            observed.set(new ObservedUpdateMutation(
                    relationshipId,
                    number(row, "version"),
                    (String) row.get("description"),
                    treeVersion(tree),
                    treeVersion(secondTree),
                    scopedRows("modification_histories").size()));
            if (failAfterWrite) {
                throw new GenealogyException("SYNTHETIC_AUDIT_FAILURE",
                        "Synthetic audit failure after persistence", HttpStatus.CONFLICT);
            }
            return null;
        }).when(audit).record(any(FamilyTree.class), eq("UPDATE"), eq("RELATIONSHIP"),
                eq(expectedId), anyLong(), anyLong());
        return observed;
    }

    private AtomicReference<ObservedMutation> observeCreatedAudit(boolean failAfterWrite) {
        AtomicReference<ObservedMutation> observed = new AtomicReference<>();
        doAnswer(invocation -> {
            invocation.callRealMethod();
            FamilyTree touched = invocation.getArgument(0);
            Long relationshipId = invocation.getArgument(3);
            observed.set(new ObservedMutation(relationshipId, treeVersion(touched),
                    scopedRows("family_relationships").size(), scopedRows("modification_histories").size()));
            if (failAfterWrite) {
                throw new GenealogyException("SYNTHETIC_AUDIT_FAILURE",
                        "Synthetic audit failure after persistence", HttpStatus.CONFLICT);
            }
            return null;
        }).when(audit).record(any(FamilyTree.class), eq("CREATE"), eq("RELATIONSHIP"),
                anyLong(), isNull(), anyLong());
        return observed;
    }

    private void assertObservedWrite(ObservedMutation observed, long version, int facts, int histories) {
        assertThat(observed).as("in-transaction evidence before rejection").isNotNull();
        assertThat(observed.relationshipId()).isPositive();
        assertThat(observed.treeVersion()).isEqualTo(version);
        assertThat(observed.relationshipCount()).isEqualTo(facts);
        assertThat(observed.historyCount()).isEqualTo(histories);
    }

    private MockedStatic<LocalDateTime> fixedClock(LocalDateTime time) {
        MockedStatic<LocalDateTime> clock = mockStatic(LocalDateTime.class, CALLS_REAL_METHODS);
        clock.when(LocalDateTime::now).thenReturn(time);
        return clock;
    }

    private Map<String, Object> parent(FamilyMember from, FamilyMember to) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("fromMemberId", from.getId());
        body.put("toMemberId", to.getId());
        body.put("relationshipType", "PARENT_CHILD");
        body.put("parentageKind", "ADOPTIVE");
        body.put("parentRole", "UNSPECIFIED");
        body.put("sourceNote", "Recorded family source");
        body.put("visibility", "MEMBERS_ONLY");
        return body;
    }

    private String route(String scope) {
        return scope.equals("CLAN") ? "/api/v1/clans/" + clan.getId() + "/relationships"
                : "/api/v1/family-trees/" + tree.getId() + "/relationships";
    }

    private JsonNode create(String path, Map<String, Object> body, User caller, int expected) throws Exception {
        var response = mvc.perform(post(path).header("Authorization", bearer(caller))
                        .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsBytes(body)))
                .andExpect(status().is(expected)).andReturn().getResponse();
        return json.readTree(response.getContentAsByteArray());
    }

    private JsonNode update(String path, Map<String, Object> body, User caller, int expected) throws Exception {
        var response = mvc.perform(patch(path).header("Authorization", bearer(caller))
                        .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsBytes(body)))
                .andExpect(status().is(expected)).andReturn().getResponse();
        return json.readTree(response.getContentAsByteArray());
    }

    private void assertUpdateRows(long id, String description) throws Exception {
        var row = jdbc.queryForMap("select * from family_relationships where id=?", id);
        assertThat(number(row, "version")).isEqualTo(1);
        assertThat(row.get("description")).isEqualTo(description);
        var histories = jdbc.queryForList("select * from modification_histories "
                + "where family_tree_id in (?, ?, ?) and entity_type='RELATIONSHIP' and entity_id=? "
                + "order by id",
                tree.getId(), secondTree.getId(), untouchedTree.getId(), id);
        assertThat(histories).hasSize(2);
        var update = histories.get(1);
        assertThat(number(update, "actor_id")).isEqualTo(owner.getId());
        assertThat(update.get("action_type")).isEqualTo("UPDATE");
        assertThat(json.readTree(update.get("old_value").toString())).isEqualTo(json.readTree("{\"version\":0}"));
        assertThat(json.readTree(update.get("new_value").toString())).isEqualTo(json.readTree("{\"version\":1}"));
    }

    private void assertCreatedFact(JsonNode created, FamilyMember from, FamilyMember to) {
        long id = created.path("id").asLong();
        assertThat(id).isPositive();
        assertThat(created.path("version").asLong()).isZero();
        assertThat(created.path("familyTreeId").asLong()).isEqualTo(from.getFamilyTree().getId());
        assertThat(created.path("fromMemberId").asLong()).isEqualTo(from.getId());
        assertThat(created.path("toMemberId").asLong()).isEqualTo(to.getId());
        assertThat(created.path("parentageKind").asText()).isEqualTo("ADOPTIVE");
        assertThat(created.path("status").asText()).isEqualTo("ACCEPTED");
        var row = jdbc.queryForMap("select * from family_relationships where id=?", id);
        assertThat(number(row, "family_tree_id")).isEqualTo(from.getFamilyTree().getId());
        assertThat(number(row, "from_member_id")).isEqualTo(from.getId());
        assertThat(number(row, "to_member_id")).isEqualTo(to.getId());
        assertThat(row.get("source_note")).isEqualTo("Recorded family source");
        assertThat(row.get("parentage_kind")).isEqualTo("ADOPTIVE");
        assertThat(row.get("status")).isEqualTo("ACCEPTED");
    }

    private void assertTree(FamilyTree value, long expectedVersion, LocalDateTime expectedTimestamp) {
        FamilyTree stored = trees.findById(value.getId()).orElseThrow();
        assertThat(stored.getVersion()).as("tree %s revision", value.getId()).isEqualTo(expectedVersion);
        assertThat(stored.getUpdatedAt()).as("tree %s timestamp", value.getId()).isEqualTo(expectedTimestamp);
    }

    private long treeVersion(FamilyTree value) {
        return jdbc.queryForObject("select version from family_trees where id=?", Long.class, value.getId());
    }

    private void assertCreationRows(Map<String, List<Map<String, Object>>> before, long id) throws Exception {
        var after = protectedState();
        for (String unchanged : List.of("clans", "memberships", "members")) {
            assertThat(after.get(unchanged)).as(unchanged).isEqualTo(before.get(unchanged));
        }
        assertThat(after.get("relationships")).hasSize(before.get("relationships").size() + 1)
                .containsAll(before.get("relationships"));
        assertThat(after.get("histories")).hasSize(before.get("histories").size() + 1)
                .containsAll(before.get("histories"));
        var history = jdbc.queryForMap("select * from modification_histories "
                + "where family_tree_id in (?, ?, ?) and entity_type='RELATIONSHIP' and entity_id=?",
                tree.getId(), secondTree.getId(), untouchedTree.getId(), id);
        assertThat(number(history, "actor_id")).isEqualTo(owner.getId());
        assertThat(history.get("action_type")).isEqualTo("CREATE");
        assertThat(history.get("old_value")).isNull();
        assertThat(json.readTree(history.get("new_value").toString())).isEqualTo(json.readTree("{\"version\":0}"));
    }

    private Map<String, List<Map<String, Object>>> protectedState() {
        Map<String, List<Map<String, Object>>> state = new LinkedHashMap<>();
        state.put("clans", jdbc.queryForList("select * from clans where id=?", clan.getId()));
        state.put("memberships", jdbc.queryForList("select * from clan_memberships where clan_id=? order by id", clan.getId()));
        state.put("trees", jdbc.queryForList("select * from family_trees where clan_id=? order by id", clan.getId()));
        state.put("members", scopedRows("family_members"));
        state.put("relationships", scopedRows("family_relationships"));
        state.put("histories", scopedRows("modification_histories"));
        return state;
    }

    private List<Map<String, Object>> scopedRows(String table) {
        return jdbc.queryForList("select * from " + table + " where family_tree_id in (?, ?, ?) order by id",
                tree.getId(), secondTree.getId(), untouchedTree.getId());
    }

    private long number(Map<String, Object> row, String column) {
        return ((Number) row.get(column)).longValue();
    }

    private record ObservedUpdateMutation(
            long relationshipId,
            long relationshipVersion,
            String description,
            long firstTreeVersion,
            long secondTreeVersion,
            int historyCount) {
    }

    private record ObservedMutation(long relationshipId, long treeVersion, int relationshipCount, int historyCount) {
    }
}

package com.company.project.module.familytree.controller;

import com.company.project.module.clan.entity.Clan;
import com.company.project.module.clan.enums.MembershipStatus;
import com.company.project.module.familytree.GenealogyTestFixture;
import com.company.project.module.familytree.entity.FamilyMember;
import com.company.project.module.familytree.entity.FamilyRelationship;
import com.company.project.module.familytree.entity.FamilyTree;
import com.company.project.module.familytree.entity.SiblingOrderAssertion;
import com.company.project.module.familytree.enums.GenealogyVisibility;
import com.company.project.module.familytree.enums.GraphDirection;
import com.company.project.module.familytree.enums.ParentRole;
import com.company.project.module.familytree.enums.ParentageKind;
import com.company.project.module.familytree.enums.PartnershipState;
import com.company.project.module.familytree.enums.RelationshipStatus;
import com.company.project.module.familytree.enums.RelationshipType;
import com.company.project.module.familytree.model.FamilyGraphSnapshot;
import com.company.project.module.familytree.repository.FamilyRelationshipRepository;
import com.company.project.module.familytree.repository.SiblingOrderAssertionRepository;
import com.company.project.module.familytree.service.FamilyGraphService;
import com.company.project.module.user.entity.User;
import com.fasterxml.jackson.databind.JsonNode;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;
import java.util.stream.Stream;
import java.util.stream.StreamSupport;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Real H2 repositories and HTTP authorization; no outer transaction or mocked access policy.
 * The source-cap dataset uses its own database, independently of other suites' retained fixtures.
 */
@SpringBootTest(properties = "spring.datasource.url=jdbc:h2:mem:family_graph_sharing_decisions;"
        + "DB_CLOSE_DELAY=-1;DB_CLOSE_ON_EXIT=FALSE;MODE=PostgreSQL")
@AutoConfigureMockMvc
class FamilyGraphSharingDecisionIntegrationTest extends GenealogyTestFixture {
    @Autowired private FamilyRelationshipRepository relationships;
    @Autowired private SiblingOrderAssertionRepository orders;
    @Autowired private FamilyGraphService graphs;
    @Autowired private JdbcTemplate jdbc;

    @Test
    void sharedGraphKeepsMemberVisibilityEvenWhenTheCallerOwnsBothClans() throws Exception {
        LinkedFixture f = fixture(true);
        FamilyMember hiddenParent = newMember(f.targetTree(), "Private parent must not be shared");
        hiddenParent.setVisibility(GenealogyVisibility.RESTRICTED);
        hiddenParent = members.saveAndFlush(hiddenParent);
        FamilyMember child = newMember(f.targetTree(), "Shared child");
        FamilyMember privateFactChild = newMember(f.targetTree(), "Child behind a private fact");
        FamilyRelationship hidden = edge(hiddenParent, f.focus(), RelationshipType.PARENT_CHILD);
        FamilyRelationship visible = edge(f.focus(), child, RelationshipType.PARENT_CHILD);
        FamilyRelationship privateFact = edge(f.focus(), privateFactChild, RelationshipType.PARENT_CHILD);
        privateFact.setVisibility(GenealogyVisibility.RESTRICTED);
        relationships.saveAndFlush(privateFact);
        long linkId = activate(f);

        JsonNode shared = linked(linkId, f.sourceOwner()).path("graph");
        JsonNode owned = graph(f.targetTree(), f.targetOwner(),
                "?focusMemberId=" + f.focus().getId() + "&depth=2");

        assertThat(ids(shared, "nodes")).containsExactlyInAnyOrder(f.focus().getId(), child.getId());
        assertThat(ids(shared, "edges")).containsExactly(visible.getId());
        assertThat(shared.toString()).doesNotContain(hiddenParent.getFullName(), privateFactChild.getFullName());
        assertThat(ids(owned, "nodes")).containsExactlyInAnyOrder(f.focus().getId(), hiddenParent.getId(),
                child.getId(), privateFactChild.getId());
        assertThat(ids(owned, "edges")).containsExactlyInAnyOrder(hidden.getId(), visible.getId(), privateFact.getId());
        assertComplete(shared);
    }

    @ParameterizedTest
    @EnumSource(value = HiddenState.class, names = {"MERGED", "ERASURE_PENDING", "IDENTIFIERS_REMOVED"})
    void aWithheldIntermediateCannotBridgeVisibleRelativesInTheLinkedGraph(HiddenState state) throws Exception {
        LinkedFixture f = fixture(false);
        FamilyMember hidden = newMember(f.targetTree(), "Withheld intermediate " + state);
        FamilyMember left = newMember(f.targetTree(), "Visible left child");
        FamilyMember right = newMember(f.targetTree(), "Visible right child");
        FamilyMember far = newMember(f.targetTree(), "Relative only reachable through withheld person");
        FamilyMember remote = newMember(f.targetTree(), "Second relative behind withheld person");
        edge(f.focus(), hidden, RelationshipType.PARENT_CHILD);
        FamilyRelationship leftEdge = edge(f.focus(), left, RelationshipType.PARENT_CHILD);
        FamilyRelationship rightEdge = edge(f.focus(), right, RelationshipType.PARENT_CHILD);
        edge(hidden, far, RelationshipType.PARENT_CHILD);
        edge(hidden, remote, RelationshipType.PARENT_CHILD);
        order(f.focus(), right, left, GenealogyVisibility.MEMBERS_ONLY);
        order(hidden, far, remote, GenealogyVisibility.MEMBERS_ONLY);
        order(f.focus(), hidden, left, GenealogyVisibility.MEMBERS_ONLY);
        order(f.focus(), right, hidden, GenealogyVisibility.MEMBERS_ONLY);
        long linkId = activate(f);
        assertThat(ids(linked(linkId, f.reader()).path("graph"), "nodes"))
                .containsExactlyInAnyOrder(f.focus().getId(), hidden.getId(), left.getId(), right.getId(),
                        far.getId(), remote.getId());

        // Exercise each persisted safeguard independently; this is not a privacy-process fixture.
        hide(hidden, state);
        var before = storedState(f);
        JsonNode shared = linked(linkId, f.reader()).path("graph");

        assertThat(ids(shared, "nodes")).containsExactlyInAnyOrder(f.focus().getId(), left.getId(), right.getId());
        assertThat(ids(shared, "edges")).containsExactlyInAnyOrder(leftEdge.getId(), rightEdge.getId());
        assertThat(shared.toString()).doesNotContain(hidden.getFullName(), far.getFullName(), remote.getFullName());
        assertComplete(shared);
        assertThat(storedState(f)).isEqualTo(before);
    }

    @ParameterizedTest
    @MethodSource("hiddenEndpoints")
    void everyNonShareableEndpointClosesTheLinkWithoutChangingStoredFacts(boolean source, HiddenState state)
            throws Exception {
        LinkedFixture f = fixture(false);
        edge(f.focus(), newMember(f.targetTree(), "Target child"), RelationshipType.PARENT_CHILD);
        long linkId = activate(f);
        assertThat(linked(linkId, f.reader()).path("targetTreeId").longValue()).isEqualTo(f.targetTree().getId());
        hide(source ? f.source() : f.focus(), state);
        var before = storedState(f);

        String denied = mvc.perform(get("/api/v1/tree-navigation-links/{id}/graph", linkId)
                        .header("Authorization", bearer(f.reader())))
                .andExpect(status().isNotFound()).andReturn().getResponse().getContentAsString();

        assertThat(denied).doesNotContain(f.focus().getFullName(), "Target child", "targetTreeName", "nodes");
        assertThat(storedState(f)).isEqualTo(before);
    }

    @Test
    void targetOwnershipLossClosesTheLinkForAnAuthorizedSourceReader() throws Exception {
        LinkedFixture f = fixture(false);
        long linkId = activate(f);
        assertThat(linked(linkId, f.reader()).path("graph").path("focusMemberId").longValue())
                .isEqualTo(f.focus().getId());
        f.targetClan().setOwner(null);
        clans.saveAndFlush(f.targetClan());
        var before = storedState(f);

        mvc.perform(get("/api/v1/tree-navigation-links/{id}/graph", linkId)
                        .header("Authorization", bearer(f.reader())))
                .andExpect(status().isNotFound());

        assertThat(storedState(f)).isEqualTo(before);
    }

    @ParameterizedTest
    @EnumSource(value = MembershipStatus.class, names = {"PENDING", "INACTIVE", "REMOVED", "BANNED"})
    void currentSourceMembershipControlsAccessToAnAlreadyApprovedTarget(MembershipStatus next) throws Exception {
        LinkedFixture f = fixture(false);
        long linkId = activate(f);
        assertThat(ids(linked(linkId, f.reader()).path("graph"), "nodes")).containsExactly(f.focus().getId());
        var membership = memberships.findByUserIdAndClanId(f.reader().getId(), f.sourceClan().getId()).orElseThrow();
        membership.setStatus(next);
        memberships.saveAndFlush(membership);
        var before = storedState(f);

        mvc.perform(get("/api/v1/tree-navigation-links/{id}/graph", linkId)
                        .header("Authorization", bearer(f.reader())))
                .andExpect(status().isNotFound());

        assertThat(ids(linked(linkId, f.sourceOwner()).path("graph"), "nodes")).containsExactly(f.focus().getId());
        assertThat(storedState(f)).isEqualTo(before);
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void snapshotsKeepOnlyOrdersWhoseFactAndAllThreePeopleAreVisibleInScope(boolean clanScope) {
        User owner = newUser();
        User reader = newUser();
        Clan clan = newClan(owner);
        membership(reader, clan, MembershipStatus.ACTIVE);
        FamilyTree tree = newTree(clan);
        FamilyMember parent = newMember(tree, "Parent");
        FamilyMember older = newMember(tree, "Older");
        FamilyMember younger = newMember(tree, "Younger");
        FamilyMember another = newMember(tree, "Another visible child");
        FamilyMember privateParent = restricted(newMember(tree, "Private parent"));
        FamilyMember privateOlder = restricted(newMember(tree, "Private older child"));
        FamilyMember privateYounger = restricted(newMember(tree, "Private younger child"));
        FamilyMember archived = newMember(tree, "Archived child");
        hide(archived, HiddenState.ARCHIVED);
        for (FamilyMember child : List.of(older, younger, another, privateOlder, privateYounger, archived)) {
            edge(parent, child, RelationshipType.PARENT_CHILD);
        }
        edge(privateParent, older, RelationshipType.PARENT_CHILD);
        edge(privateParent, younger, RelationshipType.PARENT_CHILD);
        var visible = order(parent, older, younger, GenealogyVisibility.MEMBERS_ONLY);
        var privateFact = order(parent, another, younger, GenealogyVisibility.RESTRICTED);
        var hiddenParent = order(privateParent, older, younger, GenealogyVisibility.MEMBERS_ONLY);
        var hiddenOlder = order(parent, privateOlder, younger, GenealogyVisibility.MEMBERS_ONLY);
        var hiddenYounger = order(parent, older, privateYounger, GenealogyVisibility.MEMBERS_ONLY);
        var archivedOrder = order(parent, older, archived, GenealogyVisibility.MEMBERS_ONLY);
        var sameClan = otherTreeOrder(newTree(clan));
        var foreign = otherTreeOrder(newTree(newClan(newUser())));

        FamilyGraphSnapshot read = snapshot(reader, tree, clanScope, false);
        List<FamilyGraphSnapshot.Order> visibleOrders = clanScope
                ? List.of(orderValue(visible), orderValue(sameClan)) : List.of(orderValue(visible));
        assertThat(read.siblingOrders()).containsExactlyElementsOf(visibleOrders);
        assertThat(read.nodes()).containsKeys(parent.getId(), older.getId(), younger.getId(), another.getId())
                .doesNotContainKeys(privateParent.getId(), privateOlder.getId(), privateYounger.getId(),
                        archived.getId(), foreign.getParent().getId(), foreign.getOlderMember().getId(),
                        foreign.getYoungerMember().getId());
        assertThat(read.edges()).allSatisfy(e -> {
            assertThat(read.nodes()).containsKeys(e.fromMemberId(), e.toMemberId());
        });
        assertThat(read.siblingOrders()).allSatisfy(o -> {
            assertThat(read.nodes()).containsKeys(o.parentId(), o.olderMemberId(), o.youngerMemberId());
        });

        FamilyGraphSnapshot ownerWithoutArchive = snapshot(owner, tree, clanScope, false);
        List<FamilyGraphSnapshot.Order> ownerOrders = new ArrayList<>(List.of(orderValue(visible),
                orderValue(privateFact), orderValue(hiddenParent), orderValue(hiddenOlder), orderValue(hiddenYounger)));
        if (clanScope) {
            ownerOrders.add(orderValue(sameClan));
        }
        assertThat(ownerWithoutArchive.siblingOrders()).containsExactlyInAnyOrderElementsOf(ownerOrders);
        ownerOrders.add(orderValue(archivedOrder));
        assertThat(snapshot(owner, tree, clanScope, true).siblingOrders())
                .containsExactlyInAnyOrderElementsOf(ownerOrders);
        assertThat(read.limitReached()).isFalse();
    }

    @Test
    void anUnfocusedGraphReportsItsNodeBudgetAndReturnsAStablePrefix() throws Exception {
        User owner = newUser();
        FamilyTree tree = newTree(newClan(owner));
        FamilyMember first = newMember(tree, "First");
        FamilyMember second = newMember(tree, "Second");
        FamilyMember third = newMember(tree, "Third");
        JsonNode limited = graph(tree, owner, "?maxNodes=2");

        assertThat(ids(limited, "nodes")).containsExactly(first.getId(), second.getId());
        assertThat(limited.path("limitReached").booleanValue()).isTrue();
        assertThat(limited.path("hasMore").booleanValue()).isTrue();
        assertThat(limited.path("completeness").asText()).isEqualTo("LIMIT_REACHED");
        assertThat(graph(tree, owner, "?maxNodes=2")).isEqualTo(limited);
        JsonNode complete = graph(tree, owner, "?maxNodes=3");
        assertThat(ids(complete, "nodes")).containsExactly(first.getId(), second.getId(), third.getId());
        assertComplete(complete);
    }

    @ParameterizedTest
    @EnumSource(value = GraphDirection.class, names = {"ANCESTORS", "DESCENDANTS"})
    void ancestryDirectionsDoNotTraverseSpouseOrPartnerFacts(GraphDirection direction) throws Exception {
        User owner = newUser();
        FamilyTree tree = newTree(newClan(owner));
        FamilyMember focus = newMember(tree, "Focus");
        FamilyMember parent = newMember(tree, "Parent");
        FamilyMember child = newMember(tree, "Child");
        FamilyMember spouse = newMember(tree, "Spouse");
        FamilyMember partner = newMember(tree, "Partner");
        FamilyRelationship incoming = edge(parent, focus, RelationshipType.PARENT_CHILD);
        FamilyRelationship outgoing = edge(focus, child, RelationshipType.PARENT_CHILD);
        FamilyRelationship spouseFact = edge(focus, spouse, RelationshipType.SPOUSE);
        FamilyRelationship partnerFact = edge(focus, partner, RelationshipType.PARTNER);

        JsonNode directed = graph(tree, owner, "?focusMemberId=" + focus.getId() + "&direction=" + direction);
        boolean ancestors = direction == GraphDirection.ANCESTORS;
        assertThat(ids(directed, "nodes")).containsExactly(focus.getId(), ancestors ? parent.getId() : child.getId());
        assertThat(ids(directed, "edges")).containsExactly(ancestors ? incoming.getId() : outgoing.getId());
        assertComplete(directed);
        JsonNode family = graph(tree, owner, "?focusMemberId=" + focus.getId() + "&direction=FAMILY");
        assertThat(ids(family, "nodes")).containsExactlyInAnyOrder(focus.getId(), parent.getId(), child.getId(),
                spouse.getId(), partner.getId());
        assertThat(ids(family, "edges")).containsExactlyInAnyOrder(incoming.getId(), outgoing.getId(),
                spouseFact.getId(), partnerFact.getId());
    }

    @Test
    void aLateLinkedFocusSurvivesTheSourceNodeCapAndReportsIncompleteSource() throws Exception {
        LinkedFixture original = fixture(false);
        List<Object[]> rows = new ArrayList<>();
        for (int i = 0; i < 10_000; i++) {
            rows.add(new Object[] {original.targetTree().getId(), "Unrelated source profile " + i});
        }
        jdbc.batchUpdate("insert into family_members(family_tree_id,full_name,visibility,created_at,updated_at) "
                + "values (?,?,'MEMBERS_ONLY',current_timestamp,current_timestamp)", rows);
        FamilyMember lateFocus = newMember(original.targetTree(), "Required focus after source cap");
        FamilyRelationship fact = edge(original.focus(), lateFocus, RelationshipType.PARENT_CHILD);
        LinkedFixture f = new LinkedFixture(original.sourceOwner(), original.targetOwner(), original.reader(),
                original.sourceClan(), original.targetClan(), original.sourceTree(), original.targetTree(),
                original.source(), lateFocus);
        long linkId = activate(f);

        JsonNode graph = linked(linkId, f.reader()).path("graph");

        assertThat(graph.path("focusMemberId").longValue()).isEqualTo(lateFocus.getId());
        assertThat(ids(graph, "nodes")).containsExactly(lateFocus.getId(), original.focus().getId());
        assertThat(ids(graph, "edges")).containsExactly(fact.getId());
        assertThat(graph.path("limitReached").booleanValue()).isTrue();
        assertThat(graph.path("hasMore").booleanValue()).isTrue();
        assertThat(graph.path("completeness").asText()).isEqualTo("LIMIT_REACHED");
    }

    private static Stream<Arguments> hiddenEndpoints() {
        return Stream.of(false, true).flatMap(source -> Stream.of(HiddenState.values())
                .map(state -> Arguments.of(source, state)));
    }

    private LinkedFixture fixture(boolean sameOwner) {
        User sourceOwner = newUser();
        User targetOwner = sameOwner ? sourceOwner : newUser();
        User reader = newUser();
        Clan sourceClan = newClan(sourceOwner);
        Clan targetClan = newClan(targetOwner);
        membership(reader, sourceClan, MembershipStatus.ACTIVE);
        FamilyTree sourceTree = newTree(sourceClan);
        FamilyTree targetTree = newTree(targetClan);
        return new LinkedFixture(sourceOwner, targetOwner, reader, sourceClan, targetClan, sourceTree, targetTree,
                newMember(sourceTree, "Shareable source"), newMember(targetTree, "Shareable target focus"));
    }

    private long activate(LinkedFixture f) throws Exception {
        JsonNode invitation = json.readTree(mvc.perform(post("/api/v1/clans/{id}/tree-navigation-links/invitations",
                        f.sourceClan().getId()).header("Authorization", bearer(f.sourceOwner()))
                        .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(Map.of(
                                "sourceMemberId", f.source().getId(), "label", "Approved target genealogy"))))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString()).path("data");
        return json.readTree(mvc.perform(post("/api/v1/clans/{id}/tree-navigation-links/invitations/accept",
                        f.targetClan().getId()).header("Authorization", bearer(f.targetOwner()))
                        .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(Map.of(
                                "code", invitation.path("invitationCode").asText(),
                                "targetTreeId", f.targetTree().getId(), "targetFocusMemberId", f.focus().getId()))))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString()).path("data").path("id").longValue();
    }

    private JsonNode linked(long id, User user) throws Exception {
        JsonNode data = json.readTree(mvc.perform(get("/api/v1/tree-navigation-links/{id}/graph", id)
                        .param("depth", "3").header("Authorization", bearer(user)))
                .andExpect(status().isOk()).andExpect(header().string("Cache-Control", "no-store"))
                .andReturn().getResponse().getContentAsString()).path("data");
        assertThat(data.path("linkId").longValue()).isEqualTo(id);
        assertThat(data.path("label").asText()).isEqualTo("Approved target genealogy");
        return data;
    }

    private JsonNode graph(FamilyTree tree, User user, String query) throws Exception {
        return json.readTree(mvc.perform(get("/api/v1/family-trees/" + tree.getId() + "/graph" + query)
                        .header("Authorization", bearer(user)))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString()).path("data");
    }

    private FamilyGraphSnapshot snapshot(User user, FamilyTree tree, boolean clanScope, boolean archived) {
        return asUser(user, () -> clanScope
                ? graphs.clanSnapshot(tree.getClan().getId(), tree.getId(), archived, Set.of())
                : graphs.snapshot(tree.getId(), archived, Set.of()));
    }

    private <T> T asUser(User user, Supplier<T> action) {
        var previous = SecurityContextHolder.getContext();
        var context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(new UsernamePasswordAuthenticationToken(user.getId(), null, List.of()));
        SecurityContextHolder.setContext(context);
        try {
            return action.get();
        } finally {
            SecurityContextHolder.setContext(previous);
        }
    }

    private FamilyRelationship edge(FamilyMember from, FamilyMember to, RelationshipType type) {
        boolean parent = type == RelationshipType.PARENT_CHILD;
        String episode = "graph-" + UUID.randomUUID();
        return relationships.saveAndFlush(FamilyRelationship.builder().familyTree(from.getFamilyTree())
                .fromMember(from).toMember(to).relationshipType(type).status(RelationshipStatus.ACCEPTED)
                .visibility(GenealogyVisibility.MEMBERS_ONLY)
                .parentageKind(parent ? ParentageKind.ADOPTIVE : null)
                .parentRole(parent ? ParentRole.UNSPECIFIED : null)
                .partnershipState(parent ? null : PartnershipState.ACTIVE).episode(episode)
                .canonicalKey(type + ":" + from.getId() + ":" + to.getId() + ":" + episode)
                .sourceNote("Synthetic documented graph fact").build());
    }

    private SiblingOrderAssertion order(FamilyMember parent, FamilyMember older, FamilyMember younger,
            GenealogyVisibility visibility) {
        return orders.saveAndFlush(SiblingOrderAssertion.builder().parent(parent).olderMember(older)
                .youngerMember(younger).visibility(visibility).sourceNote("Synthetic documented sibling order").build());
    }

    private SiblingOrderAssertion otherTreeOrder(FamilyTree tree) {
        FamilyMember parent = newMember(tree, "Other parent");
        FamilyMember older = newMember(tree, "Other older child");
        FamilyMember younger = newMember(tree, "Other younger child");
        edge(parent, older, RelationshipType.PARENT_CHILD);
        edge(parent, younger, RelationshipType.PARENT_CHILD);
        return order(parent, older, younger, GenealogyVisibility.MEMBERS_ONLY);
    }

    private FamilyGraphSnapshot.Order orderValue(SiblingOrderAssertion order) {
        return new FamilyGraphSnapshot.Order(order.getParent().getId(), order.getOlderMember().getId(),
                order.getYoungerMember().getId());
    }

    private FamilyMember restricted(FamilyMember member) {
        member.setVisibility(GenealogyVisibility.RESTRICTED);
        return members.saveAndFlush(member);
    }

    private void hide(FamilyMember member, HiddenState state) {
        switch (state) {
            case RESTRICTED -> member.setVisibility(GenealogyVisibility.RESTRICTED);
            case ARCHIVED -> {
                member.setArchived(true);
                member.setArchivedAt(LocalDateTime.of(2026, 12, 13, 0, 0));
            }
            case MERGED -> member.setMergedInto(newMember(member.getFamilyTree(), "Canonical surviving profile"));
            case ERASURE_PENDING -> member.setErasurePending(true);
            case IDENTIFIERS_REMOVED -> member.setDirectIdentifiersRemoved(true);
        }
        members.saveAndFlush(member);
    }

    private List<Long> ids(JsonNode graph, String field) {
        return StreamSupport.stream(graph.path(field).spliterator(), false).map(n -> n.path("id").longValue()).toList();
    }

    private void assertComplete(JsonNode graph) {
        assertThat(graph.path("limitReached").booleanValue()).isFalse();
        assertThat(graph.path("hasMore").booleanValue()).isFalse();
        assertThat(graph.path("completeness").asText()).isEqualTo("SCOPE_COMPLETE");
    }

    private Map<String, List<Map<String, Object>>> storedState(LinkedFixture f) {
        Map<String, List<Map<String, Object>>> result = new LinkedHashMap<>();
        result.put("clans", jdbc.queryForList("select * from clans where id in (?,?) order by id",
                f.sourceClan().getId(), f.targetClan().getId()));
        result.put("memberships", jdbc.queryForList("select * from clan_memberships where clan_id in (?,?) order by id",
                f.sourceClan().getId(), f.targetClan().getId()));
        result.put("trees", jdbc.queryForList("select * from family_trees where id in (?,?) order by id",
                f.sourceTree().getId(), f.targetTree().getId()));
        for (String table : List.of("family_members", "family_relationships", "modification_histories")) {
            result.put(table, jdbc.queryForList("select * from " + table + " where family_tree_id in (?,?) order by id",
                    f.sourceTree().getId(), f.targetTree().getId()));
        }
        result.put("orders", jdbc.queryForList("select o.* from sibling_order_assertions o join family_members m "
                + "on o.parent_id=m.id where m.family_tree_id in (?,?) order by o.id",
                f.sourceTree().getId(), f.targetTree().getId()));
        result.put("links", jdbc.queryForList("select * from tree_navigation_links where source_clan_id=? order by id",
                f.sourceClan().getId()));
        return result;
    }

    private enum HiddenState { RESTRICTED, ARCHIVED, MERGED, ERASURE_PENDING, IDENTIFIERS_REMOVED }

    private record LinkedFixture(User sourceOwner, User targetOwner, User reader, Clan sourceClan, Clan targetClan,
            FamilyTree sourceTree, FamilyTree targetTree, FamilyMember source, FamilyMember focus) {}
}

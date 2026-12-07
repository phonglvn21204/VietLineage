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
import com.company.project.module.familytree.entity.FamilyMember;
import com.company.project.module.familytree.entity.FamilyTree;
import com.company.project.module.familytree.entity.FamilyRelationship;
import com.company.project.module.familytree.enums.GenealogyVisibility;
import com.company.project.module.familytree.enums.PartnershipState;
import com.company.project.module.familytree.enums.RelationshipStatus;
import com.company.project.module.familytree.enums.RelationshipType;
import com.company.project.module.familytree.repository.FamilyRelationshipRepository;
import org.springframework.beans.factory.annotation.Autowired;
import com.company.project.module.user.entity.User;
import com.fasterxml.jackson.databind.JsonNode;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

@SpringBootTest
@AutoConfigureMockMvc
class FamilyRelationshipIntegrationTest extends GenealogyTestFixture {
    @Autowired private FamilyRelationshipRepository relationships;
    private User owner, reader;
    private FamilyTree tree;
    private FamilyMember a, b, c;

    @BeforeEach
    void setup() {
        owner = newUser();
        reader = newUser();
        var clan = newClan(owner);
        tree = newTree(clan);
        membership(reader, clan, MembershipStatus.ACTIVE);
        a = newMember(tree, "A");
        b = newMember(tree, "B");
        c = newMember(tree, "C");
    }

    @Test
    void singleParentWithoutMarriageIsRejectedForBiologicalButAllowedForAdoptive() throws Exception {
        var biologicalWithoutMarriage = edge(a, b, "PARENT_CHILD");
        biologicalWithoutMarriage.put("parentageKind", "BIOLOGICAL");
        biologicalWithoutMarriage.put("parentRole", "FATHER");
        postEdge(biologicalWithoutMarriage, 400);

        var adoptiveWithoutMarriage = edge(a, b, "PARENT_CHILD");
        adoptiveWithoutMarriage.put("parentageKind", "ADOPTIVE");
        adoptiveWithoutMarriage.put("parentRole", "FATHER");
        postEdge(adoptiveWithoutMarriage, 201);
    }

    @Test
    void adoptiveParentageCanHaveSeparateEndedAndNewEpisodes() throws Exception {
        var data = parent(a, b, "ADOPTIVE", "FATHER");
        data.put("episode", "first");
        postEdge(data, 201);
        postEdge(data, 409);
        data.put("episode", "second");
        postEdge(data, 201);
    }

    @Test
    void overlappingPartnerPeriodsWarnOwnerWithoutForbiddingHistoricalData() throws Exception {
        var data = edge(a, b, "SPOUSE");
        data.put("episode", "first");
        postEdge(data, 201);
        data = edge(a, c, "SPOUSE");
        data.put("episode", "second");
        var result = postEdge(data, 201);
        assertThat(result.at("/data/warnings/0").textValue())
                .isEqualTo("PARTNERSHIP_PERIODS_MAY_OVERLAP");
        mvc.perform(
                        get(route() + "/" + result.at("/data/id").longValue())
                                .header("Authorization", bearer(reader)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.warnings.length()").value(0));
    }

    @Test
    void adoptionAndBiologicalParentCanCoexist() throws Exception {
        postEdge(parent(a, c, "BIOLOGICAL", "FATHER"), 201);
        postEdge(parent(b, c, "ADOPTIVE", "FATHER"), 201);
    }

    @Test
    void acceptedBiologicalRoleConflictAllowsDisputedAlternative() throws Exception {
        postEdge(parent(a, c, "BIOLOGICAL", "FATHER"), 201);
        postEdge(parent(b, c, "BIOLOGICAL", "FATHER"), 409);
        var alternative = parent(b, c, "BIOLOGICAL", "FATHER");
        alternative.put("status", "DISPUTED");
        postEdge(alternative, 201);
    }

    @Test
    void cyclesAndSelfAreBlockedButSpouseCyclesAreAllowed() throws Exception {
        postEdge(parent(a, b, "BIOLOGICAL", "FATHER"), 201);
        postEdge(parent(b, c, "ADOPTIVE", "FATHER"), 201);
        postEdge(parent(c, a, "LEGAL", "FATHER"), 409);
        postEdge(parent(a, a, "BIOLOGICAL", "FATHER"), 400);
        postEdge(edge(c, a, "SPOUSE"), 201);
    }

    @Test
    void duplicateAcceptedSourceIsBlocked() throws Exception {
        postEdge(parent(a, b, "BIOLOGICAL", "FATHER"), 201);
        postEdge(parent(a, b, "BIOLOGICAL", "UNSPECIFIED"), 409);
    }

    @Test
    void crossTreeAndDeprecatedDirectionsAreBlocked() throws Exception {
        var foreign = newMember(newTree(newClan(owner)), "X");
        postEdge(parent(a, foreign, "BIOLOGICAL", "FATHER"), 404);
        postEdge(edge(a, b, "ADOPTIVE_CHILD"), 400);
        postEdge(edge(a, b, "SIBLING"), 400);
    }

    @Test
    void spouseEpisodesAreCanonicalAndHistoryCanRepeat() throws Exception {
        var episode = edge(b, a, "SPOUSE");
        episode.put("episode", "first");
        JsonNode created = postEdge(episode, 201);
        assertThat(created.at("/data/fromMemberId").longValue()).isEqualTo(a.getId());
        postEdge(episode, 409);
        episode.put("episode", "second");
        postEdge(episode, 201);
    }

    @Test
    void knownImpossibleParentBirthIsBlockedButDeathBeforeChildIsAllowed() throws Exception {
        a.setDateOfBirth(LocalDate.of(1900, 1, 1));
        a.setDateOfDeath(LocalDate.of(1949, 12, 1));
        members.saveAndFlush(a);
        b.setDateOfBirth(LocalDate.of(1950, 1, 1));
        members.saveAndFlush(b);
        postEdge(parent(a, b, "BIOLOGICAL", "FATHER"), 201);
        postEdge(parent(b, a, "BIOLOGICAL", "FATHER"), 409);
        mvc.perform(
                        patch("/api/v1/family-members/{id}", a.getId())
                                .header("Authorization", bearer(owner))
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(
                                        "{\"expectedVersion\":"
                                                + members.findById(a.getId())
                                                        .orElseThrow()
                                                        .getVersion()
                                                + ",\"dateOfBirth\":\"1960-01-01\",\"dateOfDeath\":null}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.errorCode").value("PARENT_DATE_CONFLICT"));
    }

    @Test
    void parentMustBeBornBeforeChildForBiologicalAndAdoptiveEdges() throws Exception {
        a.setDateOfBirth(LocalDate.of(1950, 1, 1));
        b.setDateOfBirth(LocalDate.of(1950, 1, 1));
        members.saveAndFlush(a);
        members.saveAndFlush(b);
        postEdge(parent(a, b, "BIOLOGICAL", "FATHER"), 409);
        postEdge(parent(a, b, "ADOPTIVE", "MOTHER"), 409);
        b = members.findById(b.getId()).orElseThrow();
        b.setDateOfBirth(LocalDate.of(1951, 1, 1));
        b = members.saveAndFlush(b);
        postEdge(parent(a, b, "ADOPTIVE", "MOTHER"), 201);
    }

    @Test
    void readersCannotWriteOrSeePrivateEdgeAndHiddenEndpoints() throws Exception {
        mvc.perform(
                        post(route())
                                .header("Authorization", bearer(reader))
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(
                                        json.writeValueAsBytes(
                                                parent(a, b, "ADOPTIVE", "FATHER"))))
                .andExpect(status().isForbidden());
        var data = parent(a, b, "ADOPTIVE", "FATHER");
        data.put("visibility", "RESTRICTED");
        var created = postEdge(data, 201);
        mvc.perform(
                        get(route() + "/" + created.at("/data/id").longValue())
                                .header("Authorization", bearer(reader)))
                .andExpect(status().isNotFound());
        mvc.perform(get(route()).header("Authorization", bearer(reader)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalElements").value(0));
    }

    @Test
    void updateRevalidatesCycleVersionAndUnknownFieldsAtomically() throws Exception {
        var first = postEdge(parent(a, b, "ADOPTIVE", "FATHER"), 201);
        postEdge(parent(b, c, "ADOPTIVE", "FATHER"), 201);
        String updateRoute = route() + "/" + first.at("/data/id").longValue();
        mvc.perform(
                        patch(updateRoute)
                                .header("Authorization", bearer(owner))
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(
                                        "{\"expectedVersion\":0,\"fromMemberId\":"
                                                + c.getId()
                                                + ",\"toMemberId\":"
                                                + b.getId()
                                                + "}"))
                .andExpect(status().isConflict());
        mvc.perform(
                        patch(updateRoute)
                                .header("Authorization", bearer(owner))
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(
                                        "{\"expectedVersion\":0,\"sourceNote\":\"đối chiếu nguồn\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.version").value(1));
        mvc.perform(
                        patch(updateRoute)
                                .header("Authorization", bearer(owner))
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"expectedVersion\":0,\"sourceNote\":\"stale\"}"))
                .andExpect(status().isConflict());
        mvc.perform(
                        patch(updateRoute)
                                .header("Authorization", bearer(owner))
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"expectedVersion\":1,\"familyTreeId\":123}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void concurrentOppositeParentsCommitAtMostOneEdge() throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(2);
        CountDownLatch start = new CountDownLatch(1);
        String auth = bearer(owner);
        byte[] ab = json.writeValueAsBytes(parent(a, b, "ADOPTIVE", "FATHER")),
                ba = json.writeValueAsBytes(parent(b, a, "ADOPTIVE", "FATHER"));
        try {
            List<Future<Integer>> calls = new ArrayList<>();
            for (byte[] body : List.of(ab, ba)) {
                calls.add(
                        pool.submit(
                                () -> {
                                    start.await();
                                    return mvc.perform(
                                                    post(route())
                                                            .header("Authorization", auth)
                                                            .contentType(MediaType.APPLICATION_JSON)
                                                            .content(body))
                                            .andReturn()
                                            .getResponse()
                                            .getStatus();
                                }));
            }
            start.countDown();
            List<Integer> statuses =
                    List.of(
                            calls.get(0).get(20, TimeUnit.SECONDS),
                            calls.get(1).get(20, TimeUnit.SECONDS));
            assertThat(statuses).containsExactlyInAnyOrder(201, 409);
            mvc.perform(get(route()).header("Authorization", auth))
                    .andExpect(jsonPath("$.data.totalElements").value(1));
        } finally {
            pool.shutdownNow();
        }
    }

    private String route() {
        return "/api/v1/family-trees/" + tree.getId() + "/relationships";
    }

    private final Map<Long, FamilyMember> spouseMap = new HashMap<>();

    private FamilyMember getOrCreateSpouse(FamilyMember member) {
        return spouseMap.computeIfAbsent(member.getId(), id -> {
            var spouse = newMember(tree, "Spouse of " + member.getFullName());
            relationships.saveAndFlush(FamilyRelationship.builder()
                    .familyTree(tree)
                    .fromMember(member)
                    .toMember(spouse)
                    .relationshipType(RelationshipType.SPOUSE)
                    .partnershipState(PartnershipState.ACTIVE)
                    .status(RelationshipStatus.ACCEPTED)
                    .visibility(GenealogyVisibility.MEMBERS_ONLY)
                    .canonicalKey("spouse-" + member.getId() + "-" + spouse.getId())
                    .version(0L)
                    .sourceNote("test setup")
                    .build());
            return spouse;
        });
    }

    private Map<String, Object> edge(FamilyMember from, FamilyMember to, String type) {
        Map<String, Object> data = new HashMap<>();
        data.put("fromMemberId", from.getId());
        data.put("toMemberId", to.getId());
        data.put("relationshipType", type);
        data.put("sourceNote", "ghi nhận từ gia đình");
        if ("SPOUSE".equals(type) || "PARTNER".equals(type)) {
            data.put("partnershipState", "ACTIVE");
        }
        return data;
    }

    private Map<String, Object> parent(
            FamilyMember from, FamilyMember to, String kind, String role) {
        var data = edge(from, to, "PARENT_CHILD");
        data.put("parentageKind", kind);
        data.put("parentRole", role);
        if ("BIOLOGICAL".equals(kind)) {
            var spouse = getOrCreateSpouse(from);
            data.put("otherParentId", spouse.getId());
        }
        return data;
    }

    private JsonNode postEdge(Map<String, Object> data, int expected) throws Exception {
        var result =
                mvc.perform(
                                post(route())
                                        .header("Authorization", bearer(owner))
                                        .contentType(MediaType.APPLICATION_JSON)
                                        .content(json.writeValueAsBytes(data)))
                        .andExpect(status().is(expected))
                        .andReturn();
        return json.readTree(result.getResponse().getContentAsByteArray());
    }
}

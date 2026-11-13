package com.company.project.module.familytree.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.company.project.module.clan.entity.Clan;
import com.company.project.module.clan.enums.MembershipStatus;
import com.company.project.module.event.entity.Event;
import com.company.project.module.familytree.GenealogyTestFixture;
import com.company.project.module.familytree.entity.FamilyMember;
import com.company.project.module.familytree.entity.FamilyRelationship;
import com.company.project.module.familytree.entity.FamilyTree;
import com.company.project.module.familytree.entity.MemberAccountLink;
import com.company.project.module.familytree.entity.MemberName;
import com.company.project.module.familytree.entity.SiblingOrderAssertion;
import com.company.project.module.familytree.entity.SourceEvidence;
import com.company.project.module.familytree.enums.AccountLinkStatus;
import com.company.project.module.familytree.enums.GenealogyVisibility;
import com.company.project.module.familytree.enums.ParentRole;
import com.company.project.module.familytree.enums.ParentageKind;
import com.company.project.module.familytree.enums.RelationshipStatus;
import com.company.project.module.familytree.enums.RelationshipType;
import com.company.project.module.familytree.repository.FamilyRelationshipRepository;
import com.company.project.module.familytree.repository.MemberAccountLinkRepository;
import com.company.project.module.familytree.repository.MemberNameRepository;
import com.company.project.module.familytree.repository.SiblingOrderAssertionRepository;
import com.company.project.module.familytree.repository.SourceEvidenceRepository;
import com.company.project.module.media.entity.MediaAsset;
import com.company.project.module.user.entity.User;
import com.fasterxml.jackson.databind.JsonNode;

import jakarta.persistence.EntityManager;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

@SpringBootTest
@AutoConfigureMockMvc
class MemberLifecycleIntegrationTest extends GenealogyTestFixture {
    @Autowired FamilyRelationshipRepository edges;
    @Autowired MemberNameRepository names;
    @Autowired SourceEvidenceRepository evidence;
    @Autowired SiblingOrderAssertionRepository orders;
    @Autowired MemberAccountLinkRepository links;
    @Autowired EntityManager em;
    @Autowired TransactionTemplate tx;
    User owner, reader;
    FamilyTree tree;
    FamilyMember source, target;

    @BeforeEach
    void setup() {
        owner = newUser();
        reader = newUser();
        var clan = newClan(owner);
        membership(reader, clan, MembershipStatus.ACTIVE);
        tree = newTree(clan);
        source = newMember(tree, "Source");
        target = newMember(tree, "Target");
    }

    @Test
    void archiveAndRestoreAffectSearchAndTraversalWithoutDeletingFacts() throws Exception {
        var child = newMember(tree, "Child");
        parent(source, child, ParentRole.FATHER);
        mvc.perform(
                        post(base() + "/members/" + source.getId() + "/archive")
                                .header("Authorization", bearer(owner))
                                .contentType("application/json")
                                .content("{\"expectedVersion\":0}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.archived").value(true));
        mvc.perform(
                        get(base() + "/members/search")
                                .header("Authorization", bearer(reader))
                                .param("q", "Source"))
                .andExpect(jsonPath("$.data.totalElements").value(0));
        mvc.perform(
                        get("/api/v1/family-members/" + source.getId())
                                .header("Authorization", bearer(reader)))
                .andExpect(status().isNotFound());
        mvc.perform(
                        post(base() + "/members/" + source.getId() + "/restore")
                                .header("Authorization", bearer(owner))
                                .contentType("application/json")
                                .content("{\"expectedVersion\":1}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.archived").value(false));
        assertThat(edges.findByFamilyTreeIdAndStatus(tree.getId(), RelationshipStatus.ACCEPTED))
                .hasSize(1);
    }

    @Test
    void lifecycleOwnerOnlyAndStaleVersionsRejected() throws Exception {
        mvc.perform(
                        post(base() + "/members/" + source.getId() + "/archive")
                                .header("Authorization", bearer(reader))
                                .contentType("application/json")
                                .content("{\"expectedVersion\":0}"))
                .andExpect(status().isForbidden());
        mvc.perform(
                        post(base() + "/members/" + source.getId() + "/archive")
                                .header("Authorization", bearer(owner))
                                .contentType("application/json")
                                .content("{\"expectedVersion\":99}"))
                .andExpect(status().isConflict());
        mvc.perform(
                        get(base() + "/merge-preview")
                                .header("Authorization", bearer(reader))
                                .param("sourceMemberId", source.getId().toString())
                                .param("targetMemberId", target.getId().toString()))
                .andExpect(status().isForbidden());
    }

    @Test
    void mergePreservesAliasesEvidenceEventsMediaAndMostRestrictedVisibility() throws Exception {
        source.setVisibility(GenealogyVisibility.RESTRICTED);
        source = members.saveAndFlush(source);
        names.saveAndFlush(
                MemberName.builder()
                        .member(source)
                        .value("Tên húy")
                        .normalizedValue("ten huy")
                        .visibility(GenealogyVisibility.RESTRICTED)
                        .build());
        var ev =
                evidence.saveAndFlush(
                        SourceEvidence.builder()
                                .familyMember(source)
                                .title("Source document")
                                .visibility(GenealogyVisibility.RESTRICTED)
                                .build());
        var child = newMember(tree, "Child");
        parent(source, child, ParentRole.FATHER);
        var eventId =
                tx.execute(
                        s -> {
                            var event =
                                    Event.builder()
                                            .name("Anniversary")
                                            .clan(
                                                    em.getReference(
                                                            Clan.class, tree.getClan().getId()))
                                            .relatedMember(
                                                    em.getReference(
                                                            FamilyMember.class, source.getId()))
                                            .build();
                            em.persist(event);
                            var asset =
                                    MediaAsset.builder()
                                            .fileUrl("https://fixture.invalid/file")
                                            .build();
                            em.persist(asset);
                            em.getReference(FamilyMember.class, source.getId())
                                    .getMediaAssets()
                                    .add(asset);
                            em.flush();
                            return event.getId();
                        });
        var response =
                merge(preview(), false)
                        .andExpect(status().isOk())
                        .andExpect(
                                jsonPath("$.data.recoveryMode")
                                        .value("MANUAL_RECOVERY_FROM_RESTRICTED_SNAPSHOT"))
                        .andReturn()
                        .getResponse()
                        .getContentAsString();
        long record = json.readTree(response).at("/data/mergeRecordId").asLong();
        assertThat(evidence.findById(ev.getId()).orElseThrow().getFamilyMember().getId())
                .isEqualTo(target.getId());
        tx.executeWithoutResult(
                s -> {
                    assertThat(em.find(Event.class, eventId).getRelatedMember().getId())
                            .isEqualTo(target.getId());
                    assertThat(em.find(Event.class, eventId).getVersion()).isEqualTo(1);
                    assertThat(em.find(FamilyMember.class, target.getId()).getMediaAssets())
                            .hasSize(1);
                });
        var old = members.findById(source.getId()).orElseThrow();
        assertThat(old.isArchived()).isTrue();
        assertThat(old.getMergedInto().getId()).isEqualTo(target.getId());
        mvc.perform(
                        get("/api/v1/family-members/" + target.getId())
                                .header("Authorization", bearer(reader)))
                .andExpect(status().isNotFound());
        mvc.perform(get(base() + "/merge-records/" + record).header("Authorization", bearer(owner)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.before.source.fullName").value("Source"));
        mvc.perform(
                        get(base() + "/merge-records/" + record)
                                .header("Authorization", bearer(reader)))
                .andExpect(status().isForbidden());
        mvc.perform(
                        post(base() + "/members/" + source.getId() + "/restore")
                                .header("Authorization", bearer(owner))
                                .contentType("application/json")
                                .content("{\"expectedVersion\":" + old.getVersion() + "}"))
                .andExpect(status().isConflict());
    }

    @Test
    void selfEdgeAndCycleDetectedBeforeCommit() throws Exception {
        parent(source, target, ParentRole.FATHER);
        var p = preview();
        assertThat(p.at("/data/conflicts").toString())
                .contains("MERGE_SELF_OR_INVALID_RELATIONSHIP");
        merge(p, false).andExpect(status().isConflict());
        assertThat(members.findById(source.getId()).orElseThrow().isArchived()).isFalse();
    }

    @Test
    void mergeCannotCreateCompetingBiologicalParents() throws Exception {
        var first = newMember(tree, "First");
        var second = newMember(tree, "Second");
        parent(first, source, ParentRole.FATHER);
        parent(second, target, ParentRole.FATHER);
        assertThat(preview().at("/data/conflicts").toString()).contains("PARENT_CONFLICT");
        merge(preview(), false).andExpect(status().isConflict());
    }

    @Test
    void longerCycleAndOrderConflictPreventMerge() throws Exception {
        var middle = newMember(tree, "Middle");
        parent(source, middle, ParentRole.FATHER);
        parent(middle, target, ParentRole.FATHER);
        assertThat(preview().at("/data/conflicts").toString()).contains("ANCESTRY_CYCLE");
        merge(preview(), false).andExpect(status().isConflict());
    }

    @Test
    void exactDuplicateAcceptedEdgesRemainAsDisputedProvenance() throws Exception {
        var p = newMember(tree, "Parent");
        parent(p, source, ParentRole.FATHER);
        parent(p, target, ParentRole.FATHER);
        merge(preview(), false).andExpect(status().isOk());
        assertThat(edges.findByFamilyTreeIdAndStatus(tree.getId(), RelationshipStatus.ACCEPTED))
                .hasSize(1);
        assertThat(edges.findByFamilyTreeIdAndStatus(tree.getId(), RelationshipStatus.DISPUTED))
                .hasSize(1);
    }

    @Test
    void sourceAccountConsentRequiresExplicitRevocationAndIsNotTransferred() throws Exception {
        links.saveAndFlush(
                MemberAccountLink.builder()
                        .familyTree(tree)
                        .member(source)
                        .targetUser(reader)
                        .proposedBy(owner)
                        .confirmedMember(source)
                        .confirmedUser(reader)
                        .status(AccountLinkStatus.CONFIRMED)
                        .build());
        var p = preview();
        assertThat(p.at("/data/consentRevocationRequired").asBoolean()).isTrue();
        merge(p, false).andExpect(status().isConflict());
        merge(p, true).andExpect(status().isOk());
        assertThat(links.existsByConfirmedMemberId(target.getId())).isFalse();
        assertThat(links.findByMemberIdAndStatus(source.getId(), AccountLinkStatus.REVOKED))
                .hasSize(1);
    }

    @Test
    void stalePreviewAndForeignTargetCannotMerge() throws Exception {
        var p = preview();
        mvc.perform(
                        patch("/api/v1/family-members/" + target.getId())
                                .header("Authorization", bearer(owner))
                                .contentType("application/json")
                                .content("{\"expectedVersion\":0,\"fullName\":\"Changed\"}"))
                .andExpect(status().isOk());
        merge(p, false).andExpect(status().isConflict());
        var foreign = newMember(newTree(newClan(owner)), "Foreign");
        mvc.perform(
                        get(base() + "/merge-preview")
                                .header("Authorization", bearer(owner))
                                .param("sourceMemberId", source.getId().toString())
                                .param("targetMemberId", foreign.getId().toString()))
                .andExpect(status().isNotFound());
    }

    @Test
    void selectedSourceFieldsArePreviewedAndApplied() throws Exception {
        source.setHometown("Địa danh cũ");
        source = members.saveAndFlush(source);
        var p = preview("hometown");
        var body = body(p, false);
        body.put("preferSourceFields", List.of("hometown"));
        mvc.perform(
                        post(base() + "/merge")
                                .header("Authorization", bearer(owner))
                                .contentType("application/json")
                                .content(json.writeValueAsString(body)))
                .andExpect(status().isOk());
        assertThat(members.findById(target.getId()).orElseThrow().getHometown())
                .isEqualTo("Địa danh cũ");
    }

    @Test
    void duplicateOrdersAreSafelyCollapsed() throws Exception {
        var p = newMember(tree, "Parent");
        var other = newMember(tree, "Other");
        parent(p, source, ParentRole.FATHER);
        parent(p, target, ParentRole.FATHER);
        parent(p, other, ParentRole.FATHER);
        orders.saveAndFlush(
                SiblingOrderAssertion.builder()
                        .parent(p)
                        .olderMember(source)
                        .youngerMember(other)
                        .sourceNote("Source order")
                        .build());
        orders.saveAndFlush(
                SiblingOrderAssertion.builder()
                        .parent(p)
                        .olderMember(target)
                        .youngerMember(other)
                        .sourceNote("Target order")
                        .build());
        merge(preview(), false).andExpect(status().isOk());
    }

    @Test
    void sameExactBirthDayCannotBecomeAcceptedBiologicalParent() throws Exception {
        source.setDateOfBirth(LocalDate.of(1900, 1, 1));
        target.setDateOfBirth(LocalDate.of(1900, 1, 1));
        members.saveAndFlush(source);
        members.saveAndFlush(target);
        var otherParent = newMember(tree, "Other parent");
        otherParent.setDateOfBirth(LocalDate.of(1890, 1, 1));
        members.saveAndFlush(otherParent);
        mvc.perform(
                        post(base() + "/relationships")
                                .header("Authorization", bearer(owner))
                                .contentType("application/json")
                                .content(
                                        json.writeValueAsString(
                                                Map.of(
                                                        "fromMemberId",
                                                        source.getId(),
                                                        "toMemberId",
                                                        otherParent.getId(),
                                                        "relationshipType",
                                                        "SPOUSE",
                                                        "partnershipState",
                                                        "ACTIVE",
                                                        "sourceNote",
                                                        "Hôn phối"))))
                .andExpect(status().isCreated());
        mvc.perform(
                        post(base() + "/relationships")
                                .header("Authorization", bearer(owner))
                                .contentType("application/json")
                                .content(
                                        json.writeValueAsString(
                                                Map.of(
                                                        "fromMemberId",
                                                        source.getId(),
                                                        "toMemberId",
                                                        target.getId(),
                                                        "relationshipType",
                                                        "PARENT_CHILD",
                                                        "parentageKind",
                                                        "BIOLOGICAL",
                                                        "parentRole",
                                                        "FATHER",
                                                        "otherParentId",
                                                        otherParent.getId(),
                                                        "sourceNote",
                                                        "Nguồn"))))
                .andExpect(status().isConflict());
    }

    private String base() {
        return "/api/v1/family-trees/" + tree.getId();
    }

    @Test
    void concurrentMergeOfTheSamePreviewHasOneWinner() throws Exception {
        var p = preview();
        var gate = new CountDownLatch(1);
        var pool = Executors.newFixedThreadPool(2);
        try {
            var first =
                    pool.submit(
                            () -> {
                                gate.await();
                                return merge(p, false).andReturn().getResponse().getStatus();
                            });
            var second =
                    pool.submit(
                            () -> {
                                gate.await();
                                return merge(p, false).andReturn().getResponse().getStatus();
                            });
            gate.countDown();
            assertThat(List.of(first.get(30, TimeUnit.SECONDS), second.get(30, TimeUnit.SECONDS)))
                    .containsExactlyInAnyOrder(200, 409);
            assertThat(members.findById(source.getId()).orElseThrow().getMergedInto().getId())
                    .isEqualTo(target.getId());
        } finally {
            pool.shutdownNow();
        }
    }

    private JsonNode preview() throws Exception {
        return preview("");
    }

    private JsonNode preview(String preferred) throws Exception {
        return json.readTree(
                mvc.perform(
                                get(base() + "/merge-preview")
                                        .header("Authorization", bearer(owner))
                                        .param("sourceMemberId", source.getId().toString())
                                        .param("targetMemberId", target.getId().toString())
                                        .param("preferSourceFields", preferred))
                        .andExpect(status().isOk())
                        .andReturn()
                        .getResponse()
                        .getContentAsString());
    }

    private Map<String, Object> body(JsonNode p, boolean revoke) {
        var body = new LinkedHashMap<String, Object>();
        body.put("sourceMemberId", source.getId());
        body.put("targetMemberId", target.getId());
        body.put("expectedTreeVersion", p.at("/data/treeVersion").asLong());
        body.put("expectedSourceVersion", p.at("/data/source/version").asLong());
        body.put("expectedTargetVersion", p.at("/data/target/version").asLong());
        body.put("revokeSourceConsent", revoke);
        return body;
    }

    private ResultActions merge(JsonNode p, boolean revoke) throws Exception {
        return mvc.perform(
                post(base() + "/merge")
                        .header("Authorization", bearer(owner))
                        .contentType("application/json")
                        .content(json.writeValueAsString(body(p, revoke))));
    }

    private void parent(FamilyMember p, FamilyMember child, ParentRole role) {
        edges.saveAndFlush(
                FamilyRelationship.builder()
                        .familyTree(tree)
                        .fromMember(p)
                        .toMember(child)
                        .relationshipType(RelationshipType.PARENT_CHILD)
                        .parentageKind(ParentageKind.BIOLOGICAL)
                        .parentRole(role)
                        .status(RelationshipStatus.ACCEPTED)
                        .sourceNote("fixture")
                        .canonicalKey(
                                "PARENT_CHILD:" + p.getId() + ":" + child.getId() + ":BIOLOGICAL")
                        .build());
    }
}

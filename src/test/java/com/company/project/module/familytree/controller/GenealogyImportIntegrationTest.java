package com.company.project.module.familytree.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mockStatic;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;

import com.company.project.common.time.BusinessTime;
import com.company.project.module.clan.entity.Clan;
import com.company.project.module.clan.enums.MembershipStatus;
import com.company.project.module.event.entity.Event;
import com.company.project.module.event.repository.EventRepository;
import com.company.project.module.familytree.GenealogyTestFixture;
import com.company.project.module.familytree.entity.ChangeProposal;
import com.company.project.module.familytree.entity.FamilyBranch;
import com.company.project.module.familytree.entity.FamilyMember;
import com.company.project.module.familytree.entity.FamilyRelationship;
import com.company.project.module.familytree.entity.FamilyTree;
import com.company.project.module.familytree.entity.MemberName;
import com.company.project.module.familytree.entity.SiblingOrderAssertion;
import com.company.project.module.familytree.entity.SourceEvidence;
import com.company.project.module.familytree.enums.ChangeProposalStatus;
import com.company.project.module.familytree.enums.GenealogyVisibility;
import com.company.project.module.familytree.enums.ParentRole;
import com.company.project.module.familytree.enums.ParentageKind;
import com.company.project.module.familytree.enums.ProposalAction;
import com.company.project.module.familytree.enums.RelationshipStatus;
import com.company.project.module.familytree.enums.RelationshipType;
import com.company.project.module.familytree.repository.ChangeProposalRepository;
import com.company.project.module.familytree.repository.FamilyBranchRepository;
import com.company.project.module.familytree.repository.FamilyRelationshipRepository;
import com.company.project.module.familytree.repository.GenealogyImportMappingRepository;
import com.company.project.module.familytree.repository.MemberNameRepository;
import com.company.project.module.familytree.repository.SiblingOrderAssertionRepository;
import com.company.project.module.familytree.repository.SourceEvidenceRepository;
import com.company.project.module.subscription.repository.SubscriptionSettingsRepository;
import com.company.project.module.user.entity.User;
import com.company.project.module.user.enums.PlatformRole;
import com.company.project.module.website.entity.ClanWebsite;
import com.company.project.module.website.repository.ClanWebsiteRepository;
import com.fasterxml.jackson.databind.JsonNode;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

@SpringBootTest
@AutoConfigureMockMvc
class GenealogyImportIntegrationTest extends GenealogyTestFixture {
    @Autowired FamilyBranchRepository branches;
    @Autowired FamilyRelationshipRepository relationships;
    @Autowired SourceEvidenceRepository evidence;
    @Autowired GenealogyImportMappingRepository mappings;
    @Autowired SubscriptionSettingsRepository settings;
    @Autowired ClanWebsiteRepository websites;
    @Autowired MemberNameRepository aliasNames;
    @Autowired ChangeProposalRepository proposals;
    @Autowired SiblingOrderAssertionRepository orders;
    @Autowired EventRepository events;
    User a, b, outsider;
    Clan clanA, clanB;
    FamilyTree treeA, treeB;
    FamilyMember target, source, child, remaining, secret;
    FamilyBranch sourceBranch, childBranch, targetBranch;
    SourceEvidence proof;
    final List<String> fields = List.of("fullName", "birthDate", "lifeStatus");

    @Test
    void eventReferenceUsesVietnamBusinessTimeEvenWhenRuntimeUsesUtc() throws Exception {
        LocalDateTime deadline = LocalDateTime.of(2030, 1, 1, 12, 0);
        events.saveAndFlush(
                Event.builder()
                        .clan(clanB)
                        .relatedMember(child)
                        .name("Private source event")
                        .financePlanRequired(false)
                        .startTime(deadline.minusHours(1))
                        .endTime(deadline)
                        .build());
        long id = ready(false);
        try (var clock = mockStatic(BusinessTime.class)) {
            clock.when(BusinessTime::nowVietnam).thenReturn(deadline.minusSeconds(1));
            assertThat(preview(id).path("blockers").toString())
                    .contains("EVENT_REFERENCE_REQUIRES_RESOLUTION");
            clock.when(BusinessTime::nowVietnam).thenReturn(deadline.plusSeconds(1));
            assertThat(preview(id).path("blockers").toString())
                    .doesNotContain("EVENT_REFERENCE_REQUIRES_RESOLUTION");
        }
    }

    @ParameterizedTest
    @EnumSource(
            value = ParentageKind.class,
            names = {"ADOPTIVE", "LEGAL"})
    void parentConnectionKeepsNonBiologicalKindAndAnEpisode(ParentageKind kind) throws Exception {
        target.setDateOfBirth(LocalDate.of(1940, 1, 1));
        target = members.saveAndFlush(target);
        long id = ready(false);
        var plan = newRootPlan(id, "PARENT_CHILD");
        var connection = new HashMap<>((Map<String, Object>) plan.get("connection"));
        connection.put("kind", kind.name());
        plan.put("connection", connection);
        send(put(base() + "/" + id + "/plan"), a, plan, 200);
        JsonNode preview = preview(id);
        assertThat(preview.path("projection").path("relationships").toString())
                .contains(kind.name(), "genealogy-import-");
        execute(id, approved(id), 200);
        long importedRoot = targetId(id, "MEMBER", source.getId());
        assertThat(
                        relationships.findByFamilyTreeIdAndStatus(
                                treeA.getId(), RelationshipStatus.ACCEPTED))
                .anySatisfy(
                        edge -> {
                            assertThat(edge.getFromMember().getId()).isEqualTo(target.getId());
                            assertThat(edge.getToMember().getId()).isEqualTo(importedRoot);
                            assertThat(edge.getParentageKind()).isEqualTo(kind);
                            assertThat(edge.getEpisode()).isEqualTo("genealogy-import-" + id);
                        });
    }

    @Test
    void sourceGrantDoesNotAutomaticallyDiscloseNewDescendants() throws Exception {
        long id = ready(false);
        var added = newMember(treeB, "Not granted " + UUID.randomUUID());
        acceptedParent(child, added, treeB);
        send(get(base() + "/" + id), a, null, 409);
        JsonNode inbox = send(get(base() + "?clanId=" + clanB.getId()), b, null, 200);
        long currentVersion = inbox.path("content").get(0).path("version").asLong();
        send(
                put(base() + "/" + id + "/disclosure"),
                b,
                Map.of(
                        "expectedVersion",
                        currentVersion,
                        "side",
                        "SOURCE",
                        "fields",
                        fields,
                        "evidenceIds",
                        List.of(proof.getId())),
                200);
        assertThat(read(id, a).path("manifest").path("sourcePeople").size()).isEqualTo(3);
    }

    @Test
    void onlyTargetOwnerCanEditPlanAndListDoesNotRevealComparisonProfiles() throws Exception {
        long id = ready(false);
        send(put(base() + "/" + id + "/plan"), b, planBody(id, false), 403);
        JsonNode list = send(get(base() + "?clanId=" + clanB.getId()), b, null, 200);
        assertThat(list.toString())
                .doesNotContain(source.getFullName(), target.getFullName(), "Ancestral record");
    }

    @Test
    void changedSourceDisclosureWithdrawsTargetGrantAndPlan() throws Exception {
        long id = ready(false);
        approved(id);
        send(
                put(base() + "/" + id + "/disclosure"),
                b,
                Map.of(
                        "expectedVersion",
                        version(id),
                        "side",
                        "SOURCE",
                        "fields",
                        List.of("fullName"),
                        "evidenceIds",
                        List.of(proof.getId())),
                200);
        JsonNode revised = read(id, b);
        assertThat(revised.path("targetTreeId").isNull()).isTrue();
        assertThat(revised.path("plan").size()).isZero();
        assertThat(revised.path("manifest").path("targetPeople").size()).isZero();
        assertThat(revised.path("sourceConfirmed").asBoolean()).isFalse();
        assertThat(revised.path("targetConfirmed").asBoolean()).isFalse();
    }

    @Test
    void metadataChildrenOfDiscoveredDescendantBranchAreIncludedWithoutUiPaging() throws Exception {
        var grandchild = newMember(treeB, "Grandchild " + UUID.randomUUID());
        acceptedParent(child, grandchild, treeB);
        var discovered = branch(treeB, grandchild, null);
        var unknown = branch(treeB, null, discovered);
        branch(treeB, remaining, unknown);
        long id = open(false);
        JsonNode manifest = read(id, a).path("manifest");
        assertThat(manifest.path("sourcePeople").size()).isEqualTo(4);
        assertThat(manifest.path("sourceBranchIds").size()).isEqualTo(5);
    }

    @Test
    void pendingDestinationEditBlocksImportWithoutSharingItsPayload() throws Exception {
        long id = ready(false);
        proposals.saveAndFlush(
                ChangeProposal.builder()
                        .familyTree(treeA)
                        .subjectMember(target)
                        .proposer(a)
                        .title("Pending edit")
                        .action(ProposalAction.PATCH_MEMBER)
                        .status(ChangeProposalStatus.PENDING)
                        .payloadJson("{\"privateTargetPending\":\"sensitive\"}")
                        .build());
        JsonNode p = preview(id);
        assertThat(p.path("executable").asBoolean()).isFalse();
        assertThat(p.path("blockers").toString()).contains("OPEN_CHANGE_PROPOSALS");
        assertThat(p.toString()).doesNotContain("privateTargetPending", "sensitive");
    }

    @Test
    void existingDestinationSiblingOrderParticipatesInCycleValidation() throws Exception {
        acceptedParent(source, remaining, treeB);
        var t1 = newMember(treeA, child.getFullName());
        var t2 = newMember(treeA, remaining.getFullName());
        acceptedParent(target, t1, treeA);
        acceptedParent(target, t2, treeA);
        orders.saveAndFlush(
                SiblingOrderAssertion.builder()
                        .parent(source)
                        .olderMember(child)
                        .youngerMember(remaining)
                        .sourceNote("Source birth order")
                        .build());
        orders.saveAndFlush(
                SiblingOrderAssertion.builder()
                        .parent(target)
                        .olderMember(t2)
                        .youngerMember(t1)
                        .sourceNote("Destination birth order")
                        .build());
        long id = open(false);
        send(post(base() + "/" + id + "/accept"), a, Map.of("expectedVersion", version(id)), 200);
        send(
                put(base() + "/" + id + "/disclosure"),
                a,
                Map.of(
                        "expectedVersion",
                        version(id),
                        "side",
                        "TARGET",
                        "targetTreeId",
                        treeA.getId(),
                        "fields",
                        fields,
                        "memberIds",
                        List.of(target.getId(), t1.getId(), t2.getId())),
                200);
        var plan = planBody(id, false);
        Map<String, Object> decisions = new HashMap<>();
        fields.forEach(f -> decisions.put(f, Map.of("take", "TARGET")));
        plan.put(
                "members",
                List.of(
                        Map.of(
                                "sourceId",
                                source.getId(),
                                "targetId",
                                target.getId(),
                                "fields",
                                decisions),
                        Map.of(
                                "sourceId",
                                child.getId(),
                                "targetId",
                                t1.getId(),
                                "fields",
                                decisions,
                                "identityEvidenceIds",
                                List.of(proof.getId()),
                                "identityReason",
                                "Verified by original record"),
                        Map.of(
                                "sourceId",
                                remaining.getId(),
                                "targetId",
                                t2.getId(),
                                "fields",
                                decisions,
                                "identityEvidenceIds",
                                List.of(proof.getId()),
                                "identityReason",
                                "Verified by original record")));
        send(put(base() + "/" + id + "/plan"), a, plan, 200);
        assertThat(preview(id).path("blockers").toString()).contains("SIBLING_ORDER_CYCLE");
        assertThat(mappings.findByImportIdOrderById(id)).isEmpty();
    }

    private void acceptedParent(FamilyMember parent, FamilyMember descendant, FamilyTree tree) {
        relationships.saveAndFlush(
                FamilyRelationship.builder()
                        .familyTree(tree)
                        .fromMember(parent)
                        .toMember(descendant)
                        .relationshipType(RelationshipType.PARENT_CHILD)
                        .parentageKind(ParentageKind.BIOLOGICAL)
                        .parentRole(ParentRole.FATHER)
                        .status(RelationshipStatus.ACCEPTED)
                        .sourceNote("Verified parent record")
                        .canonicalKey(
                                "PARENT_CHILD:"
                                        + parent.getId()
                                        + ":"
                                        + descendant.getId()
                                        + ":BIOLOGICAL")
                        .build());
    }

    @BeforeEach
    void setup() {
        a = newUser();
        b = newUser();
        outsider = newUser();
        clanA = newClan(a);
        clanB = newClan(b);
        treeA = newTree(clanA);
        treeB = newTree(clanB);
        String name = "Ancestor " + UUID.randomUUID();
        source = newMember(treeB, name);
        target = newMember(treeA, name);
        source.setDateOfBirth(LocalDate.of(1970, 1, 1));
        target.setDateOfBirth(LocalDate.of(1970, 1, 1));
        source = members.saveAndFlush(source);
        target = members.saveAndFlush(target);
        child = newMember(treeB, "Child " + UUID.randomUUID());
        child.setDateOfBirth(LocalDate.of(2000, 1, 1));
        child = members.saveAndFlush(child);
        remaining = newMember(treeB, "Remaining " + UUID.randomUUID());
        secret = newMember(treeA, "Private " + UUID.randomUUID());
        sourceBranch = branch(treeB, source, null);
        childBranch = branch(treeB, child, sourceBranch);
        targetBranch = branch(treeA, target, null);
        relationships.saveAndFlush(
                FamilyRelationship.builder()
                        .familyTree(treeB)
                        .fromMember(source)
                        .toMember(child)
                        .relationshipType(RelationshipType.PARENT_CHILD)
                        .parentageKind(ParentageKind.BIOLOGICAL)
                        .parentRole(ParentRole.FATHER)
                        .status(RelationshipStatus.ACCEPTED)
                        .sourceNote("Source-only private note")
                        .canonicalKey(
                                "PARENT_CHILD:"
                                        + source.getId()
                                        + ":"
                                        + child.getId()
                                        + ":BIOLOGICAL")
                        .build());
        proof =
                evidence.saveAndFlush(
                        SourceEvidence.builder()
                                .familyMember(source)
                                .title("Ancestral record")
                                .sourceType("DOCUMENT")
                                .description("Shared citation")
                                .privateObjectKey("private-source-only.pdf")
                                .fileContentType("application/pdf")
                                .fileSize(12L)
                                .build());
    }

    @Test
    void importsApprovedGenealogyAndNestedBranchesWithNewIdsAndPrivateMetadataOnly()
            throws Exception {
        long id = ready(false);
        JsonNode p = preview(id);
        assertThat(p.path("executable").asBoolean()).withFailMessage(p.toString()).isTrue();
        assertThat(p.path("newPeople").asInt()).isEqualTo(1);
        assertThat(p.path("reusedPeople").asInt()).isEqualTo(1);
        confirm(id, b, "SOURCE", p.path("hash").asText());
        confirm(id, a, "TARGET", p.path("hash").asText());
        JsonNode done = execute(id, p.path("hash").asText(), 200);
        assertThat(done.path("status").asText()).isEqualTo("COMPLETED");
        long importedChild = targetId(id, "MEMBER", child.getId());
        assertThat(importedChild).isNotEqualTo(child.getId());
        assertThat(targetId(id, "MEMBER", source.getId())).isEqualTo(target.getId());
        assertThat(members.findById(child.getId()).orElseThrow().getImportedToTreeId())
                .isEqualTo(treeA.getId());
        assertThat(members.findById(remaining.getId()).orElseThrow().isArchived()).isFalse();
        assertThat(clans.findById(clanA.getId()).orElseThrow().getOwner().getId())
                .isEqualTo(a.getId());
        assertThat(memberships.existsByUserIdAndClanId(b.getId(), clanA.getId())).isFalse();
        var copied = evidence.findById(targetId(id, "EVIDENCE", proof.getId())).orElseThrow();
        assertThat(copied.getPrivateObjectKey()).isNull();
        assertThat(copied.getFileUrl()).isNull();
        long importedBranch = targetId(id, "BRANCH", childBranch.getId());
        JsonNode graph =
                send(
                        get(
                                "/api/v1/family-trees/"
                                        + treeA.getId()
                                        + "/branches/"
                                        + importedBranch
                                        + "/graph"),
                        a,
                        null,
                        200);
        assertThat(graph.path("graph").path("nodes").findValuesAsText("id"))
                .contains(Long.toString(importedChild));
        assertThat(branches.findById(sourceBranch.getId()).orElseThrow().getStatus().name())
                .isEqualTo("ARCHIVED");
    }

    @Test
    void invitationOnlySharesDisclosedFieldsWithinThisRequest() throws Exception {
        long id = open(false);
        JsonNode r = read(id, a);
        assertThat(r.path("manifest").path("sourcePeople").size()).isEqualTo(2);
        assertThat(r.toString())
                .doesNotContain(
                        "private-source-only.pdf",
                        "Source-only private note",
                        secret.getFullName());
        send(get("/api/v1/family-members?familyTreeId=" + treeB.getId()), a, null, 404);
        send(get("/api/v1/family-trees/" + treeA.getId()), b, null, 404);
        send(get(base() + "/" + id), outsider, null, 404);
        assertThat(mappings.findByImportIdOrderById(id)).isEmpty();
    }

    @Test
    void requiresBothOwnersOnTheExactPreviewAndDoesNotGrantAdminByMembership() throws Exception {
        long id = ready(false);
        JsonNode p = preview(id);
        String hash = p.path("hash").asText();
        confirm(id, b, "SOURCE", hash);
        execute(id, hash, 409);
        send(
                post(base() + "/" + id + "/confirm"),
                b,
                Map.of("expectedVersion", version(id), "side", "TARGET", "previewHash", hash),
                403);
        membership(outsider, clanA, MembershipStatus.ACTIVE);
        outsider.setPlatformRole(PlatformRole.PLATFORM_ADMIN);
        users.saveAndFlush(outsider);
        send(get(base() + "/" + id), outsider, null, 404);
    }

    @Test
    void executingTwiceReturnsOneReceiptAndCreatesNoExtraData() throws Exception {
        long id = ready(false);
        String hash = approved(id);
        long v = version(id);
        JsonNode result = execute(id, hash, 200);
        long count = mappings.count();
        JsonNode again =
                send(
                        post(base() + "/" + id + "/execute"),
                        a,
                        Map.of("expectedVersion", v, "previewHash", hash),
                        200);
        assertThat(again.path("result")).isEqualTo(result.path("result"));
        assertThat(mappings.count()).isEqualTo(count);
    }

    @Test
    void simultaneousExecutionCommitsOneMappingSet() throws Exception {
        long id = ready(false);
        String hash = approved(id);
        long v = version(id);
        var pool = Executors.newFixedThreadPool(2);
        var gate = new CountDownLatch(1);
        try {
            Callable<Integer> call =
                    () -> {
                        gate.await(10, TimeUnit.SECONDS);
                        return mvc.perform(
                                        post(base() + "/" + id + "/execute")
                                                .header("Authorization", bearer(a))
                                                .contentType(MediaType.APPLICATION_JSON)
                                                .content(
                                                        json.writeValueAsString(
                                                                Map.of(
                                                                        "expectedVersion",
                                                                        v,
                                                                        "previewHash",
                                                                        hash))))
                                .andReturn()
                                .getResponse()
                                .getStatus();
                    };
            var one = pool.submit(call);
            var two = pool.submit(call);
            gate.countDown();
            assertThat(one.get(30, TimeUnit.SECONDS)).isEqualTo(200);
            assertThat(two.get(30, TimeUnit.SECONDS)).isEqualTo(200);
        } finally {
            pool.shutdownNow();
        }
        assertThat(
                        mappings.findByImportIdOrderById(id).stream()
                                .filter(m -> m.getKind().equals("MEMBER"))
                                .count())
                .isEqualTo(2);
    }

    @Test
    void sourceEditsInvalidateConfirmationsAndRequireAnewPreview() throws Exception {
        long id = ready(false);
        String old = approved(id);
        child.setBiography("An edit outside disclosed fields still changes the approved version");
        members.saveAndFlush(child);
        assertThat(read(id, a).path("sourceConfirmed").asBoolean()).isFalse();
        execute(id, old, 409);
        JsonNode current = preview(id);
        assertThat(current.path("hash").asText()).isNotEqualTo(old);
        execute(id, current.path("hash").asText(), 409);
    }

    @Test
    void ownershipEpochInvalidatesEvenAnOwnerChangedAwayAndBack() throws Exception {
        long id = ready(false);
        String hash = approved(id);
        membership(outsider, clanA, MembershipStatus.ACTIVE);
        membership(a, clanA, MembershipStatus.ACTIVE);
        send(
                post("/api/v1/clans/" + clanA.getId() + "/transfer-ownership"),
                a,
                Map.of("newOwnerUserId", outsider.getId()),
                200);
        send(
                post("/api/v1/clans/" + clanA.getId() + "/transfer-ownership"),
                outsider,
                Map.of("newOwnerUserId", a.getId()),
                200);
        execute(id, hash, 409);
        assertThat(read(id, a).path("authorityCurrent").asBoolean()).isFalse();
    }

    @Test
    void changingDisclosureClearsBothApprovals() throws Exception {
        long id = ready(false);
        approved(id);
        disclose(id);
        assertThat(read(id, a).path("sourceConfirmed").asBoolean()).isFalse();
        assertThat(read(id, a).path("targetConfirmed").asBoolean()).isFalse();
    }

    @Test
    void includesTheWholeSelectedScopeRatherThanTheCollapsedCanvas() throws Exception {
        long id = ready(true);
        JsonNode p = preview(id);
        assertThat(p.path("sourcePeople").asInt()).isEqualTo(3);
        assertThat(p.path("newPeople").asInt()).isEqualTo(2);
        String hash = approved(id);
        execute(id, hash, 200);
        assertThat(targetId(id, "MEMBER", remaining.getId())).isPositive();
    }

    @Test
    void requiresExplicitDuplicateAndFieldDecisions() throws Exception {
        long id = ready(false);
        var body = planBody(id, false);
        var choices = (List<Map<String, Object>>) body.get("members");
        choices.set(0, Map.of("sourceId", source.getId()));
        send(put(base() + "/" + id + "/plan"), a, body, 200);
        JsonNode p = preview(id);
        assertThat(p.path("executable").asBoolean()).isFalse();
        assertThat(p.path("blockers").toString()).contains("DUPLICATE_DECISION_REQUIRED");
    }

    @Test
    void undisclosedTargetDuplicatesAreNotLeakedAndBlockUntilShared() throws Exception {
        long id = ready(false);
        secret.setFullName(child.getFullName());
        members.saveAndFlush(secret);
        JsonNode p = preview(id);
        assertThat(p.path("blockers").toString()).contains("TARGET_DUPLICATES_NOT_DISCLOSED");
        assertThat(p.path("comparison").toString())
                .doesNotContain("\"id\":" + secret.getId() + ",");
        send(get(base() + "/" + id + "/candidates"), b, null, 403);
        assertThat(send(get(base() + "/" + id + "/candidates"), a, null, 200).toString())
                .contains("\"targetId\":" + secret.getId());
    }

    @Test
    void parentDateConflictsBlockAllWrites() throws Exception {
        target.setDateOfBirth(LocalDate.of(2010, 1, 1));
        members.saveAndFlush(target);
        long id = ready(false);
        JsonNode p = preview(id);
        assertThat(p.path("blockers").toString()).contains("PARENT_DATE_CONFLICT");
        assertThat(mappings.findByImportIdOrderById(id)).isEmpty();
    }

    @Test
    void existingRootRequiresAnExplicitExistingBranchChoice() throws Exception {
        long id = ready(false);
        var plan = planBody(id, false);
        plan.put("branch", Map.of("rootSourceMemberId", source.getId(), "name", "Duplicate root"));
        send(put(base() + "/" + id + "/plan"), a, plan, 200);
        assertThat(preview(id).path("blockers").toString()).contains("BRANCH_ROOT_ALREADY_USED");
    }

    @Test
    void sourceHistoryCannotBeRestoredAndRemainingBranchStillAcceptsNewProfiles() throws Exception {
        long id = ready(false);
        execute(id, approved(id), 200);
        long v = members.findById(child.getId()).orElseThrow().getVersion();
        send(
                post(
                        "/api/v1/family-trees/"
                                + treeB.getId()
                                + "/members/"
                                + child.getId()
                                + "/restore"),
                b,
                Map.of("expectedVersion", v),
                409);
        send(
                post("/api/v1/family-members"),
                b,
                Map.of("familyTreeId", treeB.getId(), "fullName", "New remaining member"),
                201);
    }

    @Test
    void cancelledRequestWithdrawsReviewAndCannotExecute() throws Exception {
        long id = ready(false);
        String hash = approved(id);
        send(
                post(base() + "/" + id + "/cancel"),
                b,
                Map.of("expectedVersion", version(id), "reason", "Withdraw consent"),
                200);
        assertThat(read(id, a).path("manifest").isNull()).isTrue();
        execute(id, hash, 409);
    }

    @Test
    void rejectsSameClanAndForgedFieldsAndTargetsOutsideDisclosure() throws Exception {
        send(
                post(base()),
                b,
                Map.of(
                        "sourceTreeId",
                        treeB.getId(),
                        "targetClanId",
                        clanB.getId(),
                        "fields",
                        fields),
                409);
        send(
                post(base()),
                b,
                Map.of(
                        "sourceTreeId",
                        treeB.getId(),
                        "targetClanId",
                        clanA.getId(),
                        "fields",
                        fields,
                        "status",
                        "COMPLETED"),
                400);
        long id = ready(false);
        var plan = planBody(id, false);
        plan.put(
                "connection",
                Map.of(
                        "type",
                        "SAME_PERSON",
                        "sourceId",
                        source.getId(),
                        "targetId",
                        secret.getId(),
                        "evidenceIds",
                        List.of(proof.getId())));
        send(put(base() + "/" + id + "/plan"), a, plan, 200);
        assertThat(preview(id).path("blockers").toString())
                .contains("CONNECTION_OUTSIDE_DISCLOSURE");
    }

    @Test
    void connectionPersonAndImportedBranchRootCanBeDifferent() throws Exception {
        long id = ready(false);
        var plan = planBody(id, false);
        plan.put(
                "branch",
                Map.of(
                        "rootSourceMemberId",
                        child.getId(),
                        "parentBranchId",
                        targetBranch.getId(),
                        "name",
                        "Imported child branch"));
        send(put(base() + "/" + id + "/plan"), a, plan, 200);
        JsonNode done = execute(id, approved(id), 200);
        assertThat(done.path("result").path("branchId").asLong())
                .isEqualTo(targetId(id, "BRANCH", childBranch.getId()));
        assertThat(
                        branches.findById(done.path("result").path("branchId").asLong())
                                .orElseThrow()
                                .getRootMember()
                                .getId())
                .isEqualTo(targetId(id, "MEMBER", child.getId()));
    }

    @Test
    void unknownIntermediateGenerationsDoNotCreatePeopleOrRelationships() throws Exception {
        long id = ready(false);
        var plan = newRootPlan(id, "UNRESOLVED");
        send(put(base() + "/" + id + "/plan"), a, plan, 200);
        String hash = approved(id);
        execute(id, hash, 200);
        long newRoot = targetId(id, "MEMBER", source.getId());
        assertThat(
                        relationships.findByFamilyTreeIdAndStatus(
                                treeA.getId(), RelationshipStatus.ACCEPTED))
                .hasSize(1);
        assertThat(members.findById(newRoot).orElseThrow().getGenerationLevel()).isNull();
        assertThat(
                        branches.findById(targetId(id, "BRANCH", sourceBranch.getId()))
                                .orElseThrow()
                                .getParentBranch())
                .isNull();
    }

    @Test
    void verifiedParentConnectionAddsAnActualAcceptedEdge() throws Exception {
        target.setDateOfBirth(LocalDate.of(1940, 1, 1));
        members.saveAndFlush(target);
        long id = ready(false);
        var plan = newRootPlan(id, "PARENT_CHILD");
        plan.put(
                "branch",
                Map.of(
                        "rootSourceMemberId",
                        source.getId(),
                        "parentBranchId",
                        targetBranch.getId(),
                        "name",
                        "Imported B"));
        send(put(base() + "/" + id + "/plan"), a, plan, 200);
        execute(id, approved(id), 200);
        long newRoot = targetId(id, "MEMBER", source.getId());
        assertThat(
                        relationships.findByFamilyTreeIdAndStatus(
                                treeA.getId(), RelationshipStatus.ACCEPTED))
                .anyMatch(
                        e ->
                                e.getFromMember().getId().equals(target.getId())
                                        && e.getToMember().getId().equals(newRoot));
    }

    @Test
    void newPeopleMustFitTheDestinationQuotaBeforeAnyDataIsWritten() throws Exception {
        long id = ready(false);
        var policy = settings.findById(1L).orElseThrow();
        int previous = policy.getFreeMaxMembers();
        try {
            policy.setFreeMaxMembers(2);
            settings.saveAndFlush(policy);
            JsonNode p = preview(id);
            assertThat(p.path("blockers").toString()).contains("TARGET_MEMBER_QUOTA_EXCEEDED");
            assertThat(mappings.findByImportIdOrderById(id)).isEmpty();
        } finally {
            var restored = settings.findById(1L).orElseThrow();
            restored.setFreeMaxMembers(previous);
            settings.saveAndFlush(restored);
        }
    }

    @Test
    void refusesToPublishImportedFactsThroughAnAlreadyPublishedTargetWebsite() throws Exception {
        long id = ready(false);
        var website =
                ClanWebsite.builder()
                        .clan(clanA)
                        .slug("import-" + UUID.randomUUID())
                        .isPublished(true)
                        .selectionJson(
                                json.writeValueAsString(Map.of("treeIds", List.of(treeA.getId()))))
                        .build();
        websites.saveAndFlush(website);
        assertThat(preview(id).path("blockers").toString())
                .contains("TARGET_WEBSITE_DISCLOSURE_REQUIRES_RESOLUTION");
    }

    @Test
    void reusedProfilesAllRequireIdentityProofAndSourceFieldChangesRequireEvidence()
            throws Exception {
        long id = ready(false);
        var plan = planBody(id, false);
        var choices = (List<Map<String, Object>>) plan.get("members");
        Map<String, Object> fieldsChoice = new HashMap<>();
        fields.forEach(f -> fieldsChoice.put(f, Map.of("take", "TARGET")));
        choices.set(
                1,
                Map.of(
                        "sourceId",
                        child.getId(),
                        "targetId",
                        secret.getId(),
                        "fields",
                        fieldsChoice));
        send(
                put(base() + "/" + id + "/disclosure"),
                a,
                Map.of(
                        "expectedVersion",
                        version(id),
                        "side",
                        "TARGET",
                        "targetTreeId",
                        treeA.getId(),
                        "fields",
                        fields,
                        "memberIds",
                        List.of(target.getId(), secret.getId())),
                200);
        plan.put("expectedVersion", version(id));
        send(put(base() + "/" + id + "/plan"), a, plan, 200);
        assertThat(preview(id).path("blockers").toString()).contains("IDENTITY_EVIDENCE_REQUIRED");
    }

    @Test
    void ancestryCycleIsDetectedAcrossDestinationAndImportedRelationships() throws Exception {
        target.setDateOfBirth(null);
        members.saveAndFlush(target);
        relationships.saveAndFlush(
                FamilyRelationship.builder()
                        .familyTree(treeA)
                        .fromMember(secret)
                        .toMember(target)
                        .relationshipType(RelationshipType.PARENT_CHILD)
                        .parentRole(ParentRole.FATHER)
                        .parentageKind(ParentageKind.BIOLOGICAL)
                        .status(RelationshipStatus.ACCEPTED)
                        .sourceNote("Existing target relationship evidence")
                        .canonicalKey(
                                "PARENT_CHILD:"
                                        + secret.getId()
                                        + ":"
                                        + target.getId()
                                        + ":BIOLOGICAL")
                        .build());
        long id = ready(false);
        var plan = planBody(id, false);
        send(
                put(base() + "/" + id + "/disclosure"),
                a,
                Map.of(
                        "expectedVersion",
                        version(id),
                        "side",
                        "TARGET",
                        "targetTreeId",
                        treeA.getId(),
                        "fields",
                        fields,
                        "memberIds",
                        List.of(target.getId(), secret.getId())),
                200);
        Map<String, Object> decisions = new HashMap<>();
        fields.forEach(f -> decisions.put(f, Map.of("take", "TARGET")));
        ((List<Map<String, Object>>) plan.get("members"))
                .set(
                        1,
                        Map.of(
                                "sourceId",
                                child.getId(),
                                "targetId",
                                secret.getId(),
                                "fields",
                                decisions,
                                "identityEvidenceIds",
                                List.of(proof.getId()),
                                "identityReason",
                                "Confirmed by shared record"));
        plan.put("expectedVersion", version(id));
        send(put(base() + "/" + id + "/plan"), a, plan, 200);
        assertThat(preview(id).path("blockers").toString()).contains("ANCESTRY_CYCLE");
    }

    @Test
    void privacyRemovalStopsFurtherDisclosureAndImport() throws Exception {
        long id = ready(false);
        child.setErasurePending(true);
        members.saveAndFlush(child);
        JsonNode r = read(id, a);
        assertThat(r.path("manifest").toString()).doesNotContain(child.getFullName());
        assertThat(preview(id).path("blockers").toString()).contains("SOURCE_MEMBER_UNAVAILABLE");
    }

    @Test
    void explicitAliasDisclosureCopiesNamesAndKeepsAliasIdMappings() throws Exception {
        var alias =
                aliasNames.saveAndFlush(
                        MemberName.builder()
                                .member(child)
                                .value("Alias of child")
                                .normalizedValue("alias of child")
                                .nameType("ALIAS")
                                .visibility(GenealogyVisibility.RESTRICTED)
                                .build());
        long id = ready(false);
        List<String> shared = new ArrayList<>(fields);
        shared.add("names");
        send(
                put(base() + "/" + id + "/disclosure"),
                b,
                Map.of(
                        "expectedVersion",
                        version(id),
                        "side",
                        "SOURCE",
                        "fields",
                        shared,
                        "evidenceIds",
                        List.of(proof.getId())),
                200);
        send(
                put(base() + "/" + id + "/disclosure"),
                a,
                Map.of(
                        "expectedVersion",
                        version(id),
                        "side",
                        "TARGET",
                        "targetTreeId",
                        treeA.getId(),
                        "fields",
                        shared,
                        "memberIds",
                        List.of(target.getId())),
                200);
        var plan = planBody(id, false);
        var choice =
                (Map<String, Object>)
                        ((List<Map<String, Object>>) plan.get("members")).get(0).get("fields");
        choice.put("names", Map.of("take", "TARGET"));
        send(put(base() + "/" + id + "/plan"), a, plan, 200);
        execute(id, approved(id), 200);
        assertThat(aliasNames.findByMemberId(targetId(id, "MEMBER", child.getId())))
                .anyMatch(n -> n.getValue().equals("Alias of child"));
        assertThat(targetId(id, "NAME", alias.getId())).isPositive();
    }

    @Test
    void pendingProposalsAreReportedWithoutCopyingTheirPayload() throws Exception {
        long id = ready(false);
        proposals.saveAndFlush(
                ChangeProposal.builder()
                        .familyTree(treeB)
                        .subjectMember(child)
                        .proposer(b)
                        .title("Pending private edit")
                        .payloadJson("{\"private\":\"proposal-secret\"}")
                        .action(ProposalAction.PATCH_MEMBER)
                        .status(ChangeProposalStatus.PENDING)
                        .build());
        JsonNode p = preview(id);
        assertThat(p.path("blockers").toString()).contains("OPEN_CHANGE_PROPOSALS");
        assertThat(p.toString()).doesNotContain("proposal-secret");
    }

    private Map<String, Object> newRootPlan(long id, String kind) throws Exception {
        var plan = planBody(id, false);
        ((List<Map<String, Object>>) plan.get("members"))
                .set(0, Map.of("sourceId", source.getId()));
        plan.put(
                "distinctPairs",
                List.of(
                        Map.of(
                                "sourceId",
                                source.getId(),
                                "targetId",
                                target.getId(),
                                "reason",
                                "Different people with the same name")));
        plan.put(
                "connection",
                Map.of(
                        "type",
                        kind,
                        "sourceId",
                        source.getId(),
                        "targetId",
                        target.getId(),
                        "kind",
                        "BIOLOGICAL",
                        "role",
                        "FATHER",
                        "evidenceIds",
                        List.of(proof.getId()),
                        "note",
                        "Intermediate generations remain unconfirmed"));
        plan.put("branch", Map.of("rootSourceMemberId", source.getId(), "name", "Imported B"));
        return plan;
    }

    private String base() {
        return "/api/v1/genealogy-imports";
    }

    private FamilyBranch branch(FamilyTree tree, FamilyMember root, FamilyBranch parent) {
        var row = new FamilyBranch();
        row.setTree(tree);
        row.setRootMember(root);
        row.setParentBranch(parent);
        row.setName("Branch " + UUID.randomUUID());
        return branches.saveAndFlush(row);
    }

    private long open(boolean whole) throws Exception {
        var body =
                new HashMap<String, Object>(
                        Map.of(
                                "sourceTreeId",
                                treeB.getId(),
                                "targetClanId",
                                clanA.getId(),
                                "fields",
                                fields,
                                "evidenceIds",
                                List.of(proof.getId())));
        if (!whole) {
            body.put("sourceBranchId", sourceBranch.getId());
        }
        return send(post(base()), b, body, 201).path("id").asLong();
    }

    private long ready(boolean whole) throws Exception {
        long id = open(whole);
        send(post(base() + "/" + id + "/accept"), a, Map.of("expectedVersion", version(id)), 200);
        disclose(id);
        send(put(base() + "/" + id + "/plan"), a, planBody(id, whole), 200);
        return id;
    }

    private void disclose(long id) throws Exception {
        send(
                put(base() + "/" + id + "/disclosure"),
                a,
                Map.of(
                        "expectedVersion",
                        version(id),
                        "side",
                        "TARGET",
                        "targetTreeId",
                        treeA.getId(),
                        "fields",
                        fields,
                        "memberIds",
                        List.of(target.getId()),
                        "evidenceIds",
                        List.of()),
                200);
    }

    private Map<String, Object> planBody(long id, boolean whole) throws Exception {
        Map<String, Object> choose = new HashMap<>();
        fields.forEach(f -> choose.put(f, Map.of("take", "TARGET")));
        List<Map<String, Object>> list = new ArrayList<>();
        list.add(Map.of("sourceId", source.getId(), "targetId", target.getId(), "fields", choose));
        list.add(Map.of("sourceId", child.getId()));
        if (whole) {
            list.add(Map.of("sourceId", remaining.getId()));
        }
        Map<String, String> deps = new HashMap<>();
        for (String key :
                List.of(
                        "memberships",
                        "accountLinks",
                        "media",
                        "events",
                        "website",
                        "finance",
                        "subscriptions",
                        "boundaryRelationships")) {
            deps.put(key, "KEEP_SOURCE");
        }
        return new HashMap<>(
                Map.of(
                        "expectedVersion",
                        version(id),
                        "members",
                        list,
                        "connection",
                        Map.of(
                                "type",
                                "SAME_PERSON",
                                "sourceId",
                                source.getId(),
                                "targetId",
                                target.getId(),
                                "evidenceIds",
                                List.of(proof.getId())),
                        "branch",
                        Map.of(
                                "rootSourceMemberId",
                                source.getId(),
                                "existingBranchId",
                                targetBranch.getId()),
                        "visibility",
                        "MEMBERS_ONLY",
                        "dependencies",
                        deps));
    }

    private JsonNode read(long id, User actor) throws Exception {
        return send(get(base() + "/" + id), actor, null, 200);
    }

    private long version(long id) throws Exception {
        return read(id, a).path("version").asLong();
    }

    private JsonNode preview(long id) throws Exception {
        return send(
                post(base() + "/" + id + "/preview"),
                a,
                Map.of("expectedVersion", version(id)),
                200);
    }

    private void confirm(long id, User actor, String side, String hash) throws Exception {
        send(
                post(base() + "/" + id + "/confirm"),
                actor,
                Map.of("expectedVersion", version(id), "side", side, "previewHash", hash),
                200);
    }

    private String approved(long id) throws Exception {
        JsonNode p = preview(id);
        assertThat(p.path("executable").asBoolean()).withFailMessage(p.toString()).isTrue();
        String hash = p.path("hash").asText();
        confirm(id, b, "SOURCE", hash);
        confirm(id, a, "TARGET", hash);
        return hash;
    }

    private JsonNode execute(long id, String hash, int status) throws Exception {
        return send(
                post(base() + "/" + id + "/execute"),
                a,
                Map.of("expectedVersion", version(id), "previewHash", hash),
                status);
    }

    private long targetId(long id, String kind, Long sourceId) {
        return mappings.findByImportIdOrderById(id).stream()
                .filter(m -> m.getKind().equals(kind) && m.getSourceId().equals(sourceId))
                .findFirst()
                .orElseThrow()
                .getTargetId();
    }

    private JsonNode send(
            MockHttpServletRequestBuilder request, User actor, Object body, int expected)
            throws Exception {
        request.header("Authorization", bearer(actor));
        if (body != null) {
            request.contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(body));
        }
        var response = mvc.perform(request).andReturn().getResponse();
        assertThat(response.getStatus())
                .withFailMessage(
                        "Expected %s got %s: %s",
                        expected, response.getStatus(), response.getContentAsString())
                .isEqualTo(expected);
        return response.getContentAsString().isBlank()
                ? json.nullNode()
                : json.readTree(response.getContentAsString()).path("data");
    }
}

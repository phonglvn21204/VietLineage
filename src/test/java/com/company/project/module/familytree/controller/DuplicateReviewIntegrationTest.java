package com.company.project.module.familytree.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.company.project.module.familytree.DuplicateReviewFixture;
import com.company.project.module.familytree.entity.DuplicateSuggestion;
import com.company.project.module.familytree.enums.GenealogyVisibility;
import com.company.project.module.familytree.enums.DuplicateStatus;
import com.company.project.module.user.enums.UserStatus;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.MediaType;
import org.hibernate.SessionFactory;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

class DuplicateReviewIntegrationTest extends DuplicateReviewFixture {
    @Test
    void previewIsMetadataOnlyAndDoesNotPersistOrChangeGenealogyVersions() throws Exception {
        long treeVersion = trees.findById(tree.getId()).orElseThrow().getVersion();
        var p = preview();
        assertThat(p.at("/match/rankingScore").asInt()).isPositive();
        assertThat(p.path("snapshotKey").asText()).matches("[0-9a-f]{64}");
        assertThat(p.path("snapshotKey")).isEqualTo(preview(candidate.getId(), member.getId()).path("snapshotKey"));
        assertThat(p.toString()).doesNotContain(member.getFullName(), "email", "phone", "note", "password", "biography");
        assertThat(reviewCount()).isZero();
        assertThat(auditCount()).isZero();
        assertThat(trees.findById(tree.getId()).orElseThrow().getVersion()).isEqualTo(treeVersion);
        var result = mvc.perform(get(reviewBase).header("Authorization", bearer(owner)))
                .andExpect(status().isOk()).andReturn().getResponse();
        assertThat(result.getHeader("Cache-Control")).contains("no-store");
    }

    @Test
    void dismissSurvivesFreshReadsAndIsSymmetricWithoutChangingTreeOrMemberVersion() throws Exception {
        var before = preview();
        var decision = decide("DISMISS", 201);
        assertThat(decision.path("status").asText()).isEqualTo("REJECTED");
        assertThat(decision.path("currentness").asText()).isEqualTo("CURRENT");
        assertThat(decision.path("sourceMemberId").asLong()).isEqualTo(Math.min(member.getId(), candidate.getId()));
        assertThat(candidates(member.getId(), 20).path("totalCandidates").asInt()).isZero();
        assertThat(candidates(candidate.getId(), 20).path("totalCandidates").asInt()).isZero();
        var after = preview();
        assertThat(after.path("treeVersion")).isEqualTo(before.path("treeVersion"));
        assertThat(after.path("aVersion")).isEqualTo(before.path("aVersion"));
        assertThat(after.path("bVersion")).isEqualTo(before.path("bVersion"));
        assertThat(after.path("snapshotKey")).isEqualTo(before.path("snapshotKey"));
        assertThat(after.at("/review/id")).isEqualTo(decision.path("id"));
        assertThat(reviewCount()).isEqualTo(1);
        assertThat(auditCount()).isEqualTo(1);
    }

    @Test
    void suppressionPrecedesTotalRankingAndLimitAndConfirmedStillAppears() throws Exception {
        var third = newMember(tree, member.getFullName());
        third.setDateOfBirth(member.getDateOfBirth());
        members.saveAndFlush(third);
        decide("DISMISS", 201);
        var data = candidates(member.getId(), 1);
        assertThat(data.path("totalCandidates").asInt()).isEqualTo(1);
        assertThat(data.path("hasMore").asBoolean()).isFalse();
        assertThat(data.at("/candidates/0/memberId").asLong()).isEqualTo(third.getId());
        decide("CONFIRM", 200);
        assertThat(candidates(member.getId(), 1).path("totalCandidates").asInt()).isEqualTo(2);
        assertThat(members.findById(member.getId()).orElseThrow().getMergedInto()).isNull();
    }

    @Test
    void reopenAndCompareAndSwapDoNotDuplicateAuditsOrCreateExtraRows() throws Exception {
        var initial = command(preview(), "DISMISS");
        send(owner, "POST", reviewBase, initial, 201);
        error(owner, "POST", reviewBase, initial, 409, "VERSION_CONFLICT");
        var reversed = command(preview(candidate.getId(), member.getId()), "DISMISS");
        error(owner, "POST", reviewBase, reversed, 409, "STATE_UNCHANGED");
        var reopened = decide("REOPEN", 200);
        assertThat(reopened.path("version").asLong()).isEqualTo(1);
        assertThat(reopened.path("status").asText()).isEqualTo("PENDING");
        assertThat(candidates(member.getId(), 20).path("totalCandidates").asInt()).isEqualTo(1);
        assertThat(reviewCount()).isEqualTo(1);
        assertThat(auditCount()).isEqualTo(2);
    }

    @Test
    void noCandidateCannotBeConfirmedAndReopenDoesNotInventAMatch() throws Exception {
        error(owner, "POST", reviewBase, command(preview(), "REOPEN"), 409, "VERSION_CONFLICT");
        decide("DISMISS", 201);
        send(owner, "PATCH", "/api/v1/family-members/" + member.getId(), patchBody("fullName", "Distinct synthetic"), 200);
        var p = preview();
        assertThat(p.path("match").isNull()).isTrue();
        error(owner, "POST", reviewBase, command(p, "CONFIRM"), 409, "DUPLICATE_NOT_A_CANDIDATE");
        decide("REOPEN", 200);
        assertThat(candidates(member.getId(), 20).path("totalCandidates").asInt()).isZero();
    }

    @ParameterizedTest
    @ValueSource(strings = {"fullName", "names", "dateOfBirth", "gender"})
    void realProfileAndAliasWritersInvalidateOldBinding(String field) throws Exception {
        var old = command(preview(), "DISMISS");
        decide("DISMISS", 201);
        Object value = switch (field) {
            case "fullName" -> "Another synthetic name";
            case "names" -> List.of(Map.of("value", "Synthetic alias", "nameType", "ALIAS"));
            case "dateOfBirth" -> "1981-05-12";
            default -> "FEMALE";
        };
        var before = preview();
        send(owner, "PATCH", "/api/v1/family-members/" + member.getId(), patchBody(field, value), 200);
        var p = preview();
        assertThat(p.path("snapshotKey")).isNotEqualTo(before.path("snapshotKey"));
        assertThat(p.at("/review/currentness").asText()).isEqualTo("STALE_CONTEXT");
        error(owner, "POST", reviewBase, old, 409, "VERSION_CONFLICT");
        assertThat(auditCount()).isEqualTo(1);
    }

    @Test
    void realRelationshipWriterChangesContextWithoutChangingThePairMemberVersions() throws Exception {
        decide("DISMISS", 201);
        var before = preview();
        send(owner, "POST", treeBase() + "/relationships", Map.of("fromMemberId", member.getId(),
                "toMemberId", candidate.getId(), "relationshipType", "PARTNER", "partnershipState", "ACTIVE",
                "episode", "synthetic", "sourceNote", "Synthetic source", "status", "ACCEPTED"), 201);
        var after = preview();
        assertThat(after.path("aVersion")).isEqualTo(before.path("aVersion"));
        assertThat(after.path("bVersion")).isEqualTo(before.path("bVersion"));
        assertThat(after.path("snapshotKey")).isNotEqualTo(before.path("snapshotKey"));
        assertThat(after.at("/review/currentness").asText()).isEqualTo("STALE_CONTEXT");
        assertThat(candidates(member.getId(), 20).path("totalCandidates").asInt()).isEqualTo(1);
        error(owner, "POST", reviewBase, command(before, "CONFIRM"), 409, "VERSION_CONFLICT");
    }

    @ParameterizedTest
    @ValueSource(strings = {"relation-status", "third-archive", "third-privacy"})
    void thirdPartyAndEdgeWritersInvalidateEvenWhenClientRefreshesOnlyTreeVersion(String mutation) throws Exception {
        var third = newMember(tree, "Synthetic partner");
        long edgeId = 0;
        for (var subject : List.of(member, candidate)) {
            edgeId = send(owner, "POST", treeBase() + "/relationships", Map.of("fromMemberId", subject.getId(),
                    "toMemberId", third.getId(), "relationshipType", "PARTNER", "partnershipState", "ACTIVE",
                    "episode", "synthetic", "sourceNote", "Synthetic evidence", "status", "ACCEPTED"), 201).at("/data/id").asLong();
        }
        decide("DISMISS", 201);
        var before = preview();
        switch (mutation) {
            case "relation-status" -> send(owner, "PATCH", treeBase() + "/relationships/" + edgeId,
                    Map.of("expectedVersion", 0, "status", "DISPUTED"), 200);
            case "third-archive" -> send(owner, "POST", treeBase() + "/members/" + third.getId() + "/archive",
                    Map.of("expectedVersion", third.getVersion()), 200);
            default -> {
                var p = send(owner, "POST", treeBase() + "/privacy-requests",
                        Map.of("memberId", third.getId(), "reason", "Synthetic removal"), 201).path("data");
                send(owner, "POST", treeBase() + "/privacy-requests/" + p.path("id").asLong() + "/process",
                        privacyBody(p, true), 200);
            }
        }
        var after = preview();
        assertThat(after.path("aVersion")).isEqualTo(before.path("aVersion"));
        assertThat(after.path("bVersion")).isEqualTo(before.path("bVersion"));
        assertThat(after.path("snapshotKey")).isNotEqualTo(before.path("snapshotKey"));
        assertThat(after.at("/review/currentness").asText()).isEqualTo("STALE_CONTEXT");
        var stale = command(before, "CONFIRM");
        stale.put("expectedTreeVersion", after.path("treeVersion").asLong());
        error(owner, "POST", reviewBase, stale, 409, "DUPLICATE_CONTEXT_CHANGED");
    }

    @Test
    void archiveRestoreMakesDecisionsStaleButHeldEndpointsRemainHiddenFromContentAndCount() throws Exception {
        decide("DISMISS", 201);
        send(owner, "POST", treeBase() + "/members/" + member.getId() + "/archive",
                Map.of("expectedVersion", member.getVersion()), 200);
        assertThat(send(owner, "GET", reviewBase, null, 200).at("/data/totalElements").asInt()).isZero();
        send(owner, "GET", reviewBase + "/preview?memberAId=" + member.getId() + "&memberBId=" + candidate.getId(), null, 404);
        long version = members.findById(member.getId()).orElseThrow().getVersion();
        send(owner, "POST", treeBase() + "/members/" + member.getId() + "/restore", Map.of("expectedVersion", version), 200);
        assertThat(preview().at("/review/currentness").asText()).isEqualTo("STALE_CONTEXT");
        assertThat(candidates(member.getId(), 20).path("totalCandidates").asInt()).isEqualTo(1);
    }

    @ParameterizedTest
    @ValueSource(strings = {"erasure_pending", "direct_identifiers_removed", "unknown_name"})
    void everyEligibilityFlagAppliesBeforeListContentAndCount(String flag) throws Exception {
        decide("DISMISS", 201);
        jdbc.update("update family_members set " + flag + "=true where id=?", member.getId());
        var list = send(owner, "GET", reviewBase, null, 200).path("data");
        assertThat(list.path("totalElements").asInt()).isZero();
        assertThat(list.path("content").size()).isZero();
        send(owner, "GET", reviewBase + "/preview?memberAId=" + member.getId() + "&memberBId=" + candidate.getId(), null, 404);
    }

    @Test
    void realMergeKeepsHistoricalReviewIdsAndNeverSetsMergedFromConfirmation() throws Exception {
        var review = decide("CONFIRM", 201);
        var merged = send(owner, "POST", treeBase() + "/merge", mergeBody(candidate), 200);
        assertThat(merged.path("data").path("targetMemberId").asLong()).isEqualTo(candidate.getId());
        var stored = reviews.findById(review.path("id").asLong()).orElseThrow();
        assertThat(stored.getStatus()).isEqualTo(DuplicateStatus.CONFIRMED);
        assertThat(stored.getSourceMember().getId()).isEqualTo(member.getId());
        assertThat(send(owner, "GET", reviewBase, null, 200).at("/data/totalElements").asInt()).isZero();
    }

    @Test
    void failedMergeCannotBypassGraphValidationBecauseReviewIsConfirmed() throws Exception {
        send(owner, "PATCH", "/api/v1/family-members/" + candidate.getId(),
                Map.of("expectedVersion", candidate.getVersion(), "dateOfBirth", "2000-05-12", "dateOfDeath", "2020-05-12"), 200);
        send(owner, "PATCH", "/api/v1/family-members/" + member.getId(), patchBody("dateOfDeath", "2020-05-12"), 200);
        decide("CONFIRM", 201);
        var otherParent = newMember(tree, "Synthetic other parent");
        send(owner, "POST", treeBase() + "/relationships", Map.of("fromMemberId", member.getId(),
                "toMemberId", otherParent.getId(), "relationshipType", "SPOUSE", "partnershipState", "ACTIVE",
                "sourceNote", "Synthetic marriage", "status", "ACCEPTED"), 201);
        send(owner, "POST", treeBase() + "/relationships", Map.of("fromMemberId", member.getId(),
                "toMemberId", candidate.getId(), "relationshipType", "PARENT_CHILD", "parentageKind", "BIOLOGICAL",
                "parentRole", "FATHER", "otherParentId", otherParent.getId(),
                "sourceNote", "Synthetic parent", "status", "ACCEPTED"), 201);
        var p = send(owner, "GET", treeBase() + "/merge-preview?sourceMemberId=" + member.getId()
                + "&targetMemberId=" + candidate.getId(), null, 200).path("data");
        assertThat(p.path("conflicts").isEmpty()).isFalse();
        send(owner, "POST", treeBase() + "/merge", mergeBody(candidate), 409);
        assertThat(reviews.findAll().stream().filter(r -> r.getFamilyTree() != null
                && r.getFamilyTree().getId().equals(tree.getId())).findFirst().orElseThrow().getStatus())
                .isEqualTo(DuplicateStatus.CONFIRMED);
    }

    @Test
    void realPrivacyFlowHidesReviewsAndOldRequestCannotRestoreThem() throws Exception {
        var stale = command(preview(), "CONFIRM");
        decide("DISMISS", 201);
        var request = send(owner, "POST", treeBase() + "/privacy-requests",
                Map.of("memberId", member.getId(), "reason", "Synthetic removal"), 201).path("data");
        send(owner, "POST", treeBase() + "/privacy-requests/" + request.path("id").asLong() + "/process",
                Map.of("expectedVersion", request.path("version").asLong(),
                        "expectedMemberVersion", request.path("memberVersion").asLong(),
                        "externalCopiesHandled", true, "confirmation", "REMOVE_DIRECT_IDENTIFIERS"), 200);
        assertThat(send(owner, "GET", reviewBase, null, 200).at("/data/totalElements").asInt()).isZero();
        send(owner, "POST", reviewBase, stale, 404);
        assertThat(members.findById(member.getId()).orElseThrow().isDirectIdentifiersRemoved()).isTrue();
        assertThat(reviewCount()).isEqualTo(1);
    }

    @Test
    void proposalApplyAlsoInvalidatesReviewContext() throws Exception {
        decide("DISMISS", 201);
        var proposal = send(reader, "POST", treeBase() + "/proposals",
                Map.of("action", "PATCH_MEMBER", "targetId", member.getId(), "title", "Synthetic correction",
                        "payload", Map.of("expectedVersion", member.getVersion(), "gender", "FEMALE")), 201).path("data");
        send(owner, "POST", treeBase() + "/proposals/" + proposal.path("id").asLong() + "/review",
                Map.of("decision", "APPROVED", "expectedVersion", proposal.path("version").asLong(),
                        "comment", "Synthetic reviewed correction"), 200);
        assertThat(preview().at("/review/currentness").asText()).isEqualTo("STALE_CONTEXT");
    }

    @Test
    void legacyRowsNeverSuppressAndTheirNotesNeverAppearInMetadata() throws Exception {
        reviews.saveAndFlush(DuplicateSuggestion.builder().sourceMember(member).duplicateMember(candidate)
                .status(DuplicateStatus.REJECTED).confidenceScore(0.99).note("LEGACY-PRIVATE-SYNTHETIC").build());
        reviews.saveAndFlush(DuplicateSuggestion.builder().sourceMember(candidate).duplicateMember(member)
                .status(DuplicateStatus.CONFIRMED).build());
        assertThat(candidates(member.getId(), 20).path("totalCandidates").asInt()).isEqualTo(1);
        assertThat(send(owner, "GET", reviewBase, null, 200).at("/data/totalElements").asInt()).isZero();
        assertThat(preview().toString()).doesNotContain("LEGACY-PRIVATE-SYNTHETIC", "confidenceScore");
        decide("DISMISS", 201);
        assertThat(reviewCount()).isEqualTo(1);
    }

    @Test
    void ownerChangeDoesNotInheritSuppressionAndFormerOwnerLosesAccess() throws Exception {
        decide("DISMISS", 201);
        jdbc.update("update clans set owner_id=? where id=?", reader.getId(), clan.getId());
        send(owner, "GET", reviewBase, null, 404);
        var p = send(reader, "GET", reviewBase + "/preview?memberAId=" + member.getId()
                + "&memberBId=" + candidate.getId(), null, 200).path("data");
        assertThat(p.at("/review/currentness").asText()).isEqualTo("STALE_REVIEWER");
        assertThat(send(reader, "GET", treeBase() + "/members/" + member.getId()
                + "/duplicate-candidates", null, 200).at("/data/totalCandidates").asInt()).isEqualTo(1);
        send(reader, "POST", reviewBase, command(p, "DISMISS"), 200);
        assertThat(auditCount()).isEqualTo(2);
    }

    @Test
    void auditFailureRollsBackDecisionAndDeleteCannotCascadeHistory() throws Exception {
        doThrow(new IllegalStateException("Synthetic audit failure")).when(audit).review(any(), any(), any(), any());
        send(owner, "POST", reviewBase, command(preview(), "DISMISS"), 500);
        assertThat(reviewCount()).isZero();
        assertThat(auditCount()).isZero();
    }

    @Test
    void memberWithPersistedReviewCannotBeDeleted() throws Exception {
        decide("DISMISS", 201);
        error(owner, "DELETE", "/api/v1/family-members/" + candidate.getId(), null, 409, "MEMBER_IN_USE");
        assertThat(members.existsById(candidate.getId())).isTrue();
        assertThat(reviewCount()).isEqualTo(1);
    }

    @Test
    void ownerOnlyActiveAndSameTreeRulesApplyToEveryRoute() throws Exception {
        var command = command(preview(), "DISMISS");
        send(reader, "POST", reviewBase, command, 403);
        send(reader, "GET", reviewBase, null, 403);
        send(reader, "GET", reviewBase + "/preview?memberAId=" + member.getId() + "&memberBId=" + candidate.getId(), null, 403);
        send(newUser(), "GET", reviewBase, null, 404);
        mvc.perform(get(reviewBase)).andExpect(status().isUnauthorized());
        mvc.perform(get(reviewBase).header("Authorization", "Bearer synthetic-invalid")).andExpect(status().isUnauthorized());
        var foreign = newMember(newTree(newClan(newUser())), "Foreign synthetic");
        send(owner, "GET", reviewBase + "/preview?memberAId=" + member.getId() + "&memberBId=" + foreign.getId(), null, 404);
        member.setVisibility(GenealogyVisibility.RESTRICTED);
        members.saveAndFlush(member);
        preview();
        owner.setStatus(UserStatus.INACTIVE);
        users.saveAndFlush(owner);
        send(owner, "GET", reviewBase, null, 401);
        send(owner, "POST", reviewBase, command, 401);
    }

    @ParameterizedTest
    @ValueSource(strings = {"unknown", "missing", "null", "string-number", "decimal", "enum-number",
            "enum-unknown", "same-id", "negative", "bad-key", "bad-method", "duplicate-key", "trailing", "oversized"})
    void strictCommandRejectsAmbiguousOrInjectedJson(String fault) throws Exception {
        var body = json.valueToTree(command(preview(), "DISMISS")).deepCopy();
        var object = (ObjectNode) body;
        String raw;
        switch (fault) {
            case "unknown" -> object.put("reviewerId", owner.getId());
            case "missing" -> object.remove("expectedTreeVersion");
            case "null" -> object.putNull("expectedAVersion");
            case "string-number" -> object.put("memberAId", member.getId().toString());
            case "decimal" -> object.put("expectedBVersion", 1.0);
            case "enum-number" -> object.put("action", 0);
            case "enum-unknown" -> object.put("action", "MERGED");
            case "same-id" -> object.put("memberBId", member.getId());
            case "negative" -> object.put("expectedReviewVersion", -2);
            case "bad-key" -> object.put("snapshotKey", "g".repeat(64));
            case "bad-method" -> object.put("detectionMethod", "CLIENT_GUESS");
            case "oversized" -> object.put("snapshotKey", "x".repeat(5000));
            default -> { }
        }
        raw = json.writeValueAsString(object);
        if ("duplicate-key".equals(fault)) {
            raw = raw.substring(0, raw.length() - 1) + ",\"action\":\"CONFIRM\"}";
        } else if ("trailing".equals(fault)) {
            raw += "{}";
        }
        mvc.perform(post(reviewBase).header("Authorization", bearer(owner)).contentType(MediaType.APPLICATION_JSON)
                .content(raw)).andExpect(status().isBadRequest());
        assertThat(reviewCount()).isZero();
    }

    @Test
    void paginationStatusAndUnknownParametersAreValidatedWithoutChangingCount() throws Exception {
        decide("DISMISS", 201);
        var list = send(owner, "GET", reviewBase + "?status=REJECTED&page=0&size=1", null, 200).path("data");
        assertThat(list.path("totalElements").asInt()).isEqualTo(1);
        assertThat(list.path("content").size()).isEqualTo(1);
        assertThat(send(owner, "GET", reviewBase + "?page=1&size=1", null, 200).at("/data/content").size()).isZero();
        for (String query : List.of("status=MERGED", "status=UNKNOWN", "page=-1", "page=2147483647&size=50",
                "size=0", "size=51", "sort=id,desc", "page=0&page=1")) {
            send(owner, "GET", reviewBase + "?" + query, null, 400);
        }
        send(owner, "GET", reviewBase + "/preview?memberAId=1&memberBId=1", null, 400);
        send(owner, "POST", reviewBase + "?actor=1", command(preview(), "CONFIRM"), 400);
        assertThat(reviewCount()).isEqualTo(1);
    }

    @Test
    void listPagesAreStableAndStaleRowsStillContributeToTheStoredStatusCount() throws Exception {
        for (int i = 0; i < 3; i++) {
            var other = newMember(tree, member.getFullName());
            other.setDateOfBirth(member.getDateOfBirth());
            members.saveAndFlush(other);
            send(owner, "POST", reviewBase, command(preview(member.getId(), other.getId()), "DISMISS"), 201);
        }
        var ids = new ArrayList<Long>();
        for (int page = 0; page < 3; page++) {
            var data = send(owner, "GET", reviewBase + "?status=REJECTED&size=1&page=" + page, null, 200).path("data");
            assertThat(data.path("totalElements").asInt()).isEqualTo(3);
            ids.add(data.at("/content/0/id").asLong());
        }
        assertThat(ids).isSorted().doesNotHaveDuplicates();
        assertThat(send(owner, "GET", reviewBase, null, 200).at("/data/content/0/currentness").asText())
                .isEqualTo("STALE_CONTEXT");
    }

    @Test
    void suppressionQueryCountDoesNotGrowPerCandidateOrReviewRow() throws Exception {
        var statistics = em.getEntityManagerFactory().unwrap(SessionFactory.class).getStatistics();
        boolean enabled = statistics.isStatisticsEnabled();
        statistics.setStatisticsEnabled(true);
        try {
            statistics.clear();
            candidates(member.getId(), 50);
            long small = statistics.getPrepareStatementCount();
            var targets = new ArrayList<Long>();
            for (int i = 0; i < 98; i++) {
                var other = newMember(tree, member.getFullName());
                other.setDateOfBirth(member.getDateOfBirth());
                members.saveAndFlush(other);
                targets.add(other.getId());
            }
            decide("DISMISS", 201);
            for (Long id : targets.subList(0, 9)) {
                send(owner, "POST", reviewBase, command(preview(member.getId(), id), "DISMISS"), 201);
            }
            statistics.clear();
            var data = candidates(member.getId(), 50);
            long large = statistics.getPrepareStatementCount();
            assertThat(data.path("totalCandidates").asInt()).isEqualTo(89);
            assertThat(data.path("candidates").size()).isEqualTo(50);
            assertThat(data.path("hasMore").asBoolean()).isTrue();
            assertThat(large).isLessThanOrEqualTo(small + 1);
            System.out.println("DUP_REVIEW_SQL_SMALL=" + small + "; LARGE=" + large
                    + "; SYNTHETIC_PROFILES=100; REVIEWS=10");
        } finally {
            statistics.setStatisticsEnabled(enabled);
        }
    }
}


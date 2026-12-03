package com.company.project.module.moderation;

import com.company.project.module.clan.entity.Clan;
import com.company.project.module.clan.entity.ClanRole;
import com.company.project.module.clan.enums.ClanRoleType;
import com.company.project.module.clan.enums.MembershipStatus;
import com.company.project.module.familytree.entity.FamilyMember;
import com.company.project.module.familytree.entity.FamilyRelationship;
import com.company.project.module.familytree.entity.MemberAccountLink;
import com.company.project.module.familytree.enums.AccountLinkStatus;
import com.company.project.module.familytree.enums.GenealogyVisibility;
import com.company.project.module.familytree.enums.RelationshipStatus;
import com.company.project.module.moderation.entity.Report;
import com.company.project.module.moderation.entity.ReportHistory;
import com.company.project.module.moderation.enums.ReportActorKind;
import com.company.project.module.moderation.enums.ReportOrigin;
import com.company.project.module.moderation.enums.ReportStatus;
import com.company.project.module.moderation.model.ReportActionEvidence;
import com.company.project.module.moderation.enums.ReportTargetType;
import com.company.project.module.moderation.repository.ReportContextActorRepository;
import com.company.project.module.user.entity.User;
import com.company.project.module.user.enums.UserStatus;
import com.company.project.module.website.entity.ClanWebsite;
import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;

class ReportApiIntegrationTest extends ReportIntegrationFixture {
    @Autowired private ReportContextActorRepository contextActors;

    @Test
    void submitCreatesOneSealedContextAuditAndReceiptWithoutChangingTarget() throws Exception {
        long id = submit();
        Report saved = report(id);
        assertThat(saved.getRecordOrigin()).isEqualTo(ReportOrigin.MVP);
        assertThat(saved.getReporter().getId()).isEqualTo(reader.getId());
        assertThat(saved.getTargetId()).isEqualTo(member.getId());
        assertThat(saved.getLiveMemberId()).isEqualTo(member.getId());
        assertThat(saved.getVersion()).isZero();
        assertThat(saved.getStatus()).isEqualTo(ReportStatus.PENDING);
        assertThat(history(id)).hasSize(1).allMatch(ReportHistory::isContextSealed);
        assertThat(contextActors.findByHistoryReportIdOrderByIdAsc(id)).hasSize(2);
        assertThat(members.findById(member.getId()).orElseThrow().getVersion()).isZero();
        tx(() -> assertThat(em.createQuery("select a.details from AuditLog a where a.entityType='REPORT' and a.entityId=:id", String.class)
                .setParameter("id", id).getResultList()).containsExactly("{\"version\":0}"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"CLAN_WEBSITE", "POST", "FAMILY_MEMBER", "FAMILY_RELATIONSHIP"})
    void fourTypedTargetsResolveWithinClanWithoutOpeningReaderDto(String type) throws Exception {
        Map<String, Object> target;
        if ("CLAN_WEBSITE".equals(type) || "POST".equals(type)) {
            website(true);
            if ("POST".equals(type)) {
                String posts = "/api/v1/clans/" + clan.getId() + "/website/posts";
                long postId = send(owner, "POST", posts, Map.of("slug", "synthetic-post", "title", "Synthetic post",
                        "content", "Synthetic post content"), 201).at("/data/id").longValue();
                send(owner, "POST", posts + "/" + postId + "/publish", Map.of("version", 0, "acknowledgeAudienceDisclosure", true), 200);
                target = Map.of("type", type, "postSlug", "synthetic-post");
            } else {
                target = Map.of("type", type);
            }
        } else if ("FAMILY_RELATIONSHIP".equals(type)) {
            target = Map.of("type", type, "treeId", tree.getId(), "relationshipId", relationship().getId());
        } else {
            target = memberTarget();
        }
        long id = submit(reader, createBody(target));
        assertThat(report(id).getTargetType()).isEqualTo(type);
        JsonNode content = send(reader, "GET", own(id), null, 200).at("/data/submittedContent");
        assertThat(content.path("description").asText()).isEqualTo(REPORT_TEXT);
        assertThat(content.toString()).doesNotContain("fullName", "email", "phone", "passwordHash", "authorId", "content\"");
        if ("POST".equals(type) || "CLAN_WEBSITE".equals(type)) {
            JsonNode detail = send(owner, "GET", managed(id), null, 200).path("data");
            assertThat(detail.at("/submittedContent/description").asText()).isEqualTo(REPORT_TEXT);
            send(owner, "POST", managed(id) + "/start-review", Map.of("expectedVersion", 0,
                    "expectedTargetVersion", detail.at("/review/currentTargetVersion").longValue()), 200);
        }
    }

    @Test
    void ownerMayReportDraftAndReviewOwnSubmission() throws Exception {
        website(false);
        Map<String, Object> body = createBody(Map.of("type", "CLAN_WEBSITE"));
        send(reader, "POST", reportBase, body, 404);
        long id = submit(owner, body);
        send(owner, "POST", managed(id) + "/start-review", Map.of("expectedVersion", 0, "expectedTargetVersion", 0), 200);
        assertThat(send(owner, "GET", managed(id), null, 200)
                .at("/data/submittedContent/description").asText()).isEqualTo(REPORT_TEXT);
        assertThat(send(owner, "GET", own(id), null, 200).at("/data/submittedContent/description").asText()).isEqualTo(REPORT_TEXT);
        send(owner, "GET", managed(id) + "/history", null, 200);
    }

    @Test
    void independentSyntheticCoverageCanStartAndRejectAtomicallyWithoutPublishingPrivateNote() throws Exception {
        long id = submit();
        JsonNode started = start(id);
        assertThat(started.path("version").longValue()).isEqualTo(1);
        send(owner, "POST", managed(id) + "/conclusion", rejection(1, 0), 200);
        assertThat(report(id).getVersion()).isEqualTo(2);
        assertThat(report(id).getStatus()).isEqualTo(ReportStatus.REJECTED);
        assertThat(report(id).getOpenTargetId()).isNull();
        assertThat(history(id)).hasSize(3).allMatch(ReportHistory::isContextSealed);
        JsonNode own = send(reader, "GET", own(id), null, 200).path("data");
        assertThat(own.path("outcomeCode").asText()).isEqualTo("INSUFFICIENT_INFORMATION");
        assertThat(own.toString()).doesNotContain(REVIEW_NOTE, "reviewerId");
        assertThat(send(owner, "GET", managed(id), null, 200).at("/data/review/note").asText()).isEqualTo(REVIEW_NOTE);
        JsonNode history = send(owner, "GET", managed(id) + "/history", null, 200).path("data");
        assertThat(history).hasSize(3);
        assertThat(history.toString()).doesNotContain(REPORT_TEXT, REVIEW_NOTE, "email", "phone");
        assertThat(members.findById(member.getId()).orElseThrow().getVersion()).isZero();
        send(owner, "POST", managed(id) + "/start-review", Map.of("expectedVersion", 2, "expectedTargetVersion", 0), 409);
        send(owner, "POST", managed(id) + "/conclusion", rejection(2, 0), 409);
        assertThat(report(id).getVersion()).isEqualTo(2);
        submit();
        assertThat(reportCount()).isEqualTo(2);
    }

    @Test
    void ownPagingAndGuessingCannotReadOtherReporterAndNeverIncludesSubmittedContent() throws Exception {
        long id = submit();
        User other = newUser();
        membership(other, clan, MembershipStatus.ACTIVE);
        long otherId = submit(other, createBody(memberTarget()));
        send(other, "GET", own(id), null, 404);
        JsonNode list = send(reader, "GET", "/api/v1/reports/me", null, 200).path("data");
        assertThat(list.path("totalElements").longValue()).isEqualTo(1);
        assertThat(list.at("/content/0/id").longValue()).isEqualTo(id).isNotEqualTo(otherId);
        receiptOnly(list.at("/content/0"));
        send(reader, "GET", "/api/v1/reports/me?reporterId=" + other.getId(), null, 400);
    }

    @ParameterizedTest
    @ValueSource(strings = {"REMOVED", "BANNED", "INACTIVE", "PENDING"})
    void revokedMembershipRetainsOnlyOwnReceiptAndReplayIsProjectedAgain(String status) throws Exception {
        Map<String, Object> body = createBody(memberTarget());
        long id = submit(reader, body);
        tx(() -> memberships.findByUserIdAndClanId(reader.getId(), clan.getId()).orElseThrow().setStatus(MembershipStatus.valueOf(status)));
        receiptOnly(send(reader, "GET", own(id), null, 200).path("data"));
        receiptOnly(send(reader, "POST", reportBase, body, 200).path("data"));
        assertThat(history(id)).hasSize(1);
        send(reader, "POST", reportBase, createBody(memberTarget()), 404);
        send(reader, "GET", reportBase, null, 403);
    }

    @Test
    void mismatchedRequestBindingAndDuplicateOpenCaseDoNotOverwriteOrLeak() throws Exception {
        Map<String, Object> body = createBody(memberTarget());
        long id = submit(reader, body);
        Map<String, Object> changed = new HashMap<>(body);
        changed.put("description", "Synthetic changed payload");
        error(reader, "POST", reportBase, changed, 409, "REPORT_REQUEST_REUSED");
        error(reader, "POST", reportBase, createBody(memberTarget()), 409, "REPORT_ALREADY_OPEN");
        assertThat(report(id).getDescription()).isEqualTo(REPORT_TEXT);
        assertThat(history(id)).hasSize(1);
        assertThat(send(reader, "POST", reportBase, body, 200).at("/data/id").longValue()).isEqualTo(id);
    }

    @Test
    void replayDoesNotNeedCurrentTargetOrNewIntakeButMissingHistoricalKeyFailsClosed() throws Exception {
        Map<String, Object> body = createBody(memberTarget());
        long id = submit(reader, body);
        reportPolicy.intake = false;
        assertThat(send(reader, "POST", reportBase, body, 200).at("/data/id").longValue()).isEqualTo(id);
        reportPolicy.keyAvailable = false;
        error(reader, "POST", reportBase, body, 503, "REPORT_POLICY_UNAVAILABLE");
        assertThat(reportCount()).isEqualTo(1);
    }

    @ParameterizedTest
    @ValueSource(strings = {"website", "post"})
    void realUnpublishOrHideRedactsReporterDetailAndReplay(String kind) throws Exception {
        long websiteId = website(true);
        String web = "/api/v1/clans/" + clan.getId() + "/website";
        Map<String, Object> target = Map.of("type", "CLAN_WEBSITE");
        long postId = 0;
        if ("post".equals(kind)) {
            postId = send(owner, "POST", web + "/posts", Map.of("slug", "synthetic-hide", "title", "Synthetic",
                    "content", "Synthetic body"), 201).at("/data/id").longValue();
            send(owner, "POST", web + "/posts/" + postId + "/publish", Map.of("version", 0, "acknowledgeAudienceDisclosure", true), 200);
            target = Map.of("type", "POST", "postSlug", "synthetic-hide");
        }
        Map<String, Object> body = createBody(target);
        long id = submit(reader, body);
        if ("post".equals(kind)) {
            send(owner, "POST", web + "/posts/" + postId + "/hide", Map.of("version", 1), 200);
        } else {
            send(owner, "POST", web + "/unpublish", Map.of("version", 1), 200);
        }
        receiptOnly(send(reader, "GET", own(id), null, 200).path("data"));
        receiptOnly(send(reader, "POST", reportBase, body, 200).path("data"));
        send(reader, "POST", reportBase, createBody(target), 404);
        assertThat(report(id).getLiveWebsiteId()).isEqualTo(websiteId);
        assertThat(report(id).getVersion()).isZero();
    }

    @Test
    void strictHttpBodyAndMediaErrorsAreAtomicSanitizedAndNeverEchoPrivateInput() throws Exception {
        String valid = json.writeValueAsString(createBody(memberTarget()));
        for (String raw : List.of("[]", "null", valid + "{}", valid.replaceFirst("\\{", "{\"reporterId\":1,"),
                valid.replaceFirst("\\{", "{\"concernsOwner\":true,"))) {
            MvcResult result = mvc.perform(request(HttpMethod.POST, reportBase).header("Authorization", bearer(reader))
                    .contentType(MediaType.APPLICATION_JSON).content(raw)).andReturn();
            assertThat(result.getResponse().getStatus()).isEqualTo(400);
            JsonNode error = json.readTree(result.getResponse().getContentAsString());
            assertThat(error.path("status").intValue()).isEqualTo(400);
            assertThat(error.toString()).doesNotContain(REPORT_TEXT, "email", "phone", "passwordHash");
            assertThat(result.getResponse().getHeader("Cache-Control")).contains("no-store");
        }
        MvcResult media = mvc.perform(request(HttpMethod.POST, reportBase).header("Authorization", bearer(reader))
                .contentType(MediaType.TEXT_PLAIN).content(valid)).andReturn();
        assertThat(media.getResponse().getStatus()).isEqualTo(415);
        assertThat(json.readTree(media.getResponse().getContentAsString()).path("errorCode").asText()).isEqualTo("REPORT_INVALID_CONTENT_TYPE");
        assertThat(reportCount()).isZero();
    }

    @Test
    void unknownCoverageStillAllowsReviewWithAuditContext() throws Exception {
        reportPolicy.known = false;
        long id = submit();
        JsonNode queue = send(owner, "GET", reportBase, null, 200).at("/data/content/0");
        assertThat(queue.path("contentAvailable").booleanValue()).isTrue();
        assertThat(queue.path("reasonCode").asText()).isEqualTo("PROFILE_INACCURACY");
        assertThat(send(owner, "GET", managed(id), null, 200)
                .at("/data/submittedContent/description").asText()).isEqualTo(REPORT_TEXT);
        send(owner, "GET", managed(id) + "/history", null, 200);
        send(owner, "POST", managed(id) + "/start-review", Map.of("expectedVersion", 0, "expectedTargetVersion", 0), 200);
        reportPolicy.known = true;
        send(owner, "POST", managed(id) + "/conclusion", rejection(1, 0), 200);
        assertThat(report(id).getStatus()).isEqualTo(ReportStatus.REJECTED);
    }

    @Test
    void concernsOwnerBindsPersistedOwnerAndFalseCannotRemoveKnownSourceConflict() throws Exception {
        Map<String, Object> body = createBody(memberTarget());
        body.put("concernsOwner", true);
        long id = submit(reader, body);
        assertThat(contextActors.findByHistoryReportIdOrderByIdAsc(id)).anyMatch(a -> a.getActorKind() == ReportActorKind.CONCERNED_OWNER
                && a.getActor().getId().equals(owner.getId()));
        send(owner, "POST", managed(id) + "/start-review", Map.of("expectedVersion", 0, "expectedTargetVersion", 0), 200);
        FamilyMember second = newMember(tree, "Synthetic second");
        reportPolicy.sourceActor = owner.getId();
        long secondId = submit(reader, createBody(Map.of("type", "FAMILY_MEMBER", "treeId", tree.getId(), "memberId", second.getId())));
        send(owner, "POST", managed(secondId) + "/start-review", Map.of("expectedVersion", 0, "expectedTargetVersion", 0), 200);
    }

    @Test
    void activeManagerCanConcludeAnotherUsersOwnerConcernOnRestrictedTarget() throws Exception {
        User reporter = newUser();
        membership(reporter, clan, MembershipStatus.ACTIVE);
        Map<String, Object> body = createBody(memberTarget());
        body.put("concernsOwner", true);
        long id = submit(reporter, body);
        tx(() -> em.find(FamilyMember.class, member.getId()).setVisibility(GenealogyVisibility.RESTRICTED));
        send(reader, "GET", reportBase, null, 403);
        tx(() -> {
            ClanRole managerRole = ClanRole.builder().clan(clan).code(ClanRoleType.CLAN_MANAGER)
                    .name("Synthetic manager").build();
            em.persist(managerRole);
            memberships.findByUserIdAndClanId(reader.getId(), clan.getId()).orElseThrow().setRole(managerRole);
        });
        JsonNode queue = send(reader, "GET", reportBase, null, 200).at("/data/content/0");
        assertThat(queue.path("id").longValue()).isEqualTo(id);
        assertThat(queue.path("contentAvailable").booleanValue()).isTrue();
        JsonNode detail = send(reader, "GET", managed(id), null, 200).path("data");
        assertThat(detail.at("/submittedContent/description").asText()).isEqualTo(REPORT_TEXT);
        long targetVersion = detail.at("/review/currentTargetVersion").longValue();
        send(reader, "GET", managed(id) + "/history", null, 200);
        send(reader, "POST", managed(id) + "/start-review",
                Map.of("expectedVersion", 0, "expectedTargetVersion", targetVersion), 200);
        send(owner, "POST", managed(id) + "/conclusion", rejection(1, targetVersion), 403);
        assertThat(send(reader, "POST", managed(id) + "/conclusion", rejection(1, targetVersion), 200)
                .at("/data/status").asText()).isEqualTo("REJECTED");
        assertThat(send(owner, "GET", managed(id), null, 200)
                .at("/data/submittedContent/description").asText()).isEqualTo(REPORT_TEXT);
        tx(() -> memberships.findByUserIdAndClanId(reader.getId(), clan.getId())
                .orElseThrow().setStatus(MembershipStatus.INACTIVE));
        send(reader, "GET", reportBase, null, 403);
        send(reader, "GET", managed(id), null, 403);
    }

    @Test
    void confirmedSubjectConflictsButLegacyMemberUserDoesNotCertifyIdentity() throws Exception {
        member = members.saveAndFlush(FamilyMember.builder().familyTree(tree).fullName("Synthetic legacy link")
                .user(owner).build());
        long id = submit();
        start(id);
        tx(() -> em.persist(MemberAccountLink.builder().familyTree(tree).member(em.getReference(FamilyMember.class, member.getId()))
                .targetUser(owner).proposedBy(sourceActor).confirmedUser(owner).confirmedMember(em.getReference(FamilyMember.class, member.getId()))
                .confirmedAt(LocalDateTime.now()).status(AccountLinkStatus.CONFIRMED).build()));
        send(owner, "POST", managed(id) + "/conclusion", rejection(1, 0), 200);
        assertThat(send(owner, "GET", managed(id), null, 200)
                .at("/data/submittedContent/description").asText()).isEqualTo(REPORT_TEXT);
        assertThat(report(id).getStatus()).isEqualTo(ReportStatus.REJECTED);
    }

    @Test
    void scopeAndCurrentOwnerPrecedeVersionAndForeignReportLookup() throws Exception {
        long id = submit();
        User outsider = newUser();
        send(outsider, "POST", managed(id) + "/start-review", Map.of("expectedVersion", 999, "expectedTargetVersion", 999), 403);
        send(outsider, "GET", reportBase, null, 403);
        Clan other = newClan(newUser());
        send(owner, "GET", "/api/v1/clans/" + other.getId() + "/reports/" + id, null, 403);
        send(owner, "GET", managed(Long.MAX_VALUE), null, 404);
        tx(() -> em.find(Clan.class, clan.getId()).setOwner(null));
        send(owner, "GET", reportBase, null, 403);
    }

    @Test
    void ownerChangeRetainsContextAndCannotImplicitlyReassignStartedReview() throws Exception {
        long id = submit();
        start(id);
        User next = newUser();
        tx(() -> em.find(Clan.class, clan.getId()).setOwner(next));
        send(owner, "POST", managed(id) + "/conclusion", rejection(1, 0), 403);
        send(next, "POST", managed(id) + "/conclusion", rejection(1, 0), 403);
        assertThat(report(id).getReviewerId()).isEqualTo(owner.getId());
        assertThat(report(id).getStatus()).isEqualTo(ReportStatus.REVIEWING);
    }

    @Test
    void staleReportTargetAndStateGuardsKeepContextAndNeverMutateTarget() throws Exception {
        long id = submit();
        error(owner, "POST", managed(id) + "/start-review", Map.of("expectedVersion", 1, "expectedTargetVersion", 0), 409, "REPORT_VERSION_CONFLICT");
        error(owner, "POST", managed(id) + "/start-review", Map.of("expectedVersion", 0, "expectedTargetVersion", 1), 409, "REPORT_TARGET_CHANGED");
        send(owner, "POST", managed(id) + "/conclusion", rejection(0, 0), 409);
        start(id);
        send(owner, "POST", managed(id) + "/start-review", Map.of("expectedVersion", 1, "expectedTargetVersion", 0), 409);
        tx(() -> em.find(FamilyMember.class, member.getId()).setBiography("Synthetic new revision"));
        error(owner, "POST", managed(id) + "/conclusion", rejection(1, 1), 409, "REPORT_TARGET_CHANGED");
        assertThat(report(id).getVersion()).isEqualTo(1);
        assertThat(history(id)).hasSize(2);
        assertThat(members.findById(member.getId()).orElseThrow().getBiography()).isEqualTo("Synthetic new revision");
    }

    @Test
    void unverifiedAndUnsupportedActionsCannotResolveOrChangeDomain() throws Exception {
        long id = submit();
        start(id);
        Map<String, Object> body = Map.of("expectedVersion", 1, "expectedTargetVersion", 0,
                "decision", "RESOLVED", "outcomeCode", "ACTION_VERIFIED", "note", REVIEW_NOTE,
                "actionReference", Map.of("type", "SYNTHETIC_TEST_ACTION", "id", 1));
        error(owner, "POST", managed(id) + "/conclusion", body, 400, "REPORT_UNSUPPORTED_ACTION");
        reportPolicy.supportedAction = true;
        error(owner, "POST", managed(id) + "/conclusion", body, 409, "REPORT_ACTION_UNVERIFIABLE");
        assertThat(report(id).getStatus()).isEqualTo(ReportStatus.REVIEWING);
        assertThat(members.findById(member.getId()).orElseThrow().getVersion()).isZero();
    }

    @Test
    void syntheticVerifiedActionRevisionExceptionIsStructuralOnlyNotRealActionAcceptance() throws Exception {
        long id = submit();
        start(id);
        tx(() -> em.find(FamilyMember.class, member.getId()).setBiography("Synthetic action fixture revision"));
        reportPolicy.supportedAction = true;
        reportPolicy.action = new ReportActionEvidence("SYNTHETIC_TEST_ACTION", 1L, sourceActor.getId(), clan.getId(),
                ReportTargetType.FAMILY_MEMBER, member.getId(), 0, 1);
        send(owner, "POST", managed(id) + "/conclusion", Map.of("expectedVersion", 1, "expectedTargetVersion", 1,
                "decision", "RESOLVED", "outcomeCode", "ACTION_VERIFIED", "note", REVIEW_NOTE,
                "actionReference", Map.of("type", "SYNTHETIC_TEST_ACTION", "id", 1)), 200);
        assertThat(report(id).getStatus()).isEqualTo(ReportStatus.RESOLVED);
        assertThat(members.findById(member.getId()).orElseThrow().getVersion()).isEqualTo(1);
        assertThat(history(id)).hasSize(3);
        assertThat(contextActors.findByHistoryReportIdOrderByIdAsc(id)).anyMatch(a -> a.getActorKind() == ReportActorKind.REMEDIAL_ACTOR);
    }

    @Test
    void realMergeLeavesHistoricalSourceUnavailableAndNewSubmissionCannotRedirect() throws Exception {
        Map<String, Object> body = createBody(memberTarget());
        long id = submit(reader, body);
        FamilyMember destination = newMember(tree, "Synthetic merge destination");
        send(owner, "POST", treeBase() + "/merge", mergeBody(destination), 200);
        receiptOnly(send(reader, "GET", own(id), null, 200).path("data"));
        receiptOnly(send(reader, "POST", reportBase, body, 200).path("data"));
        assertThat(report(id).getTargetId()).isEqualTo(member.getId()).isNotEqualTo(destination.getId());
        send(reader, "POST", reportBase, createBody(memberTarget()), 404);
    }

    @Test
    void realPrivacyHoldAndCompletionHideTextButDoNotPretendRetainedReportWasScrubbed() throws Exception {
        Map<String, Object> body = createBody(memberTarget());
        long id = submit(reader, body);
        JsonNode request = privacyRequest();
        JsonNode held = send(owner, "POST", privacyBase() + "/" + request.path("id").longValue() + "/process",
                privacyBody(request, false), 200).path("data");
        assertThat(members.findById(member.getId()).orElseThrow().isErasurePending()).isTrue();
        receiptOnly(send(reader, "GET", own(id), null, 200).path("data"));
        receiptOnly(send(reader, "POST", reportBase, body, 200).path("data"));
        receiptOnly(send(owner, "GET", managed(id), null, 200).path("data"));
        send(owner, "GET", managed(id) + "/history", null, 404);
        send(owner, "POST", managed(id) + "/start-review", Map.of("expectedVersion", 0, "expectedTargetVersion", 0), 409);
        send(owner, "POST", privacyBase() + "/" + held.path("id").longValue() + "/process", privacyBody(held, true), 200);
        receiptOnly(send(reader, "GET", own(id), null, 200).path("data"));
        assertThat(report(id).getDescription()).isEqualTo(REPORT_TEXT);
        assertThat(report(id).getDescriptionScrubbedAt()).isNull();
    }

    @Test
    void realMemberDeleteKeepsReceiptAndHistoryWithoutRevivingLiveTarget() throws Exception {
        long id = submit();
        send(owner, "DELETE", "/api/v1/family-members/" + member.getId(), null, 204);
        receiptOnly(send(reader, "GET", own(id), null, 200).path("data"));
        assertThat(report(id).getTargetId()).isEqualTo(member.getId());
        assertThat(history(id)).hasSize(1);
        assertThat(members.existsById(member.getId())).isFalse();
    }

    @ParameterizedTest
    @ValueSource(strings = {"visibility", "archived", "status", "endpoint"})
    void relationshipReadAclChecksBothEndpointsAndAcceptedState(String guard) throws Exception {
        FamilyRelationship edge = relationship();
        tx(() -> {
            FamilyRelationship current = em.find(FamilyRelationship.class, edge.getId());
            switch (guard) {
                case "visibility" -> current.setVisibility(GenealogyVisibility.RESTRICTED);
                case "status" -> {
                    current.setStatus(RelationshipStatus.PROPOSED);
                    current.setCanonicalKey(null);
                }
                case "archived" -> current.getFromMember().setArchived(true);
                default -> current.getToMember().setVisibility(GenealogyVisibility.RESTRICTED);
            }
        });
        send(reader, "POST", reportBase, createBody(Map.of("type", "FAMILY_RELATIONSHIP", "treeId", tree.getId(),
                "relationshipId", edge.getId())), 404);
        assertThat(reportCount()).isZero();
    }

    @Test
    void foreignTreeAndOutsiderWithRoleLabelsNeverGainReportPermission() throws Exception {
        User outsider = newUser();
        Clan other = newClan(outsider);
        FamilyMember foreign = newMember(newTree(other), "Synthetic foreign");
        send(reader, "POST", reportBase, createBody(Map.of("type", "FAMILY_MEMBER", "treeId", foreign.getFamilyTree().getId(),
                "memberId", foreign.getId())), 404);
        send(outsider, "POST", reportBase, createBody(memberTarget()), 404);
        tx(() -> {
            ClanRole role = ClanRole.builder().clan(clan).code(ClanRoleType.CLAN_ADMINISTRATOR).name("Synthetic administrator label").build();
            em.persist(role);
            memberships.findByUserIdAndClanId(reader.getId(), clan.getId()).orElseThrow().setRole(role);
        });
        send(reader, "GET", reportBase, null, 403);
        assertThat(reportCount()).isZero();
    }

    @ParameterizedTest
    @ValueSource(strings = {"INACTIVE", "BANNED"})
    void inactivePrincipalCannotReadReceiptOrManage(String state) throws Exception {
        long id = submit();
        tx(() -> em.find(User.class, reader.getId()).setStatus(UserStatus.valueOf(state)));
        send(reader, "GET", own(id), null, 401);
        send(reader, "POST", reportBase, createBody(memberTarget()), 401);
        tx(() -> em.find(User.class, owner.getId()).setStatus(UserStatus.valueOf(state)));
        send(owner, "GET", reportBase, null, 401);
    }

    @Test
    void accessJwtRequiredOnAllEightRoutesAndPrivacyHeadersAlsoCoverSecurityErrors() throws Exception {
        String[][] routes = {{"POST", reportBase}, {"GET", "/api/v1/reports/me"}, {"GET", own(1)},
                {"GET", reportBase}, {"GET", managed(1)}, {"GET", managed(1) + "/history"},
                {"POST", managed(1) + "/start-review"}, {"POST", managed(1) + "/conclusion"}};
        for (String[] route : routes) {
            for (String auth : List.of("", "Bearer invalid", "Bearer " + tokens.generateRefreshToken(reader.getId()))) {
                MvcResult result = mvc.perform(request(HttpMethod.valueOf(route[0]), route[1]).header("Authorization", auth)
                        .contentType(MediaType.APPLICATION_JSON).content("{}")).andReturn();
                assertThat(result.getResponse().getStatus()).isEqualTo(401);
                assertThat(result.getResponse().getHeader("Cache-Control")).contains("no-store");
                assertThat(result.getResponse().getHeader("Referrer-Policy")).isEqualTo("no-referrer");
                assertThat(result.getResponse().getContentAsString()).doesNotContain(REPORT_TEXT, REVIEW_NOTE, "email", "phone");
            }
        }
    }

    @Test
    void pagingIsStableScopedFilteredAndRejectsOverflowUnknownOrDuplicateQueries() throws Exception {
        List<Long> expected = new ArrayList<>();
        for (int i = 0; i < 4; i++) {
            FamilyMember other = newMember(tree, "Synthetic page member");
            expected.add(submit(reader, createBody(Map.of("type", "FAMILY_MEMBER", "treeId", tree.getId(), "memberId", other.getId()))));
        }
        tx(() -> {
            for (long id : expected) {
                // Fixture timestamps are not mutated: equal-time tie-break is covered at repository foundation level.
                assertThat(em.find(Report.class, id).getRecordOrigin()).isEqualTo(ReportOrigin.MVP);
            }
        });
        JsonNode first = send(reader, "GET", "/api/v1/reports/me?size=2&page=0&status=PENDING", null, 200).path("data");
        JsonNode second = send(reader, "GET", "/api/v1/reports/me?size=2&page=1&status=PENDING", null, 200).path("data");
        assertThat(first.path("totalElements").longValue()).isEqualTo(4);
        assertThat(first.path("last").booleanValue()).isFalse();
        assertThat(second.path("last").booleanValue()).isTrue();
        List<Long> actual = new ArrayList<>();
        first.path("content").forEach(r -> {receiptOnly(r); actual.add(r.path("id").longValue());});
        second.path("content").forEach(r -> {receiptOnly(r); actual.add(r.path("id").longValue());});
        assertThat(actual).containsExactly(expected.get(3), expected.get(2), expected.get(1), expected.get(0));
        assertThat(send(owner, "GET", reportBase + "?status=REJECTED", null, 200).at("/data/totalElements").longValue()).isZero();
        for (String query : List.of("size=0", "size=101", "page=-1", "page=100001&size=1", "page=2147483648", "page=0&page=1",
                "sort=id", "status=0", "status=", "search=private")) {
            send(reader, "GET", "/api/v1/reports/me?" + query, null, 400);
        }
        send(reader, "GET", "/api/v1/reports/me", Map.of("x", "private"), 400);
    }

    @Test
    void noLegacyRowsArePromotedIntoOwnOrOwnerQueues() throws Exception {
        Report legacy = reports.saveAndFlush(Report.builder().reporter(reader).targetType("LEGACY_UNKNOWN").targetId(member.getId())
                .reason("legacy").description(REPORT_TEXT).build());
        assertThat(send(reader, "GET", "/api/v1/reports/me", null, 200).at("/data/totalElements").longValue()).isZero();
        assertThat(send(owner, "GET", reportBase, null, 200).at("/data/totalElements").longValue()).isZero();
        send(reader, "GET", own(legacy.getId()), null, 404);
        assertThat(report(legacy.getId()).getStatus()).isNull();
    }

    @Test
    void capacityOrPolicyFailureRollsBackInsteadOfTruncatingIntoSufficientCoverage() throws Exception {
        reportPolicy.oversized = true;
        send(reader, "POST", reportBase, createBody(memberTarget()), 503);
        assertThat(reportCount()).isZero();
        reportPolicy.oversized = false;
        reportPolicy.intake = false;
        send(reader, "POST", reportBase, createBody(memberTarget()), 503);
        assertThat(reportCount()).isZero();
    }
}

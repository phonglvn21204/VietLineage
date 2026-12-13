package com.company.project.module.familytree.controller;

import com.company.project.module.clan.entity.Clan;
import com.company.project.module.familytree.GenealogyTestFixture;
import com.company.project.module.familytree.entity.FamilyMember;
import com.company.project.module.familytree.entity.FamilyTree;
import com.company.project.module.familytree.entity.TreeNavigationLink;
import com.company.project.module.familytree.repository.TreeNavigationLinkRepository;
import com.company.project.module.user.entity.User;
import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Business decisions around stale navigation invitations and rejected writes.
 * Existing happy-path graph tests remain unchanged.
 */
@SpringBootTest
@AutoConfigureMockMvc
class TreeNavigationLinkDecisionIntegrationTest extends GenealogyTestFixture {
    @Autowired
    private TreeNavigationLinkRepository navigationLinks;
    @Autowired
    private JdbcTemplate jdbc;

    private User sourceOwner;
    private User targetOwner;
    private User unrelatedOwner;
    private Clan sourceClan;
    private Clan targetClan;
    private Clan unrelatedClan;
    private FamilyTree sourceTree;
    private FamilyTree targetTree;
    private FamilyTree unrelatedTree;
    private FamilyMember source;
    private FamilyMember sourceReplacement;
    private FamilyMember targetFocus;
    private FamilyMember otherTargetMember;

    @BeforeEach
    void setUpNavigationFacts() {
        sourceOwner = newUser();
        targetOwner = newUser();
        unrelatedOwner = newUser();
        sourceClan = newClan(sourceOwner);
        targetClan = newClan(targetOwner);
        unrelatedClan = newClan(unrelatedOwner);
        sourceTree = newTree(sourceClan);
        targetTree = newTree(targetClan);
        unrelatedTree = newTree(unrelatedClan);
        source = newMember(sourceTree, "Shared source");
        sourceReplacement = newMember(sourceTree, "Merged destination");
        targetFocus = newMember(targetTree, "Target focus");
        otherTargetMember = newMember(targetTree, "Other target member");
        newMember(unrelatedTree, "Unrelated focus");
    }

    @ParameterizedTest
    @ValueSource(strings = {"ARCHIVED", "MERGED", "ERASURE_PENDING", "IDENTIFIERS_REMOVED", "OWNER_MISSING"})
    void previewHidesPendingInvitationWhenSourceCanNoLongerBeShared(String condition) throws Exception {
        Invitation invitation = invite();
        switch (condition) {
            case "ARCHIVED" -> source.setArchived(true);
            case "MERGED" -> source.setMergedInto(sourceReplacement);
            case "ERASURE_PENDING" -> source.setErasurePending(true);
            case "IDENTIFIERS_REMOVED" -> source.setDirectIdentifiersRemoved(true);
            case "OWNER_MISSING" -> {
                sourceClan.setOwner(null);
                clans.saveAndFlush(sourceClan);
            }
            default -> throw new IllegalArgumentException(condition);
        }
        if (!condition.equals("OWNER_MISSING")) {
            source = members.saveAndFlush(source);
        }

        Map<String, Object> before = linkRow(invitation.id());
        long auditBefore = auditCount(invitation.id());

        send(get("/api/v1/tree-navigation-links/invitations/code/{code}", invitation.code()),
                targetOwner, null, 404);

        assertThat(linkRow(invitation.id())).isEqualTo(before);
        assertThat(auditCount(invitation.id())).isEqualTo(auditBefore);
    }

    @ParameterizedTest
    @ValueSource(strings = {"MALFORMED", "UNKNOWN"})
    void invalidOrUnknownInvitationCodesAreNotAddressableAndDoNotWriteAudit(String condition) throws Exception {
        long auditBefore = totalNavigationAuditCount();
        String code = condition.equals("MALFORMED")
                ? "not-a-navigation-code"
                : "TNL-00000000000000000000000000000000";

        JsonNode error = send(get("/api/v1/tree-navigation-links/invitations/code/{code}", code),
                targetOwner, null, 404);

        assertThat(error.path("errorCode").asText()).isEqualTo("RESOURCE_NOT_FOUND");
        assertThat(totalNavigationAuditCount()).isEqualTo(auditBefore);
    }

    @ParameterizedTest
    @ValueSource(strings = {"EXPIRED", "REVOKED"})
    void stalePendingInvitationCannotBePreviewedOrAccepted(String condition) throws Exception {
        Invitation invitation = invite();
        TreeNavigationLink link = navigationLinks.findById(invitation.id()).orElseThrow();
        if (condition.equals("EXPIRED")) {
            link.setExpiresAt(Instant.now().minusSeconds(1));
            navigationLinks.saveAndFlush(link);
        } else {
            send(post("/api/v1/clans/{clanId}/tree-navigation-links/{linkId}/revoke",
                            sourceClan.getId(), invitation.id()),
                    sourceOwner, null, 204);
        }
        Map<String, Object> before = linkRow(invitation.id());
        long auditBefore = auditCount(invitation.id());

        send(get("/api/v1/tree-navigation-links/invitations/code/{code}", invitation.code()),
                targetOwner, null, 404);
        JsonNode error = send(post("/api/v1/clans/{id}/tree-navigation-links/invitations/accept", targetClan.getId()),
                targetOwner,
                Map.of("code", invitation.code(),
                        "targetTreeId", targetTree.getId(),
                        "targetFocusMemberId", targetFocus.getId()),
                409);

        assertThat(error.path("errorCode").asText()).isEqualTo("TREE_NAVIGATION_LINK_CONFLICT");
        assertThat(linkRow(invitation.id())).isEqualTo(before);
        assertThat(auditCount(invitation.id())).isEqualTo(auditBefore);
    }

    @Test
    void acceptingInvitationIntoItsSourceClanIsRejectedWithoutChangingTheInvitation() throws Exception {
        Invitation invitation = invite();
        Map<String, Object> before = linkRow(invitation.id());
        long auditBefore = auditCount(invitation.id());

        JsonNode error = send(post("/api/v1/clans/{id}/tree-navigation-links/invitations/accept", sourceClan.getId()),
                sourceOwner,
                Map.of("code", invitation.code(),
                        "targetTreeId", sourceTree.getId(),
                        "targetFocusMemberId", sourceReplacement.getId()),
                409);

        assertThat(error.path("errorCode").asText()).isEqualTo("TREE_NAVIGATION_LINK_CONFLICT");
        assertThat(linkRow(invitation.id())).isEqualTo(before);
        assertThat(auditCount(invitation.id())).isEqualTo(auditBefore);
    }

    @ParameterizedTest
    @ValueSource(strings = {"TREE_OUTSIDE_TARGET_CLAN", "FOCUS_OUTSIDE_TARGET_TREE"})
    void acceptingWithAStaleTargetReferenceDoesNotPartiallyApproveTheInvitation(String condition)
            throws Exception {
        Invitation invitation = invite();
        Map<String, Object> before = linkRow(invitation.id());
        long auditBefore = auditCount(invitation.id());

        long treeId = condition.equals("TREE_OUTSIDE_TARGET_CLAN") ? sourceTree.getId() : targetTree.getId();
        long focusId = condition.equals("FOCUS_OUTSIDE_TARGET_TREE") ? source.getId() : targetFocus.getId();

        send(post("/api/v1/clans/{id}/tree-navigation-links/invitations/accept", targetClan.getId()),
                targetOwner,
                Map.of("code", invitation.code(), "targetTreeId", treeId, "targetFocusMemberId", focusId),
                404);

        assertThat(linkRow(invitation.id())).isEqualTo(before);
        assertThat(auditCount(invitation.id())).isEqualTo(auditBefore);
    }

    @Test
    void aSecondActiveLinkToTheSameSourceMemberAndTargetTreeIsRejectedWithoutReplacingEitherLink()
            throws Exception {
        Invitation first = invite();
        accept(first, targetTree, targetFocus);
        Map<String, Object> firstBefore = linkRow(first.id());

        Invitation second = invite();
        Map<String, Object> secondBefore = linkRow(second.id());
        long secondAuditBefore = auditCount(second.id());

        JsonNode error = send(post("/api/v1/clans/{id}/tree-navigation-links/invitations/accept", targetClan.getId()),
                targetOwner,
                Map.of("code", second.code(),
                        "targetTreeId", targetTree.getId(),
                        "targetFocusMemberId", otherTargetMember.getId()),
                409);

        assertThat(error.path("errorCode").asText()).isEqualTo("TREE_NAVIGATION_LINK_CONFLICT");
        assertThat(linkRow(first.id())).isEqualTo(firstBefore);
        assertThat(linkRow(second.id())).isEqualTo(secondBefore);
        assertThat(auditCount(second.id())).isEqualTo(secondAuditBefore);
    }

    @ParameterizedTest
    @ValueSource(strings = {"SOURCE_ARCHIVED", "TARGET_ARCHIVED", "TARGET_CLAN_MISSING", "TARGET_TREE_MISSING"})
    void staleActiveLinksAreNotReturnedToTheSourceTree(String condition) throws Exception {
        Invitation invitation = invite();
        accept(invitation, targetTree, targetFocus);
        TreeNavigationLink link = navigationLinks.findById(invitation.id()).orElseThrow();

        switch (condition) {
            case "SOURCE_ARCHIVED" -> {
                source.setArchived(true);
                source = members.saveAndFlush(source);
            }
            case "TARGET_ARCHIVED" -> {
                targetFocus.setArchived(true);
                targetFocus = members.saveAndFlush(targetFocus);
            }
            case "TARGET_CLAN_MISSING" -> {
                link.setTargetClan(null);
                navigationLinks.saveAndFlush(link);
            }
            case "TARGET_TREE_MISSING" -> {
                link.setTargetTree(null);
                navigationLinks.saveAndFlush(link);
            }
            default -> throw new IllegalArgumentException(condition);
        }

        Map<String, Object> before = linkRow(invitation.id());
        long auditBefore = auditCount(invitation.id());

        JsonNode response = send(get("/api/v1/family-trees/{id}/navigation-links", sourceTree.getId())
                        .param("memberIds", source.getId().toString()),
                sourceOwner, null, 200);

        assertThat(response.path("data").size()).isZero();
        assertThat(linkRow(invitation.id())).isEqualTo(before);
        assertThat(auditCount(invitation.id())).isEqualTo(auditBefore);
    }

    @Test
    void anUnrelatedClanCannotRevokeAnActiveLinkAndTheCommittedApprovalIsPreserved() throws Exception {
        Invitation invitation = invite();
        accept(invitation, targetTree, targetFocus);
        Map<String, Object> before = linkRow(invitation.id());
        long auditBefore = auditCount(invitation.id());

        send(post("/api/v1/clans/{clanId}/tree-navigation-links/{linkId}/revoke",
                        unrelatedClan.getId(), invitation.id()),
                unrelatedOwner, null, 404);

        assertThat(linkRow(invitation.id())).isEqualTo(before);
        assertThat(auditCount(invitation.id())).isEqualTo(auditBefore);
    }

    @Test
    void revokingAPendingInvitationIsIdempotentAndDoesNotDuplicateTheAuditEntry() throws Exception {
        Invitation invitation = invite();
        long auditBefore = auditCount(invitation.id());

        send(post("/api/v1/clans/{clanId}/tree-navigation-links/{linkId}/revoke",
                        sourceClan.getId(), invitation.id()),
                sourceOwner, null, 204);

        Map<String, Object> revoked = linkRow(invitation.id());
        assertThat(revoked.get("status")).isEqualTo("REVOKED");
        assertThat(revoked.get("revoked_at")).isNotNull();
        assertThat(auditCount(invitation.id())).isEqualTo(auditBefore + 1);

        send(post("/api/v1/clans/{clanId}/tree-navigation-links/{linkId}/revoke",
                        sourceClan.getId(), invitation.id()),
                sourceOwner, null, 204);

        assertThat(linkRow(invitation.id())).isEqualTo(revoked);
        assertThat(auditCount(invitation.id())).isEqualTo(auditBefore + 1);
    }

    @Test
    void sourceOwnerCanRevokeAnActiveCrossClanLink() throws Exception {
        Invitation invitation = invite();
        accept(invitation, targetTree, targetFocus);
        long auditBefore = auditCount(invitation.id());

        send(post("/api/v1/clans/{clanId}/tree-navigation-links/{linkId}/revoke",
                        sourceClan.getId(), invitation.id()),
                sourceOwner, null, 204);

        Map<String, Object> row = linkRow(invitation.id());
        assertThat(row.get("status")).isEqualTo("REVOKED");
        assertThat(row.get("target_clan_id")).isEqualTo(targetClan.getId());
        assertThat(row.get("target_tree_id")).isEqualTo(targetTree.getId());
        assertThat(row.get("target_focus_member_id")).isEqualTo(targetFocus.getId());
        assertThat(row.get("revoked_at")).isNotNull();
        assertThat(auditCount(invitation.id())).isEqualTo(auditBefore + 1);
    }

    private Invitation invite() throws Exception {
        JsonNode data = send(post("/api/v1/clans/{id}/tree-navigation-links/invitations", sourceClan.getId()),
                sourceOwner,
                Map.of("sourceMemberId", source.getId(), "label", "Recorded navigation"),
                201).path("data");
        assertThat(data.path("status").asText()).isEqualTo("PENDING");
        assertThat(data.path("invitationCode").asText()).startsWith("TNL-");
        long id = data.path("id").asLong();
        assertThat(linkRow(id).get("status")).isEqualTo("PENDING");
        return new Invitation(id, data.path("invitationCode").asText());
    }

    private void accept(Invitation invitation, FamilyTree tree, FamilyMember focus) throws Exception {
        JsonNode data = send(post("/api/v1/clans/{id}/tree-navigation-links/invitations/accept", targetClan.getId()),
                targetOwner,
                Map.of("code", invitation.code(),
                        "targetTreeId", tree.getId(),
                        "targetFocusMemberId", focus.getId()),
                200).path("data");
        assertThat(data.path("status").asText()).isEqualTo("ACTIVE");
        Map<String, Object> row = linkRow(invitation.id());
        assertThat(row.get("status")).isEqualTo("ACTIVE");
        assertThat(row.get("target_clan_id")).isEqualTo(targetClan.getId());
        assertThat(row.get("target_tree_id")).isEqualTo(tree.getId());
        assertThat(row.get("target_focus_member_id")).isEqualTo(focus.getId());
        assertThat(row.get("approved_by_user_id")).isEqualTo(targetOwner.getId());
        assertThat(row.get("approved_at")).isNotNull();
    }

    private JsonNode send(MockHttpServletRequestBuilder request, User actor, Object body, int expected)
            throws Exception {
        request.header("Authorization", bearer(actor));
        if (body != null) {
            request.contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsBytes(body));
        }
        var response = mvc.perform(request).andExpect(status().is(expected)).andReturn().getResponse();
        if (response.getContentAsByteArray().length == 0) {
            return json.nullNode();
        }
        return json.readTree(response.getContentAsByteArray());
    }

    private Map<String, Object> linkRow(long id) {
        return new LinkedHashMap<>(jdbc.queryForMap(
                "select id, version, code_hash, source_clan_id, source_member_id, target_clan_id, "
                        + "target_tree_id, target_focus_member_id, approved_by_user_id, status, label, "
                        + "expires_at, approved_at, revoked_at from tree_navigation_links where id=?",
                id));
    }

    private long auditCount(long linkId) {
        return jdbc.queryForObject(
                "select count(*) from audit_logs where entity_type='TREE_NAVIGATION_LINK' and entity_id=?",
                Long.class, linkId);
    }

    private long totalNavigationAuditCount() {
        return jdbc.queryForObject(
                "select count(*) from audit_logs where entity_type='TREE_NAVIGATION_LINK'",
                Long.class);
    }

    private record Invitation(long id, String code) {
    }
}

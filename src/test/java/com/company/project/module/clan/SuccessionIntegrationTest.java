package com.company.project.module.clan;

import com.company.project.module.clan.entity.Clan;
import com.company.project.module.clan.entity.ClanCommitteeMembership;
import com.company.project.module.clan.entity.ClanCommitteeTerm;
import com.company.project.module.clan.entity.ClanRole;
import com.company.project.module.clan.enums.ClanRoleType;
import com.company.project.module.clan.enums.ClanTermStatus;
import com.company.project.module.clan.enums.CommitteePosition;
import com.company.project.module.clan.enums.MembershipStatus;
import com.company.project.module.clan.repository.ClanCommitteeMembershipRepository;
import com.company.project.module.clan.repository.ClanCommitteeTermRepository;
import com.company.project.module.clan.repository.ClanRoleRepository;
import com.company.project.module.clan.repository.SuccessionEvidenceRepository;
import com.company.project.module.clan.repository.SuccessionStatementRepository;
import com.company.project.module.familytree.GenealogyTestFixture;
import com.company.project.module.familytree.entity.FamilyBranch;
import com.company.project.module.familytree.entity.FamilyTree;
import com.company.project.module.familytree.entity.MemberAccountLink;
import com.company.project.module.familytree.enums.AccountLinkStatus;
import com.company.project.module.familytree.repository.FamilyBranchRepository;
import com.company.project.module.familytree.repository.MemberAccountLinkRepository;
import com.company.project.module.storage.dto.response.PrivateMediaFileResponse;
import com.company.project.module.storage.support.PrivateMediaObjects;
import com.company.project.module.user.entity.User;
import com.company.project.module.user.enums.PlatformRole;
import com.company.project.module.user.enums.UserStatus;
import com.fasterxml.jackson.databind.JsonNode;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.MediaType;
import org.springframework.data.domain.Pageable;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;

@SpringBootTest
@AutoConfigureMockMvc
class SuccessionIntegrationTest extends GenealogyTestFixture {
    @MockBean Clock clock;
    @MockBean PrivateMediaObjects storage;
    @Autowired ClanRoleRepository roles;
    @Autowired ClanCommitteeTermRepository terms;
    @Autowired ClanCommitteeMembershipRepository appointments;
    @Autowired MemberAccountLinkRepository links;
    @Autowired FamilyBranchRepository branches;
    @Autowired SuccessionEvidenceRepository evidence;
    @Autowired SuccessionStatementRepository statements;
    final AtomicReference<Instant> now = new AtomicReference<>();
    User owner, candidate, requester, voter1, voter2, backup, reader;
    Clan clan;
    FamilyTree tree;
    ClanCommitteeTerm term;

    @BeforeEach
    void setup() {
        now.set(Instant.parse("2026-12-09T05:00:00Z"));
        when(clock.instant()).thenAnswer(i -> now.get());
        when(clock.getZone()).thenReturn(ZoneOffset.UTC);
        when(clock.withZone(any(ZoneId.class))).thenAnswer(i -> Clock.fixed(now.get(), i.getArgument(0)));
        owner = verified();
        clan = newClan(owner);
        tree = newTree(clan);
        membership(owner, clan, MembershipStatus.ACTIVE);
        var administrator = roles.saveAndFlush(ClanRole.builder().clan(clan).code(ClanRoleType.CLAN_ADMINISTRATOR)
                .name("Administrator").build());
        var ownerMembership = memberships.findByUserIdAndClanId(owner.getId(), clan.getId()).orElseThrow();
        ownerMembership.setRole(administrator);
        memberships.saveAndFlush(ownerMembership);
        candidate = member();
        requester = member();
        backup = member();
        reader = member();
        voter1 = member();
        voter2 = member();
        term = terms.saveAndFlush(ClanCommitteeTerm.builder().clan(clan).termName("Council")
                .status(ClanTermStatus.CURRENT).termStartDate(LocalDate.of(2026, 1, 1))
                .termEndDate(LocalDate.of(2028, 12, 31)).build());
        appoint(voter1);
        appoint(voter2);
        when(storage.uploadSuccession(anyString(), anyString(), anyLong())).thenAnswer(i -> {
            assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isFalse();
            return file("PUT");
        });
        when(storage.sealSuccession(anyString(), anyString(), anyString(), anyLong())).thenAnswer(i -> {
            assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isFalse();
            return i.getArgument(1);
        });
        when(storage.downloadSuccession(anyString())).thenAnswer(i -> file("GET"));
    }

    @Test
    void unplannedRecoveryRequiresTwoIndependentVotesAndFullFourteenDaysThenTransfersAtomically() throws Exception {
        long id = open(null, null, candidate);
        addEvidence(id);
        action(candidate, id, "accept", Map.of(), 200);
        action(voter1, id, "confirm", vote(), 200);
        action(voter1, id, "confirm", vote(), 200);
        assertThat(read(id).path("validConfirmations").intValue()).isEqualTo(1);
        JsonNode window = action(voter2, id, "confirm", vote(), 200);
        assertThat(window.path("status").asText()).isEqualTo("OBJECTION_WINDOW");
        assertThat(Instant.parse(window.path("windowEndsAt").asText())).isEqualTo(now.get().plusSeconds(14 * 86400));
        action(candidate, id, "execute", Map.of(), 409);
        now.set(Instant.parse(window.path("windowEndsAt").asText()).minusSeconds(1));
        action(candidate, id, "execute", Map.of(), 409);
        now.set(now.get().plusSeconds(1));
        long version = read(id).path("version").longValue();
        JsonNode completed = action(candidate, id, "execute", Map.of(), 200);
        assertThat(completed.path("status").asText()).isEqualTo("COMPLETED");
        assertThat(clans.findById(clan.getId()).orElseThrow().getOwner().getId()).isEqualTo(candidate.getId());
        assertThat(roles.findById(memberships.findByUserIdAndClanId(owner.getId(), clan.getId()).orElseThrow().getRole().getId()).orElseThrow().getCode())
                .isEqualTo(ClanRoleType.CLAN_MEMBER);
        assertThat(roles.findById(memberships.findByUserIdAndClanId(candidate.getId(), clan.getId()).orElseThrow().getRole().getId()).orElseThrow().getCode())
                .isEqualTo(ClanRoleType.CLAN_ADMINISTRATOR);
        long statementCount = statements.count();
        send(post(request(id) + "/execute"), candidate, Map.of("expectedVersion", version), 200);
        assertThat(statements.count()).isEqualTo(statementCount);
        send(post("/api/v1/clans/" + clan.getId() + "/transfer-ownership"), owner,
                Map.of("newOwnerUserId", backup.getId()), 403);
    }

    @Test
    void designationConsentAndChangedDesignationInvalidateBoundRequests() throws Exception {
        JsonNode plan = configure(null, candidate, backup, 0);
        send(post(base() + "/designation/accept"), backup,
                Map.of("expectedVersion", plan.path("version").longValue(), "choice", "PRIMARY", "accept", true), 403);
        plan = acceptPlan(plan, candidate, "PRIMARY", null);
        long id = open(null, plan.path("id").longValue(), candidate);
        send(post(base() + "/requests"), requester, createBody(null, null, backup), 409);
        configure(null, backup, candidate, plan.path("version").longValue());
        assertThat(read(id).path("status").asText()).isEqualTo("INVALIDATED");
        send(post(base() + "/designation/accept"), candidate,
                Map.of("expectedVersion", plan.path("version").longValue(), "choice", "PRIMARY", "accept", true), 409);
    }

    @Test
    void acceptedPlanCannotBeBypassedWithUnplannedRecoveryAndBackupNeedsExplicitVerification() throws Exception {
        JsonNode plan = acceptPlan(configure(null, candidate, backup, 0), candidate, "PRIMARY", null);
        plan = acceptPlan(plan, backup, "BACKUP", null);
        send(post(base() + "/requests"), requester, createBody(null, null, backup), 409);
        long id = open(null, plan.path("id").longValue(), backup);
        addEvidence(id);
        action(backup, id, "accept", Map.of(), 200);
        action(voter1, id, "confirm", Map.of("decision", "CONFIRM", "evidenceVerified", true), 400);
        action(voter1, id, "confirm", vote(), 200);
        action(voter2, id, "confirm", vote(), 200);
        completeAfterWait(id, backup);
    }

    @Test
    void candidateRequesterHolderAndPlatformAdministratorCannotSelfReview() throws Exception {
        appoint(candidate);
        appoint(requester);
        appoint(owner);
        long id = open(null, null, candidate);
        addEvidence(id);
        for (User user : new User[]{candidate, requester, owner, reader}) {
            action(user, id, "confirm", vote(), 403);
        }
        User admin = member();
        admin.setPlatformRole(PlatformRole.PLATFORM_ADMIN);
        users.saveAndFlush(admin);
        action(admin, id, "confirm", vote(), 403);
    }

    @Test
    void noCouncilStillAcceptsIntakeButCannotTransfer() throws Exception {
        term.setStatus(ClanTermStatus.PAST);
        terms.saveAndFlush(term);
        long id = open(null, null, candidate);
        addEvidence(id);
        action(candidate, id, "accept", Map.of(), 200);
        action(voter1, id, "confirm", vote(), 403);
        now.set(now.get().plusSeconds(30 * 86400));
        action(candidate, id, "execute", Map.of(), 409);
    }

    @Test
    void deathSignalAloneNeverStartsWindowAndProofMustBeSealed() throws Exception {
        long id = open(null, null, candidate);
        action(candidate, id, "accept", Map.of(), 200);
        action(voter1, id, "confirm", vote(), 409);
        upload(id, requester);
        action(voter1, id, "confirm", vote(), 409);
        now.set(now.get().plusSeconds(100 * 86400));
        action(candidate, id, "execute", Map.of(), 409);
        assertThat(clans.findById(clan.getId()).orElseThrow().getOwner().getId()).isEqualTo(owner.getId());
    }

    @Test
    void amendedRequestRequiresFreshAcceptanceVotesAndWaitingPeriod() throws Exception {
        long id = window();
        now.set(now.get().plusSeconds(10 * 86400));
        send(patch(request(id)), requester, Map.of("expectedVersion", version(id),
                "triggerType", "OTHER", "description", "Updated evidence explanation"), 200);
        assertThat(read(id).path("candidateAccepted").booleanValue()).isFalse();
        assertThat(read(id).path("validConfirmations").intValue()).isZero();
        action(candidate, id, "accept", Map.of(), 200);
        action(voter1, id, "confirm", vote(), 200);
        action(voter2, id, "confirm", vote(), 200);
        assertThat(Instant.parse(read(id).path("windowEndsAt").asText())).isEqualTo(now.get().plusSeconds(14 * 86400));
    }

    @Test
    void objectionBlocksCompletionAndIndependentResolutionStartsReviewAgain() throws Exception {
        long id = window();
        action(reader, id, "object", Map.of("reason", "Identity dispute"), 200);
        action(requester, id, "resolve", Map.of("reason", "Cannot self resolve"), 403);
        now.set(now.get().plusSeconds(15 * 86400));
        action(candidate, id, "execute", Map.of(), 409);
        action(voter1, id, "resolve", Map.of("reason", "Reviewed the counter evidence"), 200);
        assertThat(read(id).path("status").asText()).isEqualTo("UNDER_REVIEW");
        assertThat(read(id).path("validConfirmations").intValue()).isZero();
        action(candidate, id, "accept", Map.of(), 200);
        action(voter1, id, "confirm", vote(), 200);
        action(voter2, id, "confirm", vote(), 200);
        action(candidate, id, "execute", Map.of(), 409);
    }

    @Test
    void twoIndependentRejectionsAreTerminalAndOneRejectionDisputes() throws Exception {
        long id = open(null, null, candidate);
        addEvidence(id);
        action(voter1, id, "confirm", Map.of("decision", "REJECT", "reason", "Unverified identity"), 200);
        assertThat(read(id).path("status").asText()).isEqualTo("DISPUTED");
        action(voter2, id, "confirm", Map.of("decision", "REJECT", "reason", "Evidence insufficient"), 200);
        assertThat(read(id).path("status").asText()).isEqualTo("REJECTED");
        action(candidate, id, "accept", Map.of(), 409);
    }

    @Test
    void councilCanRejectAnUnsupportedRequestWithoutRequiringTheClaimantToUploadEvidence() throws Exception {
        long id = open(null, null, candidate);
        action(voter1, id, "confirm", Map.of("decision", "REJECT", "reason", "No supporting evidence supplied"), 200);
        action(voter2, id, "confirm", Map.of("decision", "REJECT", "reason", "Claim could not be verified"), 200);
        assertThat(read(id).path("status").asText()).isEqualTo("REJECTED");
    }

    @Test
    void councilOrConfirmedAccountLinkChangesInvalidateOldConfirmations() throws Exception {
        long id = window();
        var link = links.findAll().stream().filter(l -> l.getFamilyTree().getId().equals(tree.getId())
                && l.getTargetUser().getId().equals(voter2.getId())).findFirst().orElseThrow();
        link.setStatus(AccountLinkStatus.REVOKED);
        link.setConfirmedMember(null);
        link.setConfirmedUser(null);
        links.saveAndFlush(link);
        now.set(now.get().plusSeconds(15 * 86400));
        action(candidate, id, "execute", Map.of(), 409);
        assertThat(read(id).path("validConfirmations").intValue()).isZero();
    }

    @Test
    void membershipAndAccountStatusAreRecheckedAtExecution() throws Exception {
        long id = window();
        candidate.setStatus(UserStatus.INACTIVE);
        users.saveAndFlush(candidate);
        now.set(now.get().plusSeconds(15 * 86400));
        send(post(request(id) + "/execute"), candidate, Map.of("expectedVersion", version(id)), 401);
        candidate.setStatus(UserStatus.ACTIVE);
        users.saveAndFlush(candidate);
        var membership = memberships.findByUserIdAndClanId(candidate.getId(), clan.getId()).orElseThrow();
        membership.setStatus(MembershipStatus.REMOVED);
        memberships.saveAndFlush(membership);
        send(post(request(id) + "/execute"), candidate, Map.of("expectedVersion", version(id)), 404);
    }

    @Test
    void manualOwnershipTransferInvalidatesRecoveryAndPreventsOwnerAba() throws Exception {
        long id = window();
        send(post("/api/v1/clans/" + clan.getId() + "/transfer-ownership"), owner,
                Map.of("newOwnerUserId", backup.getId()), 200);
        send(post("/api/v1/clans/" + clan.getId() + "/transfer-ownership"), backup,
                Map.of("newOwnerUserId", owner.getId()), 200);
        assertThat(read(id).path("status").asText()).isEqualTo("INVALIDATED");
        assertThat(clans.findById(clan.getId()).orElseThrow().getOwnershipVersion()).isEqualTo(2);
        now.set(now.get().plusSeconds(15 * 86400));
        action(candidate, id, "execute", Map.of(), 409);
    }

    @Test
    void branchSuccessionChangesOnlyTitleWithoutChangingOwnerOrRoles() throws Exception {
        FamilyBranch branch = new FamilyBranch();
        branch.setTree(tree);
        branch.setRootMember(newMember(tree, "Branch root"));
        branch.setName("Branch");
        branch = branches.saveAndFlush(branch);
        send(put(base() + "/branch-heads/" + branch.getId()), owner,
                Map.of("expectedVersion", 0, "candidateUserId", backup.getId()), 204);
        JsonNode plan = acceptPlan(configure(branch.getId(), candidate, null, 0), candidate, "PRIMARY", branch.getId());
        long id = open(branch.getId(), plan.path("id").longValue(), candidate);
        addEvidence(id);
        action(candidate, id, "accept", Map.of(), 200);
        action(voter1, id, "confirm", vote(), 200);
        action(voter2, id, "confirm", vote(), 200);
        completeAfterWait(id, candidate);
        assertThat(branches.findById(branch.getId()).orElseThrow().getHeadUser().getId()).isEqualTo(candidate.getId());
        assertThat(clans.findById(clan.getId()).orElseThrow().getOwner().getId()).isEqualTo(owner.getId());
        assertThat(memberships.findByUserIdAndClanId(candidate.getId(), clan.getId()).orElseThrow().getRole()).isNull();
        send(put(base() + "/branch-heads/" + branch.getId()), candidate,
                Map.of("expectedVersion", 2, "candidateUserId", reader.getId()), 403);
    }

    @Test
    void privateProofIsBoundToRequestAndOnlyPartiesCouncilAndUploaderMayDownload() throws Exception {
        long id = open(null, null, candidate);
        JsonNode ticket = upload(id, requester);
        long evidenceId = ticket.path("evidenceId").longValue();
        send(post(proof(id, evidenceId) + "/finalize"), reader, Map.of("expectedVersion", version(id)), 403);
        send(post(proof(id, evidenceId) + "/finalize"), requester, Map.of("expectedVersion", version(id)), 200);
        send(get(proof(id, evidenceId) + "/download"), voter1, null, 200);
        send(get(proof(id, evidenceId) + "/download"), reader, null, 404);
        send(get(proof(id, evidenceId) + "/download"), verified(), null, 404);
        JsonNode redacted = send(get(request(id)), reader, null, 200);
        assertThat(redacted.path("description").isNull()).isTrue();
        assertThat(redacted.path("statements").size()).isZero();
        assertThat(redacted.path("evidence").size()).isZero();
        assertThat(json.writeValueAsString(redacted)).doesNotContain("succession-evidence/", "private.invalid");
        long count = evidence.count();
        send(post(proof(id, evidenceId) + "/finalize"), requester, Map.of("expectedVersion", 0), 200);
        assertThat(evidence.count()).isEqualTo(count);
    }

    @Test
    void evidenceChangeInvalidatesOldVotesAndCandidateAcceptance() throws Exception {
        long id = window();
        addEvidence(id);
        assertThat(read(id).path("status").asText()).isEqualTo("UNDER_REVIEW");
        assertThat(read(id).path("validConfirmations").intValue()).isZero();
        assertThat(read(id).path("candidateAccepted").booleanValue()).isFalse();
    }

    @Test
    void sealRechecksRequestRevisionAfterObjectIo() throws Exception {
        long id = open(null, null, candidate);
        JsonNode ticket = upload(id, requester);
        long version = version(id);
        doAnswer(i -> {
            assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isFalse();
            CompletableFuture.runAsync(() -> {
                try {
                    send(patch(request(id)), requester, Map.of("expectedVersion", version,
                            "triggerType", "OTHER", "description", "Changed during object copy"), 200);
                } catch (Exception failure) {
                    throw new IllegalStateException(failure);
                }
            }).join();
            return i.getArgument(1);
        }).when(storage).sealSuccession(anyString(), anyString(), anyString(), anyLong());
        send(post(proof(id, ticket.path("evidenceId").longValue()) + "/finalize"), requester,
                Map.of("expectedVersion", version), 409);
        assertThat(evidence.findById(ticket.path("evidenceId").longValue()).orElseThrow().getState()).isEqualTo("PENDING");
    }

    @Test
    void expiredUploadsAndUnverifiedActorsAreRejected() throws Exception {
        long id = open(null, null, candidate);
        JsonNode ticket = upload(id, requester);
        now.set(now.get().plusSeconds(601));
        send(post(proof(id, ticket.path("evidenceId").longValue()) + "/finalize"), requester,
                Map.of("expectedVersion", version(id)), 409);
        requester.setEmailVerified(false);
        users.saveAndFlush(requester);
        action(requester, id, "object", Map.of("reason", "No verified account"), 403);
    }

    @Test
    void simultaneousExecutionProducesOneTransferAndOneCompletionRecord() throws Exception {
        long id = window();
        now.set(now.get().plusSeconds(15 * 86400));
        long version = version(id);
        var executor = Executors.newFixedThreadPool(2);
        try {
            Callable<Integer> execute = () -> mvc.perform(post(request(id) + "/execute")
                    .header("Authorization", bearer(candidate)).contentType(MediaType.APPLICATION_JSON)
                    .content(json.writeValueAsString(Map.of("expectedVersion", version))))
                    .andReturn().getResponse().getStatus();
            var a = executor.submit(execute);
            var b = executor.submit(execute);
            assertThat(a.get()).isEqualTo(200);
            assertThat(b.get()).isEqualTo(200);
        } finally {
            executor.shutdownNow();
        }
        assertThat(statements.findByRequestIdOrderById(id).stream().filter(s -> s.getKind().equals("COMPLETE")).count()).isEqualTo(1);
        assertThat(clans.findById(clan.getId()).orElseThrow().getOwnershipVersion()).isEqualTo(1);
    }

    @Test
    void notificationInboxIsRecipientBoundAndWindowIsAnnouncedToMembers() throws Exception {
        long id = window();
        JsonNode inbox = send(get(base() + "/notifications"), reader, null, 200);
        assertThat(inbox.path("totalElements").longValue()).isPositive();
        long noticeId = inbox.path("content").get(0).path("id").longValue();
        send(post(base() + "/notifications/" + noticeId + "/read"), candidate, null, 404);
        send(post(base() + "/notifications/" + noticeId + "/read"), reader, null, 204);
        assertThat(send(get(base() + "/notifications"), reader, null, 200).path("content").get(0)
                .path("status").asText()).isEqualTo("READ");
        action(owner, id, "cancel", Map.of("reason", "Holder contests activation"), 200);
        action(candidate, id, "execute", Map.of(), 409);
    }

    @Test
    void personalInboxFiltersAndPagesBeforeReturningRecipientBoundNotices() throws Exception {
        JsonNode plan = configure(null, candidate, backup, 0);
        configure(null, candidate, backup, plan.path("version").asLong());
        String path = "/api/v1/notifications/inbox";
        JsonNode first = send(get(path + "?size=1&category=SUCCESSION&status=UNREAD"), candidate, null, 200);
        assertThat(first.path("totalElements").asLong()).isEqualTo(2);
        assertThat(first.path("unreadCount").asLong()).isEqualTo(2);
        assertThat(first.path("content").size()).isEqualTo(1);
        JsonNode row = first.path("content").get(0);
        assertThat(row.path("createdAt").asText()).endsWith("Z");
        assertThat(row.path("referenceId").asLong()).isEqualTo(plan.path("id").asLong());
        assertThat(row.path("clanId").asLong()).isEqualTo(clan.getId());
        long id = row.path("id").asLong();
        send(post(path + "/" + id + "/read?userId=1"), candidate, null, 400);
        send(post(path + "/" + id + "/read"), candidate, Map.of("status", "READ"), 400);
        JsonNode second = send(get(path + "?size=1&page=1"), candidate, null, 200);
        assertThat(second.path("content").get(0).path("id").asLong()).isLessThan(id);
        send(post(path + "/" + id + "/read"), backup, null, 404);
        send(post(path + "/" + id + "/read"), candidate, null, 204);
        send(post(path + "/" + id + "/read"), candidate, null, 204);
        assertThat(send(get(path + "?status=UNREAD"), candidate, null, 200).path("totalElements").asLong()).isEqualTo(1);
        assertThat(send(get(path + "?status=READ"), candidate, null, 200).path("totalElements").asLong()).isEqualTo(1);
        assertThat(send(get(path + "?category=EVENT"), candidate, null, 200).path("totalElements").asLong()).isZero();
        assertThat(send(get(path + "?q=missing-title"), candidate, null, 200).path("totalElements").asLong()).isZero();
        assertThat(send(get(path).param("q", "%"), candidate, null, 200).path("totalElements").asLong()).isZero();
        assertThat(send(get(path + "?clanId=" + newClan(verified()).getId()), candidate, null, 200).path("totalElements").asLong()).isZero();
        assertThat(send(get(path), reader, null, 200).path("totalElements").asLong()).isZero();
        var membership = memberships.findByUserIdAndClanId(candidate.getId(), clan.getId()).orElseThrow();
        membership.setStatus(MembershipStatus.INACTIVE);
        memberships.saveAndFlush(membership);
        assertThat(send(get(path), candidate, null, 200).path("totalElements").asLong()).isZero();
        send(post(path + "/" + id + "/read"), candidate, null, 404);
        for (String query : new String[]{"size=101", "page=-1", "status=PENDING", "category=OTHER", "userId=1", "size=1&size=2"}) {
            send(get(path + "?" + query), reader, null, 400);
        }
    }

    @Test
    void rejectsMassAssignmentForgedScopeUnknownActionsAndUnboundedPages() throws Exception {
        long id = open(null, null, candidate);
        send(post(request(id) + "/approve"), requester, Map.of("expectedVersion", 0), 400);
        send(post(request(id) + "/execute"), candidate, Map.of("expectedVersion", 0, "status", "COMPLETED"), 400);
        send(get(base() + "/requests?size=101"), requester, null, 400);
        send(get(base() + "/requests?clanId=1"), requester, null, 400);
        send(post(request(id) + "/evidence/uploads"), requester,
                Map.of("expectedVersion", version(id), "contentType", "text/html", "sizeBytes", 1), 400);
        send(post(request(id) + "/evidence/uploads"), requester,
                Map.of("expectedVersion", version(id), "contentType", "application/pdf", "sizeBytes", 10485761), 400);
        FamilyBranch foreign = new FamilyBranch();
        foreign.setTree(newTree(newClan(verified())));
        foreign.setName("Foreign branch");
        foreign = branches.saveAndFlush(foreign);
        send(post(base() + "/requests"), requester, createBody(foreign.getId(), null, candidate), 404);
    }

    @Test
    void plannedOwnerTransferRemovesStrayAdministratorsAndPreservesManagers() throws Exception {
        var administrator = roles.findByClanIdAndCode(clan.getId(), ClanRoleType.CLAN_ADMINISTRATOR).orElseThrow();
        var stray = memberships.findByUserIdAndClanId(reader.getId(), clan.getId()).orElseThrow();
        stray.setRole(administrator);
        memberships.saveAndFlush(stray);
        var manager = roles.saveAndFlush(ClanRole.builder().clan(clan).code(ClanRoleType.CLAN_MANAGER).name("Manager").build());
        var managed = memberships.findByUserIdAndClanId(requester.getId(), clan.getId()).orElseThrow();
        managed.setRole(manager);
        memberships.saveAndFlush(managed);
        JsonNode plan = acceptPlan(configure(null, candidate, backup, 0), candidate, "PRIMARY", null);
        long id = open(null, plan.path("id").longValue(), candidate);
        addEvidence(id);
        action(candidate, id, "accept", Map.of(), 200);
        action(voter1, id, "confirm", vote(), 200);
        action(voter2, id, "confirm", vote(), 200);
        completeAfterWait(id, candidate);
        var rows = memberships.findByClanId(clan.getId(), Pageable.unpaged()).getContent();
        assertThat(rows.stream().filter(m -> m.getRole() != null && m.getRole().getId().equals(administrator.getId())).count()).isEqualTo(1);
        assertThat(memberships.findByUserIdAndClanId(requester.getId(), clan.getId()).orElseThrow().getRole().getId())
                .isEqualTo(manager.getId());
    }

    @Test
    void uploadLimitCannotBeFilledByReadersAndExpiredTicketsReleaseCapacity() throws Exception {
        long id = open(null, null, candidate);
        send(post(request(id) + "/evidence/uploads"), reader,
                Map.of("expectedVersion", version(id), "contentType", "application/pdf", "sizeBytes", 12), 403);
        for (int i = 0; i < 10; i++) {
            upload(id, requester);
        }
        send(post(request(id) + "/evidence/uploads"), requester,
                Map.of("expectedVersion", version(id), "contentType", "application/pdf", "sizeBytes", 12), 409);
        now.set(now.get().plusSeconds(601));
        upload(id, requester);
    }

    private User verified() {
        User user = newUser();
        user.setEmailVerified(true);
        return users.saveAndFlush(user);
    }

    private User member() {
        User user = verified();
        membership(user, clan, MembershipStatus.ACTIVE);
        return user;
    }

    private void appoint(User user) {
        var person = newMember(tree, "Council member");
        links.saveAndFlush(MemberAccountLink.builder().familyTree(tree).member(person).targetUser(user)
                .proposedBy(owner).confirmedUser(user).confirmedMember(person).status(AccountLinkStatus.CONFIRMED).build());
        appointments.saveAndFlush(ClanCommitteeMembership.builder().term(term).familyMember(person).user(user)
                .position(CommitteePosition.MEMBER).startDate(LocalDate.of(2026, 1, 1)).build());
    }

    private String base() { return "/api/v1/clans/" + clan.getId() + "/succession"; }
    private String request(long id) { return base() + "/requests/" + id; }
    private String proof(long id, long proof) { return request(id) + "/evidence/" + proof; }
    private Map<String, Object> createBody(Long branch, Long plan, User successor) {
        Map<String, Object> body = new HashMap<>(Map.of("candidateUserId", successor.getId(),
                "triggerType", "DEATH", "description", "Declared signal, requires human verification"));
        if (branch != null) { body.put("branchId", branch); }
        if (plan != null) { body.put("planId", plan); }
        return body;
    }

    private long open(Long branch, Long plan, User successor) throws Exception {
        return send(post(base() + "/requests"), requester, createBody(branch, plan, successor), 201).path("id").longValue();
    }

    private JsonNode configure(Long branch, User primary, User reserve, long version) throws Exception {
        Map<String, Object> body = new HashMap<>(Map.of("expectedVersion", version, "primaryUserId", primary.getId()));
        if (branch != null) { body.put("branchId", branch); }
        if (reserve != null) { body.put("backupUserId", reserve.getId()); }
        return send(put(base() + "/designation"), owner, body, 200);
    }

    private JsonNode acceptPlan(JsonNode plan, User user, String choice, Long branch) throws Exception {
        Map<String, Object> body = new HashMap<>(Map.of("expectedVersion", plan.path("version").longValue(),
                "choice", choice, "accept", true));
        if (branch != null) { body.put("branchId", branch); }
        return send(post(base() + "/designation/accept"), user, body, 200);
    }

    private JsonNode read(long id) throws Exception { return send(get(request(id)), requester, null, 200); }
    private long version(long id) throws Exception { return read(id).path("version").longValue(); }
    private Map<String, Object> vote() { return Map.of("decision", "CONFIRM", "evidenceVerified", true, "backupVerified", true); }
    private JsonNode action(User actor, long id, String action, Map<String, Object> extra, int expected) throws Exception {
        var body = new HashMap<>(extra);
        body.put("expectedVersion", version(id));
        return send(post(request(id) + "/" + action), actor, body, expected);
    }

    private JsonNode upload(long id, User actor) throws Exception {
        return send(post(request(id) + "/evidence/uploads"), actor,
                Map.of("expectedVersion", version(id), "contentType", "application/pdf", "sizeBytes", 12), 201);
    }

    private void addEvidence(long id) throws Exception {
        long proofId = upload(id, requester).path("evidenceId").longValue();
        send(post(proof(id, proofId) + "/finalize"), requester, Map.of("expectedVersion", version(id)), 200);
    }

    private long window() throws Exception {
        long id = open(null, null, candidate);
        addEvidence(id);
        action(candidate, id, "accept", Map.of(), 200);
        action(voter1, id, "confirm", vote(), 200);
        action(voter2, id, "confirm", vote(), 200);
        return id;
    }

    private void completeAfterWait(long id, User successor) throws Exception {
        now.set(now.get().plusSeconds(14 * 86400));
        action(successor, id, "execute", Map.of(), 200);
    }

    private JsonNode send(MockHttpServletRequestBuilder call, User actor, Object body, int expected) throws Exception {
        call.header("Authorization", bearer(actor));
        if (body != null) { call.contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(body)); }
        var response = mvc.perform(call).andReturn().getResponse();
        assertThat(response.getHeader("Cache-Control")).contains("no-store");
        assertThat(response.getStatus()).withFailMessage("Expected %s but got %s: %s", expected,
                response.getStatus(), response.getContentAsString()).isEqualTo(expected);
        return response.getContentAsString().isBlank() ? json.nullNode() : json.readTree(response.getContentAsString()).path("data");
    }

    private PrivateMediaFileResponse file(String method) {
        return new PrivateMediaFileResponse("https://private.invalid/signed", method, now.get().plusSeconds(60), Map.of());
    }
}

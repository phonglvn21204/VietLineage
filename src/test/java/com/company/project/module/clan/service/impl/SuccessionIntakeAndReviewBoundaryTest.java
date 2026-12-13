package com.company.project.module.clan.service.impl;

import com.company.project.common.exception.AccessDeniedException;
import com.company.project.common.exception.BadRequestException;
import com.company.project.common.exception.BusinessException;
import com.company.project.common.exception.ResourceNotFoundException;
import com.company.project.module.audit.model.AuditEntry;
import com.company.project.module.audit.service.AuditLogService;
import com.company.project.module.clan.dto.request.SuccessionCommand;
import com.company.project.module.clan.dto.response.SuccessionRequestResponse;
import com.company.project.module.clan.entity.Clan;
import com.company.project.module.clan.entity.SuccessionEvidence;
import com.company.project.module.clan.entity.SuccessionNotice;
import com.company.project.module.clan.entity.SuccessionPlan;
import com.company.project.module.clan.entity.SuccessionRequest;
import com.company.project.module.clan.entity.SuccessionStatement;
import com.company.project.module.clan.enums.MembershipStatus;
import com.company.project.module.clan.mapper.SuccessionMapper;
import com.company.project.module.clan.repository.ClanMembershipRepository;
import com.company.project.module.clan.repository.SuccessionEvidenceRepository;
import com.company.project.module.clan.repository.SuccessionNoticeRepository;
import com.company.project.module.clan.repository.SuccessionPlanRepository;
import com.company.project.module.clan.repository.SuccessionRequestRepository;
import com.company.project.module.clan.repository.SuccessionStatementRepository;
import com.company.project.module.clan.service.ClanAuthorization;
import com.company.project.module.clan.support.ClanOwnershipWriter;
import com.company.project.module.clan.support.SuccessionAccess;
import com.company.project.module.clan.support.SuccessionNoticeWriter;
import com.company.project.module.clan.support.SuccessionRequests;
import com.company.project.module.familytree.entity.FamilyBranch;
import com.company.project.module.familytree.entity.FamilyTree;
import com.company.project.module.notification.entity.Notification;
import com.company.project.module.notification.enums.NotificationStatus;
import com.company.project.module.notification.repository.NotificationRepository;
import com.company.project.module.user.entity.User;
import com.company.project.module.user.enums.UserStatus;
import com.company.project.module.user.repository.UserRepository;
import jakarta.persistence.EntityManager;
import jakarta.persistence.Query;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.http.HttpStatus;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.RETURNS_SELF;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/** Service decision tests; mocks do not establish database locking or concurrent transaction behavior. */
class SuccessionIntakeAndReviewBoundaryTest {
    private static final Long CLAN_ID = 10L;
    private static final Long BRANCH_ID = 50L;
    private static final Long PLAN_ID = 30L;
    private static final Long REQUEST_ID = 20L;
    private static final String SCOPE = "BRANCH_HEAD:50";
    private static final String COUNCIL_KEY = "current-council";
    private static final Instant NOW = Instant.parse("2026-12-13T05:00:00Z");

    private final SuccessionAccess access = mock(SuccessionAccess.class);
    private final SuccessionRequests contexts = mock(SuccessionRequests.class);
    private final ClanAuthorization caller = mock(ClanAuthorization.class);
    private final SuccessionPlanRepository plans = mock(SuccessionPlanRepository.class);
    private final SuccessionRequestRepository requests = mock(SuccessionRequestRepository.class);
    private final SuccessionStatementRepository statements = mock(SuccessionStatementRepository.class);
    private final SuccessionEvidenceRepository evidence = mock(SuccessionEvidenceRepository.class);
    private final SuccessionNoticeRepository notices = mock(SuccessionNoticeRepository.class);
    private final NotificationRepository notifications = mock(NotificationRepository.class);
    private final UserRepository users = mock(UserRepository.class);
    private final ClanMembershipRepository memberships = mock(ClanMembershipRepository.class);
    private final ClanOwnershipWriter ownership = mock(ClanOwnershipWriter.class);
    private final SuccessionNoticeWriter noticeWriter = mock(SuccessionNoticeWriter.class);
    private final AuditLogService audit = mock(AuditLogService.class);
    private final EntityManager em = mock(EntityManager.class);
    private final Query update = mock(Query.class, RETURNS_SELF);
    private final SuccessionServiceImpl service = new SuccessionServiceImpl(access, contexts, caller, plans, requests,
            statements, evidence, notices, notifications, users, memberships, ownership, noticeWriter,
            new SuccessionMapper(), audit, em, Clock.fixed(NOW, ZoneOffset.UTC));

    private final Clan clan = Clan.builder().id(CLAN_ID).owner(user(1L)).ownershipVersion(11).build();
    private final FamilyTree tree = FamilyTree.builder().id(40L).clan(clan).build();
    private final FamilyBranch branch = new FamilyBranch();
    private final SuccessionPlan plan = new SuccessionPlan();
    private final SuccessionRequest request = new SuccessionRequest();
    private final List<SuccessionStatement> recorded = new ArrayList<>();

    @BeforeEach
    void setup() {
        branch.setId(BRANCH_ID);
        branch.setTree(tree);
        branch.setHeadUser(user(2L));
        branch.setLeadershipVersion(13);
        when(access.clan(CLAN_ID, false)).thenReturn(clan);
        when(access.clan(CLAN_ID, true)).thenReturn(clan);
        when(access.branch(CLAN_ID, BRANCH_ID)).thenReturn(branch);
        when(access.holder(clan, BRANCH_ID)).thenAnswer(invocation ->
                branch.getHeadUser() == null ? null : branch.getHeadUser().getId());
        when(access.holderVersion(clan, BRANCH_ID)).thenAnswer(invocation -> branch.getLeadershipVersion());
        when(access.council(CLAN_ID)).thenReturn(new SuccessionAccess.Council(Set.of(6L, 7L), COUNCIL_KEY));
        when(caller.callerId()).thenReturn(3L);
        when(em.createQuery(anyString())).thenReturn(update);

        plan.setId(PLAN_ID);
        plan.setVersion(6);
        plan.setRevision(9);
        plan.setClanId(CLAN_ID);
        plan.setBranchId(BRANCH_ID);
        plan.setScopeKey(SCOPE);
        plan.setHolderUserId(2L);
        plan.setHolderVersion(13);
        plan.setPrimaryUserId(4L);
        plan.setBackupUserId(5L);
        plan.setPrimaryAcceptedRevision(9L);
        plan.setBackupAcceptedRevision(9L);
        when(plans.findByClanIdAndScopeKey(CLAN_ID, SCOPE)).thenReturn(Optional.of(plan));

        request.setId(REQUEST_ID);
        request.setVersion(4);
        request.setRevision(7);
        request.setClanId(CLAN_ID);
        request.setBranchId(BRANCH_ID);
        request.setScopeKey(SCOPE);
        request.setOwnerUserId(1L);
        request.setOwnerVersion(11);
        request.setHolderUserId(2L);
        request.setHolderVersion(13);
        request.setRequesterUserId(3L);
        request.setCandidateUserId(4L);
        request.setCandidateAcceptedRevision(7L);
        request.setStatus("UNDER_REVIEW");
        request.setTriggerType("UNREACHABLE");
        request.setDescription("The holder has not responded to the family");
        when(contexts.find(CLAN_ID, REQUEST_ID, true)).thenReturn(request);
        when(contexts.current(any(SuccessionRequest.class), eq(clan))).thenReturn(true);
        when(contexts.details(any(SuccessionRequest.class))).thenReturn(true);
        when(requests.findByClanIdAndScopeKeyOrderByIdDesc(CLAN_ID, SCOPE)).thenReturn(List.of());
        when(requests.saveAndFlush(any(SuccessionRequest.class))).thenAnswer(invocation -> {
            SuccessionRequest saved = invocation.getArgument(0);
            saved.setId(REQUEST_ID);
            return saved;
        });
        when(statements.findByRequestIdOrderById(REQUEST_ID)).thenAnswer(invocation -> List.copyOf(recorded));
        when(statements.save(any(SuccessionStatement.class))).thenAnswer(invocation -> {
            SuccessionStatement saved = invocation.getArgument(0);
            recorded.add(saved);
            return saved;
        });
        when(evidence.findByRequestIdOrderById(REQUEST_ID)).thenReturn(List.of());
    }

    @ParameterizedTest
    @ValueSource(longs = {1L, 2L, 4L, 5L, 6L})
    void onlyTheOwnerHolderNomineesAndCurrentCouncilCanReadTheDesignation(long actor) {
        when(caller.callerId()).thenReturn(actor);
        ProtectedState before = protectedState();

        var response = service.plan(CLAN_ID, BRANCH_ID);

        assertThat(response.id()).isEqualTo(PLAN_ID);
        assertThat(response.branchId()).isEqualTo(BRANCH_ID);
        assertThat(response.holderUserId()).isEqualTo(2L);
        assertThat(response.primaryUserId()).isEqualTo(4L);
        assertThat(response.backupUserId()).isEqualTo(5L);
        assertThat(response.primaryAccepted()).isTrue();
        assertThat(response.backupAccepted()).isTrue();
        assertUnchangedWithoutWrites(before);
    }

    @Test
    void anOrdinaryMemberCannotDiscoverTheDesignationEvenWhenItExists() {
        when(caller.callerId()).thenReturn(9L);
        ProtectedState before = protectedState();

        assertMissingPlan(CLAN_ID, () -> service.plan(CLAN_ID, BRANCH_ID));

        assertUnchangedWithoutWrites(before);
    }

    @ParameterizedTest
    @ValueSource(strings = {"read", "accept"})
    void aMissingDesignationCannotBeReadOrAccepted(String operation) {
        when(plans.findByClanIdAndScopeKey(CLAN_ID, SCOPE)).thenReturn(Optional.empty());
        when(caller.callerId()).thenReturn(4L);
        ProtectedState before = protectedState();

        assertMissingPlan(CLAN_ID, () -> {
            if (operation.equals("read")) {
                service.plan(CLAN_ID, BRANCH_ID);
            } else {
                service.acceptPlan(CLAN_ID, consent("PRIMARY", true));
            }
        });

        assertUnchangedWithoutWrites(before);
    }

    @Test
    void aHeadlessBranchCannotCreateADesignationFromTheClanOwnersAuthority() {
        when(caller.callerId()).thenReturn(1L);
        branch.setHeadUser(null);
        ProtectedState before = protectedState();

        assertConflict("BRANCH_HEAD_REQUIRED", () -> service.configure(CLAN_ID, designation(6, 4L, 5L)));

        verify(plans, never()).findByClanIdAndScopeKey(any(), anyString());
        assertUnchangedWithoutWrites(before);
    }

    @Test
    void anOrdinaryMemberCannotReplaceTheHoldersNominees() {
        ProtectedState before = protectedState();

        assertDenied("Current holder or clan owner required",
                () -> service.configure(CLAN_ID, designation(6, 5L, 4L)));

        verify(plans, never()).findByClanIdAndScopeKey(any(), anyString());
        assertUnchangedWithoutWrites(before);
    }

    @Test
    void anOldDesignationVersionCannotOverwriteCurrentConsent() {
        when(caller.callerId()).thenReturn(2L);
        ProtectedState before = protectedState();

        assertConflict("VERSION_CONFLICT", () -> service.configure(CLAN_ID, designation(5, 5L, 4L)));

        assertUnchangedWithoutWrites(before);
    }

    @Test
    void theCurrentBranchHolderCanReplaceNomineesAndInvalidateOnlyThatScope() {
        when(caller.callerId()).thenReturn(2L);
        AuthorityState authorityBefore = authorityState();

        var response = service.configure(CLAN_ID, designation(6, 5L, 4L));

        assertThat(response.revision()).isEqualTo(10);
        assertThat(response.primaryUserId()).isEqualTo(5L);
        assertThat(response.backupUserId()).isEqualTo(4L);
        assertThat(response.primaryAccepted()).isFalse();
        assertThat(response.backupAccepted()).isFalse();
        assertThat(plan.getHolderVersion()).isEqualTo(13);
        assertThat(plan.isRevoked()).isFalse();
        verify(plans).saveAndFlush(plan);
        verifyScopeInvalidation();
        assertAudit(2L, "SUCCESSION_PLAN_CONFIGURE", "SUCCESSION_PLAN", PLAN_ID, 6);
        verify(noticeWriter).write(CLAN_ID, "PLAN", PLAN_ID, 6, "CONFIGURE", Set.of(2L, 4L, 5L), false);
        assertThat(authorityState()).isEqualTo(authorityBefore);
        verifyNoInteractions(ownership);
    }

    @Test
    void theBackupNomineeCanWithdrawWithoutRemovingThePrimaryNomineesConsent() {
        when(caller.callerId()).thenReturn(5L);
        AuthorityState authorityBefore = authorityState();

        var response = service.acceptPlan(CLAN_ID, consent("BACKUP", false));

        assertThat(response.primaryAccepted()).isTrue();
        assertThat(response.backupAccepted()).isFalse();
        assertThat(response.revision()).isEqualTo(9);
        assertThat(plan.getPrimaryAcceptedRevision()).isEqualTo(9L);
        assertThat(plan.getBackupAcceptedRevision()).isNull();
        verify(plans).flush();
        verifyScopeInvalidation();
        assertAudit(5L, "SUCCESSION_NOMINEE_RESPONSE", "SUCCESSION_PLAN", PLAN_ID, 6);
        verify(noticeWriter).write(CLAN_ID, "PLAN", PLAN_ID, 6, "RESPONSE", Set.of(2L), false);
        assertThat(authorityState()).isEqualTo(authorityBefore);
        verifyNoInteractions(ownership);
    }

    @ParameterizedTest
    @ValueSource(strings = {"headless", "same-holder"})
    void intakeRequiresAnExistingHolderAndADifferentCandidate(String state) {
        Long candidate = 4L;
        if (state.equals("headless")) {
            branch.setHeadUser(null);
        } else {
            candidate = 2L;
        }
        SuccessionCommand command = intake(candidate, null);
        ProtectedState before = protectedState();

        assertBadRequest("A different successor and an existing holder are required",
                () -> service.create(CLAN_ID, command));

        verify(requests, never()).findByClanIdAndScopeKeyOrderByIdDesc(any(), anyString());
        assertUnchangedWithoutWrites(before);
    }

    @ParameterizedTest
    @ValueSource(strings = {"absent", "different-id"})
    void plannedIntakeCannotBindAnotherOrMissingDesignation(String state) {
        if (state.equals("absent")) {
            when(plans.findByClanIdAndScopeKey(CLAN_ID, SCOPE)).thenReturn(Optional.empty());
        } else {
            plan.setId(31L);
        }
        ProtectedState before = protectedState();

        assertMissingPlan(PLAN_ID, () -> service.create(CLAN_ID, intake(4L, PLAN_ID)));

        assertUnchangedWithoutWrites(before);
    }

    @ParameterizedTest
    @ValueSource(strings = {"primary-old-consent", "backup-old-consent", "not-a-nominee"})
    void plannedIntakeNeedsTheSelectedNomineesConsentToThisRevision(String state) {
        Long candidate;
        switch (state) {
            case "primary-old-consent" -> {
                candidate = 4L;
                plan.setPrimaryAcceptedRevision(8L);
            }
            case "backup-old-consent" -> {
                candidate = 5L;
                plan.setBackupAcceptedRevision(8L);
            }
            case "not-a-nominee" -> candidate = 9L;
            default -> throw new IllegalArgumentException(state);
        }
        SuccessionCommand command = intake(candidate, PLAN_ID);
        ProtectedState before = protectedState();

        assertConflict("SUCCESSOR_HAS_NOT_ACCEPTED", () -> service.create(CLAN_ID, command));

        assertUnchangedWithoutWrites(before);
    }

    @ParameterizedTest
    @ValueSource(strings = {"withdrawn", "old-consent", "inactive-account", "unverified-email", "inactive-membership"})
    void anEligibleConsentingBackupStillPreventsBypassingTheDesignation(String primaryState) {
        User primary = user(4L);
        when(users.findById(4L)).thenReturn(Optional.of(primary));
        when(memberships.existsByUserIdAndClanIdAndStatus(4L, CLAN_ID, MembershipStatus.ACTIVE)).thenReturn(true);
        when(users.findById(5L)).thenReturn(Optional.of(user(5L)));
        when(memberships.existsByUserIdAndClanIdAndStatus(5L, CLAN_ID, MembershipStatus.ACTIVE)).thenReturn(true);
        switch (primaryState) {
            case "withdrawn" -> plan.setPrimaryAcceptedRevision(null);
            case "old-consent" -> plan.setPrimaryAcceptedRevision(8L);
            case "inactive-account" -> primary.setStatus(UserStatus.INACTIVE);
            case "unverified-email" -> primary.setEmailVerified(false);
            case "inactive-membership" -> when(memberships.existsByUserIdAndClanIdAndStatus(
                    4L, CLAN_ID, MembershipStatus.ACTIVE)).thenReturn(false);
            default -> throw new IllegalArgumentException(primaryState);
        }
        ProtectedState before = protectedState();

        assertConflict("SUCCESSION_DESIGNATION_REQUIRED", () -> service.create(CLAN_ID, intake(9L, null)));

        verify(users).findById(5L);
        verify(memberships).existsByUserIdAndClanIdAndStatus(5L, CLAN_ID, MembershipStatus.ACTIVE);
        assertUnchangedWithoutWrites(before);
    }

    @ParameterizedTest
    @ValueSource(strings = {"no-backup", "withdrawn", "old-consent", "inactive-account", "unverified-email", "inactive-membership"})
    void unplannedIntakeRemainsAvailableWhenNeitherNomineeHasCurrentEligibleConsent(String backupState) {
        plan.setPrimaryAcceptedRevision(null);
        User backup = user(5L);
        when(users.findById(5L)).thenReturn(Optional.of(backup));
        when(memberships.existsByUserIdAndClanIdAndStatus(5L, CLAN_ID, MembershipStatus.ACTIVE)).thenReturn(true);
        switch (backupState) {
            case "no-backup" -> {
                plan.setBackupUserId(null);
                plan.setBackupAcceptedRevision(null);
            }
            case "withdrawn" -> plan.setBackupAcceptedRevision(null);
            case "old-consent" -> plan.setBackupAcceptedRevision(8L);
            case "inactive-account" -> backup.setStatus(UserStatus.INACTIVE);
            case "unverified-email" -> backup.setEmailVerified(false);
            case "inactive-membership" -> when(memberships.existsByUserIdAndClanIdAndStatus(
                    5L, CLAN_ID, MembershipStatus.ACTIVE)).thenReturn(false);
            default -> throw new IllegalArgumentException(backupState);
        }
        ProtectedState before = protectedState();

        assertUnplannedIntakeCreated(service.create(CLAN_ID, intake(9L, null)));

        assertThat(protectedState()).isEqualTo(before);
    }

    @ParameterizedTest
    @ValueSource(strings = {"revoked", "previous-holder", "previous-holder-version"})
    void anObsoleteDesignationCannotBlockIntakeForTheCurrentHolder(String stale) {
        switch (stale) {
            case "revoked" -> plan.setRevoked(true);
            case "previous-holder" -> plan.setHolderUserId(8L);
            case "previous-holder-version" -> plan.setHolderVersion(12);
            default -> throw new IllegalArgumentException(stale);
        }
        ProtectedState before = protectedState();

        assertUnplannedIntakeCreated(service.create(CLAN_ID, intake(9L, null)));

        verifyNoInteractions(users, memberships);
        assertThat(protectedState()).isEqualTo(before);
    }

    @Test
    void theClanOwnerCannotAmendAnotherParticipantsRequest() {
        when(caller.callerId()).thenReturn(1L);
        ProtectedState before = protectedState();

        assertDenied("Requester or candidate required", () -> service.amend(CLAN_ID, REQUEST_ID, amendment()));

        assertUnchangedWithoutWrites(before);
    }

    @Test
    void theCandidateCanAmendAndMustObtainFreshConsentAndReview() {
        when(caller.callerId()).thenReturn(4L);
        objectionWindow(NOW.plus(Duration.ofDays(2)), COUNCIL_KEY);
        AuthorityState authorityBefore = authorityState();

        var response = service.amend(CLAN_ID, REQUEST_ID, amendment());

        assertThat(response.revision()).isEqualTo(8);
        assertThat(response.description()).isEqualTo("Updated supporting circumstances");
        assertThat(response.triggerType()).isEqualTo("OTHER");
        assertThat(response.status()).isEqualTo("UNDER_REVIEW");
        assertThat(response.candidateAccepted()).isFalse();
        assertThat(response.windowEndsAt()).isNull();
        assertThat(request.getWindowCouncilKey()).isNull();
        assertStatement("AMEND", 4L, 8, "Updated supporting circumstances", null, false, false);
        verify(requests).flush();
        assertAudit(4L, "SUCCESSION_AMEND", "SUCCESSION_REQUEST", REQUEST_ID, 4);
        verifyRequestNotice("AMEND", false);
        assertThat(authorityState()).isEqualTo(authorityBefore);
        verifyNoInteractions(ownership);
    }

    @Test
    void anUnrelatedActorCannotReplayACompletedTransfer() {
        when(caller.callerId()).thenReturn(9L);
        request.setStatus("COMPLETED");
        request.setCompletedAt(NOW.minusSeconds(1));
        ProtectedState before = protectedState();

        assertConflict("SUCCESSION_TERMINAL", () -> service.act(CLAN_ID, REQUEST_ID, "execute", action(null)));

        assertUnchangedWithoutWrites(before);
    }

    @Test
    void changedAuthorityBlocksCandidateAcceptanceWithoutRecordingAStatement() {
        when(caller.callerId()).thenReturn(4L);
        when(contexts.current(request, clan)).thenReturn(false);
        request.setCandidateAcceptedRevision(null);
        ProtectedState before = protectedState();

        assertConflict("SUCCESSION_AUTHORITY_CHANGED", () -> service.act(CLAN_ID, REQUEST_ID, "accept", action(null)));

        assertUnchangedWithoutWrites(before);
    }

    @ParameterizedTest
    @ValueSource(longs = {1L, 2L, 3L, 4L})
    void aParticipantOrCurrentOwnerCanCancelAfterAuthorityChanges(long actor) {
        when(caller.callerId()).thenReturn(actor);
        when(contexts.current(request, clan)).thenReturn(false);
        objectionWindow(NOW.plus(Duration.ofDays(2)), COUNCIL_KEY);
        AuthorityState authorityBefore = authorityState();

        var response = service.act(CLAN_ID, REQUEST_ID, "cancel", action("Withdraw superseded request"));

        assertThat(response.status()).isEqualTo("CANCELLED");
        assertThat(response.authorityCurrent()).isFalse();
        assertThat(response.windowEndsAt()).isNull();
        assertThat(response.completedAt()).isNull();
        assertThat(response.revision()).isEqualTo(7);
        assertStatement("CANCEL", actor, 7, "Withdraw superseded request", null, false, false);
        verify(requests).flush();
        assertAudit(actor, "SUCCESSION_CANCEL", "SUCCESSION_REQUEST", REQUEST_ID, 4);
        verifyRequestNotice("CANCEL", false);
        assertThat(authorityState()).isEqualTo(authorityBefore);
        verifyNoInteractions(ownership);
    }

    @Test
    void anIndependentCouncilCannotResolveAnUndisputedRequest() {
        when(caller.callerId()).thenReturn(6L);
        ProtectedState before = protectedState();

        assertConflict("SUCCESSION_NOT_DISPUTED", () -> service.act(CLAN_ID, REQUEST_ID, "resolve",
                action("No dispute has been raised")));

        assertUnchangedWithoutWrites(before);
    }

    @Test
    void candidateAcceptanceDoesNotLiftAnUnresolvedDispute() {
        when(caller.callerId()).thenReturn(4L);
        request.setStatus("DISPUTED");
        request.setCandidateAcceptedRevision(null);
        recorded.add(approval(6L));
        recorded.add(approval(7L));

        var response = service.act(CLAN_ID, REQUEST_ID, "accept", action(null));

        assertThat(response.status()).isEqualTo("DISPUTED");
        assertThat(response.candidateAccepted()).isTrue();
        assertThat(response.validConfirmations()).isEqualTo(2);
        assertThat(response.windowEndsAt()).isNull();
        assertThat(request.getWindowCouncilKey()).isNull();
        assertStatement("CANDIDATE_ACCEPT", 4L, 7, null, null, false, false);
        verifyNoWindowNotice();
        assertAudit(4L, "SUCCESSION_ACCEPT", "SUCCESSION_REQUEST", REQUEST_ID, 4);
        verifyRequestNotice("ACCEPT", true);
        verifyNoInteractions(ownership);
    }

    @ParameterizedTest
    @ValueSource(strings = {"not-accepted", "previous-revision"})
    void twoConfirmationsCannotOpenTheWindowWithoutCandidateConsentToThisRevision(String consentState) {
        when(caller.callerId()).thenReturn(6L);
        request.setCandidateAcceptedRevision(consentState.equals("not-accepted") ? null : 6L);
        readyEvidence();
        recorded.add(approval(7L));

        var response = service.act(CLAN_ID, REQUEST_ID, "confirm", decision("CONFIRM", true, false, null));

        assertThat(response.validConfirmations()).isEqualTo(2);
        assertThat(response.candidateAccepted()).isFalse();
        assertThat(response.status()).isEqualTo("UNDER_REVIEW");
        assertThat(response.windowEndsAt()).isNull();
        assertThat(request.getWindowCouncilKey()).isNull();
        assertStatement("CONFIRM", 6L, 7, null, COUNCIL_KEY, true, false);
        verifyNoWindowNotice();
        assertAudit(6L, "SUCCESSION_CONFIRM", "SUCCESSION_REQUEST", REQUEST_ID, 4);
        verifyRequestNotice("CONFIRM", false);
        verifyNoInteractions(ownership);
    }

    @Test
    void confirmingAgainInTheSameCouncilDoesNotExtendTheObjectionDeadline() {
        when(caller.callerId()).thenReturn(6L);
        Instant originalDeadline = NOW.plus(Duration.ofDays(5));
        objectionWindow(originalDeadline, COUNCIL_KEY);
        readyEvidence();
        recorded.add(approval(6L));
        recorded.add(approval(7L));

        var response = service.act(CLAN_ID, REQUEST_ID, "confirm", decision("CONFIRM", true, false, null));

        assertThat(response.status()).isEqualTo("OBJECTION_WINDOW");
        assertThat(response.validConfirmations()).isEqualTo(2);
        assertThat(response.windowEndsAt()).isEqualTo(originalDeadline);
        assertThat(request.getWindowCouncilKey()).isEqualTo(COUNCIL_KEY);
        assertStatement("CONFIRM", 6L, 7, null, COUNCIL_KEY, true, false);
        verifyNoWindowNotice();
        assertAudit(6L, "SUCCESSION_CONFIRM", "SUCCESSION_REQUEST", REQUEST_ID, 4);
        verifyRequestNotice("CONFIRM", false);
        verifyNoInteractions(ownership);
    }

    @Test
    void currentCouncilReconfirmationRestartsTheWindowForTheFullFourteenDays() {
        when(caller.callerId()).thenReturn(6L);
        objectionWindow(NOW.plus(Duration.ofDays(2)), "previous-council");
        readyEvidence();
        recorded.add(approval(7L));

        var response = service.act(CLAN_ID, REQUEST_ID, "confirm", decision("CONFIRM", true, false, null));

        assertThat(response.status()).isEqualTo("OBJECTION_WINDOW");
        assertThat(response.validConfirmations()).isEqualTo(2);
        assertThat(response.windowEndsAt()).isEqualTo(NOW.plus(Duration.ofDays(14)));
        assertThat(request.getWindowCouncilKey()).isEqualTo(COUNCIL_KEY);
        assertStatement("CONFIRM", 6L, 7, null, COUNCIL_KEY, true, false);
        verifyRequestNotice("WINDOW:7", true);
        verifyRequestNotice("CONFIRM", false);
        assertAudit(6L, "SUCCESSION_CONFIRM", "SUCCESSION_REQUEST", REQUEST_ID, 4);
        verifyNoInteractions(ownership);
    }

    @ParameterizedTest
    @ValueSource(longs = {0L, 1L})
    void objectionsAtOrAfterTheDeadlineCannotReopenTheDispute(long secondsAfterDeadline) {
        objectionWindow(NOW.minusSeconds(secondsAfterDeadline), COUNCIL_KEY);
        ProtectedState before = protectedState();

        assertConflict("SUCCESSION_OBJECTION_WINDOW_ENDED", () -> service.act(CLAN_ID, REQUEST_ID, "object",
                action("Late challenge")));

        assertUnchangedWithoutWrites(before);
    }

    @Test
    void anObjectionImmediatelyBeforeTheDeadlineStopsTheWindow() {
        objectionWindow(NOW.plusNanos(1), COUNCIL_KEY);

        var response = service.act(CLAN_ID, REQUEST_ID, "object", action("Identity evidence is disputed"));

        assertThat(response.status()).isEqualTo("DISPUTED");
        assertThat(response.windowEndsAt()).isNull();
        assertThat(response.completedAt()).isNull();
        assertStatement("OBJECTION", 3L, 7, "Identity evidence is disputed", null, false, false);
        assertAudit(3L, "SUCCESSION_OBJECT", "SUCCESSION_REQUEST", REQUEST_ID, 4);
        verifyRequestNotice("OBJECT", true);
        verifyNoInteractions(ownership);
    }

    @Test
    void anObjectionDuringInitialReviewDoesNotRequireAWaitingWindow() {
        var response = service.act(CLAN_ID, REQUEST_ID, "object", action("Evidence needs clarification"));

        assertThat(response.status()).isEqualTo("DISPUTED");
        assertThat(response.windowEndsAt()).isNull();
        assertStatement("OBJECTION", 3L, 7, "Evidence needs clarification", null, false, false);
        assertAudit(3L, "SUCCESSION_OBJECT", "SUCCESSION_REQUEST", REQUEST_ID, 4);
        verifyRequestNotice("OBJECT", true);
        verifyNoInteractions(ownership);
    }

    @Test
    void aCouncilConfirmationRequiresExplicitEvidenceVerification() {
        when(caller.callerId()).thenReturn(6L);
        ProtectedState before = protectedState();

        assertBadRequest("Evidence and backup circumstances must be explicitly verified", () -> service.act(
                CLAN_ID, REQUEST_ID, "confirm", decision("CONFIRM", false, false, null)));

        assertUnchangedWithoutWrites(before);
    }

    @Test
    void aCouncilRejectionRequiresAReasonBeforeRecordingItsDecision() {
        when(caller.callerId()).thenReturn(6L);
        ProtectedState before = protectedState();

        assertBadRequest("Rejection reason is required", () -> service.act(
                CLAN_ID, REQUEST_ID, "confirm", decision("REJECT", false, false, null)));

        assertUnchangedWithoutWrites(before);
    }

    @Test
    void anUnknownActionCannotRecordAStatementOrChangeTheRequest() {
        ProtectedState before = protectedState();

        assertBadRequest("Unsupported succession action", () -> service.act(CLAN_ID, REQUEST_ID, "approve", action(null)));

        assertUnchangedWithoutWrites(before);
    }

    @Test
    void anOldLeadershipVersionCannotReplaceTheCurrentBranchHead() {
        when(caller.callerId()).thenReturn(1L);
        when(access.member(CLAN_ID, 4L, true)).thenReturn(user(4L));
        ProtectedState before = protectedState();
        SuccessionCommand command = new SuccessionCommand(12, null, null, null, 4L, null, null, false,
                null, null, null, false, false, null);

        assertConflict("VERSION_CONFLICT", () -> service.appointBranchHead(CLAN_ID, BRANCH_ID, command));

        verify(caller).requireOwner(clan);
        assertUnchangedWithoutWrites(before);
    }

    @Test
    void aNoticeFromAnotherClanCannotMarkItsUnderlyingNotificationRead() {
        SuccessionNotice notice = new SuccessionNotice();
        notice.setId(60L);
        notice.setClanId(11L);
        notice.setRecipientUserId(3L);
        notice.setNotificationId(70L);
        Notification notification = Notification.builder().id(70L).status(NotificationStatus.SENT).build();
        when(notices.findById(60L)).thenReturn(Optional.of(notice));
        when(notifications.findById(70L)).thenReturn(Optional.of(notification));
        ProtectedState before = protectedState();

        assertThatThrownBy(() -> service.readNotice(CLAN_ID, 60L))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessage("Notification not found: 60")
                .satisfies(error -> assertBusinessError(error, "RESOURCE_NOT_FOUND", HttpStatus.NOT_FOUND));

        assertThat(notification.getStatus()).isEqualTo(NotificationStatus.SENT);
        verifyNoInteractions(notifications);
        assertUnchangedWithoutWrites(before);
    }

    private void assertUnplannedIntakeCreated(SuccessionRequestResponse response) {
        assertThat(response.id()).isEqualTo(REQUEST_ID);
        assertThat(response.branchId()).isEqualTo(BRANCH_ID);
        assertThat(response.holderUserId()).isEqualTo(2L);
        assertThat(response.candidateUserId()).isEqualTo(9L);
        assertThat(response.requesterUserId()).isEqualTo(3L);
        assertThat(response.planId()).isNull();
        assertThat(response.backupCandidate()).isFalse();
        assertThat(response.revision()).isEqualTo(1);
        assertThat(response.status()).isEqualTo("UNDER_REVIEW");
        assertThat(response.candidateAccepted()).isFalse();
        assertThat(response.windowEndsAt()).isNull();
        assertThat(response.completedAt()).isNull();
        ArgumentCaptor<SuccessionRequest> saved = ArgumentCaptor.forClass(SuccessionRequest.class);
        verify(requests).saveAndFlush(saved.capture());
        assertThat(saved.getValue().getOwnerUserId()).isEqualTo(1L);
        assertThat(saved.getValue().getOwnerVersion()).isEqualTo(11);
        assertThat(saved.getValue().getHolderVersion()).isEqualTo(13);
        assertThat(saved.getValue().getPlanVersion()).isNull();
        verify(access).member(CLAN_ID, 3L, true);
        verify(access).member(CLAN_ID, 9L, true);
        assertAudit(3L, "SUCCESSION_REQUEST_OPEN", "SUCCESSION_REQUEST", REQUEST_ID, 0);
        verify(noticeWriter).write(CLAN_ID, "REQUEST", REQUEST_ID, 0, "OPEN", Set.of(2L, 3L, 6L, 7L, 9L), false);
        verify(plans, never()).saveAndFlush(any());
        verify(plans, never()).flush();
        verify(statements, never()).save(any());
        verifyNoInteractions(ownership, em);
    }

    private void readyEvidence() {
        SuccessionEvidence proof = new SuccessionEvidence();
        proof.setId(80L);
        proof.setRequestId(REQUEST_ID);
        proof.setUploaderUserId(3L);
        proof.setState("READY");
        when(evidence.findByRequestIdOrderById(REQUEST_ID)).thenReturn(List.of(proof));
    }

    private void objectionWindow(Instant deadline, String councilKey) {
        request.setStatus("OBJECTION_WINDOW");
        request.setWindowEndsAt(deadline);
        request.setWindowCouncilKey(councilKey);
    }

    private SuccessionStatement approval(long actor) {
        SuccessionStatement statement = new SuccessionStatement();
        statement.setRequestId(REQUEST_ID);
        statement.setRevision(7);
        statement.setActorUserId(actor);
        statement.setKind("CONFIRM");
        statement.setAuthorityKey(COUNCIL_KEY);
        statement.setEvidenceVerified(true);
        return statement;
    }

    private void assertStatement(String kind, long actor, long revision, String reason, String authorityKey,
            boolean evidenceVerified, boolean backupVerified) {
        ArgumentCaptor<SuccessionStatement> saved = ArgumentCaptor.forClass(SuccessionStatement.class);
        verify(statements).save(saved.capture());
        SuccessionStatement actual = saved.getValue();
        assertThat(actual.getRequestId()).isEqualTo(REQUEST_ID);
        assertThat(actual.getRevision()).isEqualTo(revision);
        assertThat(actual.getActorUserId()).isEqualTo(actor);
        assertThat(actual.getKind()).isEqualTo(kind);
        assertThat(actual.getReason()).isEqualTo(reason);
        assertThat(actual.getAuthorityKey()).isEqualTo(authorityKey);
        assertThat(actual.isEvidenceVerified()).isEqualTo(evidenceVerified);
        assertThat(actual.isBackupVerified()).isEqualTo(backupVerified);
    }

    private void assertAudit(long actor, String action, String entityType, Long entityId, long version) {
        ArgumentCaptor<AuditEntry> entry = ArgumentCaptor.forClass(AuditEntry.class);
        verify(audit).append(entry.capture());
        assertThat(entry.getValue().actorId()).isEqualTo(actor);
        assertThat(entry.getValue().action()).isEqualTo(action);
        assertThat(entry.getValue().entityType()).isEqualTo(entityType);
        assertThat(entry.getValue().entityId()).isEqualTo(entityId);
        assertThat(entry.getValue().metadata()).isEqualTo(Map.of("clanId", CLAN_ID, "version", version));
    }

    private void verifyScopeInvalidation() {
        verify(em).createQuery("update SuccessionRequest r set r.status='INVALIDATED', r.version=r.version+1 "
                + "where r.clanId=:clan and r.scopeKey=:scope and r.status in ('UNDER_REVIEW','OBJECTION_WINDOW','DISPUTED') "
                + "and (:except is null or r.id<>:except)");
        verify(update).setParameter("clan", CLAN_ID);
        verify(update).setParameter("scope", SCOPE);
        verify(update).setParameter("except", null);
        verify(update).executeUpdate();
    }

    private void verifyRequestNotice(String action, boolean allMembers) {
        verify(noticeWriter).write(CLAN_ID, "REQUEST", REQUEST_ID, 4, action, Set.of(2L, 3L, 4L, 6L, 7L), allMembers);
    }

    private void verifyNoWindowNotice() {
        verify(noticeWriter, never()).write(eq(CLAN_ID), eq("REQUEST"), eq(REQUEST_ID), eq(4L),
                eq("WINDOW:7"), any(), eq(true));
    }

    private void assertUnchangedWithoutWrites(ProtectedState before) {
        assertThat(protectedState()).isEqualTo(before);
        verify(plans, never()).saveAndFlush(any());
        verify(plans, never()).flush();
        verify(requests, never()).saveAndFlush(any());
        verify(requests, never()).flush();
        verify(statements, never()).save(any());
        verify(statements, never()).flush();
        verifyNoInteractions(ownership, noticeWriter, audit, em);
    }

    private void assertConflict(String code, Runnable action) {
        assertThatThrownBy(action::run).isInstanceOf(BusinessException.class)
                .satisfies(error -> assertBusinessError(error, code, HttpStatus.CONFLICT));
    }

    private void assertMissingPlan(Long id, Runnable action) {
        assertThatThrownBy(action::run).isInstanceOf(ResourceNotFoundException.class)
                .hasMessage("Succession plan not found: " + id)
                .satisfies(error -> assertBusinessError(error, "RESOURCE_NOT_FOUND", HttpStatus.NOT_FOUND));
    }

    private void assertDenied(String message, Runnable action) {
        assertThatThrownBy(action::run).isInstanceOf(AccessDeniedException.class).hasMessage(message)
                .satisfies(error -> assertBusinessError(error, "ACCESS_DENIED", HttpStatus.FORBIDDEN));
    }

    private void assertBadRequest(String message, Runnable action) {
        assertThatThrownBy(action::run).isInstanceOf(BadRequestException.class).hasMessage(message)
                .satisfies(error -> assertBusinessError(error, "BAD_REQUEST", HttpStatus.BAD_REQUEST));
    }

    private void assertBusinessError(Throwable error, String code, HttpStatus status) {
        BusinessException business = (BusinessException) error;
        assertThat(business.getErrorCode()).isEqualTo(code);
        assertThat(business.getHttpStatus()).isEqualTo(status);
    }

    private SuccessionCommand designation(long version, Long primary, Long backup) {
        return new SuccessionCommand(version, BRANCH_ID, primary, backup, null, null, null, false,
                null, null, null, false, false, null);
    }

    private SuccessionCommand consent(String choice, boolean accept) {
        return new SuccessionCommand(6, BRANCH_ID, null, null, null, null, choice, accept,
                null, null, null, false, false, null);
    }

    private SuccessionCommand intake(Long candidate, Long designationId) {
        return new SuccessionCommand(0, BRANCH_ID, null, null, candidate, designationId, null, false,
                "UNREACHABLE", "The holder has not responded to the family", null, false, false, null);
    }

    private SuccessionCommand amendment() {
        return new SuccessionCommand(4, null, null, null, null, null, null, false,
                "OTHER", "Updated supporting circumstances", null, false, false, null);
    }

    private SuccessionCommand action(String reason) {
        return new SuccessionCommand(4, null, null, null, null, null, null, false,
                null, null, null, false, false, reason);
    }

    private SuccessionCommand decision(String decision, boolean verified, boolean backupVerified, String reason) {
        return new SuccessionCommand(4, null, null, null, null, null, null, false,
                null, null, decision, verified, backupVerified, reason);
    }

    private static User user(Long id) {
        return User.builder().id(id).status(UserStatus.ACTIVE).emailVerified(true).build();
    }

    private ProtectedState protectedState() {
        PlanState planState = new PlanState(plan.getId(), plan.getVersion(), plan.getRevision(), plan.getHolderUserId(),
                plan.getHolderVersion(), plan.getPrimaryUserId(), plan.getBackupUserId(), plan.getPrimaryAcceptedRevision(),
                plan.getBackupAcceptedRevision(), plan.isRevoked(), plan.getUpdatedAt());
        RequestState requestState = new RequestState(request.getVersion(), request.getRevision(), request.getStatus(),
                request.getTriggerType(), request.getDescription(), request.getCandidateAcceptedRevision(), request.getWindowEndsAt(),
                request.getWindowCouncilKey(), request.getCompletedAt(), request.getUpdatedAt());
        return new ProtectedState(planState, requestState, authorityState());
    }

    private AuthorityState authorityState() {
        return new AuthorityState(clan.getOwner().getId(), clan.getOwnershipVersion(),
                branch.getHeadUser() == null ? null : branch.getHeadUser().getId(), branch.getLeadershipVersion(),
                branch.getUpdatedAt(), tree.getUpdatedAt());
    }

    private record ProtectedState(PlanState plan, RequestState request, AuthorityState authority) {}

    private record PlanState(Long id, long version, long revision, Long holder, long holderVersion,
            Long primary, Long backup, Long primaryConsent, Long backupConsent, boolean revoked, LocalDateTime updatedAt) {}

    private record RequestState(long version, long revision, String status, String trigger, String description,
            Long acceptedRevision, Instant deadline, String councilKey, Instant completedAt, LocalDateTime updatedAt) {}

    private record AuthorityState(Long ownerId, long ownershipVersion, Long headId, long leadershipVersion,
            LocalDateTime branchUpdatedAt, LocalDateTime treeUpdatedAt) {}
}

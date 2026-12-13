package com.company.project.module.clan.service.impl;

import com.company.project.common.exception.AccessDeniedException;
import com.company.project.common.exception.BadRequestException;
import com.company.project.common.exception.BusinessException;
import com.company.project.module.audit.service.AuditLogService;
import com.company.project.module.clan.dto.request.SuccessionCommand;
import com.company.project.module.clan.entity.Clan;
import com.company.project.module.clan.entity.SuccessionPlan;
import com.company.project.module.clan.entity.SuccessionRequest;
import com.company.project.module.clan.entity.SuccessionStatement;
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
import com.company.project.module.notification.repository.NotificationRepository;
import com.company.project.module.user.entity.User;
import com.company.project.module.user.repository.UserRepository;
import jakarta.persistence.EntityManager;
import jakarta.persistence.Query;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.RETURNS_SELF;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/** Decision unit tests; transaction ownership and council persistence are covered by integration tests. */
class SuccessionDecisionBoundaryTest {
    private final SuccessionAccess access = mock(SuccessionAccess.class);
    private final SuccessionRequests contexts = mock(SuccessionRequests.class);
    private final ClanAuthorization caller = mock(ClanAuthorization.class);
    private final SuccessionPlanRepository plans = mock(SuccessionPlanRepository.class);
    private final SuccessionRequestRepository requests = mock(SuccessionRequestRepository.class);
    private final SuccessionStatementRepository statements = mock(SuccessionStatementRepository.class);
    private final SuccessionEvidenceRepository evidence = mock(SuccessionEvidenceRepository.class);
    private final ClanOwnershipWriter ownership = mock(ClanOwnershipWriter.class);
    private final EntityManager em = mock(EntityManager.class);
    private final Instant now = Instant.parse("2026-12-01T00:00:00Z");
    private final SuccessionServiceImpl service = new SuccessionServiceImpl(access, contexts, caller, plans, requests,
            statements, evidence, mock(SuccessionNoticeRepository.class), mock(NotificationRepository.class),
            mock(UserRepository.class), mock(ClanMembershipRepository.class), ownership,
            mock(SuccessionNoticeWriter.class), mock(SuccessionMapper.class), mock(AuditLogService.class), em,
            Clock.fixed(now, ZoneOffset.UTC));
    private final Clan clan = Clan.builder().id(10L).owner(User.builder().id(1L).build()).build();
    private final SuccessionRequest request = new SuccessionRequest();
    private final SuccessionPlan plan = new SuccessionPlan();

    @BeforeEach
    void setup() {
        when(access.clan(10L, true)).thenReturn(clan);
        when(access.clan(10L, false)).thenReturn(clan);
        when(access.holder(clan, null)).thenReturn(1L);
        when(caller.callerId()).thenReturn(3L);
        var council = new SuccessionAccess.Council(Set.of(1L, 4L, 5L, 6L), "reviewed-council");
        when(access.council(10L)).thenReturn(council);
        when(access.lockedCouncil(10L)).thenReturn(council);
        request.setId(20L);
        request.setClanId(10L);
        request.setScopeKey("CLAN_OWNER");
        request.setRequesterUserId(2L);
        request.setHolderUserId(1L);
        request.setCandidateUserId(3L);
        request.setRevision(7);
        request.setCandidateAcceptedRevision(7L);
        request.setStatus("OBJECTION_WINDOW");
        request.setWindowEndsAt(now.minusSeconds(1));
        request.setWindowCouncilKey("reviewed-council");
        when(contexts.find(10L, 20L, true)).thenReturn(request);
        when(contexts.current(request, clan)).thenReturn(true);
        plan.setId(30L);
        plan.setClanId(10L);
        plan.setHolderUserId(1L);
        plan.setPrimaryUserId(3L);
        plan.setBackupUserId(8L);
        plan.setRevision(9);
        when(plans.findByClanIdAndScopeKey(10L, "CLAN_OWNER")).thenReturn(Optional.of(plan));
    }

    @ParameterizedTest
    @ValueSource(strings = {"revision", "kind", "outsider", "authority", "participant", "evidence", "backup", "rejection", "candidate", "council"})
    void transferNeedsTwoCurrentIndependentVerifiedConfirmations(String stale) {
        var a = approval(4L);
        var b = approval(5L);
        List<SuccessionStatement> decisions = List.of(a, b);
        switch (stale) {
            case "revision" -> b.setRevision(6);
            case "kind" -> b.setKind("OBJECTION");
            case "outsider" -> b.setActorUserId(99L);
            case "authority" -> b.setAuthorityKey("old-council");
            case "participant" -> b.setActorUserId(1L);
            case "evidence" -> b.setEvidenceVerified(false);
            case "backup" -> {
                request.setBackupCandidate(true);
                b.setBackupVerified(false);
            }
            case "rejection" -> {
                var reject = approval(6L);
                reject.setKind("REJECT");
                decisions = List.of(a, b, reject);
            }
            case "candidate" -> request.setCandidateAcceptedRevision(6L);
            case "council" -> request.setWindowCouncilKey("old-council");
            default -> throw new IllegalArgumentException(stale);
        }
        when(statements.findByRequestIdOrderById(20L)).thenReturn(decisions);
        assertConflict("SUCCESSION_CONFIRMATIONS_STALE", () -> service.act(10L, 20L, "execute", command(0, null, null)));
        assertThat(request.getStatus()).isEqualTo("OBJECTION_WINDOW");
        verifyNoInteractions(ownership);
        verify(requests, never()).flush();
    }

    @Test
    void newerCouncilDecisionSupersedesAnEarlierRejectionByTheSameActor() {
        var previous = approval(4L);
        previous.setKind("REJECT");
        when(statements.findByRequestIdOrderById(20L)).thenReturn(List.of(previous, approval(4L), approval(5L)));
        service.act(10L, 20L, "execute", command(0, null, null));
        assertThat(request.getStatus()).isEqualTo("COMPLETED");
        assertThat(request.getCompletedAt()).isEqualTo(now);
        verify(ownership).transfer(clan, 3L, 3L, 20L);
        verify(requests).flush();
    }

    @ParameterizedTest
    @ValueSource(strings = {"status", "missing-deadline", "future-deadline"})
    void transferCannotCompleteBeforeItsObjectionWindowEnds(String state) {
        if (state.equals("status")) {
            request.setStatus("UNDER_REVIEW");
        } else {
            request.setWindowEndsAt(state.equals("missing-deadline") ? null : now.plusSeconds(1));
        }
        assertConflict("SUCCESSION_WAITING_PERIOD", () -> service.act(10L, 20L, "execute", command(0, null, null)));
        verifyNoInteractions(ownership);
    }

    @ParameterizedTest
    @ValueSource(strings = {"accept", "execute", "cancel"})
    void outsidersCannotActForParticipants(String action) {
        when(caller.callerId()).thenReturn(99L);
        assertThatThrownBy(() -> service.act(10L, 20L, action, command(0, null, null)))
                .isInstanceOf(AccessDeniedException.class);
        verifyNoInteractions(ownership);
        verify(requests, never()).flush();
    }

    @ParameterizedTest
    @ValueSource(strings = {"revoked", "holder", "holder-version"})
    void aNomineeCannotAcceptAPlanAfterItsHolderContextChanges(String changed) {
        switch (changed) {
            case "revoked" -> plan.setRevoked(true);
            case "holder" -> plan.setHolderUserId(99L);
            case "holder-version" -> plan.setHolderVersion(1);
            default -> throw new IllegalArgumentException(changed);
        }
        assertConflict("SUCCESSION_PLAN_STALE", () -> service.acceptPlan(10L, command(0, null, null)));
        assertThat(plan.getPrimaryAcceptedRevision()).isNull();
        verify(plans, never()).flush();
    }

    @ParameterizedTest
    @ValueSource(strings = {"primary-holder", "backup-holder", "same-nominees"})
    void configurationRequiresThreeDistinctPeople(String duplicate) {
        when(caller.callerId()).thenReturn(1L);
        Long primary = duplicate.equals("primary-holder") ? 1L : 3L;
        Long backup = duplicate.equals("backup-holder") ? 1L : 3L;
        assertThatThrownBy(() -> service.configure(10L, command(0, primary, backup)))
                .isInstanceOf(BadRequestException.class);
        verifyNoInteractions(ownership);
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void nomineeAcceptanceAndWithdrawalAffectOnlyTheSelectedRevision(boolean accept) {
        Query update = mock(Query.class, RETURNS_SELF);
        when(em.createQuery(anyString())).thenReturn(update);
        plan.setBackupAcceptedRevision(9L);
        var command = new SuccessionCommand(0, null, null, null, null, null, "PRIMARY", accept,
                null, null, null, false, false, null);
        service.acceptPlan(10L, command);
        assertThat(plan.getPrimaryAcceptedRevision()).isEqualTo(accept ? 9L : null);
        assertThat(plan.getBackupAcceptedRevision()).isEqualTo(9L);
        verify(plans).flush();
    }

    private SuccessionStatement approval(long actor) {
        var result = new SuccessionStatement();
        result.setActorUserId(actor);
        result.setRevision(7);
        result.setKind("CONFIRM");
        result.setAuthorityKey("reviewed-council");
        result.setEvidenceVerified(true);
        result.setBackupVerified(true);
        return result;
    }

    private SuccessionCommand command(long version, Long primary, Long backup) {
        return new SuccessionCommand(version, null, primary, backup, null, null, "PRIMARY", true,
                null, null, null, false, false, null);
    }

    private void assertConflict(String code, Runnable action) {
        assertThatThrownBy(action::run).isInstanceOf(BusinessException.class)
                .satisfies(error -> assertThat(((BusinessException) error).getErrorCode()).isEqualTo(code));
    }
}

package com.company.project.module.clan.service;

import com.company.project.common.exception.BusinessException;
import com.company.project.common.exception.ValidationException;
import com.company.project.module.audit.service.AuditLogService;
import com.company.project.module.clan.dto.request.CommitteeAppointmentRequest;
import com.company.project.module.clan.dto.request.CreateCommitteeTermRequest;
import com.company.project.module.clan.entity.Clan;
import com.company.project.module.clan.entity.ClanCommitteeMembership;
import com.company.project.module.clan.entity.ClanCommitteeTerm;
import com.company.project.module.clan.enums.ClanTermStatus;
import com.company.project.module.clan.enums.CommitteePosition;
import com.company.project.module.clan.repository.ClanCommitteeMembershipRepository;
import com.company.project.module.clan.repository.ClanCommitteeTermRepository;
import com.company.project.module.clan.repository.ClanMembershipRepository;
import com.company.project.module.clan.repository.ClanRepository;
import com.company.project.module.familytree.entity.FamilyMember;
import com.company.project.module.familytree.enums.LifeStatus;
import com.company.project.module.familytree.repository.FamilyMemberRepository;
import com.company.project.module.familytree.repository.MemberAccountLinkRepository;
import com.company.project.module.user.entity.User;
import com.company.project.module.user.repository.UserRepository;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class CommitteeTermDecisionBoundaryTest {
    private final ClanRepository clans = mock(ClanRepository.class);
    private final ClanCommitteeTermRepository terms = mock(ClanCommitteeTermRepository.class);
    private final ClanCommitteeMembershipRepository appointments = mock(ClanCommitteeMembershipRepository.class);
    private final FamilyMemberRepository people = mock(FamilyMemberRepository.class);
    private final ClanAuthorization auth = mock(ClanAuthorization.class);
    private final AuditLogService audit = mock(AuditLogService.class);
    private final CommitteeTermService service = new CommitteeTermService(clans, mock(ClanMembershipRepository.class),
            terms, appointments, people, mock(MemberAccountLinkRepository.class), mock(UserRepository.class), auth, audit);
    private final LocalDate today = LocalDate.now();
    private final User owner = User.builder().id(1L).build();
    private final Clan clan = Clan.builder().id(10L).owner(owner).build();
    private ClanCommitteeTerm term;
    private FamilyMember person;

    @BeforeEach
    void setup() {
        term = ClanCommitteeTerm.builder().id(20L).clan(clan).termName("Synthetic term").status(ClanTermStatus.DRAFT)
                .termStartDate(today.minusDays(30)).termEndDate(today.plusDays(30)).build();
        person = FamilyMember.builder().id(30L).fullName("Synthetic committee member").lifeStatus(LifeStatus.ALIVE).build();
        when(clans.lockId(10L)).thenReturn(Optional.of(10L));
        when(clans.findById(10L)).thenReturn(Optional.of(clan));
        when(terms.findById(20L)).thenReturn(Optional.of(term));
        when(auth.callerId()).thenReturn(1L);
        when(people.findByIdAndFamilyTreeClanId(30L, 10L)).thenReturn(Optional.of(person));
        when(terms.saveAndFlush(any())).thenAnswer(call -> {
            ClanCommitteeTerm row = call.getArgument(0);
            row.setId(20L);
            return row;
        });
        when(appointments.saveAndFlush(any())).thenAnswer(call -> {
            ClanCommitteeMembership row = call.getArgument(0);
            row.setId(40L);
            return row;
        });
    }

    @ParameterizedTest
    @ValueSource(strings = {"reversed-period", "future-history"})
    void creationRejectsReversedPeriodsAndHistoricalTermsThatEndInTheFuture(String defect) {
        assertThatThrownBy(() -> service.create(10L, new CreateCommitteeTermRequest("Synthetic",
                today, defect.equals("reversed-period") ? today.minusDays(1) : today.plusDays(1), null,
                defect.equals("future-history")))).isInstanceOf(ValidationException.class);
        verify(terms, never()).saveAndFlush(any());
        verify(audit, never()).append(any());
    }

    @ParameterizedTest
    @CsvSource({"false,true,DRAFT", "true,false,PAST"})
    void validCreationTrimsOptionalDescriptionAndAssignsTheRequestedTermKind(boolean historical,
            boolean description, ClanTermStatus expected) {
        var result = service.create(10L, new CreateCommitteeTermRequest("  Synthetic term  ", today.minusDays(2),
                today, description ? "  Synthetic description  " : null, historical));
        assertThat(result.termName()).isEqualTo("Synthetic term");
        assertThat(result.status()).isEqualTo(expected);
        assertThat(result.description()).isEqualTo(description ? "Synthetic description" : null);
        verify(auth).requireOwner(clan);
        verify(audit).append(any());
    }

    @ParameterizedTest
    @ValueSource(strings = {"past", "current", "other-current", "future-period", "past-period", "no-head", "two-heads", "head-not-started", "head-ended"})
    void activationRequiresADraftInItsCurrentPeriodWithExactlyOneActiveHead(String defect) {
        switch (defect) {
            case "past" -> term.setStatus(ClanTermStatus.PAST);
            case "current" -> term.setStatus(ClanTermStatus.CURRENT);
            case "other-current" -> when(terms.existsByClanIdAndStatus(10L, ClanTermStatus.CURRENT)).thenReturn(true);
            case "future-period" -> term.setTermStartDate(today.plusDays(1));
            case "past-period" -> term.setTermEndDate(today.minusDays(1));
            case "two-heads" -> when(appointments.findByTermId(20L)).thenReturn(List.of(appointment(40, today, null), appointment(41, today, today)));
            case "head-not-started" -> when(appointments.findByTermId(20L)).thenReturn(List.of(appointment(40, today.plusDays(1), null)));
            case "head-ended" -> when(appointments.findByTermId(20L)).thenReturn(List.of(appointment(40, today.minusDays(2), today.minusDays(1))));
            default -> { }
        }
        if (defect.endsWith("period")) {
            assertThatThrownBy(() -> service.activate(10L, 20L)).isInstanceOf(ValidationException.class);
        } else {
            conflict(() -> service.activate(10L, 20L));
        }
        verify(terms, never()).saveAndFlush(any());
        verify(audit, never()).append(any());
    }

    @ParameterizedTest
    @ValueSource(strings = {"open-head", "head-ends-today", "head-ends-later"})
    void activationTreatsBothAppointmentEndpointsAsInclusive(String boundary) {
        var head = appointment(40, today, boundary.equals("open-head") ? null : boundary.equals("head-ends-today") ? today : today.plusDays(1));
        var member = appointment(41, today, null);
        member.setPosition(CommitteePosition.MEMBER);
        when(appointments.findByTermId(20L)).thenReturn(List.of(head, member));
        assertThat(service.activate(10L, 20L).status()).isEqualTo(ClanTermStatus.CURRENT);
        verify(terms).saveAndFlush(term);
        verify(audit).append(any());
    }

    @ParameterizedTest
    @ValueSource(strings = {"historical-open", "title-null", "title-blank", "start-before", "end-after", "end-before", "archived", "erasure", "removed", "deceased"})
    void appointingRejectsUnavailablePeopleInvalidPeriodsAndIncompleteCustomTitles(String defect) {
        if (defect.equals("historical-open")) {
            term.setStatus(ClanTermStatus.PAST);
        } else if (defect.equals("archived")) {
            person.setArchived(true);
        } else if (defect.equals("erasure")) {
            person.setErasurePending(true);
        } else if (defect.equals("removed")) {
            person.setDirectIdentifiersRemoved(true);
        } else if (defect.equals("deceased")) {
            person.setLifeStatus(LifeStatus.DECEASED);
        }
        var request = new CommitteeAppointmentRequest(30L, null,
                defect.startsWith("title") ? CommitteePosition.OTHER : CommitteePosition.MEMBER,
                defect.equals("title-blank") ? "  " : null,
                defect.equals("start-before") ? term.getTermStartDate().minusDays(1) : today,
                defect.equals("historical-open") ? null : defect.equals("end-after") ? term.getTermEndDate().plusDays(1)
                        : defect.equals("end-before") ? today.minusDays(1) : today.plusDays(1));
        assertThatThrownBy(() -> service.appoint(10L, 20L, request)).isInstanceOf(ValidationException.class);
        verify(appointments, never()).saveAndFlush(any());
        verify(audit, never()).append(any());
    }

    @ParameterizedTest
    @CsvSource({"true,MEMBER", "false,OTHER"})
    void historicalDeceasedPeopleAndValidCustomTitlesRemainRepresentable(boolean historical, CommitteePosition position) {
        if (historical) {
            term.setStatus(ClanTermStatus.PAST);
            person.setLifeStatus(LifeStatus.DECEASED);
        }
        service.appoint(10L, 20L, new CommitteeAppointmentRequest(30L, null, position,
                position == CommitteePosition.OTHER ? "  Synthetic custom title  " : null, today.minusDays(2), today));
        var saved = ArgumentCaptor.forClass(ClanCommitteeMembership.class);
        verify(appointments).saveAndFlush(saved.capture());
        assertThat(saved.getValue().getFamilyMember()).isSameAs(person);
        assertThat(saved.getValue().getCustomPositionTitle()).isEqualTo(position == CommitteePosition.OTHER ? "Synthetic custom title" : null);
        assertThat(saved.getValue().getStartDate()).isEqualTo(today.minusDays(2));
        assertThat(saved.getValue().getEndDate()).isEqualTo(today);
        verify(audit).append(any());
    }

    @ParameterizedTest
    @ValueSource(strings = {"not-current", "before-term", "future-end", "future-appointment"})
    void closingCannotDiscardFutureAppointmentsOrUseAnInvalidClosingDate(String defect) {
        term.setStatus(defect.equals("not-current") ? ClanTermStatus.DRAFT : ClanTermStatus.CURRENT);
        if (defect.equals("future-appointment")) {
            when(appointments.findByTermId(20L)).thenReturn(List.of(appointment(40, today.plusDays(1), null)));
        }
        LocalDate end = defect.equals("before-term") ? term.getTermStartDate().minusDays(1) : defect.equals("future-end") ? today.plusDays(1) : today;
        if (defect.equals("not-current")) {
            conflict(() -> service.close(10L, 20L, end));
        } else {
            assertThatThrownBy(() -> service.close(10L, 20L, end)).isInstanceOf(ValidationException.class);
        }
        verify(terms, never()).saveAndFlush(any());
    }

    @ParameterizedTest
    @ValueSource(strings = {"open", "later", "earlier"})
    void closingBoundsOpenAppointmentsAndRetainsEarlierRecordedEndings(String boundary) {
        term.setStatus(ClanTermStatus.CURRENT);
        var row = appointment(40, today.minusDays(10), boundary.equals("open") ? null : boundary.equals("later") ? today.plusDays(1) : today.minusDays(2));
        when(appointments.findByTermId(20L)).thenReturn(List.of(row));
        var response = service.close(10L, 20L, today);
        assertThat(response.status()).isEqualTo(ClanTermStatus.PAST);
        assertThat(response.termEndDate()).isEqualTo(today);
        assertThat(row.getEndDate()).isEqualTo(boundary.equals("earlier") ? today.minusDays(2) : today);
    }

    @ParameterizedTest
    @ValueSource(strings = {"past-term", "before-start", "after-term", "current-future", "same-end", "later-end"})
    void endingAnAppointmentCannotRewriteHistoryOrExtendAnAlreadyRecordedEnd(String defect) {
        term.setStatus(defect.equals("past-term") ? ClanTermStatus.PAST : defect.equals("current-future") ? ClanTermStatus.CURRENT : ClanTermStatus.DRAFT);
        var row = appointment(40, today.minusDays(1), defect.endsWith("end") ? today : null);
        when(appointments.findById(40L)).thenReturn(Optional.of(row));
        LocalDate end = defect.equals("before-start") ? today.minusDays(2) : defect.equals("after-term") ? term.getTermEndDate().plusDays(1)
                : defect.equals("current-future") || defect.equals("later-end") ? today.plusDays(1) : today;
        if (defect.equals("past-term") || defect.endsWith("end")) {
            conflict(() -> service.endAppointment(10L, 20L, 40L, end));
        } else {
            assertThatThrownBy(() -> service.endAppointment(10L, 20L, 40L, end)).isInstanceOf(ValidationException.class);
        }
        verify(audit, never()).append(any());
    }

    @ParameterizedTest
    @EnumSource(value = ClanTermStatus.class, names = {"DRAFT", "CURRENT"})
    void anAppointmentMayBeShortenedWithinItsEditableTerm(ClanTermStatus status) {
        term.setStatus(status);
        var row = appointment(40, today.minusDays(10), today.plusDays(10));
        when(appointments.findById(40L)).thenReturn(Optional.of(row));
        service.endAppointment(10L, 20L, 40L, today);
        assertThat(row.getEndDate()).isEqualTo(today);
        verify(audit).append(any());
    }

    private ClanCommitteeMembership appointment(long id, LocalDate start, LocalDate end) {
        return ClanCommitteeMembership.builder().id(id).term(term).familyMember(person).position(CommitteePosition.CLAN_HEAD)
                .startDate(start).endDate(end).build();
    }

    private void conflict(Runnable command) {
        assertThatThrownBy(command::run).isInstanceOf(BusinessException.class)
                .satisfies(error -> assertThat(((BusinessException) error).getErrorCode()).isEqualTo("COMMITTEE_TERM_CONFLICT"));
    }
}

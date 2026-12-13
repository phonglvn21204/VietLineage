package com.company.project.module.clan.support;

import com.company.project.common.exception.AccessDeniedException;
import com.company.project.common.exception.ResourceNotFoundException;
import com.company.project.module.clan.entity.Clan;
import com.company.project.module.clan.entity.ClanCommitteeMembership;
import com.company.project.module.clan.entity.ClanCommitteeTerm;
import com.company.project.module.clan.entity.ClanMembership;
import com.company.project.module.clan.enums.ClanTermStatus;
import com.company.project.module.clan.enums.CommitteePosition;
import com.company.project.module.clan.enums.MembershipStatus;
import com.company.project.module.clan.repository.ClanCommitteeMembershipRepository;
import com.company.project.module.clan.repository.ClanCommitteeTermRepository;
import com.company.project.module.clan.repository.ClanMembershipRepository;
import com.company.project.module.clan.repository.ClanRepository;
import com.company.project.module.clan.service.ClanAuthorization;
import com.company.project.module.familytree.entity.FamilyBranch;
import com.company.project.module.familytree.entity.FamilyMember;
import com.company.project.module.familytree.entity.FamilyTree;
import com.company.project.module.familytree.entity.MemberAccountLink;
import com.company.project.module.familytree.enums.AccountLinkStatus;
import com.company.project.module.familytree.enums.BranchStatus;
import com.company.project.module.familytree.enums.LifeStatus;
import com.company.project.module.familytree.repository.FamilyBranchRepository;
import com.company.project.module.user.entity.User;
import com.company.project.module.user.enums.UserStatus;
import com.company.project.module.user.repository.UserRepository;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import jakarta.persistence.TypedQuery;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.RETURNS_SELF;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/** Authority decisions on refreshed facts; mocked refreshes do not prove database locking or races. */
class SuccessionCouncilBoundaryTest {
    private final ClanRepository clans = mock(ClanRepository.class);
    private final ClanMembershipRepository memberships = mock(ClanMembershipRepository.class);
    private final UserRepository users = mock(UserRepository.class);
    private final FamilyBranchRepository branches = mock(FamilyBranchRepository.class);
    private final ClanCommitteeTermRepository terms = mock(ClanCommitteeTermRepository.class);
    private final ClanCommitteeMembershipRepository appointments = mock(ClanCommitteeMembershipRepository.class);
    private final ClanAuthorization caller = mock(ClanAuthorization.class);
    private final EntityManager em = mock(EntityManager.class);
    private final SuccessionAccess access = new SuccessionAccess(clans, memberships, users, branches,
            terms, appointments, caller, em, Clock.fixed(Instant.parse("2026-12-01T00:00:00Z"), ZoneOffset.UTC));
    private final LocalDate today = LocalDate.of(2026, 12, 1);
    private Clan clan;
    private FamilyTree tree;
    private ClanCommitteeTerm term;
    private ClanCommitteeMembership appointment;
    private User candidate;
    private FamilyMember person;
    private ClanMembership membership;
    private MemberAccountLink link;
    private TypedQuery<MemberAccountLink> query;

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setup() {
        candidate = User.builder().id(3L).status(UserStatus.ACTIVE).emailVerified(true).build();
        clan = Clan.builder().id(10L).owner(User.builder().id(1L).build()).build();
        tree = FamilyTree.builder().id(11L).clan(clan).build();
        person = FamilyMember.builder().id(4L).familyTree(tree).lifeStatus(LifeStatus.ALIVE).build();
        term = ClanCommitteeTerm.builder().id(20L).clan(clan).termName("Synthetic council")
                .termStartDate(today.minusDays(1)).termEndDate(today.plusDays(1)).status(ClanTermStatus.CURRENT).build();
        appointment = ClanCommitteeMembership.builder().id(30L).term(term).user(candidate).familyMember(person)
                .position(CommitteePosition.MEMBER).startDate(today.minusDays(1)).build();
        membership = ClanMembership.builder().id(40L).clan(clan).user(candidate).status(MembershipStatus.ACTIVE).build();
        link = MemberAccountLink.builder().id(50L).familyTree(tree).member(person).targetUser(candidate)
                .proposedBy(clan.getOwner()).confirmedUser(candidate).confirmedMember(person)
                .status(AccountLinkStatus.CONFIRMED).build();
        when(terms.findByClanIdAndStatus(10L, ClanTermStatus.CURRENT)).thenReturn(Optional.of(term));
        when(appointments.findByTermId(20L)).thenReturn(List.of(appointment));
        when(memberships.findByUserIdAndClanId(3L, 10L)).thenReturn(Optional.of(membership));
        when(users.findById(3L)).thenReturn(Optional.of(candidate));
        query = mock(TypedQuery.class, RETURNS_SELF);
        when(query.getResultList()).thenAnswer(call -> List.of(link));
        when(em.createQuery(anyString(), eq(MemberAccountLink.class))).thenReturn(query);
    }

    @ParameterizedTest
    @ValueSource(strings = {"no-start", "no-end", "not-started", "ended"})
    void aCurrentTermLabelCannotOverrideItsExplicitDatePeriod(String defect) {
        switch (defect) {
            case "no-start" -> term.setTermStartDate(null);
            case "no-end" -> term.setTermEndDate(null);
            case "not-started" -> term.setTermStartDate(today.plusDays(1));
            case "ended" -> term.setTermEndDate(today.minusDays(1));
            default -> throw new IllegalArgumentException(defect);
        }
        var council = access.lockedCouncil(10L);
        assertThat(council.userIds()).isEmpty();
        verify(appointments, never()).findByTermId(20L);
        verifyNoInteractions(em);
    }

    @ParameterizedTest
    @ValueSource(strings = {"no-user", "inactive-user", "unverified", "no-start", "future-start", "ended",
            "archived", "erasure", "removed", "merged", "deceased"})
    void currentCouncilExcludesUnavailableUsersAppointmentsAndProfiles(String defect) {
        switch (defect) {
            case "no-user" -> appointment.setUser(null);
            case "inactive-user" -> candidate.setStatus(UserStatus.INACTIVE);
            case "unverified" -> candidate.setEmailVerified(false);
            case "no-start" -> appointment.setStartDate(null);
            case "future-start" -> appointment.setStartDate(today.plusDays(1));
            case "ended" -> appointment.setEndDate(today.minusDays(1));
            case "archived" -> person.setArchived(true);
            case "erasure" -> person.setErasurePending(true);
            case "removed" -> person.setDirectIdentifiersRemoved(true);
            case "merged" -> person.setMergedInto(FamilyMember.builder().id(99L).build());
            case "deceased" -> person.setLifeStatus(LifeStatus.DECEASED);
            default -> throw new IllegalArgumentException(defect);
        }
        assertThat(access.council(10L).userIds()).isEmpty();
        assertThat(access.lockedCouncil(10L).userIds()).isEmpty();
        verify(memberships, never()).findByUserIdAndClanId(3L, 10L);
        verify(query, never()).getResultList();
    }

    @ParameterizedTest
    @ValueSource(strings = {"no-membership", "inactive-membership", "no-link"})
    void anAppointmentNeedsAnActiveClanMembershipAndAConfirmedIdentityLink(String defect) {
        switch (defect) {
            case "no-membership" -> when(memberships.findByUserIdAndClanId(3L, 10L)).thenReturn(Optional.empty());
            case "inactive-membership" -> membership.setStatus(MembershipStatus.INACTIVE);
            case "no-link" -> when(query.getResultList()).thenReturn(List.of());
            default -> throw new IllegalArgumentException(defect);
        }
        assertThat(access.lockedCouncil(10L).userIds()).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {"revoked", "no-confirmed-user", "wrong-confirmed-user",
            "no-confirmed-member", "wrong-confirmed-member"})
    void aLinkThatChangesDuringRefreshCannotKeepItsFormerCouncilAuthority(String defect) {
        // The query observed a CONFIRMED row. Refresh exposes the later authority facts.
        doAnswer(call -> {
            switch (defect) {
                case "revoked" -> link.setStatus(AccountLinkStatus.REVOKED);
                case "no-confirmed-user" -> link.setConfirmedUser(null);
                case "wrong-confirmed-user" -> link.setConfirmedUser(User.builder().id(99L).build());
                case "no-confirmed-member" -> link.setConfirmedMember(null);
                case "wrong-confirmed-member" -> link.setConfirmedMember(FamilyMember.builder().id(99L).build());
                default -> throw new IllegalArgumentException(defect);
            }
            return null;
        }).when(em).refresh(link, LockModeType.PESSIMISTIC_READ);
        assertThat(access.lockedCouncil(10L).userIds()).isEmpty();
        verify(em).refresh(link, LockModeType.PESSIMISTIC_READ);
    }

    @ParameterizedTest
    @ValueSource(strings = {"user", "person", "membership"})
    void lockedCouncilRevalidatesAuthorityFactsAfterRefresh(String changed) {
        Object row = switch (changed) {
            case "user" -> candidate;
            case "person" -> person;
            default -> membership;
        };
        doAnswer(call -> {
            switch (changed) {
                case "user" -> candidate.setEmailVerified(false);
                case "person" -> person.setErasurePending(true);
                case "membership" -> membership.setStatus(MembershipStatus.INACTIVE);
                default -> throw new IllegalArgumentException(changed);
            }
            return null;
        }).when(em).refresh(row, LockModeType.PESSIMISTIC_READ);
        assertThat(access.lockedCouncil(10L).userIds()).isEmpty();
        verify(em).refresh(row, LockModeType.PESSIMISTIC_READ);
    }

    @ParameterizedTest
    @ValueSource(strings = {"term-start", "term-end", "appointment-start", "appointment-end"})
    void termAndAppointmentEndpointsAreInclusiveForEligibleCouncilMembers(String boundary) {
        switch (boundary) {
            case "term-start" -> term.setTermStartDate(today);
            case "term-end" -> term.setTermEndDate(today);
            case "appointment-start" -> appointment.setStartDate(today);
            case "appointment-end" -> appointment.setEndDate(today);
            default -> throw new IllegalArgumentException(boundary);
        }
        assertThat(access.lockedCouncil(10L).userIds()).containsExactly(3L);
        verify(query).setParameter("member", 4L);
        verify(query).setParameter("user", 3L);
        verify(query).setParameter("status", AccountLinkStatus.CONFIRMED);
    }

    @Test
    void councilDatesFollowVietnamCivilTimeAcrossUtcMidnight() {
        term.setTermStartDate(today);
        term.setTermEndDate(today);
        appointment.setStartDate(today);
        appointment.setEndDate(today);
        var beforeMidnight = new SuccessionAccess(clans, memberships, users, branches, terms, appointments,
                caller, em, Clock.fixed(Instant.parse("2026-11-30T16:59:59Z"), ZoneOffset.UTC));
        var atMidnight = new SuccessionAccess(clans, memberships, users, branches, terms, appointments,
                caller, em, Clock.fixed(Instant.parse("2026-11-30T17:00:00Z"), ZoneOffset.UTC));
        assertThat(beforeMidnight.council(10L).userIds()).isEmpty();
        assertThat(atMidnight.council(10L).userIds()).containsExactly(3L);
    }

    @Test
    void councilFingerprintIsOrderIndependentAndBindsEachConfirmedIdentityRevision() {
        User secondUser = User.builder().id(6L).status(UserStatus.ACTIVE).emailVerified(true).build();
        FamilyMember secondPerson = FamilyMember.builder().id(7L).familyTree(tree).lifeStatus(LifeStatus.ALIVE).build();
        var secondAppointment = ClanCommitteeMembership.builder().id(31L).term(term).user(secondUser)
                .familyMember(secondPerson).position(CommitteePosition.SECRETARY).startDate(today).build();
        var secondMembership = ClanMembership.builder().id(41L).clan(clan).user(secondUser)
                .status(MembershipStatus.ACTIVE).build();
        var secondLink = MemberAccountLink.builder().id(51L).familyTree(tree).member(secondPerson)
                .targetUser(secondUser).proposedBy(clan.getOwner()).confirmedUser(secondUser)
                .confirmedMember(secondPerson).status(AccountLinkStatus.CONFIRMED).build();
        when(memberships.findByUserIdAndClanId(6L, 10L)).thenReturn(Optional.of(secondMembership));
        when(appointments.findByTermId(20L)).thenReturn(List.of(appointment, secondAppointment));
        when(query.getResultList()).thenReturn(List.of(link), List.of(secondLink), List.of(secondLink), List.of(link),
                List.of(secondLink), List.of(link));
        var first = access.lockedCouncil(10L);
        when(appointments.findByTermId(20L)).thenReturn(List.of(secondAppointment, appointment));
        var reordered = access.lockedCouncil(10L);
        assertThat(first.userIds()).containsExactlyInAnyOrder(3L, 6L);
        assertThat(reordered.userIds()).containsExactlyInAnyOrder(3L, 6L);
        assertThat(reordered.fingerprint()).isEqualTo(first.fingerprint());
        secondLink.setVersion(1);
        var revised = access.lockedCouncil(10L);
        assertThat(revised.userIds()).containsExactlyInAnyOrder(3L, 6L);
        assertThat(revised.fingerprint()).isNotEqualTo(first.fingerprint());
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void anUnverifiedCandidateIsRefusedInBothReadAndLockedModes(boolean lock) {
        candidate.setEmailVerified(false);
        assertThatThrownBy(() -> access.member(10L, 3L, lock)).isInstanceOf(AccessDeniedException.class)
                .hasMessage("Verified active clan member required");
        verify(memberships, never()).findByUserIdAndClanId(3L, 10L);
        if (lock) {
            verify(em).refresh(candidate, LockModeType.PESSIMISTIC_READ);
        } else {
            verifyNoInteractions(em);
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"absent-user", "absent-member", "inactive-member"})
    void aCandidateCannotRelyOnAnAbsentOrInactiveMembership(String defect) {
        if (defect.equals("absent-user")) {
            when(users.findById(3L)).thenReturn(Optional.empty());
        } else if (defect.equals("absent-member")) {
            when(memberships.findByUserIdAndClanId(3L, 10L)).thenReturn(Optional.empty());
        } else {
            membership.setStatus(MembershipStatus.INACTIVE);
        }
        assertThatThrownBy(() -> access.member(10L, 3L, true)).isInstanceOf(defect.startsWith("absent")
                ? ResourceNotFoundException.class : AccessDeniedException.class);
    }

    @Test
    void aCandidateLosingMembershipDuringRefreshCannotBeReturnedAsEligible() {
        doAnswer(call -> {
            membership.setStatus(MembershipStatus.REMOVED);
            return null;
        }).when(em).refresh(membership, LockModeType.PESSIMISTIC_READ);
        assertThatThrownBy(() -> access.member(10L, 3L, true)).isInstanceOf(AccessDeniedException.class)
                .hasMessage("Active clan membership required");
        verify(em).refresh(membership, LockModeType.PESSIMISTIC_READ);
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void aClanWithoutAPersistedOwnerDoesNotGrantSuccessionAccessFromMembership(boolean write) {
        clan.setOwner(null);
        when(caller.callerId()).thenReturn(3L);
        when(clans.lockId(10L)).thenReturn(Optional.of(10L));
        when(clans.findById(10L)).thenReturn(Optional.of(clan));
        when(memberships.existsByUserIdAndClanIdAndStatus(3L, 10L, MembershipStatus.ACTIVE)).thenReturn(true);
        assertThatThrownBy(() -> access.clan(10L, write)).isInstanceOf(ResourceNotFoundException.class);
        verify(memberships, never()).existsByUserIdAndClanIdAndStatus(3L, 10L, MembershipStatus.ACTIVE);
    }

    @ParameterizedTest
    @ValueSource(strings = {"missing-lock-target", "missing-clan"})
    void aMissingClanCannotReachSuccessionAuthorityRefresh(String defect) {
        when(clans.lockId(10L)).thenReturn(defect.equals("missing-lock-target") ? Optional.empty() : Optional.of(10L));
        assertThatThrownBy(() -> access.clan(10L, true)).isInstanceOf(ResourceNotFoundException.class);
        verifyNoInteractions(em, memberships);
    }

    @Test
    void anArchivedBranchCannotSupplyASuccessionHolder() {
        var branch = new FamilyBranch();
        branch.setId(60L);
        branch.setTree(tree);
        branch.setStatus(BranchStatus.ARCHIVED);
        branch.setHeadUser(candidate);
        when(branches.findById(60L)).thenReturn(Optional.of(branch));
        assertThatThrownBy(() -> access.holder(clan, 60L)).isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void aHeadlessBranchDoesNotInheritTheClanOwnerAsItsHolder() {
        var branch = new FamilyBranch();
        branch.setId(60L);
        branch.setTree(tree);
        when(branches.findById(60L)).thenReturn(Optional.of(branch));
        assertThat(access.holder(clan, 60L)).isNull();
        assertThat(access.holder(clan, null)).isEqualTo(1L);
    }
}

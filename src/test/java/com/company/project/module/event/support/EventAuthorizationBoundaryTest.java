package com.company.project.module.event.support;

import com.company.project.common.exception.AccessDeniedException;
import com.company.project.common.exception.ResourceNotFoundException;
import com.company.project.module.clan.entity.Clan;
import com.company.project.module.clan.entity.ClanMembership;
import com.company.project.module.clan.entity.ClanRole;
import com.company.project.module.clan.enums.ClanRoleType;
import com.company.project.module.clan.enums.MembershipStatus;
import com.company.project.module.clan.repository.ClanMembershipRepository;
import com.company.project.module.clan.repository.ClanRepository;
import com.company.project.module.clan.service.ClanAuthorization;
import com.company.project.module.event.exception.EventException;
import com.company.project.module.familytree.support.BranchAccess;
import com.company.project.module.user.entity.User;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import java.util.Optional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class EventAuthorizationBoundaryTest {
    private final ClanAuthorization callers = mock(ClanAuthorization.class);
    private final BranchAccess branches = mock(BranchAccess.class);
    private final ClanRepository clans = mock(ClanRepository.class);
    private final ClanMembershipRepository memberships = mock(ClanMembershipRepository.class);
    private final EntityManager em = mock(EntityManager.class);
    private final EventAuthorization auth = new EventAuthorization(callers, branches, clans, memberships, em);
    private final User owner = User.builder().id(1L).build();
    private final User reader = User.builder().id(2L).build();
    private final Clan clan = Clan.builder().id(3L).owner(owner).build();

    @AfterEach
    void clearTransactionFlags() {
        TransactionSynchronizationManager.setActualTransactionActive(false);
        TransactionSynchronizationManager.setCurrentTransactionReadOnly(false);
    }

    @Test
    void writesTakeAndRefreshSharedClanAuthorityBeforeAnyLowerLock() {
        TransactionSynchronizationManager.setActualTransactionActive(true);
        when(em.find(Clan.class, 3L, LockModeType.PESSIMISTIC_READ)).thenReturn(clan);
        assertThat(auth.clan(3L)).isSameAs(clan);
        verify(em).refresh(clan);
        verifyNoInteractions(clans, memberships);
    }

    @ParameterizedTest
    @CsvSource({"true,true", "false,false"})
    void readsDoNotAcquireWriteTransactionAuthorityLocks(boolean active, boolean readOnly) {
        TransactionSynchronizationManager.setActualTransactionActive(active);
        TransactionSynchronizationManager.setCurrentTransactionReadOnly(readOnly);
        when(clans.findById(3L)).thenReturn(Optional.of(clan));
        assertThat(auth.clan(3L)).isSameAs(clan);
        verifyNoInteractions(em);
    }

    @Test
    void missingClanFailsBeforeReferencesInBothTransactionModes() {
        assertThatThrownBy(() -> auth.clan(3L)).isInstanceOf(ResourceNotFoundException.class);
        TransactionSynchronizationManager.setActualTransactionActive(true);
        assertThatThrownBy(() -> auth.clan(3L)).isInstanceOf(ResourceNotFoundException.class);
        verify(em, never()).refresh(clan);
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(longs = {0, -1})
    void invalidScopesNeverReachPersistence(Long id) {
        assertThatThrownBy(() -> auth.clan(id)).isInstanceOf(EventException.class);
        verifyNoInteractions(em, clans, memberships);
    }

    @Test
    void principalMustMatchTheVerifiedCaller() {
        when(callers.caller()).thenReturn(owner);
        assertThat(auth.caller(1L)).isSameAs(owner);
        assertThatThrownBy(() -> auth.caller(2L)).isInstanceOf(AccessDeniedException.class);
    }

    @ParameterizedTest
    @CsvSource({"ACTIVE,CLAN_MANAGER,true", "INACTIVE,CLAN_MANAGER,false", "ACTIVE,CLAN_MEMBER,false"})
    void eventManagementRequiresAnActivePersistedManager(MembershipStatus status, ClanRoleType role, boolean permitted) {
        var membership = ClanMembership.builder().status(status).role(ClanRole.builder().code(role).build()).build();
        when(memberships.findByUserIdAndClanId(2L, 3L)).thenReturn(Optional.of(membership));
        assertThat(auth.canManageEvents(reader, clan)).isEqualTo(permitted);
        if (permitted) {
            assertThatCode(() -> auth.requireWrite(reader, clan)).doesNotThrowAnyException();
        } else {
            assertThatThrownBy(() -> auth.requireWrite(reader, clan)).isInstanceOf(AccessDeniedException.class);
        }
        assertThat(auth.canManageEvents(owner, clan)).isTrue();
    }

    @Test
    void nullRoleOrMissingMembershipCannotManageAndPrivateScopesRemainHidden() {
        assertThat(auth.canManageEvents(reader, clan)).isFalse();
        when(memberships.findByUserIdAndClanId(2L, 3L)).thenReturn(Optional.of(ClanMembership.builder()
                .status(MembershipStatus.ACTIVE).build()));
        assertThat(auth.canManageEvents(reader, clan)).isFalse();
        assertThatThrownBy(() -> auth.requireRead(reader, clan)).isInstanceOf(ResourceNotFoundException.class);
        when(memberships.existsByUserIdAndClanIdAndStatus(2L, 3L, MembershipStatus.ACTIVE)).thenReturn(true);
        assertThatCode(() -> auth.requireRead(reader, clan)).doesNotThrowAnyException();
        clan.setOwner(null);
        assertThat(auth.isOwner(owner, clan)).isFalse();
        assertThatThrownBy(() -> auth.requireRead(reader, clan)).isInstanceOf(ResourceNotFoundException.class);
    }
}

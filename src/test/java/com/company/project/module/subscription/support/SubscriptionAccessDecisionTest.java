package com.company.project.module.subscription.support;

import com.company.project.common.exception.AccessDeniedException;
import com.company.project.common.exception.ResourceNotFoundException;
import com.company.project.module.clan.entity.Clan;
import com.company.project.module.clan.enums.MembershipStatus;
import com.company.project.module.clan.repository.ClanMembershipRepository;
import com.company.project.module.clan.service.ClanAuthorization;
import com.company.project.module.user.entity.User;
import com.company.project.module.user.enums.UserStatus;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class SubscriptionAccessDecisionTest {
    private final ClanAuthorization callers = mock(ClanAuthorization.class);
    private final ClanMembershipRepository memberships = mock(ClanMembershipRepository.class);
    private final EntityManager em = mock(EntityManager.class);
    private final SubscriptionAccess access = new SubscriptionAccess(callers, memberships, em);

    @Test
    void ownerLookupRejectsInvalidScopeAndInactiveWriterBeforeClanLock() {
        User user = user(1L, UserStatus.ACTIVE);
        when(callers.caller()).thenReturn(user);
        for (Long clanId : new Long[]{null, 0L, -1L}) {
            assertThatThrownBy(() -> access.owner(clanId, true)).isInstanceOf(ResourceNotFoundException.class);
        }
        user.setStatus(UserStatus.INACTIVE);
        assertThatThrownBy(() -> access.owner(7L, true)).isInstanceOf(AccessDeniedException.class);
    }

    @Test
    void writeAndReadOwnerPathsUseDifferentLockStrengths() {
        User user = user(1L, UserStatus.ACTIVE);
        Clan clan = clan(user);
        when(callers.caller()).thenReturn(user);
        assertThatThrownBy(() -> access.owner(7L, false)).isInstanceOf(ResourceNotFoundException.class);
        when(em.find(Clan.class, 7L, LockModeType.NONE)).thenReturn(clan);
        when(em.find(Clan.class, 7L, LockModeType.PESSIMISTIC_WRITE)).thenReturn(clan);
        assertThat(access.owner(7L, false)).isSameAs(clan);
        assertThat(access.owner(7L, true)).isSameAs(clan);
        verify(em).lock(user, LockModeType.PESSIMISTIC_READ);
        verify(callers, org.mockito.Mockito.times(2)).requireOwner(clan);
    }

    @Test
    void readerRequiresOwnerOrActiveMembershipWithoutDisclosingOtherClans() {
        User user = user(1L, UserStatus.ACTIVE);
        when(callers.caller()).thenReturn(user);
        assertThatThrownBy(() -> access.reader(7L)).isInstanceOf(ResourceNotFoundException.class);
        Clan clan = mock(Clan.class);
        when(em.find(Clan.class, 7L)).thenReturn(clan);
        assertThatThrownBy(() -> access.reader(7L)).isInstanceOf(ResourceNotFoundException.class);
        User owner = user(2L, UserStatus.ACTIVE);
        when(clan.getOwner()).thenReturn(owner);
        assertThatThrownBy(() -> access.reader(7L)).isInstanceOf(ResourceNotFoundException.class);
        when(memberships.existsByUserIdAndClanIdAndStatus(1L, 7L, MembershipStatus.ACTIVE)).thenReturn(true);
        assertThat(access.reader(7L)).isSameAs(clan);
        when(clan.getOwner()).thenReturn(user);
        assertThat(access.reader(7L)).isSameAs(clan);
    }

    private User user(Long id, UserStatus status) {
        User user = new User();
        user.setId(id);
        user.setStatus(status);
        return user;
    }

    private Clan clan(User owner) {
        Clan clan = mock(Clan.class);
        when(clan.getOwner()).thenReturn(owner);
        return clan;
    }
}

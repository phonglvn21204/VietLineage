package com.company.project.module.restoration.support;

import com.company.project.module.clan.entity.Clan;
import com.company.project.module.clan.enums.MembershipStatus;
import com.company.project.module.clan.repository.ClanMembershipRepository;
import com.company.project.module.restoration.exception.RestorationException;
import com.company.project.module.user.entity.User;
import com.company.project.module.user.enums.UserStatus;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class RestorationAuthorityDecisionTest {
    private final EntityManager em = mock(EntityManager.class);
    private final ClanMembershipRepository memberships = mock(ClanMembershipRepository.class);
    private final RestorationAccess access = new RestorationAccess(em, memberships);

    @Test
    void callerRequiresLongPrincipal() {
        var old = SecurityContextHolder.getContext();
        try {
            SecurityContextHolder.clearContext();
            assertThatThrownBy(access::caller).isInstanceOf(RestorationException.class);
            SecurityContextHolder.getContext().setAuthentication(
                    new UsernamePasswordAuthenticationToken("user", null, List.of()));
            assertThatThrownBy(access::caller).isInstanceOf(RestorationException.class);
            SecurityContextHolder.getContext().setAuthentication(
                    new UsernamePasswordAuthenticationToken(1L, null, List.of()));
            assertThat(access.caller()).isEqualTo(1L);
        } finally {
            SecurityContextHolder.setContext(old);
        }
    }

    @Test
    void membershipNeedsActiveVerifiedUserAndExistingClan() {
        for (Long id : new Long[]{null, 0L, -1L}) {
            assertThatThrownBy(() -> access.member(1L, id)).isInstanceOf(RestorationException.class);
        }
        assertThatThrownBy(() -> access.member(null, 7L)).isInstanceOf(RestorationException.class);
        assertThatThrownBy(() -> access.member(1L, 7L)).isInstanceOf(RestorationException.class);
        User user = user(UserStatus.INACTIVE, true);
        when(em.find(User.class, 1L, LockModeType.PESSIMISTIC_READ)).thenReturn(user);
        Clan clan = mock(Clan.class);
        when(em.find(Clan.class, 7L, LockModeType.PESSIMISTIC_WRITE)).thenReturn(clan);
        assertThatThrownBy(() -> access.member(1L, 7L)).isInstanceOf(RestorationException.class);
        user.setStatus(UserStatus.ACTIVE);
        user.setEmailVerified(false);
        assertThatThrownBy(() -> access.member(1L, 7L)).isInstanceOf(RestorationException.class);
        user.setEmailVerified(true);
        when(em.find(Clan.class, 7L, LockModeType.PESSIMISTIC_WRITE)).thenReturn(null);
        assertThatThrownBy(() -> access.member(1L, 7L)).isInstanceOf(RestorationException.class);
    }

    @Test
    void ownerOrActiveMemberMayUseRestorationWithinClan() {
        User user = user(UserStatus.ACTIVE, true);
        when(em.find(User.class, 1L, LockModeType.PESSIMISTIC_READ)).thenReturn(user);
        Clan clan = mock(Clan.class);
        when(em.find(Clan.class, 7L, LockModeType.PESSIMISTIC_WRITE)).thenReturn(clan);
        assertThatThrownBy(() -> access.member(1L, 7L)).isInstanceOf(RestorationException.class);
        User owner = user(UserStatus.ACTIVE, true);
        owner.setId(2L);
        when(clan.getOwner()).thenReturn(owner);
        assertThatThrownBy(() -> access.member(1L, 7L)).isInstanceOf(RestorationException.class);
        when(memberships.existsByUserIdAndClanIdAndStatus(1L, 7L, MembershipStatus.ACTIVE)).thenReturn(true);
        assertThat(access.member(1L, 7L)).isSameAs(clan);
        when(clan.getOwner()).thenReturn(user);
        assertThat(access.member(1L, 7L)).isSameAs(clan);
    }

    private User user(UserStatus status, boolean emailVerified) {
        User user = new User();
        user.setId(1L);
        user.setStatus(status);
        user.setEmailVerified(emailVerified);
        return user;
    }
}

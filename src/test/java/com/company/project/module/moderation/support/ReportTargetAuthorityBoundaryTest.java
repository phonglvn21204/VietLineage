package com.company.project.module.moderation.support;

import com.company.project.common.exception.UnauthorizedException;
import com.company.project.module.clan.entity.Clan;
import com.company.project.module.clan.entity.ClanMembership;
import com.company.project.module.clan.entity.ClanRole;
import com.company.project.module.clan.enums.ClanRoleType;
import com.company.project.module.clan.enums.MembershipStatus;
import com.company.project.module.clan.repository.ClanMembershipRepository;
import com.company.project.module.clan.service.ClanAuthorization;
import com.company.project.module.familytree.repository.MemberAccountLinkRepository;
import com.company.project.module.moderation.exception.ReportException;
import com.company.project.module.user.entity.User;
import com.company.project.module.user.enums.UserStatus;
import com.company.project.module.website.repository.ClanWebsiteRepository;
import com.company.project.module.website.repository.PostRepository;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import java.util.Optional;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class ReportTargetAuthorityBoundaryTest {
    private final ClanAuthorization principals = mock(ClanAuthorization.class);
    private final ClanMembershipRepository memberships = mock(ClanMembershipRepository.class);
    private final EntityManager em = mock(EntityManager.class);
    private final ReportTargetAccess access = new ReportTargetAccess(principals, memberships,
            mock(ClanWebsiteRepository.class), mock(PostRepository.class), mock(MemberAccountLinkRepository.class), em);
    private final User owner = User.builder().id(1L).status(UserStatus.ACTIVE).build();
    private final Clan clan = Clan.builder().id(10L).owner(owner).build();

    @Test
    void callerMustMatchTokenAndStillHaveAnActiveUserRow() {
        when(principals.callerId()).thenReturn(9L);
        assertThatThrownBy(() -> access.caller(2L)).isInstanceOf(UnauthorizedException.class);
        when(principals.callerId()).thenReturn(2L);
        assertThatThrownBy(() -> access.caller(2L)).isInstanceOf(UnauthorizedException.class);
        User actor = User.builder().id(2L).status(UserStatus.INACTIVE).build();
        when(em.find(User.class, 2L, LockModeType.PESSIMISTIC_READ)).thenReturn(actor);
        assertThatThrownBy(() -> access.caller(2L)).isInstanceOf(UnauthorizedException.class);
        actor.setStatus(UserStatus.ACTIVE);
        assertThat(access.caller(2L)).isSameAs(actor);
    }

    @Test
    void ownerCheckUsesCurrentLockedClanOwner() {
        assertThatThrownBy(() -> access.owner(1L, 10L)).isInstanceOf(ReportException.class);
        when(em.find(Clan.class, 10L, LockModeType.PESSIMISTIC_READ)).thenReturn(clan);
        clan.setOwner(null);
        assertThatThrownBy(() -> access.owner(1L, 10L)).isInstanceOf(ReportException.class);
        clan.setOwner(owner);
        assertThatThrownBy(() -> access.owner(2L, 10L)).isInstanceOf(ReportException.class);
        assertThat(access.owner(1L, 10L)).isSameAs(clan);
    }

    @Test
    void reviewerCanReadOnlyAsCurrentOwnerOrActiveClanManager() {
        assertThatThrownBy(() -> access.reviewerReader(2L, 10L)).isInstanceOf(ReportException.class);
        when(em.find(Clan.class, 10L, LockModeType.PESSIMISTIC_READ)).thenReturn(clan);
        clan.setOwner(null);
        assertThatThrownBy(() -> access.reviewerReader(2L, 10L)).isInstanceOf(ReportException.class);
        clan.setOwner(owner);
        assertThat(access.reviewerReader(1L, 10L)).isSameAs(clan);
        assertThatThrownBy(() -> access.reviewerReader(2L, 10L)).isInstanceOf(ReportException.class);

        ClanMembership membership = ClanMembership.builder().status(MembershipStatus.INACTIVE).build();
        when(memberships.findByUserIdAndClanId(2L, 10L)).thenReturn(Optional.of(membership));
        assertThatThrownBy(() -> access.reviewerReader(2L, 10L)).isInstanceOf(ReportException.class);
        membership.setStatus(MembershipStatus.ACTIVE);
        assertThatThrownBy(() -> access.reviewerReader(2L, 10L)).isInstanceOf(ReportException.class);
        membership.setRole(ClanRole.builder().code(ClanRoleType.CLAN_MEMBER).build());
        assertThatThrownBy(() -> access.reviewerReader(2L, 10L)).isInstanceOf(ReportException.class);
        membership.setRole(ClanRole.builder().code(ClanRoleType.CLAN_MANAGER).build());
        assertThat(access.reviewerReader(2L, 10L)).isSameAs(clan);
    }
}

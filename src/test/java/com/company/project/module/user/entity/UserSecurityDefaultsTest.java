package com.company.project.module.user.entity;

import com.company.project.module.clan.entity.ClanMembership;
import com.company.project.module.invitation.entity.Invitation;
import com.company.project.module.user.enums.PlatformRole;
import java.util.List;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

class UserSecurityDefaultsTest {
    @Test
    void newAccountDefaultsToRegularRoleAndEmptyAccessRelationships() {
        User user = User.builder().email("new@example.com").build();
        assertThat(user.getPlatformRole()).isEqualTo(PlatformRole.USER);
        assertThat(user.getMemberships()).isEmpty();
        assertThat(user.getReceivedInvitations()).isEmpty();
    }

    @Test
    void explicitRoleAndAccessRelationshipsArePreservedForLoadedAccount() {
        List<ClanMembership> memberships = List.of(mock(ClanMembership.class));
        List<Invitation> invitations = List.of(mock(Invitation.class));
        List<Invitation> sent = List.of(mock(Invitation.class));
        User user = User.builder().email("admin@example.com")
                .platformRole(PlatformRole.PLATFORM_ADMIN)
                .memberships(memberships).receivedInvitations(invitations).sentInvitations(sent).build();
        assertThat(user.getPlatformRole()).isEqualTo(PlatformRole.PLATFORM_ADMIN);
        assertThat(user.getMemberships()).isSameAs(memberships);
        assertThat(user.getReceivedInvitations()).isSameAs(invitations);
        assertThat(user.getSentInvitations()).isSameAs(sent);
    }
}

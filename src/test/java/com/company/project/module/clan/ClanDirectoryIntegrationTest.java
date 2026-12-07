package com.company.project.module.clan;

import com.company.project.module.clan.enums.MembershipStatus;
import com.company.project.module.clan.enums.ClanRoleType;
import com.company.project.module.clan.entity.ClanRole;
import com.company.project.module.clan.repository.ClanRoleRepository;
import org.springframework.beans.factory.annotation.Autowired;
import java.util.List;
import com.company.project.module.event.EventIntegrationFixture;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class ClanDirectoryIntegrationTest extends EventIntegrationFixture {
    @Autowired
    private ClanRoleRepository roles;

    @Test
    void detailReportsOnlyCurrentScopedManagerCapabilities() throws Exception {
        String url = "/api/v1/clans/" + clan.getId();
        assertThat(send(owner, "GET", url, null, 200).at("/data/canManageEvents").asBoolean()).isTrue();
        assertThat(send(reader, "GET", url, null, 200).at("/data/canManageEvents").asBoolean()).isFalse();
        var membership = memberships.findByUserIdAndClanId(reader.getId(), clan.getId()).orElseThrow();
        membership.setRole(roles.saveAndFlush(ClanRole.builder()
                .clan(clan).code(ClanRoleType.CLAN_MANAGER).name("Manager").build()));
        memberships.saveAndFlush(membership);
        var response = send(reader, "GET", url, null, 200).path("data");
        for (String key : List.of("canManageEvents", "canManageMemberProfiles", "canManagePosts")) {
            assertThat(response.path(key).asBoolean()).isTrue();
        }
        send(reader, "GET", url + "/members", null, 403);
        membership.setStatus(MembershipStatus.INACTIVE);
        memberships.saveAndFlush(membership);
        send(reader, "GET", url, null, 404);
    }
    @Test
    void directoryAndDetailsOnlyExposeOwnedOrActiveClans() throws Exception {
        var stranger = newUser();
        var owned = newClan(reader);
        for (MembershipStatus status : MembershipStatus.values()) {
            if (status == MembershipStatus.ACTIVE) {
                continue;
            }
            var hidden = newClan(stranger);
            membership(reader, hidden, status);
            send(reader, "GET", "/api/v1/clans/" + hidden.getId(), null, 404);
        }
        var first = send(reader, "GET", "/api/v1/clans?page=0&size=1", null, 200);
        var second = send(reader, "GET", "/api/v1/clans?page=1&size=1", null, 200);
        assertThat(first.at("/data/totalElements").asLong()).isEqualTo(2);
        assertThat(java.util.List.of(first.at("/data/content/0/id").asLong(),
                second.at("/data/content/0/id").asLong()))
                .containsExactlyInAnyOrder(clan.getId(), owned.getId());
        send(reader, "GET", "/api/v1/clans/" + clan.getId(), null, 200);
        send(reader, "GET", "/api/v1/clans/" + owned.getId(), null, 200);
        var outsider = newUser();
        assertThat(send(outsider, "GET", "/api/v1/clans", null, 200)
                .at("/data/totalElements").asLong()).isZero();
        send(outsider, "GET", "/api/v1/clans/" + clan.getId(), null, 404);
    }
}

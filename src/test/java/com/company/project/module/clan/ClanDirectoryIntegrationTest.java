package com.company.project.module.clan;

import com.company.project.module.clan.enums.MembershipStatus;
import com.company.project.module.event.EventIntegrationFixture;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class ClanDirectoryIntegrationTest extends EventIntegrationFixture {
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

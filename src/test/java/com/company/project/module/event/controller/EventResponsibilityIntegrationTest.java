package com.company.project.module.event.controller;

import static org.assertj.core.api.Assertions.assertThat;

import com.company.project.module.clan.enums.MembershipStatus;
import com.company.project.module.event.EventIntegrationFixture;
import com.company.project.module.user.entity.User;
import com.company.project.module.user.enums.UserStatus;
import java.util.LinkedHashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;

class EventResponsibilityIntegrationTest extends EventIntegrationFixture {
    @Test
    void ownerAssignsActiveAccountWithoutChangingCreator() throws Exception {
        var created = send(owner, "POST", base, Map.of("name", "Memorial responsibility", "type", "MEMORIAL",
                "startTime", "2027-01-20T08:00:00", "responsibleUserId", reader.getId()), 201).path("data");
        assertThat(created.path("organizerId").longValue()).isEqualTo(owner.getId());
        assertThat(created.path("responsibleUserId").longValue()).isEqualTo(reader.getId());
        assertThat(created.path("responsibleName").asText()).isEqualTo(reader.getFullName());
        String path = base + "/" + created.path("id").longValue();
        send(owner, "POST", path + "/publish", Map.of("expectedVersion", 0), 200);
        assertThat(send(reader, "GET", path, null, 200).at("/data/responsibleUserId").longValue()).isEqualTo(reader.getId());
        send(reader, "PATCH", path, Map.of("expectedVersion", 1, "name", "Cannot manage by assignment"), 403);
    }

    @Test
    void ownerReassignsAndClearsWithVersionWhileOtherPatchesPreserveAssignment() throws Exception {
        var created = send(owner, "POST", base, Map.of("name", "Assignments", "responsibleUserId", reader.getId()), 201).path("data");
        String path = base + "/" + created.path("id").longValue();
        var unchanged = send(owner, "PATCH", path, Map.of("expectedVersion", 0, "name", "Renamed"), 200).path("data");
        assertThat(unchanged.path("responsibleUserId").longValue()).isEqualTo(reader.getId());
        User replacement = newUser();
        membership(replacement, clan, MembershipStatus.ACTIVE);
        var changed = send(owner, "PATCH", path, Map.of("expectedVersion", 1, "responsibleUserId", replacement.getId()), 200).path("data");
        assertThat(changed.path("responsibleUserId").longValue()).isEqualTo(replacement.getId());
        send(owner, "PATCH", path, Map.of("expectedVersion", 1, "responsibleUserId", owner.getId()), 409);
        Map<String, Object> clear = new LinkedHashMap<>();
        clear.put("expectedVersion", 2);
        clear.put("responsibleUserId", null);
        assertThat(send(owner, "PATCH", path, clear, 200).at("/data/responsibleUserId").isMissingNode()).isTrue();
    }

    @Test
    void assignmentRejectsForeignAndInactiveAccountsAndNeverAcceptsProfileIdsAsAccounts() throws Exception {
        User outsider = newUser();
        User inactive = newUser();
        membership(inactive, clan, MembershipStatus.ACTIVE);
        inactive.setStatus(UserStatus.INACTIVE);
        users.saveAndFlush(inactive);
        User removed = newUser();
        membership(removed, clan, MembershipStatus.INACTIVE);
        for (Long id : new Long[]{outsider.getId(), inactive.getId(), removed.getId(), Long.MAX_VALUE}) {
            send(owner, "POST", base, Map.of("name", "Invalid assignment", "responsibleUserId", id), 400);
        }
        send(owner, "POST", base, Map.of("name", "Wrong shape", "responsibleUserId", "1"), 400);
        send(reader, "POST", base, Map.of("name", "Member cannot create", "responsibleUserId", reader.getId()), 403);
        assertThat(send(owner, "POST", base, Map.of("name", "Unassigned legacy-compatible"), 201)
                .at("/data/responsibleUserId").isMissingNode()).isTrue();
    }

    @Test
    void candidatesExposeOnlyEligibleAccountsAndOnlyToOwner() throws Exception {
        User hidden = newUser();
        membership(hidden, clan, MembershipStatus.ACTIVE);
        hidden.setStatus(UserStatus.INACTIVE);
        users.saveAndFlush(hidden);
        var page = send(owner, "GET", base + "/responsible-candidates?page=0&size=1", null, 200).path("data");
        assertThat(page.path("totalElements").longValue()).isEqualTo(2);
        assertThat(page.path("content").size()).isEqualTo(1);
        assertThat(page.path("content").get(0).has("email")).isFalse();
        send(reader, "GET", base + "/responsible-candidates", null, 403);
        send(newUser(), "GET", base + "/responsible-candidates", null, 403);
        for (String query : new String[]{"?size=0", "?page=-1", "?size=101", "?page=0&page=1", "?unknown=1"}) {
            send(owner, "GET", base + "/responsible-candidates" + query, null, 400);
        }
    }
}

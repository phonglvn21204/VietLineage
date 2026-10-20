package com.company.project.module.donation;

import com.company.project.module.clan.entity.Clan;
import com.company.project.module.clan.enums.MembershipStatus;
import com.company.project.module.event.enums.EventStatus;
import com.company.project.module.user.entity.User;
import com.company.project.module.user.enums.UserStatus;
import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class DonationHardeningIntegrationTest extends DonationFinancialFixture {
    @ParameterizedTest
    @ValueSource(strings = {"close", "cancel"})
    void privacyHoldCannotPreventStoppingIntakeOrLeakCampaignText(String operation) throws Exception {
        var event = event(EventStatus.PUBLISHED, START, null, member, location);
        JsonNode c = campaign(account(), event.getId());
        JsonNode d = pending(reader, c, 100);
        JsonNode request = privacyRequest();
        send(owner, "POST", privacyBase() + "/" + request.path("id").asLong() + "/process",
                privacyBody(request, false), 200);
        hidden(event, owner);
        String path = campaignsPath() + "/" + c.path("id").asLong();
        api(owner, "GET", path, null, 404);
        api(reader, "GET", path + "/summary", null, 404);
        api(owner, "PATCH", path, json.createObjectNode().put("expectedVersion", c.path("version").asLong()).putNull("eventId"), 409);
        Map<String, Object> stopBody = "cancel".equals(operation)
                ? Map.of("expectedVersion", c.path("version").asLong(), "reason", PRIVATE_MARKER)
                : Map.of("expectedVersion", c.path("version").asLong());
        JsonNode stopped = api(owner, "POST", path + "/" + operation, stopBody, 200);
        assertThat(stopped.path("version").asLong()).isEqualTo(c.path("version").asLong() + 1);
        assertThat(stopped.path("status").asText()).isEqualTo("close".equals(operation) ? "CLOSED" : "CANCELLED");
        assertThat(stopped.toString()).doesNotContain(PRIVATE_MARKER, "Synthetic campaign", "Synthetic purpose", "Synthetic contact");
        for (String field : new String[]{"eventId", "name", "purpose", "supportContact", "cancelReason", "fundAccountVersionId"}) {
            assertThat(stopped.path(field).isNull() || stopped.path(field).isMissingNode()).isTrue();
        }
        api(reader, "POST", path + "/donations", claim(c, 100), 409);
        api(reader, "GET", dp(d) + "/transfer-instructions", null, 409);
        api(owner, "GET", path, null, 404);
        api(reader, "GET", dp(d), null, 200);
        api(owner, "POST", path + "/" + operation, stopBody, 409);
        assertThat(saved(d).getVersion()).isZero();
    }

    @Test
    void stopResponseIsAlwaysMinimalAndDoesNotExpandMemberAuthority() throws Exception {
        JsonNode c = campaign();
        String path = campaignsPath() + "/" + c.path("id").asLong();
        api(reader, "POST", path + "/close", Map.of("expectedVersion", 1), 403);
        JsonNode closed = api(owner, "POST", path + "/close", Map.of("expectedVersion", 1), 200);
        assertThat(closed.path("name").isNull() || closed.path("name").isMissingNode()).isTrue();
        api(owner, "POST", path + "/open", Map.of("expectedVersion", 2), 409);
        assertThat(api(reader, "GET", path, null, 200).path("name").asText()).isEqualTo("Synthetic campaign");
    }

    @Test
    void formerOwnerCannotReplayAppliedReviewButNewOwnerCanReadHistory() throws Exception {
        JsonNode d = pending(reader, campaign(), 100);
        String key = UUID.randomUUID().toString();
        var body = command(d).put("decision", "REJECT_CLAIM");
        api(owner, "POST", dp(d) + "/reviews", body, key, 200);
        User replacement = newUser();
        tx(() -> em.find(Clan.class, clan.getId()).setOwner(replacement));
        api(owner, "POST", dp(d) + "/reviews", body, key, 404);
        api(owner, "GET", dp(d) + "/history", null, 404);
        assertThat(api(replacement, "GET", dp(d) + "/history", null, 200).path("totalElements").asInt()).isEqualTo(2);
        assertThat(saved(d).getVersion()).isEqualTo(1);
    }

    @Test
    void donorRetainsPrivateHistoryAndReplayAfterRemovalButNotNewIntake() throws Exception {
        JsonNode c = campaign();
        String key = UUID.randomUUID().toString();
        String path = campaignsPath() + "/" + c.path("id").asLong() + "/donations";
        JsonNode created = api(reader, "POST", path, claim(c, 100), key, 201);
        tx(() -> memberships.findByUserIdAndClanId(reader.getId(), clan.getId()).orElseThrow().setStatus(MembershipStatus.REMOVED));
        assertThat(api(reader, "POST", path, claim(c, 100), key, 201)).isEqualTo(created);
        api(reader, "POST", path, claim(c, 100), 404);
        api(reader, "GET", dp(created.path("donation")) + "/history", null, 200);
        api(reader, "GET", dp(created.path("donation")) + "/transfer-instructions", null, 404);
        api(reader, "GET", campaignsPath(), null, 404);
    }

    @ParameterizedTest
    @ValueSource(strings = {"history", "issues", "refund-requests"})
    void unrelatedMemberCannotReadPrivateFinanceOrCounts(String collection) throws Exception {
        JsonNode d = received(100);
        User stranger = newUser();
        membership(stranger, clan, MembershipStatus.ACTIVE);
        api(stranger, "GET", dp(d) + "/" + collection + "?page=0&size=1", null, 404);
        api(stranger, "GET", "/api/v1/clans/" + clan.getId() + "/donations", null, 403);
    }

    @Test
    void inactiveDonorCannotReadOrReplayWithPreviouslyIssuedJwt() throws Exception {
        JsonNode c = campaign();
        String key = UUID.randomUUID().toString();
        String path = campaignsPath() + "/" + c.path("id").asLong() + "/donations";
        JsonNode d = api(reader, "POST", path, claim(c, 100), key, 201).path("donation");
        tx(() -> em.find(User.class, reader.getId()).setStatus(UserStatus.INACTIVE));
        api(reader, "GET", dp(d), null, 401);
        api(reader, "POST", path, claim(c, 100), key, 401);
        assertThat(saved(d).getVersion()).isZero();
    }
}

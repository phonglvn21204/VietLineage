package com.company.project.module.website;

import com.company.project.module.event.EventIntegrationFixture;
import org.junit.jupiter.api.Test;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

class WebsiteSharingGateIntegrationTest extends EventIntegrationFixture {
    @Test
    void productionPolicyIsClosedWhilePrivatePublicationStillWorks() throws Exception {
        String web = "/api/v1/clans/" + clan.getId() + "/website";
        var w = send(owner, "POST", web, Map.of("slug", "gate-" + UUID.randomUUID(), "title", "Synthetic", "description", "Synthetic"), 201).path("data");
        send(owner, "PATCH", web, Map.of("version", w.path("version").asLong(), "visibility", "PUBLIC"), 503);
        send(owner, "POST", web + "/publish", Map.of("version", w.path("version").asLong(), "acknowledgeAudienceDisclosure", true), 200);
        send(reader, "GET", web + "/content", null, 200);
        var guest = mvc.perform(get("/api/v1/public/clan-websites/" + w.path("slug").asText())).andReturn();
        assertThat(guest.getResponse().getStatus()).isEqualTo(503);
        assertThat(guest.getResponse().getHeader("Cache-Control")).isEqualTo("no-store");
        assertThat(json.readTree(guest.getResponse().getContentAsString()).has("data")).isFalse();
        var jwt = mvc.perform(get("/api/v1/public/clan-websites/missing-synthetic").header("Authorization", "Bearer invalid")).andReturn();
        assertThat(jwt.getResponse().getStatus()).isEqualTo(401);
        var unrelated = mvc.perform(get("/api/v1/public/not-authorized")).andReturn();
        assertThat(unrelated.getResponse().getStatus()).isEqualTo(401);
    }
}

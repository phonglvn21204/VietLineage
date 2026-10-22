package com.company.project.module.website;

import com.company.project.module.event.EventIntegrationFixture;
import com.company.project.module.website.entity.WebsiteAccessBudget;
import com.company.project.module.website.repository.ClanWebsiteRepository;
import com.company.project.module.website.repository.WebsiteAccessBudgetRepository;
import com.company.project.module.website.repository.PostRepository;
import org.springframework.data.domain.PageRequest;
import com.company.project.module.website.enums.WebsiteVisibility;
import com.company.project.module.website.support.ConfiguredWebsiteSharingPolicy;
import com.company.project.module.website.support.WebsiteSharingPolicy;
import com.fasterxml.jackson.databind.JsonNode;
import java.util.Map;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

@SpringBootTest(properties = {
        "app.website.sharing.enabled=true",
        "app.website.sharing.limiter-key=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=",
        "app.website.sharing.public-enabled=false"
})
class ConfiguredWebsiteSharingIntegrationTest extends EventIntegrationFixture {
    @Autowired private WebsiteSharingPolicy policy;
    @Autowired private WebsiteAccessBudgetRepository budgets;
    @Autowired private ClanWebsiteRepository websites;
    @Autowired private PostRepository posts;
    private String web;
    private String guest;

    @BeforeEach
    void initializeBudgets() {
        assertThat(policy).isInstanceOf(ConfiguredWebsiteSharingPolicy.class);
        web = "/api/v1/clans/" + clan.getId() + "/website";
        tx(() -> {
            for (int id = 0; id <= 128; id++) {
                var row = budgets.findById(id).orElseGet(WebsiteAccessBudget::new);
                row.setId(id);
                row.setAttempts(0);
                row.setWindowStart(null);
                budgets.save(row);
            }
            budgets.flush();
        });
    }

    private JsonNode published() throws Exception {
        String slug = "configured-" + UUID.randomUUID();
        guest = "/api/v1/public/clan-websites/" + slug;
        var w = send(owner, "POST", web, Map.of("slug", slug, "title", "Synthetic", "description", "Synthetic"), 201).path("data");
        send(owner, "PATCH", web, Map.of("version", w.path("version").asLong(), "visibility", "PUBLIC"), 503);
        w = send(owner, "PATCH", web, Map.of("version", w.path("version").asLong(), "visibility", "PROTECTED"), 200).path("data");
        return send(owner, "POST", web + "/publish", Map.of("version", w.path("version").asLong(),
                "acknowledgeAudienceDisclosure", true), 200).path("data");
    }

    @Test
    void realPolicyIssuesGrantAndRevokeRemovesAccess() throws Exception {
        published();
        var code = send(owner, "POST", web + "/access-codes", Map.of("maxUses", 1), 201).path("data");
        var exchange = mvc.perform(post(guest + "/access").contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(Map.of("code", code.path("code").asText())))).andReturn();
        assertThat(exchange.getResponse().getStatus()).isEqualTo(200);
        String token = json.readTree(exchange.getResponse().getContentAsString()).at("/data/accessToken").asText();
        assertThat(token).hasSize(43);
        assertThat(mvc.perform(get(guest).header("X-Website-Access-Token", token)).andReturn().getResponse().getStatus()).isEqualTo(200);
        assertThat(mvc.perform(get(guest)).andReturn().getResponse().getStatus()).isEqualTo(404);
        var codes = send(owner, "GET", web + "/access-codes", null, 200).at("/data/content/0");
        send(owner, "POST", web + "/access-codes/" + codes.path("id").asLong() + "/revoke",
                Map.of("version", codes.path("version").asLong()), 200);
        assertThat(mvc.perform(get(guest).header("X-Website-Access-Token", token)).andReturn().getResponse().getStatus()).isEqualTo(404);
    }

    @Test
    void existingPublicRowsAreExcludedFromSiteDetailAndCount() throws Exception {
        published();
        var p = send(owner, "POST", web + "/posts", Map.of("slug", "article", "title", "Synthetic", "content", "Synthetic"), 201).path("data");
        send(owner, "POST", web + "/posts/" + p.path("id").asLong() + "/publish",
                Map.of("version", p.path("version").asLong(), "acknowledgeAudienceDisclosure", true), 200);
        // Simulate a previously published PUBLIC website without changing its approval epoch.
        tx(() -> {
            var w = websites.findByClanId(clan.getId()).orElseThrow();
            w.setVisibility(WebsiteVisibility.PUBLIC);
            websites.saveAndFlush(w);
        });
        for (String suffix : new String[]{"", "/posts", "/posts/article"}) {
            var response = mvc.perform(get(guest + suffix)).andReturn().getResponse();
            assertThat(response.getStatus()).isEqualTo(404);
            assertThat(response.getContentAsString()).doesNotContain("Synthetic", "totalElements");
        }
        assertThat(websites.guest(guest.substring(guest.lastIndexOf('/') + 1), "", Instant.now(), false)).isPresent();
        String slug = guest.substring(guest.lastIndexOf('/') + 1);
        assertThat(posts.guest(slug, "", Instant.now(), true, PageRequest.of(0, 1)).getTotalElements()).isZero();
        assertThat(posts.guest(slug, "", Instant.now(), false, PageRequest.of(0, 1)).getTotalElements()).isEqualTo(1);
        assertThat(posts.guestDetail(slug, "", Instant.now(), "article", true)).isEmpty();
    }
}

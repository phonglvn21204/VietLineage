package com.company.project.module.website;

import com.company.project.module.event.EventIntegrationFixture;
import com.company.project.module.website.entity.WebsiteAccessBudget;
import com.company.project.module.website.repository.AccessCodeRepository;
import com.company.project.module.website.repository.ClanWebsiteRepository;
import com.company.project.module.website.repository.WebsiteAccessBudgetRepository;
import com.company.project.module.website.repository.WebsiteAccessGrantRepository;
import com.company.project.module.website.support.WebsiteSharingClock;
import com.company.project.module.website.support.WebsiteSharingPolicy;
import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.boot.test.mock.mockito.SpyBean;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import java.security.SecureRandom;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;

abstract class WebsiteSharingFixture extends EventIntegrationFixture {
    @MockBean protected WebsiteSharingPolicy sharingPolicy;
    @SpyBean protected WebsiteSharingClock clock;
    @SpyBean protected ClanWebsiteRepository websites;
    @Autowired protected AccessCodeRepository codes;
    @Autowired protected WebsiteAccessGrantRepository grants;
    @SpyBean protected WebsiteAccessBudgetRepository budgets;
    protected Instant now;
    protected String slug;

    @BeforeEach
    void sharingFixture() {
        byte[] key = new byte[32];
        new SecureRandom().nextBytes(key);
        when(sharingPolicy.limiterSecret()).thenReturn(key);
        now = Instant.now().truncatedTo(ChronoUnit.MICROS);
        doReturn(now).when(clock).now();
        tx(() -> {
            for (int id = 0; id <= 128; id++) {
                WebsiteAccessBudget row = budgets.findById(id).orElseGet(WebsiteAccessBudget::new);
                row.setId(id);
                row.setAttempts(0);
                row.setWindowStart(null);
                budgets.save(row);
            }
            budgets.flush();
        });
    }

    protected String web() {
        return "/api/v1/clans/" + clan.getId() + "/website";
    }

    protected String guest() {
        return "/api/v1/public/clan-websites/" + slug;
    }

    protected JsonNode site(String visibility) throws Exception {
        slug = "synthetic-" + UUID.randomUUID();
        JsonNode w = send(owner, "POST", web(), Map.of("slug", slug, "title", "Synthetic website", "description", "Synthetic public text"), 201).path("data");
        if (!"PRIVATE".equals(visibility)) {
            w = send(owner, "PATCH", web(), Map.of("version", w.path("version").asLong(), "visibility", visibility), 200).path("data");
        }
        return publish(w);
    }

    protected JsonNode publish(JsonNode w) throws Exception {
        return send(owner, "POST", web() + "/publish", Map.of("version", w.path("version").asLong(), "acknowledgeAudienceDisclosure", true), 200).path("data");
    }

    protected JsonNode code(int maxUses) throws Exception {
        return send(owner, "POST", web() + "/access-codes", Map.of("maxUses", maxUses), 201).path("data");
    }

    protected JsonNode exchange(JsonNode c) throws Exception {
        return guestCall("POST", "/access", null, Map.of("code", c.path("code").asText()), 200).path("data");
    }

    protected JsonNode guestCall(String method, String suffix, String token, Object body, int status) throws Exception {
        MockHttpServletRequestBuilder req = request(HttpMethod.valueOf(method), guest() + suffix);
        if (token != null) {
            req.header("X-Website-Access-Token", token);
        }
        if (body != null) {
            req.contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(body));
        }
        var result = mvc.perform(req).andReturn();
        assertThat(result.getResponse().getStatus()).as("Guest status").isEqualTo(status);
        assertThat(result.getResponse().getHeader("Cache-Control")).isEqualTo("no-store");
        assertThat(result.getResponse().getHeader("Referrer-Policy")).isEqualTo("no-referrer");
        JsonNode parsed = json.readTree(result.getResponse().getContentAsString());
        assertThat(parsed.path("status").asInt()).isEqualTo(status);
        if (status != 200) {
            assertThat(parsed.has("data")).isFalse();
            assertThat(parsed.toString()).doesNotContain("email", "phone", PRIVATE_MARKER, "password", "codeDigest", "tokenDigest");
        }
        return parsed;
    }

    protected SharingResult guestHttp(String method, String url, Object body) throws Exception {
        MockHttpServletRequestBuilder req = request(HttpMethod.valueOf(method), url);
        if (body != null) {
            req.contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(body));
        }
        var result = mvc.perform(req).andReturn();
        return new SharingResult(result.getResponse().getStatus(), json.readTree(result.getResponse().getContentAsString()));
    }

    protected record SharingResult(int status, JsonNode body) {
        public SharingResult {
        }
    }

    protected JsonNode post(String postSlug) throws Exception {
        JsonNode p = send(owner, "POST", web() + "/posts", Map.of("slug", postSlug, "title", "Synthetic article", "content", "Reviewed text"), 201).path("data");
        return send(owner, "POST", web() + "/posts/" + p.path("id").asLong() + "/publish",
                Map.of("version", p.path("version").asLong(), "acknowledgeAudienceDisclosure", true), 200).path("data");
    }
}

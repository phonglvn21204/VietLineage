package com.company.project.module.website;

import com.company.project.module.event.EventIntegrationFixture;
import com.company.project.module.user.entity.User;
import com.company.project.module.website.entity.ClanWebsite;
import com.company.project.module.website.repository.ClanWebsiteRepository;
import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class WebsiteSlugSuggestionIntegrationTest extends EventIntegrationFixture {

    @Autowired
    private ClanWebsiteRepository websites;

    private String url() {
        return "/api/v1/clans/" + clan.getId() + "/website/suggest-slug";
    }

    @Test
    void shouldSuggestAvailableSlugWhenNotTaken() throws Exception {
        JsonNode response = send(owner, "GET", url(), null, 200);
        JsonNode data = response.path("data");

        assertThat(data.path("available").booleanValue()).isTrue();
        assertThat(data.path("baseSlug").textValue()).isNotBlank();
        assertThat(data.path("suggestions").isArray()).isTrue();
        assertThat(data.path("suggestions").size()).isGreaterThanOrEqualTo(1);
        assertThat(data.path("suggestions").get(0).textValue()).isEqualTo(data.path("baseSlug").textValue());
    }

    @Test
    void shouldProvideAlternativeSuggestionsWhenBaseSlugIsAlreadyTaken() throws Exception {
        // Find base slug first
        JsonNode initial = send(owner, "GET", url(), null, 200).path("data");
        String baseSlug = initial.path("baseSlug").textValue();

        // Create a website using that base slug
        websites.saveAndFlush(ClanWebsite.builder()
                .clan(clan)
                .slug(baseSlug)
                .title("Existing site")
                .description("Existing description")
                .theme("DEFAULT")
                .isPublished(false)
                .build());

        // Now request suggestions again
        JsonNode response = send(owner, "GET", url(), null, 200);
        JsonNode data = response.path("data");

        assertThat(data.path("available").booleanValue()).isFalse();
        assertThat(data.path("baseSlug").textValue()).isEqualTo(baseSlug);

        // Suggestions must be available and not contain the taken base slug
        JsonNode suggestions = data.path("suggestions");
        assertThat(suggestions.size()).isGreaterThanOrEqualTo(1);
        for (JsonNode suggestion : suggestions) {
            String s = suggestion.textValue();
            assertThat(s).isNotEqualTo(baseSlug);
            assertThat(websites.existsBySlug(s)).isFalse();
        }
    }

    @Test
    void shouldCheckSpecificDesiredSlugWhenProvidedInQuery() throws Exception {
        String desired = "ho-le-van-dong-ky";

        JsonNode response = send(owner, "GET", url() + "?desiredSlug=" + desired, null, 200);
        JsonNode data = response.path("data");

        assertThat(data.path("baseSlug").textValue()).isEqualTo(desired);
        assertThat(data.path("available").booleanValue()).isTrue();
        assertThat(data.path("suggestions").get(0).textValue()).isEqualTo(desired);
    }

    @Test
    void shouldRejectNonOwnerOrInvalidQuery() throws Exception {
        User otherUser = newUser();

        // Non-owner access denied
        send(otherUser, "GET", url(), null, 403);

        // Unexpected query parameters rejected
        send(owner, "GET", url() + "?unexpectedParam=1", null, 400);

        // Body in GET request rejected
        send(owner, "GET", url(), Map.of("illegal", "body"), 400);
    }
}

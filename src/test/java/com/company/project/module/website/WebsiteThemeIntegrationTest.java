package com.company.project.module.website;

import com.company.project.module.user.entity.User;
import com.company.project.module.user.enums.PlatformRole;
import com.fasterxml.jackson.databind.JsonNode;
import java.util.HashMap;
import java.util.Map;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import com.company.project.module.audit.repository.AuditLogRepository;
import org.springframework.beans.factory.annotation.Autowired;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class WebsiteThemeIntegrationTest extends WebsiteSharingFixture {
    private static final String ADMIN = "/api/v1/admin/website-themes";
    private User admin;
    @Autowired private AuditLogRepository audit;

    @BeforeEach
    void administrator() {
        admin = newUser();
        tx(() -> {
            User row = users.findById(admin.getId()).orElseThrow();
            row.setPlatformRole(PlatformRole.PLATFORM_ADMIN);
            row.setEmailVerified(true);
        });
    }

    private Map<String, Object> configuration(String primary) {
        return Map.of("layout", "HERITAGE", "font", "BE_VIETNAM_PRO", "primaryColor", primary,
                "backgroundColor", "#FFF9EE", "textColor", "#172D24", "accentColor", "#B58A42");
    }

    private Map<String, Object> input() {
        return Map.of("code", "T_" + UUID.randomUUID().toString().replace("-", "").toUpperCase(Locale.ROOT), "name", "Synthetic theme",
                "description", "Synthetic description", "active", true, "configuration", configuration("#123456"));
    }

    private JsonNode createTheme() throws Exception {
        return send(admin, "POST", ADMIN, input(), 201).path("data");
    }

    @Test
    void administratorCreatesAndUpdatesThemeWithConflictAndImmutableCode() throws Exception {
        JsonNode theme = createTheme();
        String path = ADMIN + "/" + theme.path("id").asLong();
        assertThat(theme.path("configuration").path("primaryColor").asText()).isEqualTo("#123456");
        send(admin, "GET", path, null, 200);
        JsonNode updated = send(admin, "PATCH", path, Map.of("version", theme.path("version").asLong(),
                "name", "Renamed", "configuration", configuration("#654321")), 200).path("data");
        assertThat(updated.path("version").asLong()).isEqualTo(theme.path("version").asLong() + 1);
        assertThat(updated.path("code")).isEqualTo(theme.path("code"));
        assertThat(audit.findAll()).anyMatch(entry -> "WEBSITE_THEME_UPDATE".equals(entry.getAction())
                && theme.path("id").asLong() == entry.getEntityId());
        send(admin, "PATCH", path, Map.of("version", theme.path("version").asLong(), "name", "Stale"), 409);
        send(admin, "PATCH", path, Map.of("version", updated.path("version").asLong(), "code", "OTHER"), 400);
        send(admin, "POST", ADMIN, Map.of("code", theme.path("code").asText(), "name", "Duplicate",
                "description", "Duplicate", "active", true, "configuration", configuration("#123456")), 409);
    }

    @Test
    void ordinaryOwnerAndMemberCannotAdministerAndRevokedAdminLosesAccess() throws Exception {
        JsonNode theme = createTheme();
        for (User caller : new User[]{owner, reader}) {
            send(caller, "POST", ADMIN, input(), 403);
            send(caller, "GET", ADMIN, null, 403);
            send(caller, "GET", ADMIN + "/" + theme.path("id").asLong(), null, 403);
            send(caller, "PATCH", ADMIN + "/" + theme.path("id").asLong(), Map.of("version", 0, "active", false), 403);
        }
        tx(() -> users.findById(admin.getId()).orElseThrow().setPlatformRole(PlatformRole.USER));
        send(admin, "GET", ADMIN, null, 403);
    }

    @Test
    void liveThemeChangePreservesPublicationPostsAndProtectedGrant() throws Exception {
        JsonNode theme = createTheme();
        JsonNode website = site("PROTECTED");
        JsonNode article = post("theme-article");
        String token = exchange(code(5)).path("accessToken").asText();
        var before = websites.findByClanId(clan.getId()).orElseThrow();
        JsonNode updated = send(owner, "PATCH", web(), Map.of("version", website.path("version").asLong(),
                "theme", theme.path("code").asText()), 200).path("data");
        assertThat(updated.path("isPublished").asBoolean()).isTrue();
        assertThat(updated.path("themeConfiguration").path("primaryColor").asText()).isEqualTo("#123456");
        var after = websites.findByClanId(clan.getId()).orElseThrow();
        assertThat(after.getAccessEpoch()).isEqualTo(before.getAccessEpoch());
        assertThat(after.getAudienceEpoch()).isEqualTo(before.getAudienceEpoch());
        assertThat(after.getPublishedAt()).isEqualTo(before.getPublishedAt());
        guestCall("GET", "", token, null, 200);
        guestCall("GET", "/posts/" + article.path("slug").asText(), token, null, 200);
        send(reader, "GET", web() + "/content", null, 200);
        send(reader, "PATCH", web(), Map.of("version", updated.path("version").asLong(), "theme", "DEFAULT"), 403);
        send(owner, "PATCH", web(), Map.of("version", updated.path("version").asLong(), "theme", "DEFAULT", "title", "No"), 409);
    }

    @Test
    void disablingThemeStopsNewSelectionButExistingPublicSiteUsesLatestConfiguration() throws Exception {
        JsonNode theme = createTheme();
        JsonNode website = site("PUBLIC");
        send(owner, "PATCH", web(), Map.of("version", website.path("version").asLong(), "theme", theme.path("code").asText()), 200);
        send(admin, "PATCH", ADMIN + "/" + theme.path("id").asLong(), Map.of("version", theme.path("version").asLong(),
                "active", false, "configuration", configuration("#654321")), 200);
        JsonNode content = guestCall("GET", "", null, null, 200).path("data");
        assertThat(content.path("themeConfiguration").path("primaryColor").asText()).isEqualTo("#654321");
        JsonNode available = send(owner, "GET", "/api/v1/website-themes?size=100", null, 200).path("data");
        assertThat(available.toString()).doesNotContain(theme.path("code").asText());
        String other = "/api/v1/clans/" + newClan(owner).getId() + "/website";
        send(owner, "POST", other, Map.of("slug", "theme-" + UUID.randomUUID(), "title", "Title", "description", "Description",
                "theme", theme.path("code").asText()), 409);
    }

    @Test
    void createWithThemeAndPublishPrivateWebsiteRejectsUnknownTheme() throws Exception {
        JsonNode theme = createTheme();
        JsonNode website = send(owner, "POST", web(), Map.of("slug", "theme-" + UUID.randomUUID(), "title", "Title",
                "description", "Description", "theme", theme.path("code").asText()), 201).path("data");
        JsonNode published = publish(website);
        send(owner, "PATCH", web(), Map.of("version", published.path("version").asLong(), "theme", "NOT_REGISTERED"), 400);
        send(reader, "GET", web() + "/content", null, 200);
    }

    @Test
    void malformedConfigurationAndPaginationAreRejected() throws Exception {
        for (Map<String, String> config : List.of(Map.of("layout", "CUSTOM"),
                Map.of("html", "<script>alert(1)</script>"))) {
            var body = new HashMap<>(input());
            body.put("configuration", config);
            send(admin, "POST", ADMIN, body, 400);
        }
        var body = new HashMap<>(input());
        body.put("previewImageUrl", "javascript:alert(1)");
        send(admin, "POST", ADMIN, body, 400);
        send(admin, "GET", ADMIN + "?size=101", null, 400);
        send(owner, "GET", "/api/v1/website-themes?page=-1", null, 400);
    }

    @Test
    void concurrentCreatesCannotDuplicateThemeCode() throws Exception {
        Map<String, Object> body = input();
        CountDownLatch start = new CountDownLatch(1);
        var executor = Executors.newFixedThreadPool(2);
        try {
            Callable<Integer> create = () -> {
                assertThat(start.await(10, TimeUnit.SECONDS)).isTrue();
                return http(admin, "POST", ADMIN, body).status();
            };
            var first = executor.submit(create);
            var second = executor.submit(create);
            start.countDown();
            assertThat(List.of(first.get(20, TimeUnit.SECONDS), second.get(20, TimeUnit.SECONDS)))
                    .containsExactlyInAnyOrder(201, 409);
        } finally {
            executor.shutdownNow();
        }
    }

    @Test
    void defaultRemainsSelectableAndPreviewImageCanBeCleared() throws Exception {
        JsonNode list = send(admin, "GET", ADMIN + "?size=100", null, 200).path("data").path("content");
        JsonNode defaultTheme = null;
        for (JsonNode theme : list) {
            if ("DEFAULT".equals(theme.path("code").asText())) {
                defaultTheme = theme;
            }
        }
        assertThat(defaultTheme).isNotNull();
        send(admin, "PATCH", ADMIN + "/" + defaultTheme.path("id").asLong(),
                Map.of("version", defaultTheme.path("version").asLong(), "active", false), 409);
        JsonNode theme = createTheme();
        String path = ADMIN + "/" + theme.path("id").asLong();
        JsonNode updated = send(admin, "PATCH", path, Map.of("version", theme.path("version").asLong(),
                "previewImageUrl", "https://assets.example.test/theme.webp"), 200).path("data");
        var clear = new HashMap<String, Object>();
        clear.put("version", updated.path("version").asLong());
        clear.put("previewImageUrl", null);
        assertThat(send(admin, "PATCH", path, clear, 200).path("data").path("previewImageUrl").isNull()
                || !send(admin, "GET", path, null, 200).path("data").has("previewImageUrl")).isTrue();
    }

    @Test
    void coTrangThemeIsActiveInCatalogueAndSelectableByOwner() throws Exception {
        JsonNode list = send(owner, "GET", "/api/v1/website-themes?size=100", null, 200)
                .path("data").path("content");
        assertThat(list).anyMatch(item -> "CO_TRANG".equals(item.path("code").asText())
                && "CO_TRANG".equals(item.path("configuration").path("layout").asText()));

        JsonNode created = send(owner, "POST", web(),
                Map.of("slug", "theme-" + UUID.randomUUID(), "title", "Gia phả Cổ trang",
                        "description", "Mô tả", "theme", "CO_TRANG"), 201)
                .path("data");
        assertThat(created.path("theme").asText()).isEqualTo("CO_TRANG");
        assertThat(created.path("themeConfiguration").path("layout").asText()).isEqualTo("CO_TRANG");
    }
}

package com.company.project.module.website;

import com.company.project.module.audit.repository.AuditLogRepository;
import com.company.project.module.clan.entity.Clan;
import com.company.project.module.clan.enums.MembershipStatus;
import com.company.project.module.clan.enums.ClanRoleType;
import com.company.project.module.clan.entity.ClanRole;
import com.company.project.module.clan.repository.ClanRoleRepository;
import com.company.project.module.event.EventIntegrationFixture;
import com.company.project.module.event.entity.Event;
import com.company.project.module.event.enums.EventStatus;
import com.company.project.module.media.entity.MediaAlbum;
import com.company.project.module.media.repository.MediaAlbumRepository;
import com.company.project.module.user.entity.User;
import com.company.project.module.user.enums.UserStatus;
import com.company.project.module.website.entity.ClanWebsite;
import com.company.project.module.website.enums.WebsiteVisibility;
import com.company.project.module.website.repository.ClanWebsiteRepository;
import com.company.project.module.website.support.WebsiteConstraintViolation;
import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.hibernate.exception.ConstraintViolationException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.mock.mockito.SpyBean;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import java.time.Instant;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;

class WebsiteIntegrationTest extends EventIntegrationFixture {
    @Autowired private ClanWebsiteRepository websites;
    @SpyBean private AuditLogRepository audit;
    @Autowired private ClanRoleRepository roles;
    @Autowired private MediaAlbumRepository albums;

    private String web() {
        return "/api/v1/clans/" + clan.getId() + "/website";
    }

    private JsonNode call(User caller, String method, String suffix, Object body, int status) throws Exception {
        JsonNode response = send(caller, method, web() + suffix, body, status);
        return response.path("data");
    }

    private JsonNode create() throws Exception {
        return call(owner, "POST", "", Map.of("slug", "synthetic-" + UUID.randomUUID(), "title", PRIVATE_MARKER,
                "description", "Synthetic website description"), 201);
    }

    @Test
    void managerReadsPostContextButCannotChangeWebsiteSettings() throws Exception {
        var site = create();
        var membership = memberships.findByUserIdAndClanId(reader.getId(), clan.getId()).orElseThrow();
        membership.setRole(roles.saveAndFlush(ClanRole.builder().clan(clan)
                .code(ClanRoleType.CLAN_MANAGER).name("Manager").build()));
        memberships.saveAndFlush(membership);
        assertThat(call(reader, "GET", "", null, 200).path("id").asLong()).isEqualTo(site.path("id").asLong());
        call(reader, "PATCH", "", Map.of("version", site.path("version").asLong(), "title", "Not allowed"), 403);
        membership.setRole(null);
        memberships.saveAndFlush(membership);
        call(reader, "GET", "", null, 403);
    }

    private JsonNode publish(JsonNode website) throws Exception {
        return call(owner, "POST", "/publish", Map.of("version", website.path("version").longValue(),
                "acknowledgeAudienceDisclosure", true), 200);
    }

    @Test
    void ownerSelectsWebsiteContentWithoutGrantingGuestAccess() throws Exception {
        JsonNode website = create();
        JsonNode empty = call(owner, "GET", "/selection", null, 200);
        assertThat(empty.path("configured").asBoolean()).isFalse();
        call(reader, "PUT", "/selection", Map.of("version", website.path("version").asLong(),
                "treeIds", List.of(), "eventIds", List.of(), "albumIds", List.of()), 403);
        call(owner, "PUT", "/selection", Map.of("version", website.path("version").asLong(),
                "treeIds", List.of(99999999), "eventIds", List.of(), "albumIds", List.of()), 400);
        JsonNode saved = call(owner, "PUT", "/selection", Map.of("version", website.path("version").asLong(),
                "treeIds", List.of(), "eventIds", List.of(), "albumIds", List.of()), 200);
        assertThat(saved.path("configured").asBoolean()).isTrue();
        assertThat(saved.path("version").asLong()).isEqualTo(website.path("version").asLong() + 1);
        call(owner, "PUT", "/selection", Map.of("version", website.path("version").asLong(),
                "treeIds", List.of(), "eventIds", List.of(), "albumIds", List.of()), 409);
        call(reader, "GET", "/content/selection", null, 404);
        publish(saved);
        JsonNode visible = call(reader, "GET", "/content/selection", null, 200);
        assertThat(visible.path("configured").asBoolean()).isTrue();
        assertThat(visible.path("treeIds").size()).isZero();
        call(newUser(), "GET", "/content/selection", null, 404);
    }

    @Test
    void selectedResourcesAreReadOnlyWhileTheyRemainInClanAndPublished() throws Exception {
        JsonNode website = create();
        Event selectedEvent = event(EventStatus.PUBLISHED);
        MediaAlbum album = albums.saveAndFlush(MediaAlbum.builder().clan(clan).name("Family photos").build());
        JsonNode saved = call(owner, "PUT", "/selection", Map.of("version", website.path("version").asLong(),
                "treeIds", List.of(tree.getId()), "eventIds", List.of(selectedEvent.getId()),
                "albumIds", List.of(album.getId())), 200);
        publish(saved);
        JsonNode visible = call(reader, "GET", "/content/selection", null, 200);
        assertThat(visible.path("treeIds").get(0).asLong()).isEqualTo(tree.getId());
        assertThat(visible.path("eventIds").get(0).asLong()).isEqualTo(selectedEvent.getId());
        assertThat(visible.path("albumIds").get(0).asLong()).isEqualTo(album.getId());
        tx(() -> events.findById(selectedEvent.getId()).orElseThrow().setStatus(EventStatus.CANCELLED));
        JsonNode afterCancel = call(reader, "GET", "/content/selection", null, 200);
        assertThat(afterCancel.path("eventIds").size()).isZero();
    }

    @Test
    void ownerCreatesPrivateWebsiteAndContentAppearsOnlyAfterPublish() throws Exception {
        JsonNode w = create();
        assertThat(w.path("visibility").asText()).isEqualTo("PRIVATE");
        assertThat(w.path("isPublished").asBoolean()).isFalse();
        call(reader, "GET", "/content", null, 404);
        JsonNode published = publish(w);
        assertThat(published.path("version").asLong()).isEqualTo(w.path("version").asLong() + 1);
        JsonNode content = call(reader, "GET", "/content", null, 200);
        List<String> fields = new ArrayList<>();
        content.fieldNames().forEachRemaining(fields::add);
        assertThat(fields).containsExactlyInAnyOrder("slug", "title", "description", "theme", "themeConfiguration");
        assertThat(content.path("title").asText()).isEqualTo(PRIVATE_MARKER);
        assertThat(content.toString()).doesNotContain("email", "phone", "author", "owner", "posts", "code");
        assertThat(websites.findByClanId(clan.getId()).orElseThrow().getPublishedAt()).isBetween(Instant.now().minusSeconds(20), Instant.now());
    }

    @Test
    void metadataAndLifecycleHaveOneVersionIncrementAndNoLiveEdit() throws Exception {
        JsonNode w = create();
        JsonNode update = call(owner, "PATCH", "", Map.of("version", w.path("version").asLong(), "title", "New title"), 200);
        assertThat(update.path("version").asLong()).isEqualTo(w.path("version").asLong() + 1);
        assertThat(update.path("description")).isEqualTo(w.path("description"));
        JsonNode p = publish(update);
        call(owner, "PATCH", "", Map.of("version", p.path("version").asLong(), "title", "Forbidden live edit"), 409);
        JsonNode hidden = call(owner, "POST", "/unpublish", Map.of("version", p.path("version").asLong()), 200);
        assertThat(hidden.path("version").asLong()).isEqualTo(p.path("version").asLong() + 1);
        call(reader, "GET", "/content", null, 404);
        ClanWebsite row = websites.findByClanId(clan.getId()).orElseThrow();
        assertThat(row.getAccessEpoch()).isEqualTo(1);
        assertThat(row.getAudienceEpoch()).isZero();
        assertThat(row.getPublishedOwnerId()).isEqualTo(owner.getId());
        assertThat(row.getTitle()).isEqualTo("New title");
    }

    @Test
    void managementCannotBeInheritedFromMembershipAndOutsiderCannotReadContent() throws Exception {
        JsonNode w = create();
        publish(w);
        ClanRole leader = roles.saveAndFlush(ClanRole.builder().clan(clan).code(ClanRoleType.CLAN_ADMINISTRATOR).name("Synthetic administrator").build());
        tx(() -> memberships.findByUserIdAndClanId(reader.getId(), clan.getId()).orElseThrow().setRole(leader));
        call(reader, "GET", "", null, 403);
        call(reader, "PATCH", "", Map.of("version", 0, "title", "No"), 403);
        call(newUser(), "GET", "/content", null, 404);
        call(newUser(), "POST", "", Map.of("slug", "other", "title", "No", "description", "No"), 403);
    }

    @ParameterizedTest
    @EnumSource(value = MembershipStatus.class, names = {"PENDING", "INACTIVE", "REMOVED", "BANNED"})
    void nonActiveMembershipCannotRead(MembershipStatus status) throws Exception {
        publish(create());
        tx(() -> memberships.findByUserIdAndClanId(reader.getId(), clan.getId()).ifPresent(m -> m.setStatus(status)));
        call(reader, "GET", "/content", null, 404);
    }

    @Test
    void changedOwnerAndInactiveOwnerHidePublicationUntilExplicitReview() throws Exception {
        JsonNode p = publish(create());
        User newOwner = newUser();
        tx(() -> clans.findById(clan.getId()).orElseThrow().setOwner(newOwner));
        call(reader, "GET", "/content", null, 404);
        call(owner, "GET", "", null, 403);
        JsonNode h = call(newOwner, "POST", "/unpublish", Map.of("version", p.path("version").asLong()), 200);
        call(newOwner, "POST", "/publish", Map.of("version", h.path("version").asLong(), "acknowledgeAudienceDisclosure", true), 200);
        call(reader, "GET", "/content", null, 200);
        tx(() -> users.findById(newOwner.getId()).orElseThrow().setStatus(UserStatus.INACTIVE));
        call(reader, "GET", "/content", null, 404);
    }

    @Test
    void legacyFlagAndStaleAudienceEpochDoNotPublish() throws Exception {
        ClanWebsite legacy = websites.saveAndFlush(ClanWebsite.builder().clan(clan).slug("legacy-" + UUID.randomUUID())
                .title(PRIVATE_MARKER).description("Legacy description").theme("DEFAULT").isPublished(true).build());
        call(reader, "GET", "/content", null, 404);
        JsonNode h = call(owner, "POST", "/unpublish", Map.of("version", legacy.getVersion()), 200);
        JsonNode p = publish(h);
        tx(() -> {
            ClanWebsite row = websites.findById(legacy.getId()).orElseThrow();
            row.setVisibility(WebsiteVisibility.PUBLIC);
            row.setAudienceEpoch(1);
        });
        call(reader, "GET", "/content", null, 404);
        tx(() -> { ClanWebsite row = websites.findById(legacy.getId()).orElseThrow(); row.setVisibility(WebsiteVisibility.PRIVATE); row.setAudienceEpoch(2); });
        call(reader, "GET", "/content", null, 404);
        assertThat(p.path("isPublished").asBoolean()).isTrue();
    }

    @Test
    void nullOwnerIsFailClosed() throws Exception {
        create();
        tx(() -> clans.findById(clan.getId()).orElseThrow().setOwner(null));
        call(owner, "GET", "", null, 403);
        call(reader, "GET", "/content", null, 404);
    }

    @Test
    void duplicateClanAndSlugCannotCreateAnotherWebsite() throws Exception {
        JsonNode w = create();
        call(owner, "POST", "", Map.of("slug", "new-" + UUID.randomUUID(), "title", "No", "description", "No"), 409);
        Clan other = newClan(owner);
        var result = mvc.perform(request(HttpMethod.POST, "/api/v1/clans/" + other.getId() + "/website")
                .header("Authorization", bearer(owner)).contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(Map.of("slug", w.path("slug").asText(), "title", "No", "description", "No"))))
                .andReturn();
        Throwable error = result.getResolvedException();
        Throwable cause = error;
        while (cause != null && !(cause instanceof ConstraintViolationException)) {
            cause = cause.getCause();
        }
        assertThat(cause).isInstanceOf(ConstraintViolationException.class);
        ConstraintViolationException constraint = (ConstraintViolationException) cause;
        String name = constraint.getConstraintName();
        int end = name.indexOf(" ON ");
        String signature = end >= 0 ? name.substring(0, end) : name;
        assertThat(WebsiteConstraintViolation.uniqueName(error)).as("state=%s vendor=%s signature=%s",
                constraint.getSQLState(), constraint.getSQLException().getClass().getName(), signature)
                .isEqualTo("uk_clan_websites_slug");
        assertThat(result.getResponse().getStatus()).isEqualTo(409);
        assertThat(websites.findByClanId(other.getId())).isEmpty();
    }

    @Test
    void malformedAndStaleRequestsLeaveDataAndVersionUnchanged() throws Exception {
        JsonNode w = create();
        call(owner, "PATCH", "", Map.of("version", w.path("version").asLong(), "title", w.path("title").asText()), 400);
        call(owner, "PATCH", "", Map.of("version", 100, "title", "No"), 409);
        call(owner, "PATCH", "", Map.of("version", 0, "title", "No", "coverImageUrl", "https://invalid.test/private"), 400);
        call(owner, "GET", "?includePrivate=true", null, 400);
        call(owner, "GET", "", Map.of("anything", 1), 400);
        assertThat(call(owner, "GET", "", null, 200)).isEqualTo(w);
    }

    @Test
    void errorsAndAuthFailuresHavePrivateHeadersAndNoSecrets() throws Exception {
        var missing = mvc.perform(request(HttpMethod.GET, web())).andReturn().getResponse();
        assertThat(missing.getStatus()).isEqualTo(401);
        assertThat(missing.getHeader("Cache-Control")).contains("no-store");
        assertThat(missing.getHeader("Referrer-Policy")).isEqualTo("no-referrer");
        var malformed = mvc.perform(request(HttpMethod.POST, web()).header("Authorization", bearer(owner))
                .contentType(MediaType.APPLICATION_JSON).content("{\"title\":\"a\",\"title\":\"b\"}")).andReturn().getResponse();
        assertThat(malformed.getStatus()).isEqualTo(400);
        assertThat(malformed.getContentAsString()).doesNotContain(PRIVATE_MARKER, "email", "phone", "title");
        assertThat(malformed.getHeader("Referrer-Policy")).isEqualTo("no-referrer");
    }

    @Test
    void auditFailureRollsBackAndUnrelatedIntegrityDoesNotBecomeConflict() throws Exception {
        JsonNode w = create();
        doThrow(new DataIntegrityViolationException("SYNTHETIC-PRIVATE-SQL uk_clan_websites_slug"))
                .when(audit).saveAndFlush(any());
        JsonNode error = send(owner, "PATCH", web(), Map.of("version", w.path("version").asLong(), "title", "No"), 500);
        assertThat(error.path("errorCode").asText()).isEqualTo("WEBSITE_INTERNAL_ERROR");
        assertThat(error.toString()).doesNotContain("SYNTHETIC-PRIVATE-SQL", "uk_clan_websites_slug");
        assertThat(call(owner, "GET", "", null, 200)).isEqualTo(w);
    }

    @Test
    void unicodePayloadUsesUtf8AndWrongContentTypeIsClientError() throws Exception {
        String title = "\u0110\u1ed9i ki\u1ec3m th\u1eed";
        var response = mvc.perform(request(HttpMethod.POST, web()).header("Authorization", bearer(owner))
                .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(Map.of("slug", "unicode-" + UUID.randomUUID(),
                        "title", title, "description", "Synthetic")))).andReturn().getResponse();
        assertThat(response.getStatus()).isEqualTo(201);
        assertThat(json.readTree(response.getContentAsString(StandardCharsets.UTF_8)).at("/data/title").asText()).isEqualTo(title);
        var wrong = mvc.perform(request(HttpMethod.PATCH, web()).header("Authorization", bearer(owner))
                .contentType(MediaType.TEXT_PLAIN).content("{\"version\":0,\"title\":\"No\"}")).andReturn().getResponse();
        assertThat(wrong.getStatus()).isEqualTo(415);
        assertThat(wrong.getHeader("Cache-Control")).contains("no-store");
    }

    @Test
    void repeatedCommandsAndMissingAttestationDoNotChangeVersion() throws Exception {
        JsonNode w = create();
        call(owner, "POST", "/unpublish", Map.of("version", w.path("version").asLong()), 409);
        call(owner, "POST", "/publish", Map.of("version", w.path("version").asLong()), 400);
        JsonNode p = publish(w);
        call(owner, "POST", "/publish", Map.of("version", p.path("version").asLong(), "acknowledgeAudienceDisclosure", true), 409);
        assertThat(call(owner, "GET", "", null, 200)).isEqualTo(p);
        assertThat(audit.findAll().stream().filter(a -> "CLAN_WEBSITE".equals(a.getEntityType())
                && Long.valueOf(p.path("id").asLong()).equals(a.getEntityId()))).hasSize(2);
    }
}

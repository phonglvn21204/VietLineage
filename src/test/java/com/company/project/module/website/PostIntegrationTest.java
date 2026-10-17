package com.company.project.module.website;

import com.company.project.module.audit.repository.AuditLogRepository;
import com.company.project.module.clan.enums.MembershipStatus;
import com.company.project.module.event.EventIntegrationFixture;
import com.company.project.module.user.entity.User;
import com.company.project.module.user.enums.UserStatus;
import com.company.project.module.website.entity.ClanWebsite;
import com.company.project.module.website.entity.Post;
import com.company.project.module.website.enums.PostStatus;
import com.company.project.module.website.repository.ClanWebsiteRepository;
import com.company.project.module.website.repository.PostRepository;
import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.mock.mockito.SpyBean;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import java.time.Instant;
import java.sql.Timestamp;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;

class PostIntegrationTest extends EventIntegrationFixture {
    @Autowired private PostRepository posts;
    @Autowired private ClanWebsiteRepository websites;
    @Autowired private JdbcTemplate jdbc;
    @SpyBean private AuditLogRepository audit;
    private ClanWebsite website;
    private String web;

    @BeforeEach
    void websiteFixture() throws Exception {
        web = "/api/v1/clans/" + clan.getId() + "/website";
        send(owner, "POST", web, Map.of("slug", "posts-" + UUID.randomUUID(), "title", "Synthetic", "description", "Synthetic"), 201);
        website = websites.findByClanId(clan.getId()).orElseThrow();
    }

    private JsonNode call(User caller, String method, String suffix, Object body, int status) throws Exception {
        return send(caller, method, web + suffix, body, status).path("data");
    }

    @Override
    protected JsonNode send(User caller, String method, String url, Object body, int status) throws Exception {
        var req = request(HttpMethod.valueOf(method), url).header("Authorization", bearer(caller));
        if (body != null) {
            req.contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(body));
        }
        var response = mvc.perform(req).andReturn().getResponse();
        String raw = response.getContentAsString(StandardCharsets.UTF_8);
        assertThat(response.getHeader("Cache-Control")).contains("no-store");
        assertThat(response.getHeader("Referrer-Policy")).isEqualTo("no-referrer");
        assertThat(response.getStatus()).as("HTTP %s %s", method, url).isEqualTo(status);
        JsonNode parsed = raw.isEmpty() ? json.nullNode() : json.readTree(raw);
        if (status != 204) {
            assertThat(parsed.path("status").asInt()).isEqualTo(status);
        } else {
            assertThat(raw).isEmpty();
        }
        return parsed;
    }

    private JsonNode create(String slug) throws Exception {
        return call(owner, "POST", "/posts", Map.of("slug", slug, "title", "Synthetic title", "content", PRIVATE_MARKER,
                "excerpt", "Synthetic excerpt"), 201);
    }

    private String path(JsonNode post) {
        return "/posts/" + post.path("id").asLong();
    }

    private JsonNode publish(JsonNode post) throws Exception {
        return call(owner, "POST", path(post) + "/publish", Map.of("version", post.path("version").asLong(), "acknowledgeAudienceDisclosure", true), 200);
    }

    private void publishSite(User actor) throws Exception {
        JsonNode w = call(actor, "GET", "", null, 200);
        call(actor, "POST", "/publish", Map.of("version", w.path("version").asLong(), "acknowledgeAudienceDisclosure", true), 200);
    }

    @Test
    void createAndPreparedPublishAreNotVisibleBeforeSitePublication() throws Exception {
        JsonNode p = create("prepared");
        assertThat(p.path("authorId").asLong()).isEqualTo(owner.getId());
        assertThat(p.path("websiteId").asLong()).isEqualTo(website.getId());
        assertThat(p.path("status").asText()).isEqualTo("DRAFT");
        assertThat(p.path("version").asLong()).isZero();
        call(reader, "GET", "/content/posts", null, 404);
        JsonNode published = publish(p);
        assertThat(published.path("version").asLong()).isEqualTo(1);
        call(reader, "GET", "/content/posts/prepared", null, 404);
        publishSite(owner);
        JsonNode content = call(reader, "GET", "/content/posts/prepared", null, 200);
        assertFields(content, "slug", "title", "content", "excerpt", "publishedAt");
        assertThat(content.path("content").asText()).isEqualTo(PRIVATE_MARKER);
        assertThat(content.toString()).doesNotContain("author", "email", "phone", "properties", "cover", "websiteId", "status", "version");
        Post stored = posts.findById(p.path("id").asLong()).orElseThrow();
        assertThat(stored.getPublishedVersion()).isEqualTo(stored.getVersion());
        assertThat(stored.getPublishedAt()).isBetween(Instant.now().minusSeconds(20), Instant.now());
    }

    @Test
    void lifecycleHasSingleVersionIncrementNoLiveEditAndNoRestore() throws Exception {
        JsonNode p = publish(create("lifecycle"));
        publishSite(owner);
        call(owner, "PATCH", path(p), Map.of("version", 1, "title", "No live edit"), 409);
        call(owner, "DELETE", path(p) + "?version=1", null, 409);
        JsonNode h = call(owner, "POST", path(p) + "/hide", Map.of("version", 1), 200);
        assertThat(h.path("version").asLong()).isEqualTo(2);
        call(reader, "GET", "/content/posts/lifecycle", null, 404);
        JsonNode edited = call(owner, "PATCH", path(p), Map.of("version", 2, "title", "Reviewed again"), 200);
        assertThat(edited.path("status").asText()).isEqualTo("DRAFT");
        assertThat(edited.path("version").asLong()).isEqualTo(3);
        assertThat(edited.path("content")).isEqualTo(p.path("content"));
        call(owner, "PATCH", path(p), Map.of("version", 2, "content", "Stale"), 409);
        JsonNode republished = publish(edited);
        assertThat(republished.path("version").asLong()).isEqualTo(4);
        call(reader, "GET", "/content/posts/lifecycle", null, 200);
        JsonNode hidden = call(owner, "POST", path(p) + "/hide", Map.of("version", 4), 200);
        call(owner, "DELETE", path(p) + "?version=" + hidden.path("version").asLong(), null, 204);
        call(owner, "GET", path(p), null, 404);
        call(owner, "PATCH", path(p), Map.of("version", 6, "title", "Restore"), 404);
        call(owner, "POST", path(p) + "/publish", Map.of("version", 6, "acknowledgeAudienceDisclosure", true), 404);
        assertThat(posts.findById(p.path("id").asLong()).orElseThrow().getStatus()).isEqualTo(PostStatus.DELETED);
        assertThat(call(owner, "GET", "/posts", null, 200).path("totalElements").asLong()).isZero();
    }

    @Test
    void excerptCanBeClearedButNoOpRequiredNullAndForgedFieldsAreAtomic() throws Exception {
        JsonNode p = create("atomic");
        call(owner, "PATCH", path(p), Map.of("version", 0, "title", p.path("title").asText()), 400);
        call(owner, "PATCH", path(p), Map.of("version", 0, "authorId", reader.getId()), 400);
        Map<String, Object> body = new HashMap<>();
        body.put("version", 0);
        body.put("title", null);
        call(owner, "PATCH", path(p), body, 400);
        body.remove("title");
        body.put("excerpt", null);
        JsonNode clear = call(owner, "PATCH", path(p), body, 200);
        assertThat(clear.path("excerpt").isNull()).isTrue();
        assertThat(clear.path("version").asLong()).isEqualTo(1);
        call(owner, "PATCH", path(p), body, 409);
        assertThat(call(owner, "GET", path(p), null, 200)).isEqualTo(clear);
    }

    @Test
    void slugIsReservedEvenAfterSoftDeleteButCanBeUsedInAnotherWebsite() throws Exception {
        JsonNode p = create("reserved-slug");
        call(owner, "POST", "/posts", Map.of("slug", "reserved-slug", "title", "No", "content", "No"), 409);
        call(owner, "DELETE", path(p) + "?version=0", null, 204);
        JsonNode error = send(owner, "POST", web + "/posts", Map.of("slug", "reserved-slug", "title", "No", "content", "No"), 409);
        assertThat(error.path("errorCode").asText()).isEqualTo("POST_SLUG_CONFLICT");
        var other = newClan(owner);
        String otherWeb = "/api/v1/clans/" + other.getId() + "/website";
        send(owner, "POST", otherWeb, Map.of("slug", "other-" + UUID.randomUUID(), "title", "Other", "description", "Other"), 201);
        send(owner, "POST", otherWeb + "/posts", Map.of("slug", "reserved-slug", "title", "Other", "content", "Other"), 201);
        send(owner, "GET", otherWeb + path(p), null, 404);
    }

    @Test
    void memberAndOutsiderCannotWriteOrReadManagement() throws Exception {
        JsonNode p = create("permissions");
        for (User actor : List.of(reader, newUser())) {
            call(actor, "GET", "/posts", null, 403);
            call(actor, "GET", path(p), null, 403);
            call(actor, "POST", "/posts", Map.of("slug", "denied", "title", "No", "content", "No"), 403);
            call(actor, "PATCH", path(p), Map.of("version", 0, "title", "No"), 403);
            call(actor, "POST", path(p) + "/publish", Map.of("version", 0, "acknowledgeAudienceDisclosure", true), 403);
            call(actor, "POST", path(p) + "/hide", Map.of("version", 0), 403);
            call(actor, "DELETE", path(p) + "?version=0", null, 403);
        }
        publish(p);
        publishSite(owner);
        call(newUser(), "GET", "/content/posts", null, 404);
        call(newUser(), "GET", "/content/posts/permissions", null, 404);
    }

    @ParameterizedTest
    @EnumSource(value = MembershipStatus.class, names = {"PENDING", "INACTIVE", "REMOVED", "BANNED"})
    void nonActiveMembershipHasNoListCountOrContent(MembershipStatus status) throws Exception {
        publish(create("membership"));
        publishSite(owner);
        tx(() -> memberships.findByUserIdAndClanId(reader.getId(), clan.getId()).orElseThrow().setStatus(status));
        call(reader, "GET", "/content/posts", null, 404);
        call(reader, "GET", "/content/posts/membership", null, 404);
        call(owner, "GET", "/content/posts/membership", null, 200);
    }

    @Test
    void newOwnerCannotInheritOldPostApprovalAfterWebsiteReview() throws Exception {
        JsonNode p = publish(create("owner-change"));
        publishSite(owner);
        User replacement = newUser();
        tx(() -> clans.findById(clan.getId()).orElseThrow().setOwner(replacement));
        call(reader, "GET", "/content/posts", null, 404);
        call(owner, "GET", path(p), null, 403);
        JsonNode w = call(replacement, "GET", "", null, 200);
        call(replacement, "POST", "/unpublish", Map.of("version", w.path("version").asLong()), 200);
        publishSite(replacement);
        assertThat(call(reader, "GET", "/content/posts", null, 200).path("totalElements").asLong()).isZero();
        call(reader, "GET", "/content/posts/owner-change", null, 404);
        JsonNode h = call(replacement, "POST", path(p) + "/hide", Map.of("version", 1), 200);
        call(replacement, "POST", path(p) + "/publish", Map.of("version", h.path("version").asLong(), "acknowledgeAudienceDisclosure", true), 200);
        call(reader, "GET", "/content/posts/owner-change", null, 200);
        tx(() -> users.findById(replacement.getId()).orElseThrow().setStatus(UserStatus.INACTIVE));
        call(reader, "GET", "/content/posts/owner-change", null, 404);
    }

    @Test
    void siteUnpublishHidesListAndRepublishSameAudienceKeepsReviewedPost() throws Exception {
        JsonNode p = publish(create("site-stop"));
        publishSite(owner);
        JsonNode w = call(owner, "GET", "", null, 200);
        call(owner, "POST", "/unpublish", Map.of("version", w.path("version").asLong()), 200);
        call(reader, "GET", "/content/posts", null, 404);
        call(reader, "GET", "/content/posts/site-stop", null, 404);
        assertThat(call(owner, "GET", path(p), null, 200)).isEqualTo(p);
        publishSite(owner);
        call(reader, "GET", "/content/posts/site-stop", null, 200);
    }

    @Test
    void legacyPublishedAndStaleContentVersionCannotBecomeReaderVisible() throws Exception {
        Post legacy = posts.saveAndFlush(Post.builder().website(website).author(owner).slug("legacy-post")
                .title("Legacy").content(PRIVATE_MARKER).coverImageUrl("https://invalid.test/private").status(PostStatus.PUBLISHED).build());
        publishSite(owner);
        call(reader, "GET", "/content/posts/legacy-post", null, 404);
        assertThat(call(reader, "GET", "/content/posts", null, 200).path("totalElements").asLong()).isZero();
        JsonNode h = call(owner, "POST", "/posts/" + legacy.getId() + "/hide", Map.of("version", 0), 200);
        publish(h);
        JsonNode content = call(reader, "GET", "/content/posts/legacy-post", null, 200);
        assertThat(content.toString()).doesNotContain("cover", "invalid.test");
        tx(() -> posts.findById(legacy.getId()).orElseThrow().setContent("Unreviewed SQL fixture change"));
        call(reader, "GET", "/content/posts/legacy-post", null, 404);
    }

    @Test
    void stablePagingUsesPublishedTimestampAndIdBeforeCountWithoutDraftLeaks() throws Exception {
        List<String> expected = new ArrayList<>();
        for (int i = 0; i < 5; i++) {
            JsonNode p = publish(create("page-" + i));
            jdbc.update("update posts set published_at=? where id=?", Timestamp.from(Instant.parse("2026-10-12T00:00:00Z")), p.path("id").asLong());
            expected.add(0, p.path("slug").asText());
            create("draft-" + i);
        }
        JsonNode deleted = create("deleted");
        call(owner, "DELETE", path(deleted) + "?version=0", null, 204);
        JsonNode hidden = publish(create("hidden"));
        call(owner, "POST", path(hidden) + "/hide", Map.of("version", 1), 200);
        publishSite(owner);
        List<String> actual = new ArrayList<>();
        for (int page = 0; page < 3; page++) {
            JsonNode result = call(reader, "GET", "/content/posts?page=" + page + "&size=2", null, 200);
            assertThat(result.path("totalElements").asLong()).isEqualTo(5);
            assertThat(result.path("totalPages").asInt()).isEqualTo(3);
            assertThat(result.path("last").asBoolean()).isEqualTo(page == 2);
            result.path("content").forEach(item -> { assertFields(item, "slug", "title", "excerpt", "publishedAt"); actual.add(item.path("slug").asText()); });
            assertThat(result.toString()).doesNotContain(PRIVATE_MARKER, "draft-", "hidden", "deleted", "author");
        }
        assertThat(actual).containsExactlyElementsOf(expected).doesNotHaveDuplicates();
        JsonNode ownerPage = call(owner, "GET", "/posts?status=DRAFT&size=2", null, 200);
        assertThat(ownerPage.path("totalElements").asLong()).isEqualTo(5);
        ownerPage.path("content").forEach(item -> assertFields(item, "id", "slug", "title", "status", "version", "publishedAt"));
        assertThat(ownerPage.toString()).doesNotContain(PRIVATE_MARKER, "author", "properties", "cover");
        assertThat(call(owner, "GET", "/posts", null, 200).path("totalElements").asLong()).isEqualTo(11);
    }

    @Test
    void softDeletePreservesPropertyAndLegacyMediaReference() throws Exception {
        JsonNode p = create("dependencies");
        jdbc.update("insert into post_properties(created_at,updated_at,post_id,property_key,property_value) values(current_timestamp,current_timestamp,?,'synthetic','preserve')", p.path("id").asLong());
        jdbc.update("update posts set cover_image_url='https://invalid.test/preserve' where id=?", p.path("id").asLong());
        call(owner, "DELETE", path(p) + "?version=0", null, 204);
        assertThat(jdbc.queryForObject("select count(*) from post_properties where post_id=?", Long.class, p.path("id").asLong())).isEqualTo(1);
        assertThat(posts.findById(p.path("id").asLong()).orElseThrow().getCoverImageUrl()).isEqualTo("https://invalid.test/preserve");
    }

    @Test
    void auditFailureIsSanitizedAndRollsBackMutationAndVersion() throws Exception {
        JsonNode p = create("audit-rollback");
        doThrow(new DataIntegrityViolationException("SYNTHETIC-PRIVATE-SQL uk_posts_website_slug")).when(audit).saveAndFlush(any());
        JsonNode error = send(owner, "PATCH", web + path(p), Map.of("version", 0, "content", "No"), 500);
        assertThat(error.path("errorCode").asText()).isEqualTo("WEBSITE_INTERNAL_ERROR");
        assertThat(error.toString()).doesNotContain("SYNTHETIC-PRIVATE-SQL", "uk_posts_website_slug", PRIVATE_MARKER);
        assertThat(call(owner, "GET", path(p), null, 200)).isEqualTo(p);
    }

    @Test
    void commandAttestationAndInvalidQueryOrBodyCannotMutate() throws Exception {
        JsonNode p = create("invalid-commands");
        call(owner, "POST", path(p) + "/publish", Map.of("version", 0), 400);
        call(owner, "POST", path(p) + "/hide", Map.of("version", 0), 409);
        for (String suffix : List.of("/posts?page=-1", "/posts?size=0", "/posts?size=101", "/posts?status=DELETED",
                "/posts?page=0&page=1", "/posts?sort=title", "/content/posts?status=DRAFT")) {
            call(owner, "GET", suffix, null, 400);
        }
        call(owner, "GET", path(p), Map.of("version", 0), 400);
        call(owner, "DELETE", path(p), null, 400);
        call(owner, "DELETE", path(p) + "?version=0&version=0", null, 400);
        call(owner, "DELETE", path(p) + "?version=-1", null, 400);
        assertThat(call(owner, "GET", path(p), null, 200)).isEqualTo(p);
    }

    @Test
    void overflowingJpaOffsetsAreClientErrorsAndLargestSupportedOffsetHasExactCount() throws Exception {
        publish(create("offset-boundary"));
        publishSite(owner);
        call(owner, "GET", "/posts?page=2147483647&size=100", null, 400);
        call(reader, "GET", "/content/posts?page=2147483647&size=100", null, 400);
        call(owner, "GET", "/posts?page=2147483648&size=1", null, 400);
        for (String suffix : List.of("/posts", "/content/posts")) {
            JsonNode page = call(suffix.startsWith("/content") ? reader : owner, "GET", suffix + "?page=2147483647&size=1", null, 200);
            assertThat(page.path("content").isEmpty()).isTrue();
            assertThat(page.path("totalElements").asLong()).isEqualTo(1);
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"authorId", "websiteId", "clanId", "status", "publishedAt", "version", "properties", "coverImageUrl"})
    void createCannotMassAssignIdentityPublicationOrLegacyMedia(String field) throws Exception {
        Map<String, Object> body = new HashMap<>(Map.of("slug", "forged", "title", "Synthetic", "content", "Synthetic"));
        body.put(field, 1);
        call(owner, "POST", "/posts", body, 400);
        assertThat(call(owner, "GET", "/posts", null, 200).path("totalElements").asLong()).isZero();
    }

    @Test
    void audienceMismatchAndNullOwnerHidePostDetailAndSqlCount() throws Exception {
        JsonNode p = publish(create("audience-mismatch"));
        publishSite(owner);
        jdbc.update("update posts set published_audience_epoch=1 where id=?", p.path("id").asLong());
        call(reader, "GET", "/content/posts/audience-mismatch", null, 404);
        assertThat(call(reader, "GET", "/content/posts", null, 200).path("totalElements").asLong()).isZero();
        jdbc.update("update posts set published_audience_epoch=0 where id=?", p.path("id").asLong());
        tx(() -> clans.findById(clan.getId()).orElseThrow().setOwner(null));
        call(reader, "GET", "/content/posts/audience-mismatch", null, 404);
        call(reader, "GET", "/content/posts", null, 404);
        call(owner, "GET", "/posts", null, 403);
    }

    @Test
    void authErrorsAndMalformedRequestsCarryPrivacyHeaders() throws Exception {
        for (String suffix : List.of("/posts", "/posts/1", "/content/posts", "/content/posts/anything")) {
            var response = mvc.perform(request(HttpMethod.GET, web + suffix)).andReturn().getResponse();
            assertThat(response.getStatus()).isEqualTo(401);
            assertThat(response.getHeader("Cache-Control")).contains("no-store");
            assertThat(response.getHeader("Referrer-Policy")).isEqualTo("no-referrer");
        }
        var invalidJwt = mvc.perform(request(HttpMethod.GET, web + "/posts").header("Authorization", "Bearer synthetic-invalid"))
                .andReturn().getResponse();
        assertThat(invalidJwt.getStatus()).isEqualTo(401);
        var wrong = mvc.perform(request(HttpMethod.POST, web + "/posts").header("Authorization", bearer(owner))
                .contentType(MediaType.TEXT_PLAIN).content("{}")).andReturn().getResponse();
        assertThat(wrong.getStatus()).isEqualTo(415);
        assertThat(wrong.getHeader("Cache-Control")).contains("no-store");
        var malformed = mvc.perform(request(HttpMethod.POST, web + "/posts").header("Authorization", bearer(owner))
                .contentType(MediaType.APPLICATION_JSON).content("{\"title\":\"a\",\"title\":\"b\"}")).andReturn().getResponse();
        assertThat(malformed.getStatus()).isEqualTo(400);
        assertThat(malformed.getHeader("Referrer-Policy")).isEqualTo("no-referrer");
    }

    @Test
    void unicodeAndMarkupRemainPlainTextWithoutCoverPropertyProjection() throws Exception {
        String text = "\u0110\u1ecdi <script>synthetic</script> https://invalid.test/no-fetch";
        var response = mvc.perform(request(HttpMethod.POST, web + "/posts").header("Authorization", bearer(owner))
                .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(Map.of("slug", "unicode", "title", "Synthetic", "content", text))))
                .andReturn().getResponse();
        assertThat(response.getStatus()).isEqualTo(201);
        JsonNode post = json.readTree(response.getContentAsString(StandardCharsets.UTF_8)).path("data");
        publish(post);
        publishSite(owner);
        assertThat(call(reader, "GET", "/content/posts/unicode", null, 200).path("content").asText()).isEqualTo(text);
    }

    private void assertFields(JsonNode item, String... expected) {
        List<String> fields = new ArrayList<>();
        item.fieldNames().forEachRemaining(fields::add);
        assertThat(fields).containsExactlyInAnyOrder(expected);
    }
}

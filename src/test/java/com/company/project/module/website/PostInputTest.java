package com.company.project.module.website;

import com.company.project.module.website.dto.request.CreatePostRequest;
import com.company.project.module.website.dto.request.UpdatePostRequest;
import com.company.project.module.website.exception.WebsiteException;
import com.company.project.module.website.support.PostInput;
import com.company.project.module.website.support.WebsiteConstraintViolation;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.hibernate.exception.ConstraintViolationException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.util.LinkedMultiValueMap;
import java.sql.SQLException;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PostInputTest {
    @ParameterizedTest
    @ValueSource(strings = {"null", "[]", "{}", "1", "{", "{\"version\":0}", "{\"version\":0,\"title\":null}",
        "{\"version\":0,\"content\":null}", "{\"version\":0,\"excerpt\":12}",
        "{\"version\":\"0\",\"title\":\"x\"}", "{\"version\":0.0,\"title\":\"x\"}",
        "{\"version\":-1,\"title\":\"x\"}", "{\"version\":9223372036854775808,\"title\":\"x\"}",
        "{\"version\":0,\"title\":\" \"}", "{\"version\":0,\"content\":false}",
        "{\"version\":0,\"title\":\"x\",\"title\":\"y\"}", "{\"version\":0,\"title\":\"x\"} {}",
        "{\"version\":0,\"slug\":\"other\"}", "{\"version\":0,\"authorId\":1}",
        "{\"version\":0,\"websiteId\":1}", "{\"version\":0,\"status\":\"PUBLISHED\"}",
        "{\"version\":0,\"publishedAt\":\"x\"}", "{\"version\":0,\"properties\":{}}",
        "{\"version\":0,\"coverImageUrl\":\"https://invalid.test/private\"}"})
    void malformedUpdatesCannotCoerceOrMassAssign(String raw) {
        assertThatThrownBy(() -> UpdatePostRequest.parse(raw)).isInstanceOf(WebsiteException.class);
    }

    @ParameterizedTest
    @ValueSource(strings = {"ab", "admin", "Upper", "a/b", "a--b", "a_b", " abc", "abc ", "-abc", "abc-"})
    void slugIsExactImmutableAscii(String slug) throws Exception {
        String raw = new ObjectMapper().writeValueAsString(Map.of("slug", slug, "title", "Title", "content", "Content"));
        assertThatThrownBy(() -> CreatePostRequest.parse(raw)).isInstanceOf(WebsiteException.class);
    }

    @Test
    void boundariesAndEscapedUnicodeFitPostParserWithoutMetadataLimit() throws Exception {
        String escaped = "{\"slug\":\"" + "s".repeat(100) + "\",\"title\":\"" + "t".repeat(255)
                + "\",\"content\":\"" + "\\u0111".repeat(50000) + "\",\"excerpt\":\"" + "e".repeat(255) + "\"}";
        CreatePostRequest request = CreatePostRequest.parse(escaped);
        assertThat(request.content()).hasSize(50000).startsWith("\u0111");
        assertThat(request.slug()).hasSize(100);
        assertThatThrownBy(() -> new CreatePostRequest("s".repeat(101), "a", "b", null)).isInstanceOf(WebsiteException.class);
        assertThatThrownBy(() -> new CreatePostRequest("valid", "t".repeat(256), "b", null)).isInstanceOf(WebsiteException.class);
        assertThatThrownBy(() -> new CreatePostRequest("valid", "a", "c".repeat(50001), null)).isInstanceOf(WebsiteException.class);
        assertThatThrownBy(() -> new CreatePostRequest("valid", "a", "b", "e".repeat(256))).isInstanceOf(WebsiteException.class);
        assertThatThrownBy(() -> CreatePostRequest.parse(" ".repeat(PostInput.MAX_JSON_LENGTH + 1))).isInstanceOf(WebsiteException.class);
    }

    @Test
    void excerptOmissionAndExplicitNullAreDifferent() {
        assertThat(UpdatePostRequest.parse("{\"version\":0,\"title\":\"Title\"}").excerptProvided()).isFalse();
        UpdatePostRequest clear = UpdatePostRequest.parse("{\"version\":0,\"excerpt\":null}");
        assertThat(clear.excerptProvided()).isTrue();
        assertThat(clear.excerpt()).isNull();
        assertThatThrownBy(() -> new UpdatePostRequest(-1, "a", null, false, null)).isInstanceOf(WebsiteException.class);
    }

    @Test
    void repeatedAndUnknownQueryAndNumericOrStatusCoercionAreRejected() {
        var query = new LinkedMultiValueMap<String, String>();
        query.add("page", "0");
        query.add("page", "1");
        assertThatThrownBy(() -> PostInput.query(query, Set.of("page"))).isInstanceOf(WebsiteException.class);
        query.clear();
        query.add("sort", "title");
        assertThatThrownBy(() -> PostInput.query(query, Set.of("page"))).isInstanceOf(WebsiteException.class);
        for (String value : new String[]{"", "-1", "+1", "1.0", " 1", "9223372036854775808"}) {
            assertThatThrownBy(() -> PostInput.number(value)).isInstanceOf(WebsiteException.class);
        }
        assertThatThrownBy(() -> PostInput.status("DELETED")).isInstanceOf(WebsiteException.class);
        assertThatThrownBy(() -> PostInput.status("draft")).isInstanceOf(WebsiteException.class);
    }

    @Test
    void onlyNamedUniqueWithCorrectSqlStateIsRecognized() {
        SQLException unique = new SQLException("SYNTHETIC", "23505");
        assertThat(WebsiteConstraintViolation.uniqueName(new ConstraintViolationException("SYNTHETIC", unique,
                "uk_posts_website_slug"))).isEqualTo("uk_posts_website_slug");
        assertThat(WebsiteConstraintViolation.uniqueName(new ConstraintViolationException("uk_posts_website_slug",
                new SQLException("SYNTHETIC", "23503"), "uk_posts_website_slug"))).isNull();
        assertThat(WebsiteConstraintViolation.uniqueName(new ConstraintViolationException("uk_posts_website_slug", unique, "other"))).isNull();
    }
}

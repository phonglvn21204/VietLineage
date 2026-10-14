package com.company.project.module.website;

import com.company.project.module.website.dto.request.CreateWebsiteRequest;
import com.company.project.module.website.dto.request.UpdateWebsiteRequest;
import com.company.project.module.website.dto.request.WebsiteCommandRequest;
import com.company.project.module.website.exception.WebsiteException;
import com.company.project.module.website.support.WebsiteConstraintViolation;
import org.hibernate.exception.ConstraintViolationException;
import org.h2.jdbc.JdbcSQLIntegrityConstraintViolationException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import java.sql.SQLException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class WebsiteInputTest {
    @ParameterizedTest
    @ValueSource(strings = {"{}", "[]", "null", "{}{}", "{", "{\"slug\":\"aaa\",\"slug\":\"bbb\"}",
            "{\"slug\":\"abc\",\"title\":\"x\",\"description\":\"d\",\"ownerId\":1}",
            "{\"slug\":\"abc\",\"title\":null,\"description\":\"d\"}"})
    void malformedCreateIsRejected(String raw) {
        assertThatThrownBy(() -> CreateWebsiteRequest.parse(raw)).isInstanceOf(WebsiteException.class);
    }

    @ParameterizedTest
    @ValueSource(strings = {"ab", "ABC", "admin", "me", "../abc", "abc/def", "abc--def", " abc", "abc "})
    void slugCannotBeNormalizedIntoAnotherIdentity(String slug) {
        assertThatThrownBy(() -> new CreateWebsiteRequest(slug, "Title", "Description")).isInstanceOf(WebsiteException.class);
    }

    @ParameterizedTest
    @ValueSource(strings = {"{\"version\":0}", "{\"version\":-1,\"title\":\"x\"}", "{\"version\":0.5,\"title\":\"x\"}",
            "{\"version\":\"0\",\"title\":\"x\"}", "{\"version\":0,\"title\":null}",
            "{\"version\":0,\"visibility\":\"UNKNOWN\"}", "{\"version\":0,\"theme\":\"<script>\"}",
            "{\"version\":0,\"title\":\"x\",\"slug\":\"another\"}"})
    void patchIsStrict(String raw) {
        assertThatThrownBy(() -> UpdateWebsiteRequest.parse(raw)).isInstanceOf(WebsiteException.class);
    }

    @Test
    void createAndPatchPreserveUnicodeAndOmission() {
        CreateWebsiteRequest created = new CreateWebsiteRequest("synthetic-clan", "  Synthetic  ", "Description");
        assertThat(created.title()).isEqualTo("Synthetic");
        UpdateWebsiteRequest update = UpdateWebsiteRequest.parse("{\"version\":2,\"description\":\"New description\"}");
        assertThat(update.title()).isNull();
        assertThat(update.description()).isEqualTo("New description");
        assertThat(update.version()).isEqualTo(2);
    }

    @Test
    void publicationRequiresExplicitBooleanAndDirectServiceCommandRetainsAttestation() {
        assertThatThrownBy(() -> WebsiteCommandRequest.parse("{\"version\":0}", true)).isInstanceOf(WebsiteException.class);
        assertThatThrownBy(() -> WebsiteCommandRequest.parse("{\"version\":0,\"acknowledgeAudienceDisclosure\":\"true\"}", true))
                .isInstanceOf(WebsiteException.class);
        assertThat(WebsiteCommandRequest.parse("{\"version\":0,\"acknowledgeAudienceDisclosure\":true}", true)
                .audienceDisclosureAcknowledged()).isTrue();
        assertThat(WebsiteCommandRequest.parse("{\"version\":0}", false).audienceDisclosureAcknowledged()).isFalse();
    }

    @Test
    void inputIsBoundedBeforeTreeParsing() {
        assertThatThrownBy(() -> CreateWebsiteRequest.parse("x".repeat(16385))).isInstanceOf(WebsiteException.class);
    }

    @Test
    void onlyNamedUniqueWithCorrectStateIsClassified() {
        SQLException sql = new SQLException("SYNTHETIC-PRIVATE-SQL", "23505");
        assertThat(WebsiteConstraintViolation.uniqueName(new ConstraintViolationException("hidden", sql, "uk_clan_websites_slug")))
                .isEqualTo("uk_clan_websites_slug");
        assertThat(WebsiteConstraintViolation.uniqueName(new ConstraintViolationException("uk_clan_websites_slug", sql, "other"))).isNull();
        assertThat(WebsiteConstraintViolation.uniqueName(new ConstraintViolationException("hidden", new SQLException("hidden", "23514"),
                "uk_clan_websites_slug"))).isNull();
        assertThat(WebsiteConstraintViolation.uniqueName(new SQLException("uk_clan_websites_slug", "23505"))).isNull();
    }

    @Test
    void generatedIndexMetadataIsRecognizedOnlyForH2AndKnownWebsiteConstraint() {
        JdbcSQLIntegrityConstraintViolationException h2 = mock(JdbcSQLIntegrityConstraintViolationException.class);
        when(h2.getSQLState()).thenReturn("23505");
        String name = "\"PUBLIC.UK_CLAN_WEBSITES_SLUG_INDEX_F ON PUBLIC.CLAN_WEBSITES(SLUG NULLS FIRST) VALUES [REDACTED]";
        assertThat(WebsiteConstraintViolation.uniqueName(new ConstraintViolationException("hidden", h2, name)))
                .isEqualTo("uk_clan_websites_slug");
        assertThat(WebsiteConstraintViolation.uniqueName(new ConstraintViolationException("hidden", new SQLException("hidden", "23505"), name)))
                .isNull();
        assertThat(WebsiteConstraintViolation.uniqueName(new ConstraintViolationException("hidden", h2,
                "\"PUBLIC.UNRELATED_INDEX_F ON PUBLIC.CLAN_WEBSITES(SLUG)"))).isNull();
    }
}

package com.company.project.module.website;

import com.company.project.module.website.dto.request.CreateAccessCodeRequest;
import com.company.project.module.website.dto.request.UpdateWebsiteRequest;
import com.company.project.module.website.enums.WebsiteVisibility;
import com.company.project.module.website.exception.WebsiteException;
import com.company.project.module.website.support.UnapprovedWebsiteSharingPolicy;
import com.company.project.module.website.support.WebsiteSecrets;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import java.time.Instant;
import java.util.HashSet;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class WebsiteSharingInputTest {
    @ParameterizedTest
    @ValueSource(strings = {"{}", "[]", "{\"maxUses\":0}", "{\"maxUses\":1001}", "{\"maxUses\":1.5}", "{\"maxUses\":\"1\"}",
            "{\"maxUses\":1,\"maxUses\":2}", "{\"maxUses\":1,\"code\":\"client-chosen\"}",
            "{\"maxUses\":1,\"expiresAt\":null}", "{\"maxUses\":1,\"expiresAt\":\"2026-11-01T00:00:00\"}",
            "{\"maxUses\":1,\"expiresAt\":\"2026-11-01T00:00:00.000000001Z\"}"})
    void codeRequestRejectsCoercionUnknownSecretsAndUnzonedTime(String raw) {
        assertThatThrownBy(() -> CreateAccessCodeRequest.parse(raw)).isInstanceOf(WebsiteException.class);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "short", "A==========================================", "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa ",
            "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaB"})
    void secretsRequireCanonical256BitBase64url(String value) {
        assertThatThrownBy(() -> WebsiteSecrets.digest(value)).isInstanceOf(WebsiteException.class);
    }

    @Test
    void generatedSecretsAreDistinctAndDigestsAreStable() {
        Set<String> values = new HashSet<>();
        for (int i = 0; i < 100; i++) {
            String value = WebsiteSecrets.generate();
            assertThat(value).hasSize(43);
            assertThat(WebsiteSecrets.digest(value)).hasSize(64).isEqualTo(WebsiteSecrets.digest(value));
            values.add(value);
        }
        assertThat(values).hasSize(100);
    }

    @Test
    void explicitAudienceAndUtcExpiryAreTypedWithoutEnablingProductionPolicy() {
        assertThat(UpdateWebsiteRequest.parse("{\"version\":0,\"visibility\":\"PUBLIC\"}").visibility()).isEqualTo(WebsiteVisibility.PUBLIC);
        assertThat(CreateAccessCodeRequest.parse("{\"maxUses\":1,\"expiresAt\":\"2026-11-01T00:00:00Z\"}").expiresAt())
                .isEqualTo(Instant.parse("2026-11-01T00:00:00Z"));
        assertThatThrownBy(() -> new UnapprovedWebsiteSharingPolicy().requireApproved()).isInstanceOf(WebsiteException.class)
                .satisfies(e -> assertThat(((WebsiteException) e).getHttpStatus().value()).isEqualTo(503));
    }
}

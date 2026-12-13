package com.company.project.module.restoration.service.impl;

import com.company.project.module.restoration.enums.RestorationMode;
import com.company.project.module.restoration.exception.RestorationProviderException;
import com.company.project.module.restoration.model.RestorationProviderConfig;
import java.net.URI;
import java.net.http.HttpClient;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class RestorationProviderReadinessTest {
    @Test
    void geminiRequiresExactProviderPromptRevisionAndSafeModel() {
        var provider = new GeminiRestorationProvider(HttpClient.newHttpClient(), "test-key",
                URI.create("https://example.test/models/"), "V2");
        var valid = gemini("GEMINI", "model-1", "V1", "V2");
        assertThat(provider.ready(valid)).isTrue();
        for (RestorationProviderConfig invalid : new RestorationProviderConfig[]{
                gemini("OTHER", "model-1", "V1", "V2"),
                gemini("GEMINI", "model-1", "V0", "V2"),
                gemini("GEMINI", "model-1", "V1", "V1"),
                gemini("GEMINI", null, "V1", "V2"),
                gemini("GEMINI", "bad/model", "V1", "V2"),
                gemini("GEMINI", "x".repeat(129), "V1", "V2")}) {
            assertThat(provider.ready(invalid)).isFalse();
            assertThatThrownBy(() -> provider.restore(new byte[]{1}, RestorationMode.RESTORE, invalid))
                    .isInstanceOf(RestorationProviderException.class);
        }
        assertThat(new GeminiRestorationProvider(HttpClient.newHttpClient(), "",
                URI.create("https://example.test/models/"), "V2").ready(valid)).isFalse();
    }

    @Test
    void cloudflareRequiresHttpsAccountTokenAndMatchingRevision() {
        var valid = new RestorationProviderConfig("CLOUDFLARE", "model-1", "V1", "V2");
        var provider = cloudflare("account", "token", "https://example.test/accounts/", "V2");
        assertThat(provider.ready(valid)).isTrue();
        for (RestorationProviderConfig invalid : new RestorationProviderConfig[]{
                new RestorationProviderConfig("OTHER", "model-1", "V1", "V2"),
                new RestorationProviderConfig("CLOUDFLARE", "model-1", "V0", "V2"),
                new RestorationProviderConfig("CLOUDFLARE", "model-1", "V1", "V1"),
                new RestorationProviderConfig("CLOUDFLARE", null, "V1", "V2"),
                new RestorationProviderConfig("CLOUDFLARE", " ", "V1", "V2")}) {
            assertThat(provider.ready(invalid)).isFalse();
        }
        assertThat(cloudflare("", "token", "https://example.test/accounts/", "V2").ready(valid)).isFalse();
        assertThat(cloudflare("account", "", "https://example.test/accounts/", "V2").ready(valid)).isFalse();
        assertThat(cloudflare("account", "token", "http://example.test/accounts/", "V2").ready(valid)).isFalse();
        assertThat(cloudflare("account", "token", "/relative", "V2").ready(valid)).isFalse();
    }

    private RestorationProviderConfig gemini(String code, String model, String prompt, String revision) {
        return new RestorationProviderConfig(code, model, prompt, revision);
    }

    private CloudflareRestorationProvider cloudflare(String account, String token, String endpoint, String revision) {
        return new CloudflareRestorationProvider(null, account, token, URI.create(endpoint), revision);
    }
}

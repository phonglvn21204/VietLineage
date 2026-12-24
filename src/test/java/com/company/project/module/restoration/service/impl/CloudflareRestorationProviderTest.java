package com.company.project.module.restoration.service.impl;

import com.company.project.module.restoration.model.RestorationProviderConfig;
import com.company.project.module.restoration.enums.RestorationMode;
import com.company.project.module.restoration.exception.RestorationProviderException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpHeaders;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class CloudflareRestorationProviderTest {
    private static final URI ENDPOINT = URI.create("https://api.cloudflare.com/client/v4/accounts/");

    private CloudflareRestorationProvider provider(String account, String token, URI endpoint) {
        return new CloudflareRestorationProvider(null, account, token, endpoint, "V1");
    }

    private RestorationProviderConfig config(String model) {
        return new RestorationProviderConfig("CLOUDFLARE", model, "V1", "V1");
    }

    @ParameterizedTest
    @ValueSource(strings = {"@cf/black-forest-labs/flux-2-klein-4b", "@cf/black-forest-labs/flux-2-klein-9b",
            "@cf/example/configured-image-model"})
    void acceptsConfiguredModelWithoutHardcodedAllowlist(String model) {
        assertThat(provider("synthetic-account", "synthetic-token", ENDPOINT).ready(config(model))).isTrue();
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {" ", "\t"})
    void missingModelIsStillUnavailable(String model) {
        assertThat(provider("synthetic-account", "synthetic-token", ENDPOINT).ready(config(model))).isFalse();
    }

    @Test
    void credentialsEndpointAndConfigurationCompatibilityAreStillRequired() {
        var config = config("@cf/black-forest-labs/flux-2-klein-4b");
        assertThat(provider("", "synthetic-token", ENDPOINT).ready(config)).isFalse();
        assertThat(provider("synthetic-account", "", ENDPOINT).ready(config)).isFalse();
        assertThat(provider("synthetic-account", "synthetic-token", URI.create("http://example.test/")).ready(config)).isFalse();
        var provider = provider("synthetic-account", "synthetic-token", ENDPOINT);
        assertThat(provider.ready(new RestorationProviderConfig("GEMINI", config.model(), "V1", "V1"))).isFalse();
        assertThat(provider.ready(new RestorationProviderConfig("CLOUDFLARE", config.model(), "V2", "V1"))).isFalse();
        assertThat(provider.ready(new RestorationProviderConfig("CLOUDFLARE", config.model(), "V1", "V2"))).isFalse();
    }

    @Test
    void responseDiagnosticsDescribeStructureWithoutLoggingImagePayload() {
        String shape = CloudflareRestorationProvider.responseShape(
                "{\"success\":true,\"result\":{\"image\":\"sensitive-base64\"},\"errors\":[]}"
                        .getBytes(StandardCharsets.UTF_8));

        assertThat(shape).isEqualTo(
                "json=true,success=true,resultType=OBJECT,imageType=STRING,imageChars=16,errors=0,errorDetails=none");
        assertThat(shape).doesNotContain("sensitive-base64");
        assertThat(CloudflareRestorationProvider.responseShape(new byte[]{1, 2, 3})).isEqualTo("json=false");
    }

    @Test
    void responseDiagnosticsIncludeSanitizedProviderError() {
        String body = "{\"success\":false,\"result\":{},\"errors\":[{\"code\":1001,"
                + "\"message\":\"width must be <= 1920\\n" + "A".repeat(80) + "\"}]}";

        String shape = CloudflareRestorationProvider.responseShape(body.getBytes(StandardCharsets.UTF_8));

        assertThat(shape).contains("errors=1,errorDetails=1001:width must be <= 1920 <redacted>");
        assertThat(shape).doesNotContain("A".repeat(80));
    }

    @ParameterizedTest
    @ValueSource(strings = {"jpeg", "png"})
    void successfulCloudflareImageKeepsProviderBytes(String format) throws Exception {
        byte[] returned = fixture(format);
        String body = new ObjectMapper().writeValueAsString(Map.of("success", true,
                "result", Map.of("image", Base64.getEncoder().encodeToString(returned))));

        byte[] output = respondingWith(body).restore(fixture("png"), RestorationMode.RESTORE,
                config("@cf/black-forest-labs/flux-2-klein-4b"));

        assertThat(output).isEqualTo(returned);
        var decoded = ImageIO.read(new ByteArrayInputStream(output));
        assertThat(decoded.getWidth()).isEqualTo(3);
        assertThat(decoded.getHeight()).isEqualTo(2);
    }

    @Test
    void webpResultIsAcceptedWithoutJavaImageIoDecoding() throws Exception {
        byte[] webp = new byte[]{'R', 'I', 'F', 'F', 8, 0, 0, 0, 'W', 'E', 'B', 'P', 'V', 'P', '8', ' '};
        String body = new ObjectMapper().writeValueAsString(Map.of("success", true,
                "result", Map.of("image", Base64.getEncoder().encodeToString(webp))));

        byte[] output = respondingWith(body).restore(fixture("png"), RestorationMode.RESTORE,
                config("@cf/black-forest-labs/flux-2-klein-4b"));

        assertThat(output).isEqualTo(webp);
    }

    @ParameterizedTest
    @ValueSource(strings = {"not json", "{}", "{\"result\":{\"image\":\"%%%\"}}",
            "{\"result\":{\"image\":\"AQID\"}}"})
    void malformedProviderResultRemainsDefinitiveFailure(String body) throws Exception {
        assertThatThrownBy(() -> respondingWith(body).restore(fixture("png"), RestorationMode.RESTORE,
                config("@cf/black-forest-labs/flux-2-klein-4b")))
                .isInstanceOfSatisfying(RestorationProviderException.class, ex -> {
                    assertThat(ex.code()).isEqualTo("PROVIDER_INVALID_IMAGE");
                    assertThat(ex.definitive()).isTrue();
                });
    }

    @ParameterizedTest
    @ValueSource(ints = {401, 503})
    void httpResponseClassifiesKnownRejectionsAndAmbiguousServerFailures(int status) throws Exception {
        assertThatThrownBy(() -> respondingWith("{}", status).restore(fixture("png"), RestorationMode.RESTORE,
                config("@cf/black-forest-labs/flux-2-klein-4b")))
                .isInstanceOfSatisfying(RestorationProviderException.class, ex -> {
                    assertThat(ex.code()).isEqualTo("PROVIDER_HTTP_" + status);
                    assertThat(ex.definitive()).isEqualTo(status == 401);
                });
    }

    @Test
    void malformedReferenceIsRejectedBeforeAnyProviderRequest() {
        assertThatThrownBy(() -> provider("synthetic-account", "synthetic-token", ENDPOINT)
                .restore(new byte[]{1, 2, 3}, RestorationMode.RESTORE,
                        config("@cf/black-forest-labs/flux-2-klein-4b")))
                .isInstanceOfSatisfying(RestorationProviderException.class, ex -> {
                    assertThat(ex.code()).isEqualTo("PROVIDER_INVALID_IMAGE");
                    assertThat(ex.definitive()).isTrue();
                });
    }

    @Test
    @SuppressWarnings("unchecked")
    void failedHttpFutureHasUnknownOutcome() throws Exception {
        HttpClient client = mock(HttpClient.class);
        when(client.sendAsync(any(HttpRequest.class), any(HttpResponse.BodyHandler.class)))
                .thenReturn(CompletableFuture.failedFuture(new IllegalStateException("transport lost")));
        var gateway = new CloudflareRestorationProvider(client, "synthetic-account", "synthetic-token", ENDPOINT, "V1");
        assertThatThrownBy(() -> gateway.restore(fixture("png"), RestorationMode.RESTORE,
                config("@cf/black-forest-labs/flux-2-klein-4b")))
                .isInstanceOfSatisfying(RestorationProviderException.class, ex -> {
                    assertThat(ex.code()).isEqualTo("PROVIDER_OUTCOME_UNKNOWN");
                    assertThat(ex.definitive()).isFalse();
                });
    }

    @SuppressWarnings("unchecked")
    private CloudflareRestorationProvider respondingWith(String body) {
        return respondingWith(body, 200);
    }

    @SuppressWarnings("unchecked")
    private CloudflareRestorationProvider respondingWith(String body, int status) {
        HttpClient client = mock(HttpClient.class);
        HttpResponse<byte[]> response = mock(HttpResponse.class);
        when(response.statusCode()).thenReturn(status);
        when(response.headers()).thenReturn(HttpHeaders.of(Map.of(), (name, value) -> true));
        when(response.body()).thenReturn(body.getBytes(StandardCharsets.UTF_8));
        when(client.sendAsync(any(HttpRequest.class), any(HttpResponse.BodyHandler.class)))
                .thenReturn(CompletableFuture.completedFuture(response));
        return new CloudflareRestorationProvider(client, "synthetic-account", "synthetic-token", ENDPOINT, "V1");
    }

    private byte[] fixture(String format) throws Exception {
        var output = new ByteArrayOutputStream();
        assertThat(ImageIO.write(new BufferedImage(3, 2, BufferedImage.TYPE_INT_RGB), format, output)).isTrue();
        return output.toByteArray();
    }
}

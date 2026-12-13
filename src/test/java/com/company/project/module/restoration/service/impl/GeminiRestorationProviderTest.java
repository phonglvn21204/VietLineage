package com.company.project.module.restoration.service.impl;

import com.company.project.module.restoration.enums.RestorationMode;
import com.company.project.module.restoration.exception.RestorationProviderException;
import com.company.project.module.restoration.model.RestorationProviderConfig;
import com.company.project.module.restoration.support.BoundedResponseBody;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpHeaders;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Flow;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class GeminiRestorationProviderTest {
    private final RestorationProviderConfig config = new RestorationProviderConfig("GEMINI", "test-image", "V1", "V1");

    @Test
    void changedAdapterRevisionCannotDispatchOldConfiguration() {
        var provider = new GeminiRestorationProvider(HttpClient.newHttpClient(), "test-key",
                URI.create("http://127.0.0.1/unused/"), "V2");
        assertThat(provider.ready(config)).isFalse();
        assertThat(provider.ready(new RestorationProviderConfig("GEMINI", "test-image", "V1", "V2"))).isTrue();
    }

    @Test
    void sendsImageAndParsesReturnedImageThroughRealLocalHttp() throws Exception {
        var output = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(2, 2, BufferedImage.TYPE_INT_RGB), "png", output);
        byte[] png = output.toByteArray();
        AtomicReference<String> body = new AtomicReference<>();
        AtomicReference<String> path = new AtomicReference<>();
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            path.set(exchange.getRequestURI().getPath());
            body.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            byte[] response = ("{\"candidates\":[{\"content\":{\"parts\":[{\"inlineData\":{\"mimeType\":\"image/png\",\"data\":\""
                    + Base64.getEncoder().encodeToString(png) + "\"}}]}}]}").getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200, response.length);
            exchange.getResponseBody().write(response);
            exchange.close();
        });
        server.start();
        try {
            var provider = new GeminiRestorationProvider(HttpClient.newHttpClient(), "test-key",
                    URI.create("http://127.0.0.1:" + server.getAddress().getPort() + "/models/"));
            assertThat(provider.restore(png, RestorationMode.RESTORE, config)).isNotEmpty();
            assertThat(path.get()).isEqualTo("/models/test-image:generateContent");
            var json = new ObjectMapper().readTree(body.get());
            assertThat(json.at("/contents/0/parts/1/inlineData/mimeType").asText()).isEqualTo("image/png");
            assertThat(body.get()).doesNotContain("test-key");
        } finally {
            server.stop(0);
        }
    }

    @ParameterizedTest
    @ValueSource(ints = {400, 401, 403, 404, 413, 429, 500, 503})
    void distinguishesKnownRejectionFromUncertainServerFailure(int status) throws Exception {
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            exchange.getRequestBody().readAllBytes();
            exchange.sendResponseHeaders(status, -1);
            exchange.close();
        });
        server.start();
        try {
            var provider = new GeminiRestorationProvider(HttpClient.newHttpClient(), "test-key",
                    URI.create("http://127.0.0.1:" + server.getAddress().getPort() + "/models/"));
            assertThatThrownBy(() -> provider.restore(new byte[]{1}, RestorationMode.RESTORE, config))
                    .isInstanceOfSatisfying(RestorationProviderException.class,
                            ex -> assertThat(ex.definitive()).isEqualTo(status < 500));
        } finally {
            server.stop(0);
        }
    }

    @Test
    void responseBoundCancelsUpstreamAndCannotRetainUnboundedBody() {
        var body = new BoundedResponseBody(3);
        AtomicBoolean cancelled = new AtomicBoolean();
        body.onSubscribe(new Flow.Subscription() {
            @Override
            public void request(long count) {
            }
            @Override
            public void cancel() {
                cancelled.set(true);
            }
        });
        body.onNext(List.of(ByteBuffer.wrap(new byte[4])));
        assertThat(cancelled).isTrue();
        assertThat(body.getBody().toCompletableFuture()).isCompletedExceptionally();
    }

    @ParameterizedTest
    @ValueSource(strings = {"{}", "{\"candidates\":[{\"content\":{\"parts\":[{\"thought\":true,\"inlineData\":{\"data\":\"AQID\"}}]}}]}",
            "{\"candidates\":[{\"content\":{\"parts\":[{\"inlineData\":{\"data\":\"%%%\",\"mimeType\":\"image/png\"}}]}}]}"})
    void missingThoughtOnlyAndMalformedImagesCannotBeAccepted(String body) {
        assertThatThrownBy(() -> respondingWith(body).restore(new byte[]{1}, RestorationMode.RESTORE, config))
                .isInstanceOfSatisfying(RestorationProviderException.class,
                        ex -> assertThat(ex.definitive()).isTrue());
    }

    @Test
    void alternateInlineDataShapeIsAcceptedButDuplicateImagesAreRejected() throws Exception {
        var output = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(2, 2, BufferedImage.TYPE_INT_RGB), "png", output);
        String image = "{\"mime_type\":\"image/png\",\"data\":\""
                + Base64.getEncoder().encodeToString(output.toByteArray()) + "\"}";
        String one = "{\"candidates\":[{\"content\":{\"parts\":[{\"inline_data\":" + image + "}]}}]}";
        assertThat(respondingWith(one).restore(new byte[]{1}, RestorationMode.RESTORE, config)).isNotEmpty();
        String duplicate = "{\"candidates\":[{\"content\":{\"parts\":[{\"inline_data\":" + image
                + "},{\"inline_data\":" + image + "}]}}]}";
        assertThatThrownBy(() -> respondingWith(duplicate).restore(new byte[]{1}, RestorationMode.RESTORE, config))
                .isInstanceOfSatisfying(RestorationProviderException.class,
                        ex -> assertThat(ex.code()).isEqualTo("PROVIDER_INVALID_IMAGE"));
    }

    @SuppressWarnings("unchecked")
    private GeminiRestorationProvider respondingWith(String body) {
        HttpClient client = mock(HttpClient.class);
        HttpResponse<byte[]> response = mock(HttpResponse.class);
        when(response.statusCode()).thenReturn(200);
        when(response.headers()).thenReturn(HttpHeaders.of(Map.of(), (name, value) -> true));
        when(response.body()).thenReturn(body.getBytes(StandardCharsets.UTF_8));
        when(client.sendAsync(any(HttpRequest.class), any(HttpResponse.BodyHandler.class)))
                .thenReturn(CompletableFuture.completedFuture(response));
        return new GeminiRestorationProvider(client, "test-key", URI.create("https://example.test/models/"));
    }
}

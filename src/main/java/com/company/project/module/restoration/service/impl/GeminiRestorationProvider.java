package com.company.project.module.restoration.service.impl;

import com.company.project.module.restoration.enums.RestorationMode;
import com.company.project.module.restoration.exception.RestorationProviderException;
import com.company.project.module.restoration.model.RestorationProviderConfig;
import com.company.project.module.restoration.service.ImageRestorationProvider;
import com.company.project.module.restoration.support.BoundedResponseBody;
import com.company.project.module.restoration.support.RestorationImages;
import com.company.project.module.restoration.validator.RestorationInput;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.time.Duration;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
public class GeminiRestorationProvider implements ImageRestorationProvider {
    private static final ObjectMapper JSON = new ObjectMapper();
    private final HttpClient client;
    private final String apiKey;
    private final URI endpoint;
    private final String revision;

    @Autowired
    public GeminiRestorationProvider(@Value("${app.restoration.gemini.api-key:}") String apiKey,
            @Value("${app.restoration.config-revision:V1}") String revision) {
        this(HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10))
                .followRedirects(HttpClient.Redirect.NEVER).build(), apiKey,
                URI.create("https://generativelanguage.googleapis.com/v1beta/models/"), revision);
    }

    GeminiRestorationProvider(HttpClient client, String apiKey, URI endpoint) {
        this(client, apiKey, endpoint, "V1");
    }

    GeminiRestorationProvider(HttpClient client, String apiKey, URI endpoint, String revision) {
        this.client = client;
        this.apiKey = apiKey;
        this.endpoint = endpoint;
        this.revision = revision;
    }

    @Override
    public String code() {
        return "GEMINI";
    }

    @Override
    public boolean ready(RestorationProviderConfig config) {
        return !apiKey.isBlank() && "GEMINI".equals(config.provider()) && "V1".equals(config.promptVersion())
                && revision.equals(config.revision())
                && config.model() != null && config.model().matches("[a-zA-Z0-9._-]{1,128}");
    }

    @Override
    public byte[] restore(byte[] source, RestorationMode mode, RestorationProviderConfig config) {
        if (!ready(config)) {
            throw new RestorationProviderException("PROVIDER_UNAVAILABLE", true);
        }
        try {
            String prompt = "Restore this photograph: remove scratches and noise, recover natural detail. "
                    + "Preserve the original people, facial features, clothing, composition and aspect ratio. "
                    + "Return exactly one restored image. Do not add people, objects, text or a new background. "
                    + (mode == RestorationMode.RESTORE_AND_COLORIZE
                    ? "Add plausible natural colors." : "Preserve the original colors or monochrome.");
            byte[] body = JSON.writeValueAsBytes(Map.of("contents", List.of(Map.of("parts", List.of(
                    Map.of("text", prompt),
                    Map.of("inlineData", Map.of("mimeType", "image/png", "data", Base64.getEncoder().encodeToString(source)))))),
                    "generationConfig", Map.of("responseModalities", List.of("IMAGE"))));
            var request = HttpRequest.newBuilder(endpoint.resolve("./" + config.model() + ":generateContent"))
                    .timeout(Duration.ofSeconds(120)).header("x-goog-api-key", apiKey)
                    .header("Content-Type", "application/json").POST(HttpRequest.BodyPublishers.ofByteArray(body)).build();
            var pending = client.sendAsync(request, info -> new BoundedResponseBody(30 * 1024 * 1024));
            try {
                var response = pending.get(120, TimeUnit.SECONDS);
                if (response.statusCode() != 200) {
                    boolean definitive = List.of(400, 401, 403, 404, 413, 429).contains(response.statusCode());
                    throw new RestorationProviderException("PROVIDER_HTTP_" + response.statusCode(), definitive);
                }
                return image(response.body());
            } finally {
                if (!pending.isDone()) {
                    pending.cancel(true);
                }
            }
        } catch (RestorationProviderException ex) {
            throw ex;
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new RestorationProviderException("PROVIDER_OUTCOME_UNKNOWN", false);
        } catch (Exception ex) {
            // Do not expose HTTP bodies, headers, image data or API keys through exception logging.
            throw new RestorationProviderException("PROVIDER_OUTCOME_UNKNOWN", false);
        }
    }

    private byte[] image(byte[] body) {
        try {
            JsonNode response = JSON.readTree(body);
            byte[] output = null;
            for (JsonNode candidate : response.path("candidates")) {
                for (JsonNode part : candidate.path("content").path("parts")) {
                    if (part.path("thought").asBoolean(false)) {
                        continue;
                    }
                    JsonNode data = part.path("inlineData");
                    if (data.isMissingNode()) {
                        data = part.path("inline_data");
                    }
                    if (data.has("data")) {
                        if (output != null || !data.path("data").isTextual()) {
                            throw new RestorationProviderException("PROVIDER_INVALID_IMAGE", true);
                        }
                        String mime = data.has("mimeType") ? data.path("mimeType").asText() : data.path("mime_type").asText();
                        output = RestorationImages.normalize(Base64.getDecoder().decode(data.path("data").textValue()),
                                mime, RestorationInput.OUTPUT_BYTES);
                    }
                }
            }
            if (output == null) {
                throw new RestorationProviderException("PROVIDER_NO_IMAGE", true);
            }
            return output;
        } catch (RestorationProviderException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new RestorationProviderException("PROVIDER_INVALID_IMAGE", true);
        }
    }
}

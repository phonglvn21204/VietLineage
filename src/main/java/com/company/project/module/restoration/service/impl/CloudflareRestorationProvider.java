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
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.StringJoiner;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;
import javax.imageio.ImageIO;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
@Slf4j
public class CloudflareRestorationProvider implements ImageRestorationProvider {
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final int MAX_REFERENCE_EDGE = 511;
    private static final Pattern LONG_TOKEN = Pattern.compile("[A-Za-z0-9+/=_-]{65,}");
    private final HttpClient client;
    private final String accountId;
    private final String apiToken;
    private final URI endpoint;
    private final String revision;

    @Autowired
    public CloudflareRestorationProvider(
            @Value("${app.restoration.cloudflare.account-id:}") String accountId,
            @Value("${app.restoration.cloudflare.api-token:}") String apiToken,
            @Value("${app.restoration.cloudflare.endpoint:https://api.cloudflare.com/client/v4/accounts/}") URI endpoint,
            @Value("${app.restoration.config-revision:V1}") String revision) {
        this(null, accountId, apiToken, endpoint, revision);
    }

    CloudflareRestorationProvider(HttpClient client, String accountId, String apiToken, URI endpoint, String revision) {
        this.client = client;
        this.accountId = accountId;
        this.apiToken = apiToken;
        this.endpoint = endpoint;
        this.revision = revision;
    }

    @Override
    public String code() {
        return "CLOUDFLARE";
    }

    @Override
    public boolean ready(RestorationProviderConfig config) {
        return "CLOUDFLARE".equals(config.provider()) && !accountId.isBlank() && !apiToken.isBlank()
                && endpoint.isAbsolute() && "https".equalsIgnoreCase(endpoint.getScheme())
                && revision.equals(config.revision()) && "V1".equals(config.promptVersion())
                && config.model() != null && !config.model().isBlank();
    }

    @Override
    public byte[] restore(byte[] source, RestorationMode mode, RestorationProviderConfig config) {
        if (!ready(config)) throw new RestorationProviderException("PROVIDER_UNAVAILABLE", true);
        HttpClient actualClient = client == null
                ? HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10))
                        .followRedirects(HttpClient.Redirect.NEVER).build()
                : client;
        HttpRequest outgoing;
        try {
            outgoing = request(source, mode, config);
        } catch (RestorationProviderException ex) {
            log.warn("Cloudflare request preparation failed model={} mode={} sourceBytes={} code={}",
                    config.model(), mode, source.length, ex.code(), ex);
            throw ex;
        }
        long started = System.nanoTime();
        log.info("Cloudflare restoration request started model={} mode={} sourceBytes={}",
                config.model(), mode, source.length);
        var pending = actualClient.sendAsync(outgoing, info -> new BoundedResponseBody(30 * 1024 * 1024));
        try {
            var response = pending.get(180, TimeUnit.SECONDS);
            String contentType = response.headers().firstValue("Content-Type").orElse("unknown");
            log.info("Cloudflare restoration response model={} status={} contentType={} bodyBytes={} durationMs={} shape={}",
                    config.model(), response.statusCode(), contentType, response.body().length,
                    (System.nanoTime() - started) / 1_000_000, responseShape(response.body()));
            if (response.statusCode() != 200) {
                boolean definitive = List.of(400, 401, 403, 404, 413, 429).contains(response.statusCode());
                throw new RestorationProviderException("PROVIDER_HTTP_" + response.statusCode(), definitive);
            }
            return image(response.body());
        } catch (RestorationProviderException ex) {
            throw ex;
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            log.warn("Cloudflare restoration interrupted model={} durationMs={}",
                    config.model(), (System.nanoTime() - started) / 1_000_000, ex);
            throw new RestorationProviderException("PROVIDER_OUTCOME_UNKNOWN", false);
        } catch (Exception ex) {
            log.error("Cloudflare restoration transport or response failure model={} durationMs={} errorType={} message={}",
                    config.model(), (System.nanoTime() - started) / 1_000_000,
                    ex.getClass().getSimpleName(), ex.getMessage(), ex);
            throw new RestorationProviderException("PROVIDER_OUTCOME_UNKNOWN", false);
        } finally {
            if (!pending.isDone()) pending.cancel(true);
        }
    }

    private HttpRequest request(byte[] source, RestorationMode mode, RestorationProviderConfig config) {
        try {
            var reference = reference(source);
            int outputWidth = outputDimension(reference.width, reference.height, true);
            int outputHeight = outputDimension(reference.width, reference.height, false);
            log.info("Cloudflare request prepared model={} reference={}x{} output={}x{}",
                    config.model(), reference.width, reference.height, outputWidth, outputHeight);
            String boundary = "vl-" + UUID.randomUUID();
            var body = new ByteArrayOutputStream();
            field(body, boundary, "prompt", prompt(mode));
            field(body, boundary, "width", Integer.toString(outputWidth));
            field(body, boundary, "height", Integer.toString(outputHeight));
            body.write(("--" + boundary + "\r\nContent-Disposition: form-data; name=\"input_image_0\"; filename=\"reference.jpg\"\r\nContent-Type: image/jpeg\r\n\r\n").getBytes(StandardCharsets.UTF_8));
            body.write(reference.bytes);
            body.write(("\r\n--" + boundary + "--\r\n").getBytes(StandardCharsets.UTF_8));
            URI url = endpoint.resolve(endpoint.toString().endsWith("/") ? endpoint.toString() : endpoint + "/")
                    .resolve(accountId + "/ai/run/" + config.model());
            return HttpRequest.newBuilder(url).timeout(Duration.ofSeconds(180))
                    .header("Authorization", "Bearer " + apiToken)
                    .header("Content-Type", "multipart/form-data; boundary=" + boundary)
                    .POST(HttpRequest.BodyPublishers.ofByteArray(body.toByteArray())).build();
        } catch (IOException ex) {
            throw new RestorationProviderException("PROVIDER_INVALID_IMAGE", true);
        }
    }

    private Reference reference(byte[] source) throws IOException {
        BufferedImage input = ImageIO.read(new java.io.ByteArrayInputStream(source));
        if (input == null) throw new IOException("Unsupported image");
        double scale = Math.min(1d, (double) MAX_REFERENCE_EDGE / Math.max(input.getWidth(), input.getHeight()));
        int width = Math.max(1, (int) Math.round(input.getWidth() * scale));
        int height = Math.max(1, (int) Math.round(input.getHeight() * scale));
        var resized = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        Graphics2D graphics = resized.createGraphics();
        try {
            graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
            graphics.drawImage(input, 0, 0, width, height, null);
        } finally {
            graphics.dispose();
        }
        var output = new ByteArrayOutputStream();
        ImageIO.write(resized, "jpeg", output);
        return new Reference(output.toByteArray(), width, height);
    }

    private int outputDimension(int width, int height, boolean horizontal) {
        int side = Math.max(width, height);
        int value = (int) Math.round(1024d * (horizontal ? width : height) / side);
        return Math.max(256, Math.min(2048, value));
    }

    private String prompt(RestorationMode mode) {
        return "Faithfully restore the exact input photograph. Preserve the same recognizable people, facial identity and geometry, expression, clothing, pose, crop, background and composition. "
                + "Only gently repair damage and improve clarity; do not beautify, redraw, add text, signatures or objects, or change the scene. "
                + (mode == RestorationMode.RESTORE_AND_COLORIZE
                        ? "Apply restrained, natural, historically plausible color."
                        : "Keep the original color treatment, including black and white.");
    }

    private void field(ByteArrayOutputStream body, String boundary, String name, String value) throws IOException {
        body.write(("--" + boundary + "\r\nContent-Disposition: form-data; name=\"" + name + "\"\r\n\r\n" + value + "\r\n")
                .getBytes(StandardCharsets.UTF_8));
    }

    private byte[] image(byte[] body) {
        String stage = "JSON";
        try {
            JsonNode data = JSON.readTree(body).path("result").path("image");
            if (!data.isTextual()) throw new IOException("Missing image");
            stage = "BASE64";
            byte[] decoded = java.util.Base64.getDecoder().decode(data.textValue());
            stage = "NORMALIZE";
            byte[] normalized = RestorationImages.normalizeProviderOutput(decoded, RestorationInput.OUTPUT_BYTES);
            log.info("Cloudflare result normalized decodedBytes={} pngBytes={}", decoded.length, normalized.length);
            return normalized;
        } catch (Exception ex) {
            log.warn("Cloudflare result rejected stage={} bodyBytes={} errorType={}",
                    stage, body.length, ex.getClass().getSimpleName());
            if (ex instanceof RestorationProviderException providerException) throw providerException;
            throw new RestorationProviderException("PROVIDER_INVALID_IMAGE", true);
        }
    }

    static String responseShape(byte[] body) {
        try {
            JsonNode root = JSON.readTree(body);
            JsonNode result = root.path("result");
            JsonNode image = result.path("image");
            return "json=true,success=" + root.path("success").asText("missing")
                    + ",resultType=" + result.getNodeType()
                    + ",imageType=" + image.getNodeType()
                    + ",imageChars=" + (image.isTextual() ? image.textValue().length() : 0)
                    + ",errors=" + root.path("errors").size()
                    + ",errorDetails=" + errorDetails(root.path("errors"));
        } catch (Exception ex) {
            return "json=false";
        }
    }

    private static String errorDetails(JsonNode errors) {
        if (!errors.isArray() || errors.isEmpty()) {
            return "none";
        }
        StringJoiner details = new StringJoiner("|");
        for (int index = 0; index < Math.min(errors.size(), 3); index++) {
            JsonNode error = errors.get(index);
            details.add(safe(error.path("code").asText("missing")) + ":"
                    + safe(error.path("message").asText("missing")));
        }
        return details.toString();
    }

    private static String safe(String value) {
        String clean = value.replaceAll("[\\p{Cntrl}]", " ").replaceAll("\\s+", " ").trim();
        clean = LONG_TOKEN.matcher(clean).replaceAll("<redacted>");
        return clean.length() <= 240 ? clean : clean.substring(0, 240) + "...";
    }

    private record Reference(byte[] bytes, int width, int height) {}
}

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
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import javax.imageio.ImageIO;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
public class CloudflareRestorationProvider implements ImageRestorationProvider {
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final int MAX_REFERENCE_EDGE = 511;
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
                && "@cf/black-forest-labs/flux-2-klein-9b".equals(config.model());
    }

    @Override
    public byte[] restore(byte[] source, RestorationMode mode, RestorationProviderConfig config) {
        if (!ready(config)) throw new RestorationProviderException("PROVIDER_UNAVAILABLE", true);
        HttpClient actualClient = client == null
                ? HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10))
                        .followRedirects(HttpClient.Redirect.NEVER).build()
                : client;
        var pending = actualClient.sendAsync(request(source, mode, config),
                info -> new BoundedResponseBody(30 * 1024 * 1024));
        try {
            var response = pending.get(180, TimeUnit.SECONDS);
            if (response.statusCode() != 200) {
                boolean definitive = List.of(400, 401, 403, 404, 413, 429).contains(response.statusCode());
                throw new RestorationProviderException("PROVIDER_HTTP_" + response.statusCode(), definitive);
            }
            return image(response.body());
        } catch (RestorationProviderException ex) {
            throw ex;
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new RestorationProviderException("PROVIDER_OUTCOME_UNKNOWN", false);
        } catch (Exception ex) {
            throw new RestorationProviderException("PROVIDER_OUTCOME_UNKNOWN", false);
        } finally {
            if (!pending.isDone()) pending.cancel(true);
        }
    }

    private HttpRequest request(byte[] source, RestorationMode mode, RestorationProviderConfig config) {
        try {
            var reference = reference(source);
            String boundary = "vl-" + UUID.randomUUID();
            var body = new ByteArrayOutputStream();
            field(body, boundary, "prompt", prompt(mode));
            field(body, boundary, "width", Integer.toString(outputDimension(reference.width, reference.height, true)));
            field(body, boundary, "height", Integer.toString(outputDimension(reference.width, reference.height, false)));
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
        try {
            JsonNode data = JSON.readTree(body).path("result").path("image");
            if (!data.isTextual()) throw new IOException("Missing image");
            return RestorationImages.normalize(java.util.Base64.getDecoder().decode(data.textValue()), "image/png",
                    RestorationInput.OUTPUT_BYTES);
        } catch (Exception ex) {
            if (ex instanceof RestorationProviderException providerException) throw providerException;
            throw new RestorationProviderException("PROVIDER_INVALID_IMAGE", true);
        }
    }

    private record Reference(byte[] bytes, int width, int height) {}
}

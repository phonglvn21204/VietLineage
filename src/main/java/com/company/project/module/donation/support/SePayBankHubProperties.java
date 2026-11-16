package com.company.project.module.donation.support;

import java.net.URI;
import java.time.Duration;
import java.util.Set;
import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/** Server-only Bank Hub credentials. Do not add a generated toString containing these fields. */
@Component
@ConfigurationProperties(prefix = "app.donation.sepay")
@Getter
@Setter
public class SePayBankHubProperties {
    private static final String SANDBOX_URL = "https://bankhub-api-sandbox.sepay.vn";
    private static final String LIVE_URL = "https://bankhub-api.sepay.vn";
    private boolean enabled;
    private String baseUrl = SANDBOX_URL;
    private String clientId = "";
    private String clientSecret = "";
    private String completionRedirectUri = "";
    private String ipnApiKey = "";
    private String eventsSecretKey = "";
    private Duration connectTimeout = Duration.ofSeconds(3);
    private Duration readTimeout = Duration.ofSeconds(5);
    private int paymentExpiryMinutes = 30;

    public URI validatedBaseUri() {
        if (!Set.of(SANDBOX_URL, LIVE_URL).contains(baseUrl)) {
            throw new IllegalArgumentException("Unsupported donation bank API origin");
        }
        return URI.create(baseUrl);
    }

    public String getEnvironment() {
        return validatedBaseUri().toString().equals(LIVE_URL) ? "LIVE" : "SANDBOX";
    }

    public void validate() {
        validatedBaseUri();
        requireDuration(connectTimeout, Duration.ofSeconds(10));
        requireDuration(readTimeout, Duration.ofSeconds(20));
        if (paymentExpiryMinutes < 5 || paymentExpiryMinutes > 1440) {
            throw new IllegalArgumentException("Invalid donation payment expiry");
        }
        if (completionRedirectUri == null) {
            throw new IllegalArgumentException("Invalid donation bank completion URL");
        }
        if (!completionRedirectUri.isBlank()) {
            URI uri;
            try {
                uri = URI.create(completionRedirectUri);
            } catch (IllegalArgumentException ex) {
                throw new IllegalArgumentException("Invalid donation bank completion URL");
            }
            if (!"https".equals(uri.getScheme()) || uri.getHost() == null || uri.getUserInfo() != null
                    || uri.getFragment() != null) {
                throw new IllegalArgumentException("Invalid donation bank completion URL");
            }
        }
    }

    private void requireDuration(Duration duration, Duration maximum) {
        if (duration == null || duration.compareTo(Duration.ofMillis(100)) < 0 || duration.compareTo(maximum) > 0) {
            throw new IllegalArgumentException("Invalid donation bank HTTP timeout");
        }
    }
}

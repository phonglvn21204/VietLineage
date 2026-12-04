package com.company.project.common.service.mail;

import java.time.Duration;
import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

@Component
public class ResendEmailClient {

    private static final String API_BASE_URL = "https://api.resend.com";
    private final RestClient client;
    private final String apiKey;
    private final String from;

    public ResendEmailClient(RestClient.Builder builder,
            @Value("${app.mail.resend.api-key:}") String apiKey,
            @Value("${app.mail.resend.from:}") String from) {
        SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout(Duration.ofSeconds(3));
        requestFactory.setReadTimeout(Duration.ofSeconds(8));
        this.client = builder.baseUrl(API_BASE_URL).requestFactory(requestFactory).build();
        this.apiKey = apiKey;
        this.from = from;
    }

    public void send(String to, String subject, String text, String html) {
        if (apiKey == null || apiKey.isBlank() || from == null || from.isBlank()) {
            throw new MailDeliveryException("Resend email delivery is not configured");
        }
        try {
            client.post()
                    .uri("/emails")
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + apiKey)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(new ResendEmailRequest(from, List.of(to), subject, text, html))
                    .retrieve()
                    .toBodilessEntity();
        } catch (RestClientException ex) {
            throw new MailDeliveryException("Resend email request failed", ex);
        }
    }

    private record ResendEmailRequest(String from, List<String> to, String subject, String text, String html) {
    }
}

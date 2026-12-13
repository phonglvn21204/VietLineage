package com.company.project.common.service.mail.impl;

import com.company.project.common.service.mail.MailDeliveryException;
import com.company.project.common.service.mail.ResendEmailClient;
import org.junit.jupiter.api.Test;
import org.springframework.http.ResponseEntity;
import org.springframework.http.client.ClientHttpRequestFactory;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.RETURNS_SELF;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class ResendEmailClientBoundaryTest {
    @Test
    void missingProviderConfigurationNeverMakesAnHttpRequest() {
        RestClient client = mock(RestClient.class);
        for (String[] config : new String[][]{{null, "noreply@example.test"}, {"", "noreply@example.test"},
                {"synthetic-key", null}, {"synthetic-key", " "}}) {
            ResendEmailClient mail = new ResendEmailClient(builder(client), config[0], config[1]);
            assertThatThrownBy(() -> mail.send("recipient@example.test", "subject", "text", "<p>html</p>"))
                    .isInstanceOf(MailDeliveryException.class)
                    .hasMessage("Resend email delivery is not configured");
        }
        verifyNoInteractions(client);
    }

    @Test
    void successfulAndFailedProviderResponsesHaveStableDeliverySemantics() {
        RestClient client = mock(RestClient.class);
        RestClient.RequestBodyUriSpec request = mock(RestClient.RequestBodyUriSpec.class, RETURNS_SELF);
        RestClient.ResponseSpec response = mock(RestClient.ResponseSpec.class);
        when(client.post()).thenReturn(request);
        when(request.retrieve()).thenReturn(response);
        when(response.toBodilessEntity()).thenReturn(ResponseEntity.accepted().build());
        ResendEmailClient mail = new ResendEmailClient(builder(client), "synthetic-key", "noreply@example.test");
        mail.send("recipient@example.test", "subject", "text", "<p>html</p>");

        when(response.toBodilessEntity()).thenThrow(new RestClientException("synthetic failure"));
        assertThatThrownBy(() -> mail.send("recipient@example.test", "subject", "text", "<p>html</p>"))
                .isInstanceOf(MailDeliveryException.class)
                .hasMessage("Resend email request failed");
    }

    private static RestClient.Builder builder(RestClient client) {
        RestClient.Builder builder = mock(RestClient.Builder.class);
        when(builder.baseUrl(anyString())).thenReturn(builder);
        when(builder.requestFactory(any(ClientHttpRequestFactory.class))).thenReturn(builder);
        when(builder.build()).thenReturn(client);
        return builder;
    }
}

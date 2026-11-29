package com.company.project.module.profileshare;

import com.company.project.common.service.mail.MailService;
import com.fasterxml.jackson.databind.JsonNode;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;

/** Real HTTP, registration and JWT authentication; only outbound mail is replaced. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "server.address=127.0.0.1",
        "spring.datasource.url=jdbc:h2:mem:profileshare_http;DB_CLOSE_DELAY=-1;MODE=PostgreSQL",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.flyway.enabled=false"
})
class ProfileShareHttpIntegrationTest {
    @Autowired TestRestTemplate http;
    @MockBean MailService mail;

    @Test
    void registeredUserSharesWithoutClanAndAnonymousReaderLosesAccessAfterRevocation() {
        String email = "profile-http-" + UUID.randomUUID() + "@example.test";
        String password = "SyntheticPassword1!";
        request(HttpMethod.POST, "/api/v1/auth/register", null,
                Map.of("email", email, "password", password, "fullName", "HTTP profile"), 201);
        ArgumentCaptor<String> otp = ArgumentCaptor.forClass(String.class);
        verify(mail).sendEmailVerificationOtp(eq(email), otp.capture());
        request(HttpMethod.POST, "/api/v1/auth/verify-email", null,
                Map.of("email", email, "otp", otp.getValue()), 200);
        String jwt = request(HttpMethod.POST, "/api/v1/auth/login", null,
                Map.of("email", email, "password", password), 200).getBody().at("/data/accessToken").asText();
        assertThat(jwt).isNotBlank();
        String ownRoute = "/api/v1/users/me/profile-share";
        request(HttpMethod.GET, ownRoute, null, null, 401);
        JsonNode issued = request(HttpMethod.POST, ownRoute, jwt,
                Map.of("fields", new String[]{"fullName"}), 200).getBody().path("data");
        String sharePath = issued.path("sharePath").asText();
        assertThat(sharePath).matches("/shared/profiles/[A-Za-z0-9_-]{43}");
        String publicRoute = sharePath.replace("/shared/profiles/", "/api/v1/public/profiles/");
        ResponseEntity<JsonNode> guest = request(HttpMethod.GET, publicRoute, null, null, 200);
        assertThat(guest.getHeaders().getCacheControl()).isEqualTo("no-store");
        assertThat(guest.getBody().at("/data/fields").size()).isEqualTo(1);
        assertThat(guest.getBody().at("/data/fields/fullName").asText()).isEqualTo("HTTP profile");
        assertThat(guest.getBody().toString()).doesNotContain(email, "userId", "accessToken");
        request(HttpMethod.POST, ownRoute + "/revoke", jwt,
                Map.of("expectedVersion", issued.path("version").longValue()), 200);
        ResponseEntity<JsonNode> revoked = request(HttpMethod.GET, publicRoute, null, null, 404);
        assertThat(revoked.getHeaders().getCacheControl()).isEqualTo("no-store");
    }

    private ResponseEntity<JsonNode> request(HttpMethod method, String path, String jwt, Object body, int status) {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        if (jwt != null) headers.setBearerAuth(jwt);
        ResponseEntity<JsonNode> result = http.exchange(path, method, new HttpEntity<>(body, headers), JsonNode.class);
        assertThat(result.getStatusCode().value()).as("HTTP %s", method).isEqualTo(status);
        return result;
    }
}

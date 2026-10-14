package com.company.project.module.website;

import com.company.project.common.service.mail.MailService;
import com.company.project.module.website.enums.WebsiteVisibility;
import com.company.project.module.website.model.LocalSharingScope;
import com.company.project.module.website.support.LocalProtectedSharingPolicy;
import com.company.project.module.website.support.LocalSharingRuntime;
import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.web.servlet.context.ServletWebServerApplicationContext;
import org.springframework.context.annotation.Import;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

@Tag("postgres-concurrency")
@ExtendWith(LocalSharingNativeGuard.class)
@Import(LocalSharingHttpConfiguration.class)
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {"server.address=127.0.0.1", "server.forward-headers-strategy=NONE"})
class LocalProtectedSharingPostgresTest extends LocalProtectedSharingIntegrationTest {
    @Autowired
    private ServletWebServerApplicationContext application;

    @Override
    protected LocalSharingRuntime runtime() {
        return LocalSharingRuntime.verify(application, application.getEnvironment().getProperty("spring.datasource.url"),
                LocalSharingNativeGuard.requireTarget());
    }

    @Test
    void singleUseHasOneCommittedWinnerOnIndependentServerTransactions() throws Exception {
        var c = localCode();
        var barrier = new CyclicBarrier(2);
        var pool = Executors.newFixedThreadPool(2);
        try {
            var a = pool.submit(() -> {
                barrier.await(10, TimeUnit.SECONDS);
                return guestHttp("POST", guest() + "/access", Map.of("code", c.path("code").asText())).status();
            });
            var b = pool.submit(() -> {
                barrier.await(10, TimeUnit.SECONDS);
                return guestHttp("POST", guest() + "/access", Map.of("code", c.path("code").asText())).status();
            });
            assertThat(List.of(a.get(30, TimeUnit.SECONDS), b.get(30, TimeUnit.SECONDS))).containsExactlyInAnyOrder(200, 404);
            assertThat(codes.findById(c.at("/metadata/id").asLong()).orElseThrow().getUsedCount()).isEqualTo(1);
        } finally {
            pool.shutdownNow();
            assertThat(pool.awaitTermination(10, TimeUnit.SECONDS)).isTrue();
        }
    }

    @Test
    void actualCurlRegistersVerifiedActorsAndExercisesScopedPolicyAndTransport() throws Exception {
        Map<String, String> mailbox = new ConcurrentHashMap<>();
        MailService delivery = mail;
        doAnswer(c -> {
            mailbox.put(c.getArgument(0), c.getArgument(1));
            return null;
        })
                .when(delivery).sendEmailVerificationOtp(anyString(), anyString());
        try (var http = new LocalSharingCurl(json, application.getWebServer().getPort())) {
            var a = account(http, mailbox, "Owner");
            var b = account(http, mailbox, "Member");
            assertThat(a.id()).isNotEqualTo(b.id());
            long clanId = http.call("POST", "/api/v1/clans", a.token(), null,
                    Map.of("name", "Synthetic local HTTP clan", "code", "LOCAL-" + UUID.randomUUID()), 201).at("/data/id").asLong();
            http.call("POST", "/api/v1/clans/" + clanId + "/members", a.token(), null, Map.of("userId", b.id()), 201);
            String web = "/api/v1/clans/" + clanId + "/website";
            String localSlug = "local-http-" + UUID.randomUUID();
            String guest = "/api/v1/public/clan-websites/" + localSlug;
            JsonNode w = http.call("POST", web, a.token(), null, Map.of("slug", localSlug, "title", "Synthetic HTTP local",
                    "description", "Reviewed HTTP local text"), 201).path("data");
            JsonNode p = http.call("POST", web + "/posts", a.token(), null, Map.of("slug", "approved-http", "title", "Approved HTTP article",
                    "content", "Reviewed HTTP article"), 201).path("data");
            local.close();
            var approved = new LocalSharingScope(clanId, w.path("id").asLong(), a.id(), w.path("version").asLong(), WebsiteVisibility.PRIVATE,
                    localSlug, "Synthetic HTTP local", "Reviewed HTTP local text", List.of(new LocalSharingScope.PostReview(
                    p.path("id").asLong(), p.path("version").asLong(), "approved-http", "Approved HTTP article", "Reviewed HTTP article", null)));
            byte[] key = new byte[32];
            new SecureRandom().nextBytes(key);
            local = new LocalProtectedSharingPolicy(runtime(), clock, now.minusSeconds(1), now.plusSeconds(604799), approved, key,
                    application.getEnvironment().getRequiredProperty("app.jwt.secret").getBytes(StandardCharsets.UTF_8),
                    application.getEnvironment().getRequiredProperty("app.otp.pepper").getBytes(StandardCharsets.UTF_8));
            delegate(local);
            http.call("PATCH", web, a.token(), null, Map.of("version", 0, "visibility", "PROTECTED"), 200);
            http.call("POST", web + "/posts/" + p.path("id").asLong() + "/publish", a.token(), null,
                    Map.of("version", 0, "acknowledgeAudienceDisclosure", true), 200);
            http.call("POST", web + "/publish", a.token(), null, Map.of("version", 1, "acknowledgeAudienceDisclosure", true), 200);
            http.call("GET", guest, null, null, null, 404);
            http.call("POST", web + "/access-codes", a.token(), null, Map.of("maxUses", 1), 400);
            http.call("POST", web + "/access-codes", a.token(), null, Map.of("maxUses", 2, "expiresAt", now.plusSeconds(60).toString()), 400);
            http.call("POST", web + "/access-codes", a.token(), null, Map.of("maxUses", 1, "expiresAt", now.plusSeconds(3601).toString()), 400);
            JsonNode c = http.call("POST", web + "/access-codes", a.token(), null,
                    Map.of("maxUses", 1, "expiresAt", now.plusSeconds(3600).toString()), 201).path("data");
            JsonNode g = http.call("POST", guest + "/access", null, null, Map.of("code", c.path("code").asText()), 200).path("data");
            String grant = g.path("accessToken").asText();
            assertThat(http.call("GET", guest, null, grant, null, 200).at("/data/slug").asText()).isEqualTo(localSlug);
            assertThat(http.call("GET", guest + "/posts", null, grant, null, 200).at("/data/totalElements").asLong()).isEqualTo(1);
            assertThat(http.call("GET", guest + "/posts/approved-http", null, grant, null, 200).at("/data/content").asText()).isEqualTo("Reviewed HTTP article");
            http.call("GET", web + "/content", b.token(), null, null, 200);
            http.call("GET", "/api/v1/users/me", null, grant, null, 401);
            http.call("GET", guest, "invalid.jwt", grant, null, 401);
            http.call("POST", guest + "/access", null, null, Map.of("code", c.path("code").asText()), 404);
            http.call("POST", guest + "/access", null, null, " ".repeat(4097), 413);
            http.call("POST", guest + "/access", null, null, " ".repeat(4097), 413, "Transfer-Encoding: chunked");
            http.call("POST", web + "/access-codes", a.token(), null, Map.of("maxUses", 1), 415, "Content-Encoding: gzip");
            http.call("GET", guest, null, null, null, 400, false, "X-Synthetic-Large: " + "x".repeat(9000));
            http.call("POST", web + "/unpublish", a.token(), null, Map.of("version", 2), 200);
            http.call("GET", guest, null, grant, null, 404);
            http.call("GET", guest + "/posts", null, grant, null, 404);
            http.call("GET", guest + "/posts/approved-http", null, grant, null, 404);
            http.call("PATCH", web, a.token(), null, Map.of("version", 3, "visibility", "PUBLIC"), 503);
            local.close();
            http.call("PATCH", web, a.token(), null, Map.of("version", 3, "visibility", "PRIVATE"), 200);
            verify(delivery, times(2)).sendEmailVerificationOtp(anyString(), anyString());
            System.out.println("LOCAL POLICY CURL: " + http.calls + " status/data assertions PASS; two verified distinct fake accounts; mock mail=2");
        } finally {
            // Preserve the base fixture's zero-external-provider assertion; expected mock delivery is verified above.
            reset(delivery);
        }
    }

    private Account account(LocalSharingCurl http, Map<String, String> mailbox, String label) throws Exception {
        String email = "local-" + UUID.randomUUID() + "@example.test";
        String password = "Synthetic-" + UUID.randomUUID() + "-Aa1!";
        long id = http.call("POST", "/api/v1/auth/register", null, null, Map.of("email", email, "password", password,
                "fullName", "Synthetic " + label), 201).at("/data/id").asLong();
        http.call("POST", "/api/v1/auth/login", null, null, Map.of("email", email, "password", password), 403);
        String otp = mailbox.remove(email);
        assertThat(otp != null).as("Mock verification present").isTrue();
        http.call("POST", "/api/v1/auth/verify-email", null, null, Map.of("email", email, "otp", otp), 200);
        JsonNode login = http.call("POST", "/api/v1/auth/login", null, null, Map.of("email", email, "password", password), 200).path("data");
        assertThat(login.path("user").path("id").asLong()).isEqualTo(id);
        String token = login.path("accessToken").asText();
        assertThat(http.call("GET", "/api/v1/users/me", token, null, null, 200).at("/data/id").asLong()).isEqualTo(id);
        return new Account(id, token);
    }

    private record Account(long id, String token) {
    }
}

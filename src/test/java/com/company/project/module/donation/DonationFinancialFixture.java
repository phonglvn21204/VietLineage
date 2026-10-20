package com.company.project.module.donation;

import com.company.project.module.donation.entity.Donation;
import com.company.project.module.donation.entity.FundAccountIdentity;
import com.company.project.module.donation.repository.DonationCampaignRepository;
import com.company.project.module.donation.repository.DonationRepository;
import com.company.project.module.donation.support.DonationBankPolicy;
import com.company.project.module.donation.support.DonationProofStore;
import com.company.project.module.event.EventIntegrationFixture;
import com.company.project.module.storage.dto.response.PrivateMediaFileResponse;
import com.company.project.module.user.entity.User;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;

abstract class DonationFinancialFixture extends EventIntegrationFixture {
    @MockBean protected DonationBankPolicy bankPolicy;
    @MockBean protected DonationProofStore proofStore;
    @Autowired protected DonationRepository donations;
    @Autowired protected DonationCampaignRepository campaigns;
    @Autowired protected JdbcTemplate jdbc;

    @BeforeEach
    void financialProviders() {
        doAnswer(call -> {
            FundAccountIdentity account = call.getArgument(0);
            assertThat(account.getBankSource()).isEqualTo("FAKE-TEST-ONLY");
            return null;
        }).when(bankPolicy).requireSource(any(FundAccountIdentity.class));
        when(bankPolicy.identify(any(FundAccountIdentity.class), anyString(), anyString(), any(LocalDateTime.class)))
                .thenAnswer(call -> {
                    FundAccountIdentity account = call.getArgument(0);
                    assertThat(account.getBankSource()).isEqualTo("FAKE-TEST-ONLY");
                    return new DonationBankPolicy.BankKey("FAKE_TEST_ONLY", "NOT_A_REAL_BANK_POLICY");
                });
        when(proofStore.available()).thenReturn(true);
        when(proofStore.upload(anyString(), anyString(), anyLong())).thenAnswer(call -> {
            assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isFalse();
            assertThat(jdbc.queryForObject("select count(*) from donation_proof_uploads where pending_key=? and state='PENDING'",
                    Long.class, (Object) call.getArgument(0))).isEqualTo(1);
            return new PrivateMediaFileResponse("https://synthetic.invalid/upload", "PUT", Instant.now().plusSeconds(240), Map.of());
        });
        when(proofStore.seal(anyString(), anyString(), anyString(), anyLong())).thenAnswer(call -> {
            assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isFalse();
            assertThat(jdbc.queryForObject("select count(*) from donation_proof_uploads where sealed_key=? and state='VERIFYING'",
                    Long.class, (Object) call.getArgument(1))).isEqualTo(1);
            return call.getArgument(1);
        });
        when(proofStore.download(anyString())).thenAnswer(call -> {
            assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isFalse();
            return new PrivateMediaFileResponse("https://synthetic.invalid/download", "GET", Instant.now().plusSeconds(50), Map.of());
        });
    }

    protected FinanceResult finance(User user, String method, String path, Object body, String key) throws Exception {
        MockHttpServletRequestBuilder req = request(HttpMethod.valueOf(method), path);
        if (user != null) {
            req.header("Authorization", bearer(user));
        }
        if (key != null) {
            req.header("Idempotency-Key", key);
        }
        if (body != null) {
            req.contentType(MediaType.APPLICATION_JSON).content(body instanceof String ? (String) body : json.writeValueAsString(body));
        }
        var result = mvc.perform(req).andReturn();
        var parsed = json.readTree(result.getResponse().getContentAsString());
        assertThat(parsed.path("status").intValue()).isEqualTo(result.getResponse().getStatus());
        if (result.getResponse().getStatus() != 401) {
            assertThat(result.getResponse().getHeader("Cache-Control")).isEqualTo("no-store");
        }
        if (result.getResponse().getStatus() >= 400) {
            assertThat(parsed.has("data")).isFalse();
            assertThat(parsed.toString()).doesNotContain("FAKE-TEST-ONLY", PRIVATE_MARKER, "passwordHash", "accountNumber",
                    "select ", "insert ", "constraint", "email", "phone", "private/donation", "synthetic.invalid");
        }
        return new FinanceResult(result.getResponse().getStatus(), parsed);
    }

    protected JsonNode api(User user, String method, String path, Object body, String key, int expected) throws Exception {
        FinanceResult result = finance(user, method, path, body, key);
        assertThat(result.status()).as("%s", method).isEqualTo(expected);
        return result.body().path("data");
    }

    protected JsonNode api(User user, String method, String path, Object body, int expected) throws Exception {
        return api(user, method, path, body, body == null ? null : UUID.randomUUID().toString(), expected);
    }

    protected String campaignsPath() {
        return "/api/v1/clans/" + clan.getId() + "/donation-campaigns";
    }

    protected JsonNode account() throws Exception {
        return api(owner, "POST", "/api/v1/clans/" + clan.getId() + "/fund-accounts",
                Map.of("bankSource", "FAKE-TEST-ONLY", "accountNumber", "000" + UUID.randomUUID(),
                        "holderName", "Synthetic holder", "enabled", true), 201);
    }

    protected JsonNode campaign(JsonNode account, Long event) throws Exception {
        ObjectNode body = json.createObjectNode().put("name", "Synthetic campaign").put("purpose", "Synthetic purpose")
                .put("cancellationRules", "Synthetic rules").put("supportContact", "Synthetic contact")
                .put("fundAccountId", account.path("id").longValue()).put("expectedFundAccountVersion", account.path("version").longValue())
                .put("opensAt", "2026-01-01T00:00:00").put("closesAt", "2099-01-01T00:00:00");
        if (event != null) {
            body.put("eventId", event);
        }
        JsonNode c = api(owner, "POST", campaignsPath(), body, 201);
        return api(owner, "POST", campaignsPath() + "/" + c.path("id").asLong() + "/open",
                Map.of("expectedVersion", c.path("version").asLong()), 200);
    }

    protected JsonNode campaign() throws Exception {
        return campaign(account(), null);
    }

    protected ObjectNode claim(JsonNode c, int amount) {
        return json.createObjectNode().put("amount", amount).put("currency", "VND")
                .put("expectedCampaignVersion", c.path("version").asLong())
                .put("expectedFundAccountVersion", c.path("fundAccountVersion").asLong());
    }

    protected JsonNode pending(User donor, JsonNode c, int amount) throws Exception {
        return api(donor, "POST", campaignsPath() + "/" + c.path("id").asLong() + "/donations", claim(c, amount), 201).path("donation");
    }

    protected String dp(JsonNode d) {
        return "/api/v1/donations/" + d.path("id").asLong();
    }

    protected ObjectNode command(JsonNode d) {
        return json.createObjectNode().put("expectedVersion", d.path("version").asLong()).put("reason", "Synthetic reason");
    }

    protected JsonNode current(JsonNode d) throws Exception {
        return api(reader, "GET", dp(d), null, 200);
    }

    protected JsonNode proof(JsonNode d, String purpose, Long request) throws Exception {
        boolean donor = "DONOR_RECEIPT".equals(purpose);
        String endpoint = dp(d) + (donor ? "/receipt-uploads" : "/proof-uploads");
        ObjectNode body = json.createObjectNode().put("expectedVersion", d.path("version").asLong())
                .put("mime", "image/png").put("sizeBytes", 100);
        if (!donor) {
            body.put("purpose", purpose);
        }
        if (request != null) {
            body.put("refundRequestId", request);
        }
        User actor = donor ? reader : owner;
        JsonNode ticket = api(actor, "POST", endpoint, body, 201);
        return api(actor, "POST", endpoint + "/" + ticket.path("ticketId").asLong() + "/finalize",
                Map.of("expectedVersion", d.path("version").asLong()), 200);
    }

    protected JsonNode confirm(JsonNode d, int amount, String reference) throws Exception {
        JsonNode p = proof(d, "REVIEW", null);
        return api(owner, "POST", dp(d) + "/reviews", bankBody(d, amount, p, reference).put("decision", "CONFIRM_RECEIPT"), 200);
    }

    protected ObjectNode bankBody(JsonNode d, int amount, JsonNode proof, String ref) {
        return command(d).put("amount", amount).put("proofId", proof.path("id").asLong())
                .put("bankReference", ref).put("bankOccurredAt", "2026-01-01T12:00:00");
    }

    protected JsonNode received(int amount) throws Exception {
        JsonNode d = pending(reader, campaign(), amount);
        return confirm(d, amount, UUID.randomUUID().toString()).path("donation");
    }

    protected JsonNode refundRequest(JsonNode d, int amount) throws Exception {
        return api(reader, "POST", dp(d) + "/refund-requests", command(d).put("amount", amount), 200);
    }

    protected JsonNode approve(JsonNode d, Long requestId, int amount) throws Exception {
        return api(owner, "POST", dp(d) + "/refund-requests/" + requestId + "/review",
                command(d).put("expectedRequestVersion", 0).put("decision", "APPROVE").put("amount", amount), 200);
    }

    protected Donation saved(JsonNode d) {
        return donations.findById(d.path("id").asLong()).orElseThrow();
    }

    protected record FinanceResult(int status, JsonNode body) {
    }
}

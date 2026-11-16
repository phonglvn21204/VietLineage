package com.company.project.module.donation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.company.project.module.donation.entity.BankHubAccount;
import com.company.project.module.donation.entity.BankHubConnection;
import com.company.project.module.donation.entity.DonationPaymentIntent;
import com.company.project.module.donation.repository.BankHubAccountRepository;
import com.company.project.module.donation.repository.BankHubConnectionRepository;
import com.company.project.module.donation.repository.DonationPaymentIntentRepository;
import com.company.project.module.donation.repository.DonationSandboxRefundRepository;
import com.company.project.module.donation.repository.FundAccountRepository;
import com.company.project.module.donation.repository.SePayBankEventRepository;
import com.company.project.module.donation.service.SePayDonationService;
import com.company.project.module.donation.support.SePayBankHubClient;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.time.Instant;
import java.util.UUID;

@TestPropertySource(
        properties = {
            "app.donation.sepay.enabled=true",
            "app.donation.sepay.client-id=test-client",
            "app.donation.sepay.client-secret=test-secret",
            "app.donation.sepay.ipn-api-key=test-ipn-key",
            "app.donation.sepay.events-secret-key=test-event-key",
            "app.donation.sepay.worker-enabled=false"
        })
class SePayRefundIntegrationTest extends DonationFinancialFixture {
    @MockBean private SePayBankHubClient client;
    @Autowired private BankHubConnectionRepository connections;
    @Autowired private BankHubAccountRepository bankAccounts;
    @Autowired private FundAccountRepository funds;
    @Autowired private DonationPaymentIntentRepository intents;
    @Autowired private DonationSandboxRefundRepository attempts;
    @Autowired private SePayBankEventRepository events;
    @Autowired private SePayDonationService inbox;

    @Test
    void partialThenFullRefundPreservesGrossAndSettlesExactlyOnce() throws Exception {
        JsonNode d = paid();
        JsonNode request = request(d, 100000);
        JsonNode approved =
                approve(current(d), request.path("id").longValue(), 100000).path("donation");
        String path = path(d, request);
        ObjectNode command = transferBody(approved, request, 30000);
        String key = UUID.randomUUID().toString();
        when(client.simulateSandboxDebit(anyString(), any(), anyString()))
                .thenAnswer(
                        call -> {
                            assertThat(
                                            TransactionSynchronizationManager
                                                    .isActualTransactionActive())
                                    .isFalse();
                            return "refund-tx-" + call.getArgument(2);
                        });
        JsonNode attempt = api(owner, "POST", path, command, key, 200);
        assertThat(attempt.path("status").asText()).isEqualTo("SUBMITTED");
        assertThat(current(d).path("refundedAmount").asInt()).isZero();
        assertThat(current(d).path("reservedRefundAmount").asInt()).isEqualTo(100000);
        api(owner, "POST", path, command, key, 200);
        verify(client, times(1)).simulateSandboxDebit(anyString(), any(), anyString());
        ObjectNode debit = debit(d, attempt);
        ipn(debit);
        ipn(debit);
        assertThat(current(d).path("confirmedAmount").asInt()).isEqualTo(100000);
        assertThat(current(d).path("refundedAmount").asInt()).isEqualTo(30000);
        assertThat(current(d).path("reservedRefundAmount").asInt()).isEqualTo(70000);
        JsonNode currentRequest =
                api(reader, "GET", dp(d) + "/refund-requests", null, 200).path("content").get(0);
        JsonNode second =
                api(owner, "POST", path, transferBody(current(d), currentRequest, 70000), 200);
        ipn(debit(d, second));
        assertThat(current(d).path("status").asText()).isEqualTo("REFUNDED");
        assertThat(current(d).path("confirmedAmount").asInt()).isEqualTo(100000);
        assertThat(current(d).path("refundedAmount").asInt()).isEqualTo(100000);
        assertThat(current(d).path("reservedRefundAmount").asInt()).isZero();
        assertThat(
                        jdbc.queryForObject(
                                "select count(*) from donation_financial_entries where"
                                        + " donation_id=? and source='SEPAY_SANDBOX'",
                                Integer.class,
                                d.path("id").longValue()))
                .isEqualTo(2);
    }

    @Test
    void onlyOwnerCanSimulateAndOnlyDonorOrOwnerCanReadDestination() throws Exception {
        JsonNode d = paid();
        JsonNode request = request(d, 30000);
        JsonNode approved =
                approve(current(d), request.path("id").longValue(), 30000).path("donation");
        api(reader, "POST", path(d, request), transferBody(approved, request, 30000), 403);
        api(newUser(), "GET", path(d, request), null, 404);
        assertThat(
                        api(reader, "GET", dp(d) + "/refund-requests", null, 200)
                                .path("content")
                                .get(0)
                                .path("destinationAccountNumber")
                                .asText())
                .isEqualTo("00987654321");
        api(newUser(), "GET", dp(d) + "/refund-requests", null, 404);
    }

    @Test
    void ambiguousProviderResponseBlocksAnotherTransferAndReleaseButPollingCanRecover()
            throws Exception {
        JsonNode d = paid();
        JsonNode request = request(d, 30000);
        JsonNode approved =
                approve(current(d), request.path("id").longValue(), 30000).path("donation");
        when(client.simulateSandboxDebit(anyString(), any(), anyString()))
                .thenThrow(new IllegalStateException("synthetic timeout"));
        JsonNode attempt =
                api(owner, "POST", path(d, request), transferBody(approved, request, 30000), 200);
        assertThat(attempt.path("status").asText()).isEqualTo("UNKNOWN");
        api(owner, "POST", path(d, request), transferBody(approved, request, 30000), 409);
        api(
                owner,
                "POST",
                dp(d) + "/refund-requests/" + request.path("id").asLong() + "/release",
                command(approved)
                        .put("expectedRequestVersion", 1)
                        .put("noOutstandingTransfer", true),
                409);
        ObjectNode debit =
                debit(d, attempt).put("transaction_id", "recovered-refund-" + UUID.randomUUID());
        ipn(debit);
        assertThat(current(d).path("refundedAmount").asInt()).isEqualTo(30000);
        verify(client, times(1)).simulateSandboxDebit(anyString(), any(), anyString());
    }

    @ParameterizedTest
    @ValueSource(strings = {"amount", "account", "time", "transaction"})
    void mismatchedDebitCannotCompleteRefund(String mismatch) throws Exception {
        JsonNode d = paid();
        JsonNode request = request(d, 30000);
        JsonNode approved =
                approve(current(d), request.path("id").longValue(), 30000).path("donation");
        when(client.simulateSandboxDebit(anyString(), any(), anyString()))
                .thenAnswer(c -> "refund-tx-" + c.getArgument(2));
        JsonNode attempt =
                api(owner, "POST", path(d, request), transferBody(approved, request, 30000), 200);
        ObjectNode debit = debit(d, attempt);
        switch (mismatch) {
            case "amount" -> debit.put("amount", 30001);
            case "account" -> debit.put("account_number", "another-account");
            case "time" -> debit.put("transaction_date", "2000-01-01T00:00:00");
            case "transaction" -> debit.put("transaction_id", "different-provider-transaction");
            default -> throw new IllegalStateException();
        }
        ipn(debit);
        assertThat(current(d).path("refundedAmount").asInt()).isZero();
        assertThat(current(d).path("reservedRefundAmount").asInt()).isEqualTo(30000);
        if (mismatch.equals("account")) {
            assertThat(
                            events.findByEnvironmentAndBankAccountXidAndTransactionId(
                                            "SANDBOX",
                                            debit.path("bank_account_xid").asText(),
                                            debit.path("transaction_id").asText())
                                    .orElseThrow()
                                    .getDonationId())
                    .isNull();
        }
    }

    @Test
    void refundUsesThePrimarySourceAccountWhenTheDonationQrUsesAVirtualAccount() throws Exception {
        JsonNode d = paid(true);
        JsonNode request = request(d, 30000);
        JsonNode approved =
                approve(current(d), request.path("id").asLong(), 30000).path("donation");
        when(client.simulateSandboxDebit(anyString(), any(), anyString()))
                .thenAnswer(c -> "refund-tx-" + c.getArgument(2));
        JsonNode attempt =
                api(owner, "POST", path(d, request), transferBody(approved, request, 30000), 200);
        assertThat(attempts.findById(attempt.path("id").asLong()).orElseThrow().getAccountNumber())
                .isNotEqualTo(
                        intents.findByDonationId(d.path("id").asLong())
                                .orElseThrow()
                                .getAccountNumber());
        ipn(debit(d, attempt));
        assertThat(current(d).path("refundedAmount").asInt()).isEqualTo(30000);
    }

    @Test
    void missingDestinationAndExcessAmountCannotCreateRefundAttempt() throws Exception {
        JsonNode d = paid();
        api(reader, "POST", dp(d) + "/refund-requests", command(d).put("amount", 30000), 400);
        JsonNode request = request(d, 30000);
        api(owner, "POST", path(d, request), transferBody(current(d), request, 30000), 409);
        JsonNode approved =
                approve(current(d), request.path("id").longValue(), 30000).path("donation");
        api(owner, "POST", path(d, request), transferBody(approved, request, 30001), 409);
    }

    private JsonNode paid() throws Exception {
        return paid(false);
    }

    private JsonNode paid(boolean virtualAccount) throws Exception {
        JsonNode fund = account();
        String provider = "account-" + UUID.randomUUID();
        BankHubConnection connection =
                connections.saveAndFlush(
                        BankHubConnection.builder()
                                .clan(clan)
                                .environment("SANDBOX")
                                .companyId("company-" + UUID.randomUUID())
                                .authorizedBy(owner)
                                .build());
        bankAccounts.saveAndFlush(
                BankHubAccount.builder()
                        .connection(connection)
                        .clan(clan)
                        .environment("SANDBOX")
                        .providerAccountId(provider)
                        .bankCode("FAKE-TEST-ONLY")
                        .accountNumber(fund.path("accountNumber").asText())
                        .holderName(fund.path("holderName").asText())
                        .qrAccountNumber(
                                virtualAccount ? "VA12345678" : fund.path("accountNumber").asText())
                        .qrHolderName(fund.path("holderName").asText())
                        .fundAccount(funds.findById(fund.path("id").longValue()).orElseThrow())
                        .authorizedBy(owner)
                        .state("ACTIVE")
                        .verifiedAt(Instant.now())
                        .build());
        JsonNode d = pending(reader, campaign(fund, null), 100000);
        DonationPaymentIntent intent =
                intents.findByDonationId(d.path("id").asLong()).orElseThrow();
        ipn(
                base(intent)
                        .put("account_number", fund.path("accountNumber").asText())
                        .put("va", virtualAccount ? "VA12345678" : null)
                        .put("content", intent.getPaymentCode())
                        .put("payment_code", intent.getPaymentCode())
                        .put("transfer_type", "credit")
                        .put("amount", 100000)
                        .put("transaction_date", intent.getIssuedAt().toString()));
        return current(d);
    }

    private JsonNode request(JsonNode d, int amount) throws Exception {
        JsonNode result =
                api(
                        reader,
                        "POST",
                        dp(d) + "/refund-requests",
                        command(d)
                                .put("amount", amount)
                                .put("destinationBankCode", "MB")
                                .put("destinationAccountNumber", "00987654321")
                                .put("destinationHolderName", "TEST REFUND RECIPIENT"),
                        200);
        return api(reader, "GET", dp(d) + "/refund-requests", null, 200).path("content").get(0);
    }

    private String path(JsonNode d, JsonNode r) {
        return dp(d) + "/refund-requests/" + r.path("id").asLong() + "/sandbox-transfers";
    }

    private ObjectNode transferBody(JsonNode d, JsonNode r, int amount) {
        return json.createObjectNode()
                .put("expectedVersion", d.path("version").asLong())
                .put(
                        "expectedRequestVersion",
                        r.path("version").asLong() == 0 ? 1 : r.path("version").asLong())
                .put("amount", amount);
    }

    private ObjectNode base(DonationPaymentIntent i) {
        return json.createObjectNode()
                .put("gateway", "FAKE-TEST-ONLY")
                .put("account_number", i.getAccountNumber())
                .put("bank_account_xid", i.getBankAccountXid())
                .putNull("va")
                .putNull("payment_code")
                .put("reference_code", "FT-TEST")
                .put("accumulated", 0)
                .put("transaction_id", "tx-" + UUID.randomUUID());
    }

    private ObjectNode debit(JsonNode d, JsonNode attempt) {
        var i = intents.findByDonationId(d.path("id").asLong()).orElseThrow();
        return base(i).put("content", attempt.path("transferCode").asText())
                .put(
                        "account_number",
                        attempts.findById(attempt.path("id").asLong())
                                .orElseThrow()
                                .getAccountNumber())
                .put("transfer_type", "debit")
                .put("amount", attempt.path("amount").asInt())
                .put(
                        "transaction_date",
                        attempts.findById(attempt.path("id").asLong())
                                .orElseThrow()
                                .getIssuedAt()
                                .toString())
                .put("transaction_id", "refund-tx-" + attempt.path("transferCode").asText());
    }

    private void ipn(ObjectNode payload) throws Exception {
        var r =
                mvc.perform(
                                post("/api/v1/integrations/sepay/ipn")
                                        .header("Authorization", "Apikey test-ipn-key")
                                        .contentType(MediaType.APPLICATION_JSON)
                                        .content(json.writeValueAsString(payload)))
                        .andReturn();
        assertThat(r.getResponse().getStatus()).isEqualTo(200);
    }
}

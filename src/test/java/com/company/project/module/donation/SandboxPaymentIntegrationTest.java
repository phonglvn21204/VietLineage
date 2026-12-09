package com.company.project.module.donation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.company.project.common.time.BusinessTime;
import com.company.project.module.donation.entity.BankHubAccount;
import com.company.project.module.donation.entity.BankHubConnection;
import com.company.project.module.donation.entity.DonationPaymentIntent;
import com.company.project.module.donation.repository.BankHubAccountRepository;
import com.company.project.module.donation.repository.BankHubConnectionRepository;
import com.company.project.module.donation.repository.DonationPaymentIntentRepository;
import com.company.project.module.donation.repository.FundAccountRepository;
import com.company.project.module.donation.support.SePayBankHubClient;
import com.company.project.module.donation.support.SePayBankHubProperties;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.transaction.support.TransactionSynchronizationManager;

@TestPropertySource(properties = {
    "app.donation.sepay.enabled=true", "app.donation.sepay.client-id=test-client",
    "app.donation.sepay.client-secret=test-secret", "app.donation.sepay.ipn-api-key=test-ipn-key",
    "app.donation.sepay.events-secret-key=test-event-key", "app.donation.sepay.worker-enabled=false"
})
class SandboxPaymentIntegrationTest extends DonationFinancialFixture {
    @MockBean protected SePayBankHubClient client;
    @Autowired private BankHubConnectionRepository connections;
    @Autowired private BankHubAccountRepository bankAccounts;
    @Autowired private FundAccountRepository funds;
    @Autowired private DonationPaymentIntentRepository intents;
    @Autowired private SePayBankHubProperties properties;

    @Test
    void submissionIsDurableOutsideTransactionAndOnlyIpnConfirmsExactlyOnce() throws Exception {
        JsonNode d = ready();
        var i = intents.findByDonationId(d.path("id").asLong()).orElseThrow();
        when(client.simulateSandboxCredit(anyString(), any(), anyString())).thenAnswer(c -> {
            assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isFalse();
            assertThat(jdbc.queryForObject("select count(*) from donation_sandbox_payments where donation_id=? and status='SUBMITTING'", Integer.class, d.path("id").asLong())).isEqualTo(1);
            assertThat(c.getArgument(0, String.class)).isEqualTo(i.getBankAccountXid());
            assertThat(c.getArgument(2, String.class)).isEqualTo(i.getPaymentCode());
            return "credit-synthetic";
        });
        ObjectNode body = body(d);
        body.remove("senderAccountNumber");
        String key = UUID.randomUUID().toString();
        assertThat(api(reader,"GET",path(d),null,200).path("enabled").asBoolean()).isTrue();
        JsonNode attempt = api(reader,"POST",path(d),body,key,200);
        assertThat(attempt.path("status").asText()).isEqualTo("SUBMITTED");
        assertThat(attempt.hasNonNull("senderAccountNumber")).isFalse();
        assertThat(current(d).path("status").asText()).isEqualTo("PENDING");
        api(reader,"POST",path(d),body,key,200);
        api(reader,"POST",path(d),body,409);
        verify(client,times(1)).simulateSandboxCredit(anyString(),any(),anyString());
        ObjectNode credit = credit(i);
        ipn(credit); ipn(credit);
        assertThat(current(d).path("status").asText()).isEqualTo("SUCCESS");
        assertThat(current(d).path("confirmedAmount").asInt()).isEqualTo(100000);
        assertThat(jdbc.queryForObject("select count(*) from donation_financial_entries where donation_id=? and kind='SEPAY_RECEIPT'", Integer.class,d.path("id").asLong())).isEqualTo(1);
    }

    @Test
    void ambiguousPostStaysPendingAndNeverCreatesAnotherRemoteTransaction() throws Exception {
        JsonNode d=ready(); ObjectNode body=body(d); String key=UUID.randomUUID().toString();
        when(client.simulateSandboxCredit(anyString(),any(),anyString())).thenThrow(new IllegalStateException("synthetic timeout"));
        assertThat(api(reader,"POST",path(d),body,key,200).path("status").asText()).isEqualTo("UNKNOWN");
        api(reader,"POST",path(d),body,key,200);
        api(reader,"POST",path(d),body,409);
        api(reader,"POST",path(d),body.deepCopy().put("senderAccountNumber","999999"),key,409);
        verify(client,times(1)).simulateSandboxCredit(anyString(),any(),anyString());
        assertThat(current(d).path("confirmedAmount").asInt()).isZero();
        ipn(credit(intents.findByDonationId(d.path("id").asLong()).orElseThrow()));
        assertThat(current(d).path("status").asText()).isEqualTo("SUCCESS");
    }

    @Test
    void donorOnlyAndSandboxOnly() throws Exception {
        JsonNode d=ready();
        api(owner,"GET",path(d),null,403); api(owner,"POST",path(d),body(d),403);
        api(newUser(),"GET",path(d),null,404);
        properties.setBaseUrl("https://bankhub-api.sepay.vn");
        try {
            assertThat(api(reader,"GET",path(d),null,200).path("enabled").asBoolean()).isFalse();
            api(reader,"POST",path(d),body(d),503);
        } finally { properties.setBaseUrl("https://bankhub-api-sandbox.sepay.vn"); }
        verify(client,times(0)).simulateSandboxCredit(anyString(),any(),anyString());
    }

    @ParameterizedTest
    @ValueSource(strings={"", "12345", "123456789012345678901234567890123", "123456x", "123 456"})
    void invalidSenderNumbersAreRejected(String account) throws Exception {
        JsonNode d=ready(); api(reader,"POST",path(d),body(d).put("senderAccountNumber",account),400);
        verify(client,times(0)).simulateSandboxCredit(anyString(),any(),anyString());
    }

    @Test
    void clientCannotOverrideRecipientAmountOrCode() throws Exception {
        JsonNode d=ready();
        for(String field : new String[]{"amount","accountNumber","paymentCode","environment"}) {
            api(reader,"POST",path(d),body(d).put(field,"replacement"),400);
        }
        api(reader,"POST",path(d),body(d).put("expectedVersion",999),409);
        verify(client,times(0)).simulateSandboxCredit(anyString(),any(),anyString());
    }

    @Test
    void simulatorCannotPretendToTargetAnUnsupportedVirtualAccount() throws Exception {
        JsonNode d = ready(true);
        assertThat(api(reader,"GET",path(d),null,200).path("enabled").asBoolean()).isFalse();
        api(reader,"POST",path(d),body(d),409);
        verify(client,times(0)).simulateSandboxCredit(anyString(),any(),anyString());
    }

    @Test
    void closedCampaignCannotCreateANewSandboxCredit() throws Exception {
        JsonNode d = ready();
        String campaignPath = campaignsPath()+"/"+d.path("campaignId").asLong();
        JsonNode campaign = api(owner,"GET",campaignPath,null,200);
        api(owner,"POST",campaignPath+"/close",json.createObjectNode().put("expectedVersion",campaign.path("version").asLong()),200);
        api(reader,"POST",path(d),body(d),409);
        verify(client,times(0)).simulateSandboxCredit(anyString(),any(),anyString());
    }

    @Test
    void expiredIntentCannotSubmit() throws Exception {
        JsonNode d = ready();
        var intent = intents.findByDonationId(d.path("id").asLong()).orElseThrow();
        try (var time = mockStatic(BusinessTime.class, CALLS_REAL_METHODS)) {
            time.when(BusinessTime::nowVietnam).thenReturn(intent.getExpiresAt().plusSeconds(1));
            api(reader, "POST", path(d), body(d), 409);
        }
        verify(client,times(0)).simulateSandboxCredit(anyString(),any(),anyString());
    }

    protected JsonNode ready() throws Exception { return ready(false); }

    private JsonNode ready(boolean virtualAccount) throws Exception {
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
        return d;
    }
    protected DonationPaymentIntent intentsFor(long id) { return intents.findByDonationId(id).orElseThrow(); }
    protected String path(JsonNode d) { return dp(d)+"/sandbox-payments"; }
    protected ObjectNode body(JsonNode d) { return json.createObjectNode().put("expectedVersion",d.path("version").asLong()).put("senderAccountNumber","0000123456"); }
    protected ObjectNode credit(DonationPaymentIntent i) {
        return json.createObjectNode().put("gateway","FAKE-TEST-ONLY").put("account_number",i.getAccountNumber())
            .put("bank_account_xid",i.getBankAccountXid()).putNull("va").put("payment_code",i.getPaymentCode())
            .put("content",i.getPaymentCode()).put("reference_code","FT-TEST").put("accumulated",0)
            .put("transaction_id","credit-synthetic").put("transfer_type","credit").put("amount",100000)
            .put("transaction_date",i.getIssuedAt().toString());
    }
    private void ipn(ObjectNode body) throws Exception {
        var response=mvc.perform(post("/api/v1/integrations/sepay/ipn").header("Authorization","Apikey test-ipn-key")
            .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(body))).andReturn().getResponse();
        assertThat(response.getStatus()).isEqualTo(200);
    }
}

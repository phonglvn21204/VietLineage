package com.company.project.module.donation.support;

import com.company.project.module.donation.exception.DonationException;
import com.company.project.module.donation.model.SePayBankAccount;
import com.company.project.module.donation.model.SePayTransactionPage;
import java.io.IOException;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class SePayBankHubClientTest {
    private static final String BASE = "https://bankhub-api-sandbox.sepay.vn/v1";
    private static final String COMPANY = "{\"data\":{\"xid\":\"company-1\",\"full_name\":\"Clan 10\"}}";
    private static final String ACCOUNT = """
            {"data":{"xid":"account-1","company_xid":"company-1","brand_name":"MBBank",
            "bank_bin":"970422","bank_code":"MB","account_holder_name":"TEST HOLDER","account_number":"00123",
            "bank_api_connected":"1","active":1,"va_list":[{"xid":"va-1","sub_account":"0012345",
            "sub_holder_name":"TEST VA","active":true}]}}
            """;
    private SePayBankHubProperties properties;
    private MockRestServiceServer server;
    private SePayBankHubClient client;
    private MutableClock clock;

    @BeforeEach
    void setup() {
        properties = new SePayBankHubProperties();
        properties.setEnabled(true);
        properties.setClientId("test-client");
        properties.setClientSecret("test-secret");
        RestClient.Builder builder = RestClient.builder();
        server = MockRestServiceServer.bindTo(builder).build();
        clock = new MutableClock();
        client = new SePayBankHubClient(properties, builder, clock);
    }

    @Test
    void disabledMakesNoHttpRequest() {
        properties.setEnabled(false);
        assertUnavailable(() -> client.createCompany("Clan 10"));
        server.verify();
    }

    @Test
    void sandboxCreditUsesOnlyAuthoritativeIntentFields() {
        token("token-one", 60000);
        server.expect(requestTo(BASE + "/transaction/create")).andExpect(method(HttpMethod.POST))
                .andExpect(content().json("{\"bank_account_xid\":\"account-1\",\"transfer_type\":\"credit\",\"amount\":100000,\"transaction_content\":\"VL1234567890ABCDEF\"}", true))
                .andRespond(withStatus(HttpStatus.CREATED).contentType(MediaType.APPLICATION_JSON)
                        .body("{\"data\":{\"transaction_id\":\"credit-1\",\"transfer_type\":\"credit\",\"amount\":\"100000.00\"}}"));
        assertThat(client.simulateSandboxCredit("account-1", new BigDecimal("100000"), "VL1234567890ABCDEF")).isEqualTo("credit-1");
        server.verify();
    }

    @Test
    void sandboxCreditCannotCallLiveProvider() {
        properties.setBaseUrl("https://bankhub-api.sepay.vn");
        assertUnavailable(() -> client.simulateSandboxCredit("account-1", new BigDecimal("100000"), "VL1234567890ABCDEF"));
        server.verify();
    }

    @ParameterizedTest
    @ValueSource(strings = {"debit", "wrong-amount", "missing-id"})
    void sandboxCreditRejectsUnprovenProviderResponse(String mismatch) {
        token("token-one", 60000);
        String direction = mismatch.equals("debit") ? "debit" : "credit";
        int amount = mismatch.equals("wrong-amount") ? 1 : 100000;
        String id = mismatch.equals("missing-id") ? "" : "credit-1";
        server.expect(requestTo(BASE + "/transaction/create"))
                .andRespond(withSuccess("{\"data\":{\"transaction_id\":\""+id+"\",\"transfer_type\":\""+direction+"\",\"amount\":"+amount+"}}", MediaType.APPLICATION_JSON));
        assertUnavailable(() -> client.simulateSandboxCredit("account-1", new BigDecimal("100000"), "VL1234567890ABCDEF"));
        server.verify();
    }

    @Test
    void sandboxRefundCreatesOnlyDebitAndChecksTheProviderResponse() {
        token("token-one", 60000);
        server.expect(requestTo(BASE + "/transaction/create")).andExpect(method(HttpMethod.POST))
                .andExpect(jsonPath("$.transfer_type").value("debit"))
                .andExpect(jsonPath("$.bank_account_xid").value("account-1"))
                .andExpect(jsonPath("$.transaction_content").value("RF1234567890ABCDEF"))
                .andExpect(jsonPath("$.amount").value(30000))
                .andRespond(withSuccess("{\"data\":{\"transaction_id\":\"refund-1\",\"transfer_type\":\"debit\",\"amount\":30000}}", MediaType.APPLICATION_JSON));
        assertThat(client.simulateSandboxDebit("account-1", new BigDecimal("30000"), "RF1234567890ABCDEF"))
                .isEqualTo("refund-1");
        server.verify();
    }

    @Test
    void sandboxRefundCanNeverCallTheLiveProvider() {
        properties.setBaseUrl("https://bankhub-api.sepay.vn");
        assertUnavailable(() -> client.simulateSandboxDebit("account-1", new BigDecimal("30000"), "RF1234567890ABCDEF"));
        server.verify();
    }

    @ParameterizedTest
    @ValueSource(strings = {"http://bankhub-api.sepay.vn", "https://bankhub-api.sepay.vn.evil.test",
            "https://127.0.0.1", "https://bankhub-api.sepay.vn/v1", "https://bankhub-api.sepay.vn:443",
            "https://user:password@bankhub-api.sepay.vn", "https://bankhub-api.sepay.vn?url=http://127.0.0.1"})
    void apiOriginCannotBeRedirected(String origin) {
        properties.setBaseUrl(origin);
        assertThatThrownBy(() -> new SePayBankHubClient(properties)).isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Unsupported donation bank API origin");
    }

    @Test
    void createsCompanyWithServerCredentialsAndReusesToken() {
        token("token-one", 60000);
        company("token-one");
        company("token-one");
        assertThat(client.createCompany(" Clan 10 ").xid()).isEqualTo("company-1");
        assertThat(client.createCompany("Clan 10").fullName()).isEqualTo("Clan 10");
        server.verify();
    }

    @Test
    void reusesExistingExactCompanyWithoutCreatingDuplicate() {
        token("token-one", 60000);
        companyPage(1, false, activeCompany("company-1", "Clan 10"));
        assertThat(client.findOrCreateCompany("Clan 10").xid()).isEqualTo("company-1");
        server.verify();
    }

    @Test
    void createsOnlyAfterCompleteSearchProvesAbsence() {
        token("token-one", 60000);
        companyPage(1, false, activeCompany("other", "Clan 100"));
        company("token-one");
        assertThat(client.findOrCreateCompany("Clan 10").xid()).isEqualTo("company-1");
        server.verify();
    }

    @Test
    void recoversCreationAfterProviderAcceptsRequestButResponseIsLost() {
        token("token-one", 60000);
        companyPage(1, false, "");
        server.expect(requestTo(BASE + "/company/create")).andExpect(method(HttpMethod.POST))
                .andRespond(request -> {
                    throw new IOException("Synthetic lost response after remote commit");
                });
        companyPage(1, false, activeCompany("company-1", "Clan 10"));
        assertThat(client.findOrCreateCompany("Clan 10").xid()).isEqualTo("company-1");
        server.verify();
    }

    @Test
    void resolvesExactCompanyOnLaterKeywordPageBeforeReturning() {
        token("token-one", 60000);
        companyPage(1, true, activeCompany("other", "Clan 100"));
        companyPage(2, false, activeCompany("company-1", "Clan 10"));
        assertThat(client.findOrCreateCompany("Clan 10").xid()).isEqualTo("company-1");
        server.verify();
    }

    @Test
    void incompleteSearchNeverCreatesOrAcceptsAnUnprovenUniqueMatch() {
        token("token-one", 60000);
        companyPage(1, true, activeCompany("company-1", "Clan 10"));
        for (int page = 2; page <= 10; page++) {
            companyPage(page, true, activeCompany("other-" + page, "Clan 100"));
        }
        assertUnavailable(() -> client.findOrCreateCompany("Clan 10"));
        server.verify();
    }

    @Test
    void ambiguousOrInactiveExactCompanyCannotAuthorizeOnboarding() {
        token("token-one", 60000);
        companyPage(1, false, activeCompany("company-1", "Clan 10") + "," + activeCompany("company-2", "Clan 10"));
        assertUnavailable(() -> client.findOrCreateCompany("Clan 10"));
        server.verify();
    }

    @Test
    void inactiveCompanyIsNotTreatedAsAbsenceForAnotherCreate() {
        token("token-one", 60000);
        companyPage(1, false, "{\"xid\":\"company-1\",\"full_name\":\"Clan 10\",\"status\":\"Pending\",\"active\":0}");
        assertUnavailable(() -> client.findOrCreateCompany("Clan 10"));
        server.verify();
    }

    @Test
    void failedCreationWithNoRecoverableCompanyDoesNotBlindlyCreateAgain() {
        token("token-one", 60000);
        companyPage(1, false, "");
        server.expect(requestTo(BASE + "/company/create")).andRespond(withStatus(HttpStatus.SERVICE_UNAVAILABLE));
        companyPage(1, false, "");
        assertUnavailable(() -> client.findOrCreateCompany("Clan 10"));
        server.verify();
    }

    @Test
    void hostedLinkRequestUsesConfiguredRedirectAndRequiredUnlinkAccount() {
        properties.setCompletionRedirectUri("https://app.example.test/donation/link-complete");
        token("token-one", 60000);
        server.expect(requestTo(BASE + "/link-token/create")).andExpect(method(HttpMethod.POST))
                .andExpect(header(HttpHeaders.AUTHORIZATION, "Bearer token-one"))
                .andExpect(jsonPath("$.company_xid").value("company-1"))
                .andExpect(jsonPath("$.purpose").value("UNLINK_BANK_ACCOUNT"))
                .andExpect(jsonPath("$.bank_account_xid").value("account-1"))
                .andExpect(jsonPath("$.completion_redirect_uri").value("https://app.example.test/donation/link-complete"))
                .andRespond(withSuccess("""
                        {"xid":"link-1","hosted_link_url":"https://bankhub-sandbox.sepay.vn/link/link-1",
                        "link_token":"test-link-secret","expires_at":"2026-11-11 12:00:00"}
                        """, MediaType.APPLICATION_JSON));
        var link = client.createLinkToken("company-1", "UNLINK_BANK_ACCOUNT", "account-1");
        assertThat(link.expiresAt().getHour()).isEqualTo(12);
        assertThat(link.toString()).doesNotContain("test-link-secret").contains("redacted");
        server.verify();
    }

    @ParameterizedTest
    @CsvSource({
            "https://bankhub-api-sandbox.sepay.vn,https://bankhub-sandbox.sepay.vn/link/test,true",
            "https://bankhub-api-sandbox.sepay.vn,https://bankhub.sepay.vn/link/test,false",
            "https://bankhub-api.sepay.vn,https://bankhub.sepay.vn/link/test,true",
            "https://bankhub-api.sepay.vn,https://bankhub-sandbox.sepay.vn/link/test,false",
            "https://bankhub-api-sandbox.sepay.vn,https://bankhub-sandbox.sepay.vn.evil.test/link/test,false",
            "https://bankhub-api-sandbox.sepay.vn,http://bankhub-sandbox.sepay.vn/link/test,false",
            "https://bankhub-api-sandbox.sepay.vn,https://user@bankhub-sandbox.sepay.vn/link/test,false",
            "https://bankhub-api-sandbox.sepay.vn,https://bankhub-sandbox.sepay.vn:444/link/test,false"
    })
    void hostedLinkMustMatchTheConfiguredEnvironment(String origin, String hostedUrl, boolean accepted) {
        properties.setBaseUrl(origin);
        RestClient.Builder builder = RestClient.builder();
        server = MockRestServiceServer.bindTo(builder).build();
        client = new SePayBankHubClient(properties, builder, clock);
        server.expect(requestTo(origin + "/v1/token")).andRespond(withSuccess(
                "{\"access_token\":\"test-token\",\"ttl\":60000}", MediaType.APPLICATION_JSON));
        server.expect(requestTo(origin + "/v1/link-token/create")).andExpect(method(HttpMethod.POST))
                .andRespond(withSuccess("{\"xid\":\"link-test\",\"hosted_link_url\":\"" + hostedUrl
                        + "\",\"link_token\":\"test-capability\",\"expires_at\":\"2026-11-12 14:00:00\"}",
                        MediaType.APPLICATION_JSON));
        if (accepted) {
            assertThat(client.createLinkToken("company-1", "LINK_BANK_ACCOUNT", null).hostedLinkUrl())
                    .isEqualTo(hostedUrl);
        } else {
            assertUnavailable(() -> client.createLinkToken("company-1", "LINK_BANK_ACCOUNT", null));
        }
        server.verify();
    }

    @Test
    void mapsBankAndVirtualAccountsWithoutLosingLeadingZeros() {
        token("token-one", 60000);
        server.expect(requestTo(BASE + "/bank-account/account-1")).andRespond(withSuccess(ACCOUNT, MediaType.APPLICATION_JSON));
        SePayBankAccount account = client.getBankAccount("account-1");
        assertThat(account.accountNumber()).isEqualTo("00123");
        assertThat(account.bankApiConnected()).isTrue();
        assertThat(account.active()).isTrue();
        assertThat(account.virtualAccounts()).singleElement().satisfies(va -> {
            assertThat(va.subAccount()).isEqualTo("0012345");
            assertThat(va.active()).isTrue();
        });
        server.verify();
    }

    @Test
    void parsesListWireSchemaAndAppliesExplicitScopeDateAndPageFilters() {
        token("token-one", 60000);
        list(page("account-1"));
        SePayTransactionPage page = transactions();
        assertThat(page.currentPage()).isEqualTo(1);
        assertThat(page.hasMore()).isFalse();
        assertThat(page.transactions()).singleElement().satisfies(transaction -> {
            assertThat(transaction.referenceNumber()).isEqualTo("FT0001");
            assertThat(transaction.content()).isEqualTo("VL12345");
            assertThat(transaction.transferType()).isEqualTo("credit");
            assertThat(transaction.amount()).isEqualByComparingTo(new BigDecimal("100000"));
            assertThat(transaction.transactionDate().getHour()).isEqualTo(9);
        });
        server.verify();
    }

    @ParameterizedTest
    @ValueSource(strings = {"100000", "100000.00", "\"100000.00\"", "\"100000\""})
    void acceptsExactWholeDongFromNumericAndSandboxDecimalStringAmounts(String wireAmount) {
        token("token-one", 60000);
        list(page("account-1").replace("\"amount\":100000", "\"amount\":" + wireAmount));
        assertThat(transactions().transactions()).singleElement().satisfies(transaction ->
                assertThat(transaction.amount()).isEqualByComparingTo("100000"));
        server.verify();
    }

    @ParameterizedTest
    @ValueSource(strings = {"null", "true", "{}", "[]", "-1", "0.5", "1000000000000",
            "\"\"", "\" 100000\"", "\"100,000\"", "\"1e5\"", "\"NaN\"", "\"-1\"",
            "\"100000.01\"", "\"1000000000000.00\""})
    void refusesMalformedFractionalOrOutOfRangeTransactionAmounts(String wireAmount) {
        token("token-one", 60000);
        list(page("account-1").replace("\"amount\":100000", "\"amount\":" + wireAmount));
        assertUnavailable(this::transactions);
        server.verify();
    }

    @Test
    void refusesCrossAccountDataReturnedByProvider() {
        token("token-one", 60000);
        list(page("another-account"));
        assertUnavailable(this::transactions);
        server.verify();
    }

    @Test
    void blankTransactionContentCanReachMissingCodeReviewWithoutPoisoningPollingPage() {
        token("token-one", 60000);
        list(page("account-1").replace("\"transaction_content\":\"VL12345\"", "\"transaction_content\":\"\""));
        assertThat(transactions().transactions()).singleElement().satisfies(transaction ->
                assertThat(transaction.content()).isEmpty());
        server.verify();
    }

    @Test
    void refreshesOnceAfterUnauthorizedAndRetriesOnlyRejectedRequest() {
        token("token-one", 60000);
        server.expect(requestTo(BASE + "/company/create")).andRespond(withStatus(HttpStatus.UNAUTHORIZED));
        token("token-two", 60000);
        company("token-two");
        assertThat(client.createCompany("Clan 10").xid()).isEqualTo("company-1");
        server.verify();
    }

    @Test
    void repeatedUnauthorizedDoesNotLoopAndSanitizesProviderBody() {
        token("token-one", 60000);
        server.expect(requestTo(BASE + "/company/create")).andRespond(withStatus(HttpStatus.UNAUTHORIZED));
        token("token-two", 60000);
        server.expect(requestTo(BASE + "/company/create")).andRespond(withStatus(HttpStatus.UNAUTHORIZED)
                .body("test-secret token-two PRIVATE PROVIDER BODY"));
        assertUnavailable(() -> client.createCompany("Clan 10"));
        server.verify();
    }

    @Test
    void treatsTokenTtlAsSecondsAndRefreshesBeforeExpiry() {
        token("token-one", 100);
        company("token-one");
        company("token-one");
        token("token-two", 100);
        company("token-two");
        client.createCompany("Clan 10");
        clock.advance(Duration.ofSeconds(89));
        client.createCompany("Clan 10");
        clock.advance(Duration.ofSeconds(2));
        client.createCompany("Clan 10");
        server.verify();
    }

    @Test
    void providerFailureIsGenericAndNotRetried() {
        token("token-one", 60000);
        server.expect(requestTo(BASE + "/company/create")).andRespond(withStatus(HttpStatus.SERVICE_UNAVAILABLE)
                .body("PRIVATE test-secret"));
        assertUnavailable(() -> client.createCompany("Clan 10"));
        server.verify();
    }

    @Test
    void malformedTokenIsRejectedWithoutCallingBusinessApi() {
        server.expect(requestTo(BASE + "/token")).andRespond(withSuccess(
                "{\"access_token\":\"secret\",\"ttl\":-1}", MediaType.APPLICATION_JSON));
        assertUnavailable(() -> client.createCompany("Clan 10"));
        server.verify();
    }

    @Test
    void validatesTimeoutsExpiryAndEnvironment() {
        assertThat(properties.getEnvironment()).isEqualTo("SANDBOX");
        properties.setBaseUrl("https://bankhub-api.sepay.vn");
        assertThat(properties.getEnvironment()).isEqualTo("LIVE");
        properties.setReadTimeout(Duration.ofMinutes(1));
        assertThatThrownBy(properties::validate).isInstanceOf(IllegalArgumentException.class);
        properties.setReadTimeout(Duration.ofSeconds(5));
        properties.setPaymentExpiryMinutes(0);
        assertThatThrownBy(properties::validate).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void invalidScopeOrMissingUnlinkAccountMakesNoRequest() {
        assertThatThrownBy(() -> client.getBankAccount("../../other"))
                .isInstanceOf(DonationException.class).hasMessage("Invalid donation request");
        assertThatThrownBy(() -> client.createLinkToken("company-1", "UNLINK_BANK_ACCOUNT", null))
                .isInstanceOf(DonationException.class);
        server.verify();
    }

    private void token(String value, int ttl) {
        server.expect(requestTo(BASE + "/token")).andExpect(method(HttpMethod.POST))
                .andExpect(header(HttpHeaders.AUTHORIZATION, "Basic dGVzdC1jbGllbnQ6dGVzdC1zZWNyZXQ="))
                .andExpect(content().string(""))
                .andRespond(withStatus(HttpStatus.CREATED).contentType(MediaType.APPLICATION_JSON)
                        .body("{\"code\":201,\"access_token\":\"" + value + "\",\"ttl\":" + ttl + "}"));
    }

    private void company(String token) {
        server.expect(requestTo(BASE + "/company/create")).andExpect(method(HttpMethod.POST))
                .andExpect(header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(jsonPath("$.full_name").value("Clan 10"))
                .andExpect(jsonPath("$.status").value("Active"))
                .andRespond(withStatus(HttpStatus.CREATED).contentType(MediaType.APPLICATION_JSON).body(COMPANY));
    }

    private void companyPage(int page, boolean more, String rows) {
        server.expect(requestTo(BASE + "/company?q=Clan%2010&page=" + page + "&per_page=50"))
                .andExpect(method(HttpMethod.GET)).andRespond(withSuccess("{\"data\":[" + rows + "],\"meta\":{"
                        + "\"per_page\":50,\"current_page\":" + page + ",\"has_more\":" + more
                        + ",\"total\":1,\"page_count\":1}}", MediaType.APPLICATION_JSON));
    }

    private String activeCompany(String xid, String name) {
        return "{\"xid\":\"" + xid + "\",\"full_name\":\"" + name + "\",\"status\":\"Active\",\"active\":\"1\"}";
    }

    private void list(String body) {
        server.expect(requestTo(BASE + "/transaction?company_xid=company-1&bank_account_xid=account-1"
                + "&start_transaction_date=2026-11-01&end_transaction_date=2026-11-11&page=1&per_page=20"))
                .andRespond(withSuccess(body, MediaType.APPLICATION_JSON));
    }

    private SePayTransactionPage transactions() {
        return client.listTransactions("company-1", "account-1", LocalDate.of(2026, 11, 1),
                LocalDate.of(2026, 11, 11), 1, 20);
    }

    private String page(String accountXid) {
        return """
                {"data":[{"transaction_id":"tx-1","transaction_date":"2026-11-11 09:00:00",
                "bank_account_xid":"%s","company_xid":"company-1","brand_name":"MBBank",
                "account_number":"00123","va":null,"va_xid":null,"reference_number":"FT0001",
                "transfer_type":"credit","amount":100000,"transaction_content":"VL12345","payment_code":null}],
                "meta":{"per_page":20,"total":1,"has_more":false,"current_page":1,"page_count":1}}
                """.formatted(accountXid);
    }

    private void assertUnavailable(Runnable operation) {
        assertThatThrownBy(operation::run).isInstanceOf(DonationException.class)
                .hasMessage("Donation bank integration is unavailable").hasNoCause()
                .satisfies(error -> assertThat(((DonationException) error).getHttpStatus()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE));
    }

    private static final class MutableClock extends Clock {
        private Instant now = Instant.parse("2026-11-11T00:00:00Z");

        void advance(Duration duration) {
            now = now.plus(duration);
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now;
        }
    }
}

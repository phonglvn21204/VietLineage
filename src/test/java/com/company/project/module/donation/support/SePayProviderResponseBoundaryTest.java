package com.company.project.module.donation.support;

import com.company.project.module.donation.exception.DonationException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class SePayProviderResponseBoundaryTest {
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final String BASE = "https://bankhub-api-sandbox.sepay.vn/v1";
    private static final LocalDate DAY = LocalDate.of(2026, 11, 1);
    private SePayBankHubProperties properties;
    private MockRestServiceServer server;
    private SePayBankHubClient client;

    @BeforeEach
    void setup() {
        properties = new SePayBankHubProperties();
        properties.setEnabled(true);
        properties.setClientId("synthetic-client");
        properties.setClientSecret("synthetic-secret");
        var builder = RestClient.builder();
        server = MockRestServiceServer.bindTo(builder).build();
        client = new SePayBankHubClient(properties, builder, Clock.systemUTC());
    }

    @AfterEach
    void expectedRequestsOnly() {
        server.verify();
    }

    @ParameterizedTest
    @ValueSource(strings = {"null", "0", "-1", "86401", "1.0", "\"3600\"", "9223372036854775808"})
    void unboundedOrCoercedTokenLifetimeNeverAuthorizesAProviderCall(String ttl) {
        response("/token", "{\"access_token\":\"synthetic-provider-secret\",\"ttl\":" + ttl + "}");
        unavailable(() -> client.createCompany("Synthetic"));
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", " ", "bad:client"})
    void invalidClientIdentityMakesNoHttpRequest(String value) {
        properties.setClientId(value);
        unavailable(() -> client.createCompany("Synthetic"));
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", " "})
    void absentClientSecretMakesNoHttpRequest(String value) {
        properties.setClientSecret(value);
        unavailable(() -> client.createCompany("Synthetic"));
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", " ", "Synthetic\ncompany"})
    void invalidCompanyNamesCannotReachTheProvider(String value) {
        assertThatThrownBy(() -> client.findOrCreateCompany(value)).isInstanceOf(DonationException.class);
    }

    @Test
    void overlongCompanyNameAndMismatchedCreatedCompanyCannotAuthorizeOnboarding() {
        assertThatThrownBy(() -> client.createCompany("x".repeat(256))).isInstanceOf(DonationException.class);
        token();
        response("/company/create", "{\"data\":{\"xid\":\"synthetic-id\",\"full_name\":\"Other\"}}");
        unavailable(() -> client.createCompany("Synthetic"));
    }

    @ParameterizedTest
    @MethodSource("companyPages")
    void invalidSearchMetadataCannotProveAbsenceOrUniqueness(String body) {
        token();
        response("/company?q=Synthetic&page=1&per_page=50", body);
        unavailable(() -> client.findOrCreateCompany("Synthetic"));
    }

    static Stream<String> companyPages() throws Exception {
        String base = "{\"data\":[],\"meta\":{\"current_page\":1,\"per_page\":50,\"has_more\":false}}";
        var large = (ObjectNode) JSON.readTree(base);
        for (int i = 0; i < 51; i++) {
            large.withArray("data").addObject();
        }
        return Stream.of(base.replace("[]", "{}"), large.toString(),
                base.replace("false", "null"), base.replace("false", "true"),
                base.replace("\"current_page\":1", "\"current_page\":2"),
                base.replace("\"per_page\":50", "\"per_page\":49"),
                base.replace("\"current_page\":1", "\"current_page\":-1"),
                base.replace("\"current_page\":1", "\"current_page\":1.5"),
                base.replace("\"current_page\":1", "\"current_page\":2147483648"),
                base.replace("[]", "[{\"xid\":\"x\",\"full_name\":\"Synthetic\",\"status\":\"Active\",\"active\":false}]"));
    }

    @ParameterizedTest
    @MethodSource("badAccounts")
    void accountResponsesMustBeBoundedTypedAndMatchTheRequestedIdentity(String body) {
        token();
        response("/bank-account/account-1", body);
        unavailable(() -> client.getBankAccount("account-1"));
    }

    static Stream<String> badAccounts() throws Exception {
        String base = "{\"data\":{\"xid\":\"account-1\",\"company_xid\":\"company-1\",\"brand_name\":\"Synthetic\","
                + "\"bank_code\":\"FAKE\",\"account_holder_name\":\"SYNTHETIC\",\"account_number\":\"00123\","
                + "\"active\":true,\"bank_api_connected\":true,\"va_list\":[]}}";
        var large = (ObjectNode) JSON.readTree(base);
        for (int i = 0; i < 1001; i++) {
            ((ObjectNode) large.path("data")).withArray("va_list").addObject();
        }
        return Stream.of(base.replace("account-1", "other-account"), large.toString(),
                base.replace("\"va_list\":[]", "\"va_list\":null"),
                base.replace("\"active\":true", "\"active\":null"),
                base.replace("\"active\":true", "\"active\":\"yes\""),
                base.replace("\"active\":true", "\"active\":2"),
                base.replace("\"active\":true", "\"active\":1.0"),
                base.replace("\"brand_name\":\"Synthetic\"", "\"brand_name\":null"),
                base.replace("\"brand_name\":\"Synthetic\"", "\"brand_name\":\" \""),
                base.replace("\"brand_name\":\"Synthetic\"", "\"brand_name\":123"),
                base.replace("\"brand_name\":\"Synthetic\"", "\"brand_name\":\"bad\\nvalue\""),
                base.replace("\"brand_name\":\"Synthetic\"", "\"brand_name\":\"" + "x".repeat(4097) + "\""),
                "[]", "{\"data\":null}");
    }

    @ParameterizedTest
    @MethodSource("invalidRanges")
    void transactionQueryBoundsRejectBeforeAuthentication(LocalDate from, LocalDate to, int page, int size) {
        assertThatThrownBy(() -> client.listTransactions("company-1", "account-1", from, to, page, size))
                .isInstanceOf(DonationException.class);
    }

    static Stream<Arguments> invalidRanges() {
        return Stream.of(Arguments.of(null, DAY, 1, 1), Arguments.of(DAY, null, 1, 1),
                Arguments.of(DAY, DAY.minusDays(1), 1, 1), Arguments.of(DAY, DAY, 0, 1),
                Arguments.of(DAY, DAY, 1, 0), Arguments.of(DAY, DAY, 1, 101));
    }

    @ParameterizedTest
    @ValueSource(strings = {"{\"current_page\":2,\"per_page\":1,\"page_count\":1,\"total\":0,\"has_more\":false}",
            "{\"current_page\":1,\"per_page\":2,\"page_count\":1,\"total\":0,\"has_more\":false}",
            "{\"current_page\":1,\"per_page\":1,\"page_count\":1,\"total\":0,\"has_more\":null}",
            "{\"current_page\":1,\"per_page\":1,\"page_count\":1,\"total\":\"0\",\"has_more\":false}",
            "{\"current_page\":1,\"per_page\":1,\"page_count\":1,\"total\":-1,\"has_more\":false}",
            "{\"current_page\":1,\"per_page\":1,\"page_count\":1,\"total\":9223372036854775808,\"has_more\":false}"})
    void transactionPagesCannotMisrepresentPaging(String metadata) {
        token();
        response("/transaction?company_xid=company-1&bank_account_xid=account-1&start_transaction_date=2026-11-01"
                + "&end_transaction_date=2026-11-01&page=1&per_page=1", "{\"data\":[],\"meta\":" + metadata + "}");
        unavailable(() -> client.listTransactions("company-1", "account-1", DAY, DAY, 1, 1));
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"0", "-1", "1000000000000", "1.5"})
    void simulatedCreditIsBoundedToPositiveWholeCurrency(String amount) {
        unavailable(() -> client.simulateSandboxCredit("account-1", amount == null ? null : new BigDecimal(amount),
                "VL1234567890ABCDEF"));
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "RF1234567890ABCDEF", "VL123", "VL1234567890abcDEF"})
    void simulatedCreditCannotUseAnUnboundPaymentCode(String code) {
        unavailable(() -> client.simulateSandboxCredit("account-1", BigDecimal.ONE, code));
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "UNKNOWN"})
    void linkPurposeMustBeExplicitAndSupported(String purpose) {
        assertThatThrownBy(() -> client.createLinkToken("company-1", purpose, null)).isInstanceOf(DonationException.class);
    }

    @Test
    void newLinkCannotCarryAnExistingAccountIdentity() {
        assertThatThrownBy(() -> client.createLinkToken("company-1", "LINK_BANK_ACCOUNT", "account-1"))
                .isInstanceOf(DonationException.class);
    }

    private void token() {
        response("/token", "{\"access_token\":\"synthetic-token\",\"ttl\":3600}");
    }

    private void response(String path, String body) {
        server.expect(requestTo(BASE + path)).andRespond(withSuccess(body, MediaType.APPLICATION_JSON));
    }

    private void unavailable(Runnable work) {
        assertThatThrownBy(work::run).isInstanceOf(DonationException.class).hasNoCause()
                .hasMessage("Donation bank integration is unavailable")
                .satisfies(error -> assertThat(((DonationException) error).getHttpStatus())
                        .isEqualTo(HttpStatus.SERVICE_UNAVAILABLE));
    }
}

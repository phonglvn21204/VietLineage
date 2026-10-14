package com.company.project.module.donation.dto.request;

import com.company.project.module.donation.exception.DonationException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.HttpStatus;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;

class CreateDonationRequestTest {
    private final ObjectMapper json = new ObjectMapper();

    @ParameterizedTest
    @ValueSource(strings = {"1", "1000000", "999999999999"})
    void acceptsExactWholeVndBounds(String amount) throws Exception {
        var request = CreateDonationRequest.fromJson(json.readTree(body(amount)));
        assertThat(request.amount()).isEqualTo(new BigDecimal(amount));
        assertThat(request.currency()).isEqualTo("VND");
        assertThat(request.message()).isNull();
        assertThat(request.expectedCampaignVersion()).isZero();
        assertThat(request.expectedFundAccountVersion()).isEqualTo(7L);
    }

    @ParameterizedTest
    @ValueSource(strings = {"0", "-1", "1000000000000", "9223372036854775808",
            "999999999999999999999999999999999999999999", "1.01", "1.0", "1e3",
            "1E0", "\"1000\"", "true", "null", "[]", "{}"})
    void rejectsMoneyCoercionAndOutOfRangeValues(String value) throws Exception {
        assertInvalid(body(value));
    }

    @ParameterizedTest
    @ValueSource(strings = {"null", "[]", "true", "0", "\"body\"", "{}",
            "{\"amount\":1,\"currency\":\"VND\"}",
            "{\"currency\":\"VND\",\"expectedCampaignVersion\":0,\"expectedFundAccountVersion\":0}"})
    void requiresObjectAndAllMandatoryFields(String body) throws Exception {
        assertInvalid(body);
    }

    @ParameterizedTest
    @ValueSource(strings = {"\"USD\"", "\"vnd\"", "\" VND\"", "\"\"", "null", "1", "true"})
    void rejectsInvalidCurrency(String currency) throws Exception {
        assertInvalid(body("1").replace("\"VND\"", currency));
    }

    @ParameterizedTest
    @ValueSource(strings = {"-1", "0.0", "1e0", "\"0\"", "null", "false", "9223372036854775808"})
    void rejectsInvalidVersionsInBothFields(String version) throws Exception {
        assertInvalid(body("1").replace("\"expectedCampaignVersion\":0",
                "\"expectedCampaignVersion\":" + version));
        assertInvalid(body("1").replace("\"expectedFundAccountVersion\":7",
                "\"expectedFundAccountVersion\":" + version));
    }

    @ParameterizedTest
    @ValueSource(strings = {"donorId", "clanId", "campaignId", "eventId", "status", "confirmedAmount",
            "refundedAmount", "receiverId", "reviewerId", "selfReviewed", "bankAccount", "unexpected"})
    void forbidsServerOwnedAndUnknownFields(String field) throws Exception {
        assertInvalid(body("1").replace("}", ",\"" + field + "\":null}"));
    }

    @Test
    void messageIsOptionalTrimmedAndBounded() throws Exception {
        ObjectNode fields = (ObjectNode) json.readTree(body("1"));
        fields.put("message", "  Fixture  ");
        assertThat(CreateDonationRequest.fromJson(fields).message()).isEqualTo("Fixture");
        fields.put("message", "   ");
        assertThat(CreateDonationRequest.fromJson(fields).message()).isNull();
        fields.putNull("message");
        assertThat(CreateDonationRequest.fromJson(fields).message()).isNull();
        fields.put("message", "x".repeat(255));
        assertThat(CreateDonationRequest.fromJson(fields).message()).hasSize(255);
        fields.put("message", "private-marker".repeat(30));
        var error = assertThrows(DonationException.class, () -> CreateDonationRequest.fromJson(fields));
        assertThat(error.getMessage()).doesNotContain("private-marker");
        fields.put("message", 123);
        assertThrows(DonationException.class, () -> CreateDonationRequest.fromJson(fields));
    }

    @Test
    void nullBodyAndDirectConstructionDoNotBypassValidation() {
        assertThrows(DonationException.class, () -> CreateDonationRequest.fromJson(null));
        assertThrows(DonationException.class,
                () -> new CreateDonationRequest(new BigDecimal("0"), "VND", null, 0, 0));
        assertThrows(DonationException.class,
                () -> new CreateDonationRequest(BigDecimal.ONE, "USD", null, 0, 0));
        assertThrows(DonationException.class,
                () -> new CreateDonationRequest(BigDecimal.ONE, "VND", null, -1, 0));
    }

    @Test
    void largestLongVersionIsNotRounded() throws Exception {
        var request = CreateDonationRequest.fromJson(json.readTree(body("1")
                .replace("\"expectedCampaignVersion\":0", "\"expectedCampaignVersion\":9223372036854775807")));
        assertThat(request.expectedCampaignVersion()).isEqualTo(Long.MAX_VALUE);
    }

    private void assertInvalid(String body) throws Exception {
        var node = json.readTree(body);
        var error = assertThrows(DonationException.class, () -> CreateDonationRequest.fromJson(node));
        assertThat(error.getHttpStatus()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(error.getErrorCode()).isEqualTo("INVALID_DONATION_REQUEST");
        assertThat(error.getMessage()).isEqualTo("Invalid donation request");
    }

    private String body(String amount) {
        return "{\"amount\":" + amount + ",\"currency\":\"VND\","
                + "\"expectedCampaignVersion\":0,\"expectedFundAccountVersion\":7}";
    }
}

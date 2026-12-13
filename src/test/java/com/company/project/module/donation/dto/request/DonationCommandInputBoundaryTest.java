package com.company.project.module.donation.dto.request;

import com.company.project.module.donation.enums.DonationFinancialAction;
import com.company.project.module.donation.exception.DonationException;
import com.company.project.module.donation.support.DonationJsonInput;
import com.company.project.module.donation.validator.RefundDestinationValidator;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.math.BigDecimal;
import java.math.BigInteger;
import java.util.stream.Stream;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class DonationCommandInputBoundaryTest {
    private final ObjectMapper json = new ObjectMapper();

    @ParameterizedTest
    @CsvSource({"REVIEW,REJECT_CLAIM,amount", "REVIEW,REJECT_CLAIM,proofId", "REVIEW,REJECT_CLAIM,bankReference",
            "REVIEW,REJECT_CLAIM,bankOccurredAt", "REVIEW,REJECT_CLAIM,mismatchConsentId", "APPROVE_REFUND,REJECT,amount",
            "DISPOSITION,REFUND,amount", "DISPOSITION,REFUND,targetCampaignId", "DISPOSITION,REFUND,expectedCampaignVersion",
            "DISPOSITION,REFUND,expectedTargetCampaignVersion"})
    void rejectingOrChoosingARefundCannotSmuggleFieldsForAnotherFinancialDecision(DonationFinancialAction action,
            String decision, String forbidden) {
        ObjectNode body = common();
        body.put(action == DonationFinancialAction.DISPOSITION ? "choice" : "decision", decision);
        if (action == DonationFinancialAction.APPROVE_REFUND) {
            body.put("expectedRequestVersion", 0);
        }
        body.putNull(forbidden);
        invalid(() -> DonationFinancialRequest.fromJson(body, action));
    }

    @ParameterizedTest
    @CsvSource({"REVIEW,REJECT_CLAIM", "APPROVE_REFUND,REJECT", "DISPOSITION,REFUND"})
    void negativeFinancialDecisionsAcceptOnlyTheirOwnRequiredFields(DonationFinancialAction action, String decision) {
        ObjectNode body = common();
        body.put(action == DonationFinancialAction.DISPOSITION ? "choice" : "decision", decision);
        if (action == DonationFinancialAction.APPROVE_REFUND) {
            body.put("expectedRequestVersion", 0);
        }
        var request = DonationFinancialRequest.fromJson(body, action);
        assertThat(request.version("expectedVersion")).isZero();
        assertThat(request.text("reason", 2000, true)).isEqualTo("Synthetic reason");
    }

    @ParameterizedTest
    @CsvSource({"REVIEW,decision,CONFIRM", "APPROVE_REFUND,decision,approved", "DISPOSITION,choice,DONATE",
            "REVIEW_ISSUE,state,OPEN", "REVIEW_ISSUE,state,ARCHIVED"})
    void unknownCommandDecisionsAreRejected(DonationFinancialAction action, String field, String value) {
        ObjectNode body = valid(action);
        body.put(field, value);
        invalid(() -> DonationFinancialRequest.fromJson(body, action));
    }

    @ParameterizedTest
    @ValueSource(strings = {"absent", "null", "false", "text", "number"})
    void releasingAReservationRequiresAnExplicitTrueNoOutstandingTransferDeclaration(String shape) {
        ObjectNode body = valid(DonationFinancialAction.RELEASE_REFUND);
        switch (shape) {
            case "absent" -> body.remove("noOutstandingTransfer");
            case "null" -> body.putNull("noOutstandingTransfer");
            case "false" -> body.put("noOutstandingTransfer", false);
            case "text" -> body.put("noOutstandingTransfer", "true");
            case "number" -> body.put("noOutstandingTransfer", 1);
            default -> throw new IllegalArgumentException(shape);
        }
        invalid(() -> DonationFinancialRequest.fromJson(body, DonationFinancialAction.RELEASE_REFUND));
    }

    @ParameterizedTest
    @EnumSource(value = DonationFinancialAction.class, names = "CREATE_DONATION", mode = EnumSource.Mode.EXCLUDE)
    void eachCommandIsReadFromAnImmutableSnapshotAndItsDigestIsScoped(DonationFinancialAction action) {
        var body = valid(action);
        var request = DonationFinancialRequest.fromJson(body, action);
        String digest = request.digest("scope-one");
        body.put("reason", "Mutated caller-owned object");
        assertThat(request.text("reason", 2000, true)).isEqualTo("Synthetic reason");
        assertThat(request.digest("scope-one")).isEqualTo(digest).matches("[0-9a-f]{64}");
        assertThat(request.digest("scope-two")).isNotEqualTo(digest);
    }

    @ParameterizedTest
    @ValueSource(strings = {"absent", "decimal", "null", "text", "negative", "overflow"})
    void financialCommandsRequireAnExactNonnegativeDonationVersion(String shape) {
        ObjectNode body = common();
        switch (shape) {
            case "absent" -> body.remove("expectedVersion");
            case "decimal" -> body.put("expectedVersion", new BigDecimal("1.0"));
            case "null" -> body.putNull("expectedVersion");
            case "text" -> body.put("expectedVersion", "1");
            case "negative" -> body.put("expectedVersion", -1);
            case "overflow" -> body.put("expectedVersion", BigInteger.valueOf(Long.MAX_VALUE).add(BigInteger.ONE));
            default -> throw new IllegalArgumentException(shape);
        }
        invalid(() -> DonationFinancialRequest.fromJson(body, DonationFinancialAction.OPEN_ISSUE));
    }

    @ParameterizedTest
    @ValueSource(strings = {"absent", "null", "decimal", "zero", "text"})
    void receiptCommandsRequireARealProofIdentifier(String shape) {
        ObjectNode body = valid(DonationFinancialAction.REVIEW);
        switch (shape) {
            case "absent" -> body.remove("proofId");
            case "null" -> body.putNull("proofId");
            case "decimal" -> body.put("proofId", new BigDecimal("1.0"));
            case "zero" -> body.put("proofId", 0);
            case "text" -> body.put("proofId", "1");
            default -> throw new IllegalArgumentException(shape);
        }
        invalid(() -> DonationFinancialRequest.fromJson(body, DonationFinancialAction.REVIEW));
    }

    @ParameterizedTest
    @ValueSource(strings = {"leading-space", "trailing-space", "missing-time", "null-time", "fraction-time", "invalid-time", "year-zero"})
    void bankReferencesAreExactAndReceiptTimesRequireSecondPrecision(String shape) {
        ObjectNode body = valid(DonationFinancialAction.AMOUNT_CONSENT);
        switch (shape) {
            case "leading-space" -> body.put("bankReference", " SYNTHETIC");
            case "trailing-space" -> body.put("bankReference", "SYNTHETIC ");
            case "missing-time" -> body.remove("bankOccurredAt");
            case "null-time" -> body.putNull("bankOccurredAt");
            case "fraction-time" -> body.put("bankOccurredAt", "2026-12-01T09:00:00.1");
            case "invalid-time" -> body.put("bankOccurredAt", "2026-02-30T09:00:00");
            case "year-zero" -> body.put("bankOccurredAt", "0000-01-01T09:00:00");
            default -> throw new IllegalArgumentException(shape);
        }
        invalid(() -> DonationFinancialRequest.fromJson(body, DonationFinancialAction.AMOUNT_CONSENT));
    }

    @ParameterizedTest
    @MethodSource("invalidDestinations")
    void aDestinationIsEitherAbsentForLegacyRequestsOrCompleteAndPreciselyFormatted(String field, String value, String shape) {
        var body = destination();
        if (shape.equals("absent")) {
            body.remove(field);
        } else if (shape.equals("null")) {
            body.putNull(field);
        } else if (shape.equals("number")) {
            body.put(field, 123);
        } else {
            body.put(field, value);
        }
        invalid(() -> RefundDestinationValidator.validate(body));
    }

    static Stream<Arguments> invalidDestinations() {
        return Stream.concat(Stream.of("destinationBankCode", "destinationAccountNumber", "destinationHolderName")
                        .flatMap(field -> Stream.of("absent", "null", "number").map(shape -> Arguments.of(field, "", shape))),
                Stream.of(Arguments.of("destinationBankCode", "aB", "text"), Arguments.of("destinationBankCode", "A", "text"),
                        Arguments.of("destinationBankCode", "A".repeat(21), "text"), Arguments.of("destinationAccountNumber", "12", "text"),
                        Arguments.of("destinationAccountNumber", "1".repeat(65), "text"), Arguments.of("destinationAccountNumber", "123-4", "text"),
                        Arguments.of("destinationHolderName", "AB", "text"), Arguments.of("destinationHolderName", "A".repeat(121), "text"),
                        Arguments.of("destinationHolderName", "   ", "text"), Arguments.of("destinationHolderName", " NAME", "text"),
                        Arguments.of("destinationHolderName", "NAME ", "text"), Arguments.of("destinationHolderName", "NAME\nSURNAME", "text")));
    }

    @ParameterizedTest
    @ValueSource(strings = {"legacy", "complete", "maximum"})
    void legacyAndCompleteDestinationsRemainAcceptedAtTheirDocumentedLimits(String shape) {
        var body = shape.equals("legacy") ? json.createObjectNode() : destination();
        if (shape.equals("maximum")) {
            body.put("destinationBankCode", "A".repeat(20));
            body.put("destinationAccountNumber", "1".repeat(64));
            body.put("destinationHolderName", "A".repeat(120));
        }
        RefundDestinationValidator.validate(body);
        assertThat(body.size()).isEqualTo(shape.equals("legacy") ? 0 : 3);
    }

    @ParameterizedTest
    @ValueSource(strings = {"duplicate", "trailing", "unknown"})
    void theHttpReaderRejectsAmbiguousOrUnexpectedFinancialPayloadsBeforeCommandParsing(String shape) {
        String raw = switch (shape) {
            case "duplicate" -> "{\"expectedVersion\":0,\"expectedVersion\":1,\"reason\":\"Synthetic\"}";
            case "trailing" -> "{\"expectedVersion\":0,\"reason\":\"Synthetic\"} {}";
            default -> "{\"expectedVersion\":0,\"reason\":\"Synthetic\",\"ownerId\":1}";
        };
        invalid(() -> new DonationJsonInput(json).read(raw, DonationFinancialRequest.fields(DonationFinancialAction.OPEN_ISSUE)));
    }

    private ObjectNode common() {
        return json.createObjectNode().put("expectedVersion", 0).put("reason", "Synthetic reason");
    }

    private ObjectNode valid(DonationFinancialAction action) {
        var body = common();
        switch (action) {
            case REVIEW -> {
                body.put("decision", "CONFIRM_RECEIPT");
                bank(body);
            }
            case RECORD_REFUND -> {
                body.put("expectedRequestVersion", 0);
                bank(body);
            }
            case AMOUNT_CONSENT -> {
                bank(body);
                body.remove("proofId");
            }
            case REQUEST_REFUND -> body.put("amount", 10);
            case APPROVE_REFUND -> body.put("expectedRequestVersion", 0).put("decision", "APPROVE").put("amount", 10);
            case WITHDRAW_REFUND -> body.put("expectedRequestVersion", 0);
            case RELEASE_REFUND -> body.put("expectedRequestVersion", 0).put("noOutstandingTransfer", true);
            case ADJUST -> body.put("correctedAmount", 0).put("proofId", 1).put("mismatchConsentId", 2);
            case REVIEW_ISSUE -> body.put("state", "UNDER_REVIEW");
            case DISPOSITION -> body.put("choice", "CHANGE_PURPOSE").put("amount", 10).put("targetCampaignId", 1)
                    .put("expectedCampaignVersion", 0).put("expectedTargetCampaignVersion", 0);
            default -> { }
        }
        return body;
    }

    private void bank(ObjectNode body) {
        body.put("amount", 10).put("proofId", 1).put("bankReference", "SYNTHETIC").put("bankOccurredAt", "2026-12-01T09:00:00");
    }

    private ObjectNode destination() {
        return json.createObjectNode().put("destinationBankCode", "MB").put("destinationAccountNumber", "0000123")
                .put("destinationHolderName", "SYNTHETIC HOLDER");
    }

    private void invalid(Runnable operation) {
        assertThatThrownBy(operation::run).isInstanceOf(DonationException.class)
                .satisfies(error -> assertThat(((DonationException) error).getErrorCode()).isEqualTo("INVALID_DONATION_REQUEST"));
    }
}

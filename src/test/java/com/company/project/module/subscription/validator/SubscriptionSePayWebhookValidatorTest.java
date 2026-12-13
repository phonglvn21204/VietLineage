package com.company.project.module.subscription.validator;

import com.company.project.common.exception.BadRequestException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class SubscriptionSePayWebhookValidatorTest {
    private final ObjectMapper json = new ObjectMapper();
    private final SubscriptionSePayWebhookValidator validator = new SubscriptionSePayWebhookValidator(json);
    private static final String PAYLOAD = """
            {"id":92704,"gateway":"MBBank","transactionDate":"2026-11-17 12:34:56",
             "accountNumber":"0000123456","subAccount":"","code":null,"content":"VLS0123456789ABCDEF",
             "transferType":"in","description":"","transferAmount":12000,"accumulated":0,"referenceCode":""}
            """;

    @Test
    void readsOrdinaryWebhookWithoutBankHubFields() {
        var event = validator.parse(PAYLOAD);
        assertThat(event.transactionId()).isEqualTo("92704");
        assertThat(event.accountNumber()).isEqualTo("0000123456");
        assertThat(event.virtualAccount()).isNull();
        assertThat(event.paymentCode()).isNull();
        assertThat(event.amount()).isEqualByComparingTo("12000");
        assertThat(event.transferType()).isEqualTo("credit");
        assertThat(event.bankOccurredAt().toString()).isEqualTo("2026-11-17T12:34:56");
        assertThat(validator.parse(PAYLOAD.replace("12000", "12000 ")).digest()).isEqualTo(event.digest());
    }

    @ParameterizedTest
    @ValueSource(strings = {"stringId", "zeroId", "overflowId", "decimalAmount", "stringAmount", "negativeAmount",
            "zeroAmount", "overflowAmount", "bankHubDirection", "invalidDate", "offsetDate", "bankHubField",
            "nullContent", "missingAccount"})
    void rejectsInvalidFinancialEvidence(String kind) throws Exception {
        ObjectNode body = (ObjectNode) json.readTree(PAYLOAD);
        switch (kind) {
            case "stringId" -> body.put("id", "92704");
            case "zeroId" -> body.put("id", 0);
            case "overflowId" -> body.set("id", json.readTree("9223372036854775808"));
            case "decimalAmount" -> body.put("transferAmount", 12000.5);
            case "stringAmount" -> body.put("transferAmount", "12000");
            case "negativeAmount" -> body.put("transferAmount", -1);
            case "zeroAmount" -> body.put("transferAmount", 0);
            case "overflowAmount" -> body.put("transferAmount", 1000000000000L);
            case "bankHubDirection" -> body.put("transferType", "credit");
            case "invalidDate" -> body.put("transactionDate", "2026-02-30 12:34:56");
            case "offsetDate" -> body.put("transactionDate", "2026-11-17T12:34:56Z");
            case "bankHubField" -> body.put("bank_account_xid", "bank-hub-account");
            case "nullContent" -> body.putNull("content");
            case "missingAccount" -> body.remove("accountNumber");
            default -> throw new AssertionError(kind);
        }
        assertThatThrownBy(() -> validator.parse(body.toString())).isInstanceOf(BadRequestException.class);
    }

    @Test
    void rejectsDuplicateFieldsAndTrailingJson() {
        assertThatThrownBy(() -> validator.parse(PAYLOAD.replace("{", "{\"id\":1,")))
                .isInstanceOf(BadRequestException.class);
        assertThatThrownBy(() -> validator.parse(PAYLOAD + "{}"))
                .isInstanceOf(BadRequestException.class);
    }

    @Test
    void optionalEvidenceAndOutgoingTransferKeepStableMeaning() throws Exception {
        ObjectNode body = (ObjectNode) json.readTree(PAYLOAD);
        body.remove("subAccount");
        body.remove("code");
        body.remove("referenceCode");
        body.put("content", "");
        body.put("transferType", "out");
        var event = validator.parse(body.toString());
        assertThat(event.transferType()).isEqualTo("debit");
        assertThat(event.content()).isEmpty();
        assertThat(event.virtualAccount()).isNull();
        assertThat(event.paymentCode()).isNull();
    }

    @Test
    void rejectsMissingOrUnsafeTextAndOversizedPayload() throws Exception {
        for (String raw : new String[]{null, "[]", "null", " ".repeat(16385)}) {
            assertThatThrownBy(() -> validator.parse(raw)).isInstanceOf(BadRequestException.class);
        }
        for (String field : new String[]{"gateway", "accountNumber", "transactionDate", "transferType"}) {
            ObjectNode missing = (ObjectNode) json.readTree(PAYLOAD);
            missing.remove(field);
            assertThatThrownBy(() -> validator.parse(missing.toString())).isInstanceOf(BadRequestException.class);
            ObjectNode blank = (ObjectNode) json.readTree(PAYLOAD);
            blank.put(field, " ");
            assertThatThrownBy(() -> validator.parse(blank.toString())).isInstanceOf(BadRequestException.class);
        }
        for (String field : new String[]{"subAccount", "code", "content", "referenceCode"}) {
            ObjectNode tooLong = (ObjectNode) json.readTree(PAYLOAD);
            tooLong.put(field, "x".repeat(field.equals("content") ? 2001 : 129));
            assertThatThrownBy(() -> validator.parse(tooLong.toString())).isInstanceOf(BadRequestException.class);
            ObjectNode control = (ObjectNode) json.readTree(PAYLOAD);
            control.put(field, "bad\nvalue");
            assertThatThrownBy(() -> validator.parse(control.toString())).isInstanceOf(BadRequestException.class);
        }
    }

    @Test
    void missingTransactionIdentityAndAmountNeverBecomeZeroValues() throws Exception {
        for (String field : new String[]{"id", "transferAmount"}) {
            ObjectNode body = (ObjectNode) json.readTree(PAYLOAD);
            body.remove(field);
            assertThatThrownBy(() -> validator.parse(body.toString()))
                    .isInstanceOf(BadRequestException.class);
        }
    }
}

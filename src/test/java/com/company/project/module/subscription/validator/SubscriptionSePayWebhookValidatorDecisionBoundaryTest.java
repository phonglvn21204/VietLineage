package com.company.project.module.subscription.validator;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.company.project.common.exception.BadRequestException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.Test;

class SubscriptionSePayWebhookValidatorDecisionBoundaryTest {
    private final ObjectMapper json = new ObjectMapper();
    private final SubscriptionSePayWebhookValidator validator = new SubscriptionSePayWebhookValidator(json);

    @Test
    void debitAndOptionalNullFieldsProduceStableNormalizedEvidence() {
        ObjectNode body = valid();
        body.put("transferType", "out");
        body.putNull("subAccount");
        body.putNull("code");
        body.putNull("referenceCode");
        body.put("content", "");

        var event = validator.parse(body.toString());

        assertThat(event.transferType()).isEqualTo("debit");
        assertThat(event.virtualAccount()).isNull();
        assertThat(event.paymentCode()).isNull();
        assertThat(event.referenceCode()).isNull();
        assertThat(event.content()).isEmpty();
        assertThat(event.digest()).hasSize(64);
        assertThat(validator.parse(body.toPrettyString()).digest()).isEqualTo(event.digest());
    }

    @Test
    void rawEnvelopeMustBePresentBoundedAndObjectShaped() {
        assertInvalid(null);
        assertInvalid("x".repeat(16385));
        assertInvalid("null");
        assertInvalid("[]");
        assertInvalid("{}{}");
    }

    @Test
    void rejectsUnknownFieldsAndAllInvalidIdentityForms() {
        ObjectNode unknown = valid();
        unknown.put("bank_account_xid", "provider");
        assertInvalid(unknown.toString());

        ObjectNode missing = valid();
        missing.remove("id");
        assertInvalid(missing.toString());
        ObjectNode decimal = valid();
        decimal.put("id", 1.5);
        assertInvalid(decimal.toString());
        ObjectNode negative = valid();
        negative.put("id", -1);
        assertInvalid(negative.toString());
    }

    @Test
    void requiredTextRejectsNullWrongTypeBlankControlAndOversize() {
        assertFieldInvalid("gateway", null);
        assertFieldInvalid("gateway", 7);
        assertFieldInvalid("gateway", " ");
        assertFieldInvalid("gateway", "A\nB");
        assertFieldInvalid("gateway", "x".repeat(65));

        assertFieldInvalid("accountNumber", null);
        assertFieldInvalid("accountNumber", "");
        assertFieldInvalid("transferType", "");
    }

    @Test
    void optionalTextRejectsWrongTypeControlAndOversizeButEmptyBecomesNull() {
        assertFieldInvalid("subAccount", 7);
        assertFieldInvalid("subAccount", "A\tB");
        assertFieldInvalid("subAccount", "x".repeat(129));

        ObjectNode empty = valid();
        empty.put("subAccount", "");
        empty.put("code", "");
        empty.put("referenceCode", "");
        var event = validator.parse(empty.toString());
        assertThat(event.virtualAccount()).isNull();
        assertThat(event.paymentCode()).isNull();
        assertThat(event.referenceCode()).isNull();
    }

    @Test
    void contentMustExistButMayBeEmptyAndDirectionIsStrict() {
        ObjectNode missing = valid();
        missing.remove("content");
        assertInvalid(missing.toString());

        ObjectNode wrongDirection = valid();
        wrongDirection.put("transferType", "credit");
        assertInvalid(wrongDirection.toString());

        ObjectNode upperDirection = valid();
        upperDirection.put("transferType", "IN");
        assertInvalid(upperDirection.toString());
    }

    @Test
    void amountAndTimestampBoundariesAreStrict() {
        assertFieldInvalid("transferAmount", null);
        assertFieldInvalid("transferAmount", "1");
        assertFieldInvalid("transferAmount", 0);
        assertFieldInvalid("transferAmount", -1);
        assertFieldInvalid("transferAmount", 1000000000000L);
        assertFieldInvalid("transactionDate", "2026-02-30 12:00:00");
        assertFieldInvalid("transactionDate", "0000-01-01 00:00:00");
        assertFieldInvalid("transactionDate", "2026-01-01T00:00:00");
    }

    private void assertFieldInvalid(String field, Object value) {
        ObjectNode body = valid();
        if (value == null) {
            body.putNull(field);
        } else if (value instanceof Integer i) {
            body.put(field, i);
        } else if (value instanceof Long l) {
            body.put(field, l);
        } else if (value instanceof Double d) {
            body.put(field, d);
        } else {
            body.put(field, String.valueOf(value));
        }
        assertInvalid(body.toString());
    }

    private void assertInvalid(String raw) {
        assertThatThrownBy(() -> validator.parse(raw)).isInstanceOf(BadRequestException.class);
    }

    private ObjectNode valid() {
        ObjectNode body = json.createObjectNode();
        body.put("id", 92704L);
        body.put("gateway", "MBBank");
        body.put("transactionDate", "2026-11-17 12:34:56");
        body.put("accountNumber", "0000123456");
        body.put("subAccount", "");
        body.putNull("code");
        body.put("content", "VLS0123456789ABCDEF");
        body.put("transferType", "in");
        body.put("description", "");
        body.put("transferAmount", 12000);
        body.put("accumulated", 0);
        body.put("referenceCode", "");
        return body;
    }
}

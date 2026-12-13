package com.company.project.module.donation.support;

import com.company.project.common.exception.BadRequestException;
import com.company.project.common.integration.sepay.SePayBankHubProtocol;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class SePayBankHubProtocolBoundaryTest {
    private final SePayBankHubProtocol protocol = new SePayBankHubProtocol(new ObjectMapper());

    @Test
    void acceptsProviderAndSandboxShapesWithStableDigestAndNormalizedOptionalFields() {
        var parsed = protocol.parse("""
                {"gateway":"VCB","transaction_date":"2026-12-13 12:30:00","account_number":"123456",
                 "bank_account_xid":"acct-1","va":"","payment_code":null,"content":"donation S123",
                 "transfer_type":"credit","amount":12000.00,"reference_code":"ref-1","accumulated":10,
                 "transaction_id":"txn-1","id":77,"bank_account_id":"internal-1"}
                """);
        assertThat(parsed.bankAccountXid()).isEqualTo("acct-1");
        assertThat(parsed.transactionId()).isEqualTo("txn-1");
        assertThat(parsed.virtualAccount()).isNull();
        assertThat(parsed.paymentCode()).isNull();
        assertThat(parsed.amount()).isEqualByComparingTo("12000");
        assertThat(parsed.digest()).hasSize(64);

        var normalized = protocol.normalize("acct-1", "txn-1", "VCB", "123456", null, null, "donation S123",
                "credit", new BigDecimal("12000.00"), null, LocalDateTime.of(2026, 12, 13, 12, 30));
        assertThat(normalized.digest()).isEqualTo(parsed.digest());
        assertThat(normalized.referenceCode()).isNull();
    }

    @Test
    void acceptsEpochIsoOffsetAndBankLocalTimestampsInVietnamTime() {
        LocalDateTime expected = LocalDateTime.of(2026, 12, 13, 12, 30);
        var epoch = protocol.parse(body("\"transaction_date\":"
                + Instant.parse("2026-12-13T05:30:00Z").getEpochSecond()));
        assertThat(epoch.bankOccurredAt()).isEqualTo(expected);

        for (String timestamp : new String[]{"\"" + Instant.parse("2026-12-13T05:30:00Z").getEpochSecond() + "\"",
                "\"2026-12-13T05:30:00Z\"", "\"2026-12-13T12:30:00\"", "\"2026-12-13 12:30:00\""}) {
            var value = protocol.parse(body("\"transaction_date\":" + timestamp));
            assertThat(value.bankOccurredAt()).isEqualTo(expected);
        }
    }

    @Test
    void rejectsMalformedJsonUnknownFieldsAndInvalidSandboxIds() {
        assertInvalid(null);
        assertInvalid("[]");
        assertInvalid(valid().replace("\"gateway\":\"VCB\"", "\"gateway\":\"VCB\",\"unexpected\":1"));
        assertInvalid(valid().replace("\"transaction_id\":\"txn-1\"", "\"transaction_id\":\"txn-1\",\"transaction_id\":\"dup\""));
        assertInvalid(valid() + "{}");
        assertInvalid(valid().replace("\"id\":77", "\"id\":0"));
        assertInvalid(valid().replace("\"id\":77", "\"id\":1.5"));
        assertInvalid(valid().replace("\"bank_account_id\":\"internal-1\"", "\"bank_account_id\":5"));
        assertInvalid(" ".repeat(16385));
    }

    @Test
    void rejectsInvalidRequiredOptionalAndContentTextFields() {
        for (String[] change : new String[][]{
                {"\"bank_account_xid\":\"acct-1\"", "\"bank_account_xid\":\" \""},
                {"\"transaction_id\":\"txn-1\"", "\"transaction_id\":null"},
                {"\"gateway\":\"VCB\"", "\"gateway\":\" VCB\""},
                {"\"account_number\":\"123456\"", "\"account_number\":\"123\\n456\""},
                {"\"va\":null", "\"va\":5"},
                {"\"payment_code\":null", "\"payment_code\":\"" + "x".repeat(129) + "\""},
                {"\"reference_code\":null", "\"reference_code\":\"" + "x".repeat(129) + "\""},
                {"\"content\":\"donation S123\"", "\"content\":null"},
                {"\"content\":\"donation S123\"", "\"content\":5"},
                {"\"transfer_type\":\"credit\"", "\"transfer_type\":\"other\""}}) {
            assertInvalid(valid().replace(change[0], change[1]));
        }
        assertInvalid(valid().replace("\"content\":\"donation S123\"", "\"content\":\"line\\nfeed\""));
    }

    @Test
    void rejectsAmountsOutsideWholeNonnegativeVndRangeAndInvalidDates() {
        for (String amount : new String[]{"null", "\"12000\"", "-1", "1.5", "1000000000000", "999999999999.1"}) {
            assertInvalid(valid().replace("\"amount\":12000.00", "\"amount\":" + amount));
        }
        for (String date : new String[]{"null", "true", "\"12345678901\"", "\"2026-02-30 12:30:00\"",
                "\"2026-12-13T99:00:00Z\"", "9223372036854775808"}) {
            assertInvalid(valid().replace("\"transaction_date\":\"2026-12-13 12:30:00\"",
                    "\"transaction_date\":" + date));
        }
    }

    private static String valid() {
        return "{\"gateway\":\"VCB\",\"transaction_date\":\"2026-12-13 12:30:00\","
                + "\"account_number\":\"123456\",\"bank_account_xid\":\"acct-1\",\"va\":null,"
                + "\"payment_code\":null,\"content\":\"donation S123\",\"transfer_type\":\"credit\","
                + "\"amount\":12000.00,\"reference_code\":null,\"transaction_id\":\"txn-1\","
                + "\"id\":77,\"bank_account_id\":\"internal-1\"}";
    }

    private static String body(String dateField) {
        return valid().replace("\"transaction_date\":\"2026-12-13 12:30:00\"", dateField);
    }

    private void assertInvalid(String input) {
        assertThatThrownBy(() -> protocol.parse(input)).isInstanceOf(BadRequestException.class);
    }
}

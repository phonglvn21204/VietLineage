package com.company.project.common.integration.sepay;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.company.project.common.exception.BadRequestException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import org.junit.jupiter.api.Test;

class SePayBankHubProtocolDecisionBoundaryTest {
    private final SePayBankHubProtocol protocol = new SePayBankHubProtocol(new ObjectMapper());

    @Test
    void normalizeAcceptsWholeAmountsOptionalNullsAndProducesStableDigest() {
        LocalDateTime date = LocalDateTime.of(2026, 12, 14, 1, 2, 3);
        var first = protocol.normalize("acct-xid", "tx-xid", "MB", "0000123456",
                null, null, "", "credit", new BigDecimal("12000.00"), null, date);
        var second = protocol.normalize("acct-xid", "tx-xid", "MB", "0000123456",
                null, null, "", "credit", new BigDecimal("12000"), null, date);

        assertThat(first.amount()).isEqualByComparingTo("12000");
        assertThat(first.digest()).hasSize(64).isEqualTo(second.digest());
    }

    @Test
    void requiredIdentityTextRejectsNullBlankWhitespaceControlAndOversize() {
        assertInvalid(null, "tx", "MB", "123456", null, null, "", "credit", BigDecimal.ONE, null, time());
        assertInvalid("acct", "", "MB", "123456", null, null, "", "credit", BigDecimal.ONE, null, time());
        assertInvalid("acct", " tx", "MB", "123456", null, null, "", "credit", BigDecimal.ONE, null, time());
        assertInvalid("acct", "tx", "M\nB", "123456", null, null, "", "credit", BigDecimal.ONE, null, time());
        assertInvalid("x".repeat(129), "tx", "MB", "123456", null, null, "", "credit", BigDecimal.ONE, null, time());
    }

    @Test
    void optionalEvidenceTextMayBeNullButNotBlankPaddedControlOrOversize() {
        protocol.normalize("acct", "tx", "MB", "123456", null, null, "", "credit", BigDecimal.ONE, null, time());

        assertInvalid("acct", "tx", "MB", "123456", " ", null, "", "credit", BigDecimal.ONE, null, time());
        assertInvalid("acct", "tx", "MB", "123456", " va", null, "", "credit", BigDecimal.ONE, null, time());
        assertInvalid("acct", "tx", "MB", "123456", null, "A\tB", "", "credit", BigDecimal.ONE, null, time());
        assertInvalid("acct", "tx", "MB", "123456", null, null, "", "credit", BigDecimal.ONE,
                "x".repeat(129), time());
    }

    @Test
    void financialFieldsRejectInvalidContentDirectionDateAndAmount() {
        assertInvalid("acct", "tx", "MB", "123456", null, null, null, "credit", BigDecimal.ONE, null, time());
        assertInvalid("acct", "tx", "MB", "123456", null, null, "x".repeat(2001), "credit", BigDecimal.ONE, null, time());
        assertInvalid("acct", "tx", "MB", "123456", null, null, "A\nB", "credit", BigDecimal.ONE, null, time());
        assertInvalid("acct", "tx", "MB", "123456", null, null, "", "in", BigDecimal.ONE, null, time());
        assertInvalid("acct", "tx", "MB", "123456", null, null, "", "credit", BigDecimal.ONE, null, null);
        assertInvalid("acct", "tx", "MB", "123456", null, null, "", "credit", BigDecimal.ONE, null,
                LocalDateTime.of(2026, 1, 1, 0, 0, 0, 1));
        assertInvalid("acct", "tx", "MB", "123456", null, null, "", "credit", null, null, time());
        assertInvalid("acct", "tx", "MB", "123456", null, null, "", "credit", new BigDecimal("-1"), null, time());
        assertInvalid("acct", "tx", "MB", "123456", null, null, "", "credit",
                new BigDecimal("1000000000000"), null, time());
        assertInvalid("acct", "tx", "MB", "123456", null, null, "", "credit", new BigDecimal("1.5"), null, time());
    }

    @Test
    void parserAcceptsEpochStringEpochNumberOffsetAndBankDateForms() {
        String template = """
                {"gateway":"MB","transaction_date":%s,"account_number":"123456",
                 "bank_account_xid":"acct","transaction_id":"tx-%s","va":null,"payment_code":null,
                 "content":"","transfer_type":"credit","amount":1,"reference_code":null}
                """;

        var epochString = protocol.parse(template.formatted("\"1700000000\"", "a"));
        var epochNumber = protocol.parse(template.formatted("1700000000", "b"));
        var offset = protocol.parse(template.formatted("\"2026-12-14T00:00:00Z\"", "c"));
        var bank = protocol.parse(template.formatted("\"2026-12-14 07:00:00\"", "d"));

        assertThat(epochString.bankOccurredAt()).isEqualTo(epochNumber.bankOccurredAt());
        assertThat(offset.bankOccurredAt()).isEqualTo(bank.bankOccurredAt());
    }

    @Test
    void parserRejectsBadLegacyMetadataUnknownFieldsAndInvalidDateShapes() {
        String valid = """
                {"gateway":"MB","transaction_date":"2026-12-14 07:00:00","account_number":"123456",
                 "bank_account_xid":"acct","transaction_id":"tx","content":"","transfer_type":"credit","amount":1}
                """;
        assertThatThrownBy(() -> protocol.parse(valid.replace("{", "{\"id\":0,")))
                .isInstanceOf(BadRequestException.class);
        assertThatThrownBy(() -> protocol.parse(valid.replace("{", "{\"id\":\"1\",")))
                .isInstanceOf(BadRequestException.class);
        assertThatThrownBy(() -> protocol.parse(valid.replace("{", "{\"unknown\":1,")))
                .isInstanceOf(BadRequestException.class);
        assertThatThrownBy(() -> protocol.parse(valid.replace("2026-12-14 07:00:00", "bad-date")))
                .isInstanceOf(BadRequestException.class);
    }

    private LocalDateTime time() {
        return LocalDateTime.of(2026, 12, 14, 1, 2, 3);
    }

    private void assertInvalid(String account, String transaction, String gateway, String number,
            String va, String code, String content, String direction, BigDecimal amount,
            String reference, LocalDateTime date) {
        assertThatThrownBy(() -> protocol.normalize(account, transaction, gateway, number, va, code, content,
                direction, amount, reference, date)).isInstanceOf(BadRequestException.class);
    }
}

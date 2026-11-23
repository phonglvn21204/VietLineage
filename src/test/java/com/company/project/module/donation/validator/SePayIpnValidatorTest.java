package com.company.project.module.donation.validator;

import com.company.project.module.donation.exception.DonationException;
import com.company.project.common.integration.sepay.SePayBankHubProtocol;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class SePayIpnValidatorTest {
    private final ObjectMapper json = new ObjectMapper();
    private final SePayIpnValidator validator = new SePayIpnValidator(new SePayBankHubProtocol(json));

    @ParameterizedTest
    @ValueSource(strings = {"100000", "100000.0", "1e5"})
    void acceptsWholeNumericAmountAndNormalizesDigest(String amount) {
        var result = validator.parse(body(amount, "\"2026-11-11 09:00:00\""));
        assertThat(result.amount().scale()).isZero();
        assertThat(result.amount()).isEqualByComparingTo("100000");
        assertThat(result.digest()).isEqualTo(validator.parse(body("100000", "\"2026-11-11 09:00:00\"")).digest());
    }

    @ParameterizedTest
    @ValueSource(strings = {"100000.5", "-1", "1000000000000", "\"100000\"", "null", "true", "{}"})
    void rejectsFractionalNegativeUnboundedOrNonNumericAmount(String amount) {
        invalid(body(amount, "\"2026-11-11 09:00:00\""));
    }

    @Test
    void acceptsOffsetEpochAndLocalDatesAsSameBusinessTime() {
        LocalDateTime date = LocalDateTime.of(2026, 11, 11, 9, 0);
        long epoch = date.toEpochSecond(ZoneOffset.ofHours(7));
        for (String value : new String[] {"\"2026-11-11 09:00:00\"", "\"2026-11-11T09:00:00\"",
                "\"2026-11-11T02:00:00Z\"", Long.toString(epoch), "\"" + epoch + "\""}) {
            var result = validator.parse(body("100000", value));
            assertThat(result.bankOccurredAt()).isEqualTo(date);
            assertThat(result.digest()).isEqualTo(validator.parse(body("100000", "\"2026-11-11 09:00:00\"")).digest());
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"\"2026-02-30 09:00:00\"", "\"0000-11-11 09:00:00\"",
            "\"2026-11-11T09:00:00.001\"", "\"2026-11-11\"", "null", "true"})
    void rejectsInvalidOrSubsecondDate(String date) {
        invalid(body("100000", date));
    }

    @Test
    void rejectsDuplicateUnknownTrailingAndControlInputs() {
        String valid = body("100000", "\"2026-11-11 09:00:00\"");
        invalid(valid.replace("\"amount\":100000", "\"amount\":100000,\"amount\":100000"));
        invalid(valid.replace("\"amount\":100000", "\"extra\":1,\"amount\":100000"));
        invalid(valid + " {}");
        invalid(valid.replace("ordinary transfer", "private\\ncontrol"));
        invalid(valid.replace("account-1", " account-1"));
    }

    @Test
    void equivalentFormattingDeduplicatesButChangedIdentityDoesNot() {
        String valid = body("100000", "\"2026-11-11 09:00:00\"");
        assertThat(validator.parse(valid).digest()).isEqualTo(validator.parse(valid.replace(",", ", ")).digest());
        assertThat(validator.parse(valid).digest()).isNotEqualTo(validator.parse(valid.replace("tx-1", "tx-2")).digest());
    }

    @Test
    void realSandboxMetadataDoesNotChangeAuthoritativeIdentityOrDigest() {
        String base = body("100000", "\"2026-11-11 09:00:00\"");
        String actual = "{\"id\":123,\"bank_account_id\":\"internal-account-7\"," + base.substring(1);
        assertThat(validator.parse(actual)).isEqualTo(validator.parse(base));
    }

    @ParameterizedTest
    @ValueSource(strings = {"\"id\":0", "\"id\":-1", "\"id\":1.5", "\"id\":\"123\"", "\"bank_account_id\":123"})
    void rejectsMalformedKnownMetadata(String metadata) {
        invalid("{"+metadata+","+body("100000", "\"2026-11-11 09:00:00\"").substring(1));
    }

    @Test
    void metadataCannotReplaceCanonicalAccountOrTransactionIdentity() {
        String valid = body("100000", "\"2026-11-11 09:00:00\"");
        invalid(valid.replace("\"bank_account_xid\"", "\"bank_account_id\""));
        invalid(valid.replace("\"transaction_id\":\"tx-1\"", "\"id\":123"));
    }

    private String body(String amount, String date) {
        return "{\"gateway\":\"MBBank\",\"transaction_date\":" + date + ",\"account_number\":\"00123\","
                + "\"bank_account_xid\":\"account-1\",\"va\":null,\"payment_code\":null,"
                + "\"content\":\"ordinary transfer\",\"transfer_type\":\"credit\",\"amount\":" + amount
                + ",\"reference_code\":\"FT001\",\"accumulated\":0,\"transaction_id\":\"tx-1\"}";
    }

    private void invalid(String raw) {
        assertThatThrownBy(() -> validator.parse(raw)).isInstanceOf(DonationException.class)
                .hasMessage("Invalid donation request");
    }
}

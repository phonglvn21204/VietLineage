package com.company.project.module.donation.support;

import com.company.project.module.donation.exception.DonationExceptionHandler;
import org.hibernate.exception.ConstraintViolationException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.dao.DataIntegrityViolationException;

import java.sql.SQLException;

import static org.assertj.core.api.Assertions.assertThat;

class DonationConstraintViolationTest {
    @Test
    void namedIdentityUniqueIsTheOnlyRecognizedConflict() {
        assertThat(DonationConstraintViolation.identityConflict(violation("uk_fund_account_identity", "23505"))).isTrue();
        assertThat(DonationConstraintViolation.identityConflict(violation("UK_FUND_ACCOUNT_IDENTITY", "23505"))).isTrue();
    }

    @ParameterizedTest
    @ValueSource(strings = {"23503", "23514", "22003", "53300"})
    void sameNameWithOtherStateIsNotAConflict(String state) {
        assertThat(DonationConstraintViolation.identityConflict(violation("uk_fund_account_identity", state))).isFalse();
    }

    @ParameterizedTest
    @ValueSource(strings = {"unknown", "uk_fund_account_identity_extra", "select uk_fund_account_identity", "fk_campaign_fund_scope"})
    void namesInArbitraryTextOrUnknownConstraintsStayServerErrors(String name) {
        DataIntegrityViolationException error = violation(name, "23505");
        assertThat(DonationConstraintViolation.identityConflict(error)).isFalse();
        var response = new DonationExceptionHandler().integrity(error);
        assertThat(response.getStatusCode().value()).isEqualTo(500);
        assertThat(response.getBody().getMessage()).isEqualTo("Internal server error");
        assertThat(response.getHeaders().getCacheControl()).isEqualTo("no-store");
    }

    @ParameterizedTest
    @ValueSource(strings = {"uk_refund_receipt_command", "uk_refund_receipt_previous"})
    void refundReceiptUniqueConflictsAreCommandConflicts(String name) {
        DataIntegrityViolationException error = violation(name, "23505");
        assertThat(DonationConstraintViolation.financialConflict(error)).isTrue();
        var response = new DonationExceptionHandler().integrity(error);
        assertThat(response.getStatusCode().value()).isEqualTo(409);
        assertThat(response.getBody().getMessage()).isEqualTo("Command conflicts with a recorded operation");
    }

    @Test
    void messageAloneAndMissingNameDoNotChangeErrorClassification() {
        assertThat(DonationConstraintViolation.identityConflict(new SQLException("uk_fund_account_identity", "23505"))).isFalse();
        assertThat(DonationConstraintViolation.identityConflict(violation(null, "23505"))).isFalse();
    }

    private DataIntegrityViolationException violation(String name, String state) {
        return new DataIntegrityViolationException("PRIVATE-MARKER",
                new ConstraintViolationException("PRIVATE-MARKER", new SQLException("PRIVATE-MARKER", state), name));
    }
}

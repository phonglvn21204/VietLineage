package com.company.project.module.donation;

import com.company.project.module.donation.enums.DonationFinancialAction;
import com.company.project.module.donation.enums.RefundRequestStatus;
import com.company.project.module.donation.exception.DonationException;
import com.company.project.module.donation.model.RefundReservation;
import com.company.project.module.donation.dto.request.DonationFinancialRequest;
import com.company.project.module.donation.support.DonationJsonInput;
import com.company.project.module.donation.support.DonationConstraintViolation;
import com.company.project.module.donation.support.UnapprovedDonationBankPolicy;
import com.company.project.module.donation.support.UnavailableDonationProofStore;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.hibernate.exception.ConstraintViolationException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import java.math.BigDecimal;
import java.sql.SQLException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class DonationFinancialPolicyTest {
    @Test
    void productionProvidersFailClosedWithoutFakeFallback() {
        var bank = new UnapprovedDonationBankPolicy();
        assertThatThrownBy(() -> bank.requireSource(null)).isInstanceOf(DonationException.class);
        assertThatThrownBy(() -> bank.identify(null, "IN", "0001", null)).isInstanceOf(DonationException.class);
        var storage = new UnavailableDonationProofStore();
        assertThat(storage.available()).isFalse();
        assertThatThrownBy(() -> storage.upload("x", "image/png", 1)).isInstanceOf(DonationException.class);
        assertThatThrownBy(() -> storage.seal("x", "y", "image/png", 1)).isInstanceOf(DonationException.class);
        assertThatThrownBy(() -> storage.download("x")).isInstanceOf(DonationException.class);
    }

    @Test
    void partialReleasePreservesCompletedAmountAndNoFurtherTransferCanApply() {
        var r = new RefundReservation(BigDecimal.valueOf(100), BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, RefundRequestStatus.REQUESTED)
                .approve(BigDecimal.valueOf(80)).transfer(BigDecimal.valueOf(30)).release();
        assertThat(r.status()).isEqualTo(RefundRequestStatus.PARTIALLY_RELEASED);
        assertThat(r.completed()).isEqualByComparingTo("30");
        assertThat(r.released()).isEqualByComparingTo("50");
        assertThat(r.outstanding()).isEqualByComparingTo("0");
        assertThatThrownBy(() -> r.transfer(BigDecimal.ONE)).isInstanceOf(DonationException.class);
        assertThatThrownBy(r::release).isInstanceOf(DonationException.class);
    }

    @ParameterizedTest
    @ValueSource(strings = {"uk_donation_bank_transaction", "uk_donation_command", "uk_donation_consumed_proof", "uk_donation_journal_version"})
    void onlyNamedUniqueConflictsAreMapped(String name) {
        assertThat(DonationConstraintViolation.financialConflict(new ConstraintViolationException("ignored",
                new SQLException("ignored", "23505"), name))).isTrue();
        assertThat(DonationConstraintViolation.financialConflict(new ConstraintViolationException("ignored",
                new SQLException("ignored", "23503"), name))).isFalse();
    }

    @Test
    void unknownDatabaseFailuresAreNotConflicts() {
        assertThat(DonationConstraintViolation.financialConflict(new ConstraintViolationException("uk_donation_bank_transaction",
                new SQLException("ignored", "23505"), "unrelated_constraint"))).isFalse();
        assertThat(DonationConstraintViolation.financialConflict(new SQLException("uk_donation_command", "08006"))).isFalse();
    }

    @Test
    void canonicalDigestIsOrderIndependentButNotPayloadIndependent() {
        var json = new DonationJsonInput(new ObjectMapper());
        var action = DonationFinancialAction.OPEN_ISSUE;
        var a = DonationFinancialRequest.fromJson(json.read("{\"expectedVersion\":0,\"reason\":\"test\"}", DonationFinancialRequest.fields(action)), action);
        var b = DonationFinancialRequest.fromJson(json.read("{\"reason\":\" test \",\"expectedVersion\":0}", DonationFinancialRequest.fields(action)), action);
        var c = DonationFinancialRequest.fromJson(json.read("{\"reason\":\"different\",\"expectedVersion\":0}", DonationFinancialRequest.fields(action)), action);
        assertThat(a.digest("scope")).isEqualTo(b.digest("scope")).isNotEqualTo(c.digest("scope"));
        assertThat(a.digest("scope")).isNotEqualTo(a.digest("other"));
    }
}

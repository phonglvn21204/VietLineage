package com.company.project.module.donation.model;

import com.company.project.module.donation.exception.DonationException;
import com.company.project.module.donation.support.DonationValidation;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;

class DonationTotalsTest {
    @Test
    void fullRefundRetainsGrossRatherThanSummingOnlySuccessStatus() {
        var totals = totals(1200000, 1200000, 0, 0, 0);
        assertThat(totals.originalReceived()).isEqualTo(money(1200000));
        assertThat(totals.completedRefund()).isEqualTo(money(1200000));
        assertThat(totals.netRecordedReceived()).isEqualTo(money(0));
    }

    @Test
    void reservationsDoNotReduceNetAndAllocationIsNotNewBankReceipt() {
        var totals = totals(1200000, 200000, 300000, 0, 100000);
        assertThat(totals.netRecordedReceived()).isEqualTo(money(1000000));
        assertThat(totals.purposeRecordedAmount()).isEqualTo(money(900000));
        assertThat(totals.originalReceived()).isEqualTo(money(1200000));
    }

    @Test
    void sameAccountPurposeAllocationKeepsClanGrossAndNetUnchanged() {
        var source = totals(100, 0, 0, 0, 60);
        var target = totals(0, 0, 0, 60, 0);
        assertThat(source.originalReceived().add(target.originalReceived())).isEqualTo(money(100));
        assertThat(source.netRecordedReceived().add(target.netRecordedReceived())).isEqualTo(money(100));
        assertThat(source.purposeRecordedAmount().add(target.purposeRecordedAmount())).isEqualTo(money(100));
    }

    @Test
    void aggregateIsNotCappedAtSingleDonationLimit() {
        var large = DonationValidation.MAX_AMOUNT.multiply(BigDecimal.valueOf(10000));
        var totals = new DonationTotals(large, money(0), money(0), money(0), money(0));
        assertThat(totals.originalReceived()).isEqualTo(large);
        assertThat(totals.netRecordedReceived()).isEqualTo(large);
    }

    @Test
    void receivedAllocationDoesNotEnableRecordingRefundAgainstAnUnrelatedReceipt() {
        assertThrows(DonationException.class, () -> totals(0, 1, 0, 100, 0));
        assertThrows(DonationException.class, () -> totals(0, 0, 1, 100, 0));
        assertThrows(DonationException.class, () -> totals(100, 50, 51, 0, 0));
        assertThrows(DonationException.class, () -> totals(100, 50, 20, 0, 31));
    }

    @ParameterizedTest
    @ValueSource(strings = {"-1", "1.01"})
    void allAggregateComponentsMustBeWholeAndNonNegative(String value) {
        var bad = new BigDecimal(value);
        assertThrows(DonationException.class, () -> new DonationTotals(bad, money(0), money(0), money(0), money(0)));
        assertThrows(DonationException.class, () -> new DonationTotals(money(100), bad, money(0), money(0), money(0)));
        assertThrows(DonationException.class, () -> new DonationTotals(money(100), money(0), bad, money(0), money(0)));
        assertThrows(DonationException.class, () -> new DonationTotals(money(100), money(0), money(0), bad, money(0)));
        assertThrows(DonationException.class, () -> new DonationTotals(money(100), money(0), money(0), money(0), bad));
    }

    private DonationTotals totals(long received, long refunded, long reserved, long in, long out) {
        return new DonationTotals(money(received), money(refunded), money(reserved), money(in), money(out));
    }

    private BigDecimal money(long amount) {
        return BigDecimal.valueOf(amount);
    }
}

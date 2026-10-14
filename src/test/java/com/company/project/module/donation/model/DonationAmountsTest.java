package com.company.project.module.donation.model;

import com.company.project.module.donation.enums.DonationRefundState;
import com.company.project.module.donation.exception.DonationException;
import com.company.project.module.donation.support.DonationValidation;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.HttpStatus;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;

class DonationAmountsTest {
    @Test
    void unconfirmedHasNoReceiptOrRefundObligation() {
        var claim = DonationAmounts.unconfirmed(money(1000000));
        assertThat(claim.declaredAmount()).isEqualTo(money(1000000));
        assertThat(claim.confirmedAmount()).isEqualTo(money(0));
        assertThat(claim.netRecordedReceived()).isEqualTo(money(0));
        assertThat(claim.availableUncommittedAmount()).isEqualTo(money(0));
        assertThat(claim.refundState()).isEqualTo(DonationRefundState.NONE);
        assertThrows(DonationException.class, () -> claim.reserveRefund(money(1)));
    }

    @Test
    void declaredAmountIsNotSilentlyReplacedByActualReceipt() {
        var received = DonationAmounts.unconfirmed(money(1000000)).adjustConfirmed(money(1200000));
        assertThat(received.declaredAmount()).isEqualTo(money(1000000));
        assertThat(received.confirmedAmount()).isEqualTo(money(1200000));
        assertThat(received.refundState()).isEqualTo(DonationRefundState.NONE);
    }

    @Test
    void reservationDoesNotReduceNetOrPretendBankTransfer() {
        var original = received(1200000);
        var reserved = original.reserveRefund(money(300000));
        assertThat(reserved.netRecordedReceived()).isEqualTo(money(1200000));
        assertThat(reserved.availableUncommittedAmount()).isEqualTo(money(900000));
        assertThat(reserved.refundState()).isEqualTo(DonationRefundState.NONE);
        assertThat(original.reservedRefundAmount()).isEqualTo(money(0));
    }

    @Test
    void eachPartialTransferConsumesReservationAndPreservesGross() {
        var first = received(1200000).reserveRefund(money(1200000)).completeRefund(money(200000));
        assertThat(first.confirmedAmount()).isEqualTo(money(1200000));
        assertThat(first.refundedAmount()).isEqualTo(money(200000));
        assertThat(first.reservedRefundAmount()).isEqualTo(money(1000000));
        assertThat(first.netRecordedReceived()).isEqualTo(money(1000000));
        assertThat(first.refundState()).isEqualTo(DonationRefundState.PARTIAL);
        var last = first.completeRefund(money(1000000));
        assertThat(last.refundState()).isEqualTo(DonationRefundState.FULL);
        assertThat(last.confirmedAmount()).isEqualTo(money(1200000));
        assertThat(last.netRecordedReceived()).isEqualTo(money(0));
        assertThat(last.reservedRefundAmount()).isEqualTo(money(0));
    }

    @Test
    void fullRefundCannotBeReservedOrCompletedAgain() {
        var full = received(1).reserveRefund(money(1)).completeRefund(money(1));
        assertThrows(DonationException.class, () -> full.reserveRefund(money(1)));
        assertThrows(DonationException.class, () -> full.completeRefund(money(1)));
    }

    @Test
    void multipleApprovalsCannotOverReserve() {
        var original = received(100).reserveRefund(money(70));
        var error = assertThrows(DonationException.class, () -> original.reserveRefund(money(31)));
        assertThat(error.getErrorCode()).isEqualTo("DONATION_REFUND_LIMIT");
        assertThat(error.getHttpStatus()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(original.reservedRefundAmount()).isEqualTo(money(70));
        assertThat(original.reserveRefund(money(30)).availableUncommittedAmount()).isEqualTo(money(0));
    }

    @Test
    void transferCannotExceedReservationEvenWhenMoreMoneyIsAvailable() {
        var original = received(100).reserveRefund(money(20));
        assertThrows(DonationException.class, () -> original.completeRefund(money(21)));
        assertThrows(DonationException.class, () -> received(100).completeRefund(money(1)));
    }

    @Test
    void releaseOnlyUnusedReservationDoesNotUndoCompletedTransfers() {
        var partial = received(100).reserveRefund(money(80)).completeRefund(money(30));
        var released = partial.releaseRefund(money(50));
        assertThat(released.refundedAmount()).isEqualTo(money(30));
        assertThat(released.reservedRefundAmount()).isEqualTo(money(0));
        assertThat(released.netRecordedReceived()).isEqualTo(money(70));
        assertThat(released.availableUncommittedAmount()).isEqualTo(money(70));
        assertThrows(DonationException.class, () -> partial.releaseRefund(money(51)));
    }

    @Test
    void correctionCannotDestroyCompletedOrReservedFunds() {
        var current = received(100).reserveRefund(money(70)).completeRefund(money(30));
        assertThrows(DonationException.class, () -> current.adjustConfirmed(money(69)));
        var corrected = current.adjustConfirmed(money(70));
        assertThat(corrected.declaredAmount()).isEqualTo(current.declaredAmount());
        assertThat(corrected.availableUncommittedAmount()).isEqualTo(money(0));
        assertThat(current.confirmedAmount()).isEqualTo(money(100));
    }

    @Test
    void allocatedPurposeFundsCannotAlsoBeReservedOrCorrectedAway() {
        var allocated = new DonationAmounts(money(100), money(100), money(10), money(20), money(50));
        assertThat(allocated.netRecordedReceived()).isEqualTo(money(90));
        assertThat(allocated.availableUncommittedAmount()).isEqualTo(money(20));
        assertThrows(DonationException.class, () -> allocated.reserveRefund(money(21)));
        assertThrows(DonationException.class, () -> allocated.adjustConfirmed(money(79)));
        assertThat(allocated.reserveRefund(money(20)).availableUncommittedAmount()).isEqualTo(money(0));
    }

    @ParameterizedTest
    @ValueSource(strings = {"-1", "0.1", "1000000000000"})
    void constructorRejectsInvalidRecordedAmountsInEveryField(String value) {
        var bad = new BigDecimal(value);
        assertThrows(DonationException.class, () -> new DonationAmounts(bad, money(0), money(0), money(0), money(0)));
        assertThrows(DonationException.class, () -> new DonationAmounts(money(1), bad, money(0), money(0), money(0)));
        assertThrows(DonationException.class, () -> new DonationAmounts(money(1), money(0), bad, money(0), money(0)));
        assertThrows(DonationException.class, () -> new DonationAmounts(money(1), money(0), money(0), bad, money(0)));
        assertThrows(DonationException.class, () -> new DonationAmounts(money(1), money(0), money(0), money(0), bad));
    }

    @ParameterizedTest
    @ValueSource(strings = {"0", "-1", "0.5", "1000000000000"})
    void operationsRejectInvalidAmountsWithoutMutatingSnapshot(String value) {
        var current = received(100).reserveRefund(money(50));
        var bad = new BigDecimal(value);
        assertThrows(DonationException.class, () -> current.reserveRefund(bad));
        assertThrows(DonationException.class, () -> current.completeRefund(bad));
        assertThrows(DonationException.class, () -> current.releaseRefund(bad));
        assertThat(current.reservedRefundAmount()).isEqualTo(money(50));
        assertThat(current.refundedAmount()).isEqualTo(money(0));
    }

    @Test
    void fractionalLegacyDataIsNotRoundedOrAttested() {
        assertThrows(DonationException.class, () -> DonationAmounts.unconfirmed(new BigDecimal("10.25")));
        assertThrows(DonationException.class, () -> DonationValidation.amount(null));
        assertThrows(DonationException.class, () -> DonationValidation.recordedAmount(null));
        assertThrows(DonationException.class, () -> DonationValidation.wholeNonNegative(null));
        assertThrows(DonationException.class, () -> DonationValidation.currency(null));
        assertThat(DonationValidation.amount(new BigDecimal("10.00"))).isEqualTo(money(10));
    }

    @Test
    void exactMaximumCanBeFullyRefundedWithoutFloatingPoint() {
        var max = DonationAmounts.unconfirmed(DonationValidation.MAX_AMOUNT)
                .adjustConfirmed(DonationValidation.MAX_AMOUNT)
                .reserveRefund(DonationValidation.MAX_AMOUNT)
                .completeRefund(DonationValidation.MAX_AMOUNT);
        assertThat(max.refundState()).isEqualTo(DonationRefundState.FULL);
        assertThat(max.refundedAmount()).isEqualTo(DonationValidation.MAX_AMOUNT);
    }

    private DonationAmounts received(long amount) {
        return DonationAmounts.unconfirmed(money(amount)).adjustConfirmed(money(amount));
    }

    private BigDecimal money(long amount) {
        return BigDecimal.valueOf(amount);
    }
}

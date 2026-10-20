package com.company.project.module.donation.model;

import com.company.project.module.donation.enums.DonationRefundState;
import com.company.project.module.donation.exception.DonationException;
import com.company.project.module.donation.support.DonationValidation;

import java.math.BigDecimal;

// Arithmetic snapshot only: callers must authorize, lock and persist evidence atomically.
public record DonationAmounts(
        BigDecimal declaredAmount,
        BigDecimal confirmedAmount,
        BigDecimal refundedAmount,
        BigDecimal reservedRefundAmount,
        BigDecimal allocatedAmount) {
    public DonationAmounts {
        declaredAmount = DonationValidation.amount(declaredAmount);
        confirmedAmount = DonationValidation.recordedAmount(confirmedAmount);
        refundedAmount = DonationValidation.recordedAmount(refundedAmount);
        reservedRefundAmount = DonationValidation.recordedAmount(reservedRefundAmount);
        allocatedAmount = DonationValidation.recordedAmount(allocatedAmount);
        if (refundedAmount.add(reservedRefundAmount).add(allocatedAmount)
                .compareTo(confirmedAmount) > 0) {
            throw DonationException.refundLimit();
        }
    }

    public static DonationAmounts unconfirmed(BigDecimal declaredAmount) {
        return new DonationAmounts(declaredAmount, BigDecimal.ZERO, BigDecimal.ZERO,
                BigDecimal.ZERO, BigDecimal.ZERO);
    }

    public BigDecimal netRecordedReceived() {
        return confirmedAmount.subtract(refundedAmount);
    }

    public BigDecimal availableUncommittedAmount() {
        return netRecordedReceived().subtract(reservedRefundAmount).subtract(allocatedAmount);
    }

    public DonationRefundState refundState() {
        if (refundedAmount.signum() == 0) {
            return DonationRefundState.NONE;
        }
        return refundedAmount.compareTo(confirmedAmount) == 0
                ? DonationRefundState.FULL : DonationRefundState.PARTIAL;
    }

    public DonationAmounts reserveRefund(BigDecimal amount) {
        BigDecimal requested = DonationValidation.amount(amount);
        if (requested.compareTo(availableUncommittedAmount()) > 0) {
            throw DonationException.refundLimit();
        }
        return new DonationAmounts(declaredAmount, confirmedAmount, refundedAmount,
                reservedRefundAmount.add(requested), allocatedAmount);
    }

    public DonationAmounts completeRefund(BigDecimal amount) {
        BigDecimal completed = DonationValidation.amount(amount);
        if (completed.compareTo(reservedRefundAmount) > 0) {
            throw DonationException.refundLimit();
        }
        return new DonationAmounts(declaredAmount, confirmedAmount, refundedAmount.add(completed),
                reservedRefundAmount.subtract(completed), allocatedAmount);
    }

    public DonationAmounts releaseRefund(BigDecimal amount) {
        BigDecimal released = DonationValidation.amount(amount);
        if (released.compareTo(reservedRefundAmount) > 0) {
            throw DonationException.refundLimit();
        }
        return new DonationAmounts(declaredAmount, confirmedAmount, refundedAmount,
                reservedRefundAmount.subtract(released), allocatedAmount);
    }

    public DonationAmounts adjustConfirmed(BigDecimal correctedAmount) {
        return new DonationAmounts(declaredAmount, correctedAmount, refundedAmount,
                reservedRefundAmount, allocatedAmount);
    }
}

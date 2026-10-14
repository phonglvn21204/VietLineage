package com.company.project.module.donation.model;

import com.company.project.module.donation.exception.DonationException;
import com.company.project.module.donation.support.DonationValidation;

import java.math.BigDecimal;

public record DonationTotals(
        BigDecimal originalReceived,
        BigDecimal completedRefund,
        BigDecimal refundReserved,
        BigDecimal allocationIn,
        BigDecimal allocationOut) {
    public DonationTotals {
        originalReceived = DonationValidation.wholeNonNegative(originalReceived);
        completedRefund = DonationValidation.wholeNonNegative(completedRefund);
        refundReserved = DonationValidation.wholeNonNegative(refundReserved);
        allocationIn = DonationValidation.wholeNonNegative(allocationIn);
        allocationOut = DonationValidation.wholeNonNegative(allocationOut);
        if (completedRefund.add(refundReserved).compareTo(originalReceived) > 0
                || completedRefund.add(refundReserved).add(allocationOut)
                .compareTo(originalReceived.add(allocationIn)) > 0) {
            throw DonationException.refundLimit();
        }
    }

    public BigDecimal netRecordedReceived() {
        return originalReceived.subtract(completedRefund);
    }

    public BigDecimal purposeRecordedAmount() {
        return netRecordedReceived().add(allocationIn).subtract(allocationOut);
    }
}

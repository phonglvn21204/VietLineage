package com.company.project.module.donation.model;

import com.company.project.module.donation.enums.RefundRequestStatus;
import com.company.project.module.donation.exception.DonationException;
import com.company.project.module.donation.support.DonationValidation;
import java.math.BigDecimal;

public record RefundReservation(BigDecimal requested, BigDecimal approved, BigDecimal completed,
        BigDecimal released, RefundRequestStatus status) {
    public RefundReservation {
        requested = DonationValidation.amount(requested);
        approved = DonationValidation.recordedAmount(approved);
        completed = DonationValidation.recordedAmount(completed);
        released = DonationValidation.recordedAmount(released);
        if (approved.compareTo(requested) > 0 || completed.add(released).compareTo(approved) > 0) {
            throw DonationException.refundLimit();
        }
        if (status == null) {
            throw DonationException.stateConflict();
        }
        boolean valid = switch (status) {
            case REQUESTED, REJECTED, WITHDRAWN -> approved.signum() == 0;
            case APPROVED -> approved.signum() > 0 && completed.signum() == 0 && released.signum() == 0;
            case PARTIALLY_COMPLETED -> completed.signum() > 0 && completed.compareTo(approved) < 0 && released.signum() == 0;
            case COMPLETED -> approved.signum() > 0 && completed.compareTo(approved) == 0 && released.signum() == 0;
            case RELEASED -> approved.signum() > 0 && released.compareTo(approved) == 0 && completed.signum() == 0;
            case PARTIALLY_RELEASED -> completed.signum() > 0 && released.signum() > 0 && completed.add(released).compareTo(approved) == 0;
        };
        if (!valid) {
            throw DonationException.stateConflict();
        }
    }

    public BigDecimal outstanding() {
        return approved.subtract(completed).subtract(released);
    }

    public RefundReservation approve(BigDecimal value) {
        require(RefundRequestStatus.REQUESTED);
        return new RefundReservation(requested, DonationValidation.amount(value), completed, released,
                RefundRequestStatus.APPROVED);
    }

    public RefundReservation transfer(BigDecimal value) {
        if (status != RefundRequestStatus.APPROVED && status != RefundRequestStatus.PARTIALLY_COMPLETED) {
            throw DonationException.stateConflict();
        }
        value = DonationValidation.amount(value);
        if (value.compareTo(outstanding()) > 0) {
            throw DonationException.refundLimit();
        }
        BigDecimal total = completed.add(value);
        return new RefundReservation(requested, approved, total, released,
                total.compareTo(approved) == 0 ? RefundRequestStatus.COMPLETED : RefundRequestStatus.PARTIALLY_COMPLETED);
    }

    public RefundReservation release() {
        if (outstanding().signum() <= 0 || (status != RefundRequestStatus.APPROVED
                && status != RefundRequestStatus.PARTIALLY_COMPLETED)) {
            throw DonationException.stateConflict();
        }
        return new RefundReservation(requested, approved, completed, released.add(outstanding()),
                completed.signum() == 0 ? RefundRequestStatus.RELEASED : RefundRequestStatus.PARTIALLY_RELEASED);
    }

    public RefundReservation rejectOrWithdraw(RefundRequestStatus target) {
        require(RefundRequestStatus.REQUESTED);
        if (target != RefundRequestStatus.REJECTED && target != RefundRequestStatus.WITHDRAWN) {
            throw DonationException.stateConflict();
        }
        return new RefundReservation(requested, approved, completed, released, target);
    }

    private void require(RefundRequestStatus expected) {
        if (status != expected) {
            throw DonationException.stateConflict();
        }
    }
}

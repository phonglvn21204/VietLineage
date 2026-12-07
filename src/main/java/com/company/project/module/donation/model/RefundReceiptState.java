package com.company.project.module.donation.model;

import com.company.project.module.donation.exception.DonationException;

public enum RefundReceiptState {
    AWAITING_CONFIRMATION,
    RECEIVED,
    NOT_RECEIVED,
    UNDER_REVIEW,
    AWAITING_RECONFIRMATION;

    public boolean allows(RefundReceiptState next, boolean donor, boolean owner) {
        return switch (this) {
            case AWAITING_CONFIRMATION, AWAITING_RECONFIRMATION ->
                    donor && (next == RECEIVED || next == NOT_RECEIVED);
            case NOT_RECEIVED -> (donor && next == RECEIVED) || (owner && next == UNDER_REVIEW);
            case UNDER_REVIEW -> (donor && next == RECEIVED) || (owner && next == AWAITING_RECONFIRMATION);
            case RECEIVED -> false;
        };
    }

    public static RefundReceiptState command(String value) {
        try {
            return valueOf(value);
        } catch (IllegalArgumentException | NullPointerException ex) {
            throw DonationException.invalidRequest();
        }
    }
}

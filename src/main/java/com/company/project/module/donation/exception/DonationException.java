package com.company.project.module.donation.exception;

import com.company.project.common.exception.BusinessException;
import org.springframework.http.HttpStatus;

public class DonationException extends BusinessException {
    public static DonationException sepayUnavailable() {
        return new DonationException("DONATION_SEPAY_UNAVAILABLE", "Donation bank integration is unavailable", HttpStatus.SERVICE_UNAVAILABLE);
    }

    private DonationException(String code, String message, HttpStatus status) {
        super(code, message, status);
    }

    public static DonationException invalidRequest() {
        return new DonationException("INVALID_DONATION_REQUEST",
                "Invalid donation request", HttpStatus.BAD_REQUEST);
    }

    public static DonationException refundLimit() {
        return new DonationException("DONATION_REFUND_LIMIT",
                "Amount exceeds the available recorded funds", HttpStatus.CONFLICT);
    }

    public static DonationException stateConflict() {
        return new DonationException("DONATION_STATE_CONFLICT",
                "Operation is not available in this state", HttpStatus.CONFLICT);
    }

    public static DonationException versionConflict() {
        return new DonationException("DONATION_VERSION_CONFLICT",
                "Resource version has changed", HttpStatus.CONFLICT);
    }

    public static DonationException invalidReference() {
        return new DonationException("INVALID_DONATION_REFERENCE",
                "Donation reference is unavailable", HttpStatus.BAD_REQUEST);
    }

    public static DonationException unsupportedMediaType() {
        return new DonationException("INVALID_DONATION_CONTENT_TYPE",
                "JSON content type required", HttpStatus.UNSUPPORTED_MEDIA_TYPE);
    }

    public static DonationException bankPolicyUnavailable() {
        return new DonationException("DONATION_BANK_POLICY_UNAPPROVED", "Bank source policy is not approved", HttpStatus.CONFLICT);
    }

    public static DonationException proofUnavailable() {
        return new DonationException("DONATION_PROOF_UNAVAILABLE", "Donation proof storage is unavailable", HttpStatus.SERVICE_UNAVAILABLE);
    }

    public static DonationException commandConflict() {
        return new DonationException("DONATION_COMMAND_CONFLICT", "Command conflicts with a recorded operation", HttpStatus.CONFLICT);
    }
}

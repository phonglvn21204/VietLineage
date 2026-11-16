package com.company.project.module.donation.exception;

import com.company.project.common.exception.BusinessException;
import org.springframework.http.HttpStatus;

public class BankHubException extends BusinessException {
    private BankHubException(String code, String message, HttpStatus status) {
        super(code, message, status);
    }

    public static BankHubException unavailable() {
        return new BankHubException("DONATION_BANK_UNAVAILABLE", "Bank connection is unavailable",
                HttpStatus.SERVICE_UNAVAILABLE);
    }

    public static BankHubException linkRequired() {
        return new BankHubException("DONATION_BANK_LINK_REQUIRED", "A verified bank connection authorized by the current owner is required",
                HttpStatus.CONFLICT);
    }

    public static BankHubException conflict() {
        return new BankHubException("DONATION_BANK_LINK_CONFLICT", "Bank connection has changed or a link operation is pending",
                HttpStatus.CONFLICT);
    }
}

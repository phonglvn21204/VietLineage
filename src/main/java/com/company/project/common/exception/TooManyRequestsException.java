package com.company.project.common.exception;

import org.springframework.http.HttpStatus;

/**
 * Thrown when a caller exceeds a rate limit (OTP resend cooldown,
 * hourly send cap). Maps to 429.
 */
public class TooManyRequestsException extends BusinessException {

    public TooManyRequestsException(String message) {
        super("RATE_LIMITED", message, HttpStatus.TOO_MANY_REQUESTS);
    }
}


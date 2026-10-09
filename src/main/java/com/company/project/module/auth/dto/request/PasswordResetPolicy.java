package com.company.project.module.auth.dto.request;


/**
 * Single source of truth for the email-OTP password-reset flow limits.
 */
public final class PasswordResetPolicy {

    /**
     * OTP is 6 decimal digits.
     */
    public static final int OTP_LENGTH = 6;
    /**
     * OTP validity after issue.
     */
    public static final int OTP_EXPIRY_MINUTES = 5;
    /**
     * Minimum delay between two OTP sends to the same email.
     */
    public static final int RESEND_COOLDOWN_SECONDS = 60;
    /**
     * Max OTP sends per email per rolling hour (spam cap).
     */
    public static final int MAX_SENDS_PER_HOUR = 5;
    /**
     * Max wrong OTP guesses before the code is locked.
     */
    public static final int MAX_WRONG_ATTEMPTS = 5;
    /**
     * Entropy of the reset token handed out after OTP verification.
     */
    public static final int RESET_TOKEN_BYTES = 32;
    /**
     * Reset-token validity after issue.
     */
    public static final int RESET_TOKEN_EXPIRY_MINUTES = 10;

    private PasswordResetPolicy() {
    }
}


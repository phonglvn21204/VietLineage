package com.company.project.common.service.mail;


public interface MailService {
    /**
     * Sends the password-reset OTP to the given address.
     * Synchronous on purpose: callers keep it inside their transaction so a
     * delivery failure rolls the OTP row back instead of leaving a code the
     * user never received.
     */
    void sendPasswordResetOtp(String toEmail, String otp);

    /**
     * Sends the account-activation OTP to the address the user registered
     * with. Same synchronous contract as the reset flow: delivery failure
     * rolls the OTP row back.
     */
    void sendEmailVerificationOtp(String toEmail, String otp);
}


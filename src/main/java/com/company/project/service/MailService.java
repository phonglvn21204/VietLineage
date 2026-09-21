package com.company.project.service;

public interface MailService {
    /**
     * Sends the password-reset OTP to the given address.
     * Synchronous on purpose: callers keep it inside their transaction so a
     * delivery failure rolls the OTP row back instead of leaving a code the
     * user never received.
     */
    void sendPasswordResetOtp(String toEmail, String otp);
}

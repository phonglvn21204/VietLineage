package com.company.project.common.service.mail;


public interface MailService {
    /**
     * Queues a password-reset OTP. SMTP runs in the background after commit;
     * rollback cancels delivery. Queue rejection throws MailException before
     * commit, but an SMTP failure cannot roll back an accepted request.
     */
    void sendPasswordResetOtp(String toEmail, String otp);

    /**
     * Queues an account-activation OTP with the same after-commit behavior.
     * Accepted mail is held in memory and can be lost on an abrupt shutdown.
     */
    void sendEmailVerificationOtp(String toEmail, String otp);
}


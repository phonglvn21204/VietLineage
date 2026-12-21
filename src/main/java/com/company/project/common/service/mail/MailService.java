package com.company.project.common.service.mail;


public interface MailService {
    /**
     * Queues a password-reset OTP. Resend runs in the background after commit;
     * rollback cancels delivery. Queue rejection throws MailDeliveryException
     * before commit, but a provider failure cannot roll back an accepted request.
     */
    void sendPasswordResetOtp(String toEmail, String otp);

    /**
     * Queues an account-activation OTP with the same after-commit behavior.
     * Accepted mail is held in memory and can be lost on an abrupt shutdown.
     */
    void sendEmailVerificationOtp(String toEmail, String otp);

    /**
     * Queues a clan invitation email with the invite code and join link.
     */
    void sendClanInvitation(String toEmail, String clanName, String inviteCode);

    /** Queues a warning when an inactive clan owner's transfer enters its final waiting period. */
    void sendInactivityWarning(String toEmail, String clanName, int daysRemaining);
}


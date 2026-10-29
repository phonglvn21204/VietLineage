package com.company.project.common.service.mail.impl;

import com.company.project.common.service.mail.MailService;
import jakarta.mail.MessagingException;
import jakarta.mail.internet.MimeMessage;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.MailException;
import org.springframework.mail.MailSendException;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.nio.charset.StandardCharsets;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.concurrent.RejectedExecutionException;

/**
 * Gmail-SMTP mail sender. Never logs recipients, codes, or credentials.
 */
@Service
@Slf4j
class MailServiceImpl implements MailService {

    private final JavaMailSender mailSender;
    private final Executor taskExecutor;

    MailServiceImpl(JavaMailSender mailSender, @Qualifier("taskExecutor") Executor taskExecutor) {
        this.mailSender = mailSender;
        this.taskExecutor = taskExecutor;
    }

    @Value("${spring.mail.username:VietLineage}")
    private String from;

    private static String verifyPlainBody(String otp) {
        return """
                VietLineage - Verify Your Email
                
                Your verification code is: %s
                
                It is valid for 5 minutes. Enter it in the
                app to activate your account.
                
                If you did not register this account, please ignore this email.
                """.formatted(otp == null ? "" : otp);
    }

    private static String verifyHtmlBody(String otp) {
        return """
                <!doctype html>
                <html lang="vi">
                <head><meta charset="utf-8"></head>
                <body style="margin:0;padding:0;background-color:#f4f6f8;">
                  <div style="max-width:520px;margin:0 auto;padding:24px;font-family:Arial,Helvetica,sans-serif;">
                    <div style="background-color:#ffffff;border-radius:8px;padding:32px;text-align:center;">
                      <h1 style="color:#1a6b3c;margin:0 0 8px;">VietLineage</h1>
                      <p style="color:#555555;margin:0 0 24px;">Xác minh địa chỉ email</p>
                      <p style="color:#333333;margin:0 0 12px;">Mã xác minh của bạn là:</p>
                      <div style="font-size:32px;letter-spacing:8px;font-weight:bold;color:#1a1a1a;
                                  background-color:#f0f4f1;border-radius:6px;padding:16px 8px;margin:0 0 16px;">
                """
                + escape(otp)
                + """
                      </div>
                      <p style="color:#777777;font-size:14px;margin:0 0 8px;">
                        Mã có hiệu lực trong 5 phút. Nhập mã để kích hoạt tài khoản.</p>
                      <p style="color:#999999;font-size:13px;margin:0;">
                        Nếu bạn không đăng ký tài khoản này, vui lòng bỏ qua email này.</p>
                    </div>
                  </div>
                </body>
                </html>
                """;
    }

    private static String plainBody(String otp) {
        return """
                VietLineage - Password Reset Verification
                
                Your verification code is: %s
                
                It is valid for 5 minutes. Enter it in the
                app to continue resetting your password.
                
                If you did not request a password reset, please ignore this email.
                """.formatted(otp == null ? "" : otp);
    }

    private static String htmlBody(String otp) {
        return """
                <!doctype html>
                <html lang="vi">
                <head><meta charset="utf-8"></head>
                <body style="margin:0;padding:0;background-color:#f4f6f8;">
                  <div style="max-width:520px;margin:0 auto;padding:24px;font-family:Arial,Helvetica,sans-serif;">
                    <div style="background-color:#ffffff;border-radius:8px;padding:32px;text-align:center;">
                      <h1 style="color:#1a6b3c;margin:0 0 8px;">VietLineage</h1>
                      <p style="color:#555555;margin:0 0 24px;">Xác minh đặt lại mật khẩu</p>
                      <p style="color:#333333;margin:0 0 12px;">Mã xác minh của bạn là:</p>
                      <div style="font-size:32px;letter-spacing:8px;font-weight:bold;color:#1a1a1a;
                                  background-color:#f0f4f1;border-radius:6px;padding:16px 8px;margin:0 0 16px;">
                """
                + escape(otp)
                + """
                      </div>
                      <p style="color:#777777;font-size:14px;margin:0 0 8px;">
                        Mã có hiệu lực trong 5 phút.</p>
                      <p style="color:#999999;font-size:13px;margin:0;">
                        Nếu bạn không yêu cầu đặt lại mật khẩu, vui lòng bỏ qua email này.</p>
                    </div>
                  </div>
                </body>
                </html>
                """;
    }

    private static String escape(String value) {
        if (value == null) {
            return "";
        }
        return value.replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
                .replace("\"", "&quot;");
    }

    @Override
    public void sendPasswordResetOtp(String toEmail, String otp) {
        enqueueAfterCommit(() -> deliverPasswordResetOtp(toEmail, otp));
    }

    private void deliverPasswordResetOtp(String toEmail, String otp) {
        try {
            MimeMessage message = mailSender.createMimeMessage();
            MimeMessageHelper helper = new MimeMessageHelper(message, true,
                    StandardCharsets.UTF_8.name());
            helper.setFrom(from);
            helper.setTo(toEmail);
            helper.setSubject("VietLineage - Password Reset Verification");
            helper.setText(plainBody(otp), htmlBody(otp));
            mailSender.send(message);
            log.info("Password reset OTP sent");
        } catch (MessagingException | MailException e) {
            log.error("Failed to send password reset OTP");
            throw new MailSendException("Failed to deliver password reset email", e);
        }
    }

    @Override
    public void sendEmailVerificationOtp(String toEmail, String otp) {
        enqueueAfterCommit(() -> deliverEmailVerificationOtp(toEmail, otp));
    }

    private void deliverEmailVerificationOtp(String toEmail, String otp) {
        try {
            MimeMessage message = mailSender.createMimeMessage();
            MimeMessageHelper helper = new MimeMessageHelper(message, true,
                    StandardCharsets.UTF_8.name());
            helper.setFrom(from);
            helper.setTo(toEmail);
            helper.setSubject("VietLineage - Verify Your Email");
            helper.setText(verifyPlainBody(otp), verifyHtmlBody(otp));
            mailSender.send(message);
            log.info("Email verification OTP sent");
        } catch (MessagingException | MailException e) {
            log.error("Failed to send email verification OTP");
            throw new MailSendException("Failed to deliver verification email", e);
        }
    }

    private void enqueueAfterCommit(Runnable delivery) {
        CompletableFuture<Boolean> committed = new CompletableFuture<>();
        if (TransactionSynchronizationManager.isActualTransactionActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCompletion(int status) {
                    committed.complete(status == STATUS_COMMITTED);
                }
            });
        } else {
            committed.complete(true);
        }
        try {
            // Reserve queue capacity before commit so rejection can still roll back the OTP.
            // The worker waits only for the DB transaction, never the other way around.
            taskExecutor.execute(() -> {
                if (!committed.join()) {
                    return;
                }
                try {
                    delivery.run();
                } catch (MailException e) {
                    // SMTP details can contain the recipient; do not log the exception.
                    log.warn("OTP email delivery failed; request a new code to retry");
                }
            });
        } catch (RejectedExecutionException e) {
            throw new MailSendException("Email queue temporarily unavailable");
        }
        // shortcut: this queue is in memory; use a durable outbox if restart recovery is required.
    }
}


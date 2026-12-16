package com.company.project.common.service.mail.impl;

import com.company.project.common.service.mail.MailService;
import com.company.project.common.service.mail.MailDeliveryException;
import com.company.project.common.service.mail.ResendEmailClient;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.concurrent.RejectedExecutionException;

/**
 * Resend API mail sender. Never logs recipients, codes, or credentials.
 */
@Service
@Slf4j
class MailServiceImpl implements MailService {

    private final ResendEmailClient resendEmailClient;
    private final Executor taskExecutor;

    MailServiceImpl(ResendEmailClient resendEmailClient, @Qualifier("taskExecutor") Executor taskExecutor) {
        this.resendEmailClient = resendEmailClient;
        this.taskExecutor = taskExecutor;
    }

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
            resendEmailClient.send(toEmail, "VietLineage - Password Reset Verification",
                    plainBody(otp), htmlBody(otp));
            log.info("Password reset OTP sent");
        } catch (MailDeliveryException e) {
            log.error("Failed to send password reset OTP");
            throw e;
        }
    }

    @Override
    public void sendEmailVerificationOtp(String toEmail, String otp) {
        enqueueAfterCommit(() -> deliverEmailVerificationOtp(toEmail, otp));
    }

    private void deliverEmailVerificationOtp(String toEmail, String otp) {
        try {
            resendEmailClient.send(toEmail, "VietLineage - Verify Your Email",
                    verifyPlainBody(otp), verifyHtmlBody(otp));
            log.info("Email verification OTP sent");
        } catch (MailDeliveryException e) {
            log.error("Failed to send email verification OTP");
            throw e;
        }
    }

    @Override
    public void sendClanInvitation(String toEmail, String clanName, String inviteCode) {
        enqueueAfterCommit(() -> deliverClanInvitation(toEmail, clanName, inviteCode));
    }

    @Override
    public void sendInactivityWarning(String toEmail, String clanName, int daysRemaining) {
        enqueueAfterCommit(() -> deliverInactivityWarning(toEmail, clanName, daysRemaining));
    }

    private void deliverInactivityWarning(String toEmail, String clanName, int daysRemaining) {
        String safeName = clanName == null ? "dòng họ của bạn" : clanName;
        String plain = """
                VietLineage - Cảnh báo chuyển quyền quản lý

                Bạn đã không hoạt động trong thời gian đã thiết lập cho %s.
                Nếu bạn không đăng nhập hoặc thao tác trên ứng dụng, quyền chủ dòng họ có thể
                được chuyển cho người kế nhiệm sau ít nhất %d ngày kể từ cảnh báo này.

                Truy cập https://www.giaphaviet.site/succession để kiểm tra đề nghị.
                Nếu bạn vẫn đang quản lý, hãy đăng nhập và xác nhận hoạt động trước khi chuyển quyền.
                """.formatted(safeName, daysRemaining);
        String html = """
                <!doctype html><html lang="vi"><head><meta charset="utf-8"></head>
                <body style="font-family:Arial,Helvetica,sans-serif;color:#19342b;line-height:1.6">
                <h1>VietLineage</h1>
                <p>Cảnh báo chuyển quyền quản lý của %s.</p>
                <p>Nếu bạn tiếp tục không hoạt động, quyền chủ dòng họ có thể được chuyển cho
                người kế nhiệm sau ít nhất %d ngày kể từ cảnh báo này.</p>
                <p><a href="https://www.giaphaviet.site/succession">Kiểm tra đề nghị kế nhiệm</a></p>
                <p>Đăng nhập và xác nhận hoạt động trước khi chuyển quyền nếu bạn vẫn đang quản lý.</p>
                </body></html>
                """.formatted(escape(safeName), daysRemaining);
        try {
            resendEmailClient.send(toEmail, "VietLineage - Cảnh báo chuyển quyền quản lý", plain, html);
            log.info("Inactivity transfer warning email sent");
        } catch (MailDeliveryException e) {
            log.error("Failed to send inactivity transfer warning email");
            throw e;
        }
    }

    private void deliverClanInvitation(String toEmail, String clanName, String inviteCode) {
        try {
            resendEmailClient.send(toEmail, "VietLineage - Lời mời tham gia dòng họ",
                    invitationPlainBody(clanName, inviteCode), invitationHtmlBody(clanName, inviteCode));
            log.info("Clan invitation email sent");
        } catch (MailDeliveryException e) {
            log.error("Failed to send clan invitation email");
            throw e;
        }
    }

    private static String invitationPlainBody(String clanName, String inviteCode) {
        String safeClan = clanName == null ? "dòng họ" : clanName;
        String safeCode = inviteCode == null ? "" : inviteCode;
        return """
                VietLineage - Lời mời tham gia dòng họ
                
                Bạn được mời tham gia %s trên VietLineage.
                Mã mời của bạn là: %s
                
                Truy cập liên kết sau để xác nhận tham gia (hiệu lực 7 ngày):
                https://www.giaphaviet.site/join?code=%s
                """.formatted(safeClan, safeCode, safeCode);
    }

    private static String invitationHtmlBody(String clanName, String inviteCode) {
        String safeClan = escape(clanName == null ? "dòng họ" : clanName);
        String safeCode = escape(inviteCode == null ? "" : inviteCode);
        String joinUrl = "https://www.giaphaviet.site/join?code=" + safeCode;
        return """
                <!doctype html>
                <html lang="vi">
                <head><meta charset="utf-8"></head>
                <body style="margin:0;padding:0;background-color:#f4f6f8;">
                  <div style="max-width:520px;margin:0 auto;padding:24px;font-family:Arial,Helvetica,sans-serif;">
                    <div style="background-color:#ffffff;border-radius:8px;padding:32px;text-align:center;">
                      <h1 style="color:#1a6b3c;margin:0 0 8px;">VietLineage</h1>
                      <p style="color:#555555;margin:0 0 24px;">Lời mời tham gia %s</p>
                      <p style="color:#333333;margin:0 0 12px;">Mã mời của bạn là:</p>
                      <div style="font-size:24px;letter-spacing:4px;font-weight:bold;color:#1a1a1a;
                                  background-color:#f0f4f1;border-radius:6px;padding:14px 8px;margin:0 0 20px;">
                        %s
                      </div>
                      <a href="%s" style="display:inline-block;background-color:#1a6b3c;color:#ffffff;
                                          text-decoration:none;padding:12px 24px;border-radius:6px;font-weight:bold;">
                        Tham gia dòng họ
                      </a>
                      <p style="color:#777777;font-size:13px;margin:20px 0 0;">
                        Lời mời có hiệu lực trong 7 ngày.
                      </p>
                    </div>
                  </div>
                </body>
                </html>
                """.formatted(safeClan, safeCode, joinUrl);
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
            // Reserve queue capacity before commit so rejection can still roll back the request.
            // The worker waits only for the DB transaction, never the other way around.
            taskExecutor.execute(() -> {
                if (!committed.join()) {
                    return;
                }
                try {
                    delivery.run();
                } catch (MailDeliveryException e) {
                    // Provider details can contain the recipient; do not log the exception.
                    log.warn("Email delivery failed after commit");
                }
            });
        } catch (RejectedExecutionException e) {
            throw new MailDeliveryException("Email queue temporarily unavailable");
        }
        // shortcut: this queue is in memory; use a durable outbox if restart recovery is required.
    }
}


package com.company.project.common.service.mail.impl;

import com.company.project.common.service.mail.MailDeliveryException;
import com.company.project.common.service.mail.ResendEmailClient;
import java.util.concurrent.RejectedExecutionException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

@ExtendWith(MockitoExtension.class)
class MailServiceImplTest {

    @Mock
    private ResendEmailClient resendEmailClient;

    private MailServiceImpl service() {
        MailServiceImpl impl = new MailServiceImpl(resendEmailClient, Runnable::run);
        return impl;
    }

    @Test
    void sendPasswordResetOtp_includesCodeAndExpiryInBothFormats() {
        service().sendPasswordResetOtp("user@example.com", "123456");

        ArgumentCaptor<String> text = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<String> html = ArgumentCaptor.forClass(String.class);
        verify(resendEmailClient).send(eq("user@example.com"),
                eq("VietLineage - Password Reset Verification"), text.capture(), html.capture());
        assertThat(text.getValue()).contains("123456", "5 minutes").doesNotContain("<html");
        assertThat(html.getValue()).contains("123456", "5 phút", "<html");
    }

    @Test
    void sendEmailVerificationOtp_includesCodeAndExpiryInBothFormats() {
        service().sendEmailVerificationOtp("user@example.com", "654321");

        ArgumentCaptor<String> text = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<String> html = ArgumentCaptor.forClass(String.class);
        verify(resendEmailClient).send(eq("user@example.com"),
                eq("VietLineage - Verify Your Email"), text.capture(), html.capture());
        assertThat(text.getValue()).contains("654321", "5 minutes").doesNotContain("<html");
        assertThat(html.getValue()).contains("654321", "5 phút", "<html");
    }

    @Test
    void providerFailure_doesNotEscapeBackgroundTask() {
        doThrow(new MailDeliveryException("Resend unavailable"))
                .when(resendEmailClient).send(anyString(), anyString(), anyString(), anyString());

        assertThatCode(() -> service().sendPasswordResetOtp("user@example.com", "123456"))
                .doesNotThrowAnyException();
        verify(resendEmailClient).send(eq("user@example.com"), anyString(), anyString(), anyString());
    }

    @Test
    void queueRejection_isReportedToCaller() {
        MailServiceImpl service = new MailServiceImpl(resendEmailClient, task -> {
            throw new RejectedExecutionException("queue full");
        });
        assertThatThrownBy(() -> service.sendEmailVerificationOtp("user@example.com", "123456"))
                .isInstanceOf(MailDeliveryException.class)
                .hasMessage("Email queue temporarily unavailable");
        verifyNoInteractions(resendEmailClient);
    }

    @Test
    void invitationDefaultsMissingFieldsAndEscapesHtmlMetacharacters() {
        service().sendClanInvitation("user@example.com", null, null);
        ArgumentCaptor<String> text = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<String> html = ArgumentCaptor.forClass(String.class);
        verify(resendEmailClient).send(eq("user@example.com"), anyString(), text.capture(), html.capture());
        assertThat(text.getValue()).contains("dòng họ", "hiệu lực 7 ngày");
        assertThat(html.getValue()).contains("dòng họ").doesNotContain("null");
    }

    @Test
    void invitationHtmlEscapesUntrustedNamesAndCodes() {
        service().sendClanInvitation("user@example.com", "A&B<Clan>", "\"CODE\"");
        ArgumentCaptor<String> html = ArgumentCaptor.forClass(String.class);
        verify(resendEmailClient).send(eq("user@example.com"), anyString(), anyString(), html.capture());
        assertThat(html.getValue()).contains("A&amp;B&lt;Clan&gt;", "&quot;CODE&quot;")
                .doesNotContain("A&B<Clan>");
    }

    @Test
    void inactivityWarningIncludesSevenDaysAndEscapesClanName() {
        service().sendInactivityWarning("owner@example.com", "A&B<Clan>", 7);
        ArgumentCaptor<String> text = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<String> html = ArgumentCaptor.forClass(String.class);
        verify(resendEmailClient).send(eq("owner@example.com"),
                eq("VietLineage - Cảnh báo chuyển quyền quản lý"), text.capture(), html.capture());
        assertThat(text.getValue()).contains("A&B<Clan>", "7 ngày", "/succession");
        assertThat(html.getValue()).contains("A&amp;B&lt;Clan&gt;", "7 ngày", "/succession")
                .doesNotContain("A&B<Clan>");
    }

    @Test
    void nullOtpRemainsAnEmptyCodeInBothMailFormats() {
        service().sendEmailVerificationOtp("user@example.com", null);
        ArgumentCaptor<String> text = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<String> html = ArgumentCaptor.forClass(String.class);
        verify(resendEmailClient).send(eq("user@example.com"), anyString(), text.capture(), html.capture());
        assertThat(text.getValue()).contains("Your verification code is:");
        assertThat(html.getValue()).doesNotContain("null");
    }
}

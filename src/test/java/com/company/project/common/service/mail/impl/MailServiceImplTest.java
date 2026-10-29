package com.company.project.common.service.mail.impl;

import jakarta.mail.Session;
import jakarta.mail.internet.MimeMessage;
import jakarta.mail.internet.MimeMultipart;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;
import java.util.concurrent.RejectedExecutionException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mail.MailSendException;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.test.util.ReflectionTestUtils;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * {@link MailServiceImpl} against a mocked sender: no real Gmail is touched.
 */
@ExtendWith(MockitoExtension.class)
class MailServiceImplTest {

    @Mock
    private JavaMailSender mailSender;

    private MailServiceImpl service() {
        MailServiceImpl impl = new MailServiceImpl(mailSender, Runnable::run);
        ReflectionTestUtils.setField(impl, "from", "no-reply@vietlineage.test");
        return impl;
    }

    @Test
    void sendPasswordResetOtp_bothPartsContainCodeAndExpiry() throws Exception {
        MimeMessage mime = new MimeMessage(Session.getInstance(new Properties()));
        when(mailSender.createMimeMessage()).thenReturn(mime);

        service().sendPasswordResetOtp("user@example.com", "123456");

        ArgumentCaptor<MimeMessage> captor = ArgumentCaptor.forClass(MimeMessage.class);
        verify(mailSender).send(captor.capture());
        MimeMessage sent = captor.getValue();
        assertThat(sent.getSubject()).isEqualTo("VietLineage - Password Reset Verification");
        assertThat(sent.getAllRecipients()[0].toString()).isEqualTo("user@example.com");
        // setText(plain, htmlTemplate) nests: mixed -> related -> alternative
        // -> one plain + one html leaf. Collect leaves by instanceof, not by
        // the stale wrapper content-type headers.
        Object content = sent.getContent();
        assertThat(content).isInstanceOf(MimeMultipart.class);
        List<String> leaves = new ArrayList<>();
        collectLeafTexts((MimeMultipart) content, leaves);
        assertThat(leaves).hasSize(2);
        boolean plainOk = leaves.stream()
                .anyMatch(t -> t.contains("123456") && t.contains("5 minutes") && !t.contains("<html"));
        boolean htmlOk = leaves.stream()
                .anyMatch(t -> t.contains("123456") && t.contains("5 phút") && t.contains("<html"));
        assertThat(plainOk).as("plain-text part holds code + 5-minute expiry").isTrue();
        assertThat(htmlOk).as("html part holds code + 5-minute expiry").isTrue();
    }

    @Test
    void sendPasswordResetOtp_subjectRecipientAndCode() throws Exception {
        MimeMessage mime = new MimeMessage(Session.getInstance(new Properties()));
        when(mailSender.createMimeMessage()).thenReturn(mime);

        service().sendPasswordResetOtp("user@example.com", "123456");

        ArgumentCaptor<MimeMessage> captor = ArgumentCaptor.forClass(MimeMessage.class);
        verify(mailSender).send(captor.capture());
        MimeMessage sent = captor.getValue();
        assertThat(sent.getSubject()).isEqualTo("VietLineage - Password Reset Verification");
        assertThat(sent.getAllRecipients()[0].toString()).isEqualTo("user@example.com");
        StringBuilder all = new StringBuilder();
        collectText(sent.getContent(), all);
        assertThat(all.toString()).contains("123456");
        assertThat(all.toString()).contains("VietLineage");
    }

    @Test
    void sendEmailVerificationOtp_bothPartsContainCodeAndExpiry() throws Exception {
        MimeMessage mime = new MimeMessage(Session.getInstance(new Properties()));
        when(mailSender.createMimeMessage()).thenReturn(mime);

        service().sendEmailVerificationOtp("user@example.com", "654321");

        ArgumentCaptor<MimeMessage> captor = ArgumentCaptor.forClass(MimeMessage.class);
        verify(mailSender).send(captor.capture());
        MimeMessage sent = captor.getValue();
        assertThat(sent.getSubject()).isEqualTo("VietLineage - Verify Your Email");
        assertThat(sent.getAllRecipients()[0].toString()).isEqualTo("user@example.com");
        List<String> leaves = new ArrayList<>();
        collectLeafTexts((MimeMultipart) sent.getContent(), leaves);
        assertThat(leaves).hasSize(2);
        boolean plainOk = leaves.stream()
                .anyMatch(t -> t.contains("654321") && t.contains("5 minutes") && !t.contains("<html"));
        boolean htmlOk = leaves.stream()
                .anyMatch(t -> t.contains("654321") && t.contains("5 phút") && t.contains("<html"));
        assertThat(plainOk).as("plain-text part holds code + 5-minute expiry").isTrue();
        assertThat(htmlOk).as("html part holds code + 5-minute expiry").isTrue();
    }

    @Test
    void senderFailure_doesNotEscapeBackgroundTask() {
        MimeMessage mime = new MimeMessage(Session.getInstance(new Properties()));
        when(mailSender.createMimeMessage()).thenReturn(mime);
        doThrow(new MailSendException("smtp down"))
                .when(mailSender).send(any(MimeMessage.class));

        assertThatCode(() -> service().sendPasswordResetOtp("user@example.com", "123456"))
                .doesNotThrowAnyException();
        verify(mailSender).send(mime);
    }

    @Test
    void queueRejection_isReportedToCaller() {
        MailServiceImpl service = new MailServiceImpl(mailSender, task -> {
            throw new RejectedExecutionException("queue full");
        });
        assertThatThrownBy(() -> service.sendEmailVerificationOtp("user@example.com", "123456"))
                .isInstanceOf(MailSendException.class)
                .hasMessage("Email queue temporarily unavailable");
        verifyNoInteractions(mailSender);
    }

    private static void collectLeafTexts(MimeMultipart multipart, List<String> leaves) throws Exception {
        for (int i = 0; i < multipart.getCount(); i++) {
            var part = multipart.getBodyPart(i);
            Object leaf = part.getContent();
            if (leaf instanceof MimeMultipart nested) {
                collectLeafTexts(nested, leaves);
            } else if (leaf instanceof String text) {
                leaves.add(text);
            } else if (leaf instanceof InputStream in) {
                leaves.add(new String(in.readAllBytes(), StandardCharsets.UTF_8));
            }
        }
    }

    private static void collectText(Object content, StringBuilder out) throws Exception {
        if (content instanceof String text) {
            out.append(text);
        } else if (content instanceof MimeMultipart multipart) {
            for (int i = 0; i < multipart.getCount(); i++) {
                collectText(multipart.getBodyPart(i).getContent(), out);
            }
        }
    }
}


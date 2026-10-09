package com.company.project.module.auth.service.impl;

import com.company.project.common.exception.BadRequestException;
import com.company.project.common.exception.DuplicateResourceException;
import com.company.project.common.exception.ServiceUnavailableException;
import com.company.project.common.service.mail.MailService;
import com.company.project.module.auth.dto.request.SendPhoneOtpRequest;
import com.company.project.module.auth.dto.request.VerifyPhoneOtpRequest;
import com.company.project.module.auth.entity.PhoneVerificationRequest;
import com.company.project.module.auth.enums.PhoneVerificationStatus;
import com.company.project.module.auth.repository.PhoneVerificationRequestRepository;
import com.company.project.module.auth.service.AuthService;
import com.company.project.module.auth.service.PhoneVerificationService;
import com.company.project.module.auth.service.TwilioVerifyClient;
import com.company.project.module.user.dto.request.CreateUserRequest;
import com.company.project.module.user.entity.User;
import com.company.project.module.user.enums.UserStatus;
import com.company.project.module.user.repository.UserRepository;
import java.time.Instant;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.when;

@SpringBootTest(properties = "app.phone-verification.cooldown-seconds=0")
class PhoneVerificationTransactionIntegrationTest {

    @Autowired
    private PhoneVerificationService phoneVerificationService;

    @Autowired
    private AuthService authService;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private PhoneVerificationRequestRepository pvRequestRepository;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @MockBean
    private TwilioVerifyClient twilioVerifyClient;

    @MockBean
    private MailService mailService;

    private Long createUser() {
        CreateUserRequest request = new CreateUserRequest();
        request.setEmail("phone-tx-" + UUID.randomUUID() + "@x.com");
        request.setPassword("Password1");
        request.setFullName("Phone Tx User");
        return authService.register(request).getId();
    }

    private static SendPhoneOtpRequest sendRequest(String phone) {
        SendPhoneOtpRequest request = new SendPhoneOtpRequest();
        request.setPhone(phone);
        return request;
    }

    private static VerifyPhoneOtpRequest verifyRequest(String code) {
        VerifyPhoneOtpRequest request = new VerifyPhoneOtpRequest();
        request.setCode(code);
        return request;
    }

    private static String uniqueLocalPhone() {
        // Keep fixtures in a valid Vietnamese mobile prefix; random 09x included invalid 0992 numbers.
        return "091" + ThreadLocalRandom.current().nextInt(1_000_000, 10_000_000);
    }

    private static String normalized(String localPhone) {
        return "+84" + localPhone.substring(1);
    }

    @Test
    void sendOtp_successCommitsSentState() {
        Long userId = createUser();
        String phone = uniqueLocalPhone();

        phoneVerificationService.sendOtp(userId, sendRequest(phone));

        PhoneVerificationRequest pvr = pvRequestRepository.findByUserId(userId).orElseThrow();
        assertThat(pvr.getPendingPhone()).isEqualTo(normalized(phone));
        assertThat(pvr.getRequestId()).isNotBlank();
        assertThat(pvr.getStatus()).isEqualTo(PhoneVerificationStatus.SENT);
        assertThat(pvr.getSendCount()).isEqualTo(1);
    }

    @Test
    void sendOtp_failureCommitsFailedStateAndPreservesQuota() {
        Long userId = createUser();
        String phone = uniqueLocalPhone();
        doThrow(new ServiceUnavailableException("SMS down")).when(twilioVerifyClient).sendOtp(anyString());

        assertThatThrownBy(() -> phoneVerificationService.sendOtp(userId, sendRequest(phone)))
                .isInstanceOf(ServiceUnavailableException.class);

        PhoneVerificationRequest pvr = pvRequestRepository.findByUserId(userId).orElseThrow();
        assertThat(pvr.getPendingPhone()).isEqualTo(normalized(phone));
        assertThat(pvr.getStatus()).isEqualTo(PhoneVerificationStatus.FAILED);
        assertThat(pvr.getSendCount()).isEqualTo(1);
        assertThat(pvr.getWindowStart()).isNotNull();
    }

    @Test
    void verifyOtp_failedRequestCannotBeVerified() {
        Long userId = createUser();
        String phone = uniqueLocalPhone();
        doThrow(new ServiceUnavailableException("SMS down")).when(twilioVerifyClient).sendOtp(anyString());
        assertThatThrownBy(() -> phoneVerificationService.sendOtp(userId, sendRequest(phone)))
                .isInstanceOf(ServiceUnavailableException.class);

        assertThatThrownBy(() -> phoneVerificationService.verifyOtp(userId, verifyRequest("123456")))
                .isInstanceOf(BadRequestException.class)
                .hasMessage("No pending phone verification");
    }

    @Test
    void sendOtp_oldTwilioResponseCannotOverwriteNewerRequest() {
        Long userId = createUser();
        String oldPhone = uniqueLocalPhone();
        String newPhone = uniqueLocalPhone();
        AtomicBoolean nestedSendDone = new AtomicBoolean(false);
        doAnswer(invocation -> {
            if (nestedSendDone.compareAndSet(false, true)) {
                phoneVerificationService.sendOtp(userId, sendRequest(newPhone));
            }
            return null;
        }).when(twilioVerifyClient).sendOtp(normalized(oldPhone));

        phoneVerificationService.sendOtp(userId, sendRequest(oldPhone));

        PhoneVerificationRequest pvr = pvRequestRepository.findByUserId(userId).orElseThrow();
        assertThat(pvr.getPendingPhone()).isEqualTo(normalized(newPhone));
        assertThat(pvr.getStatus()).isEqualTo(PhoneVerificationStatus.SENT);
        assertThat(pvr.getSendCount()).isEqualTo(2);
    }

    @Test
    void verifyOtp_samePhoneTwoUsers_loserGets409AndOnlyOneOwnsPhone() {
        Long winnerId = createUser();
        Long loserId = createUser();
        String phone = uniqueLocalPhone();
        String normalizedPhone = normalized(phone);
        phoneVerificationService.sendOtp(winnerId, sendRequest(phone));
        phoneVerificationService.sendOtp(loserId, sendRequest(phone));
        when(twilioVerifyClient.checkOtp(normalizedPhone, "111111")).thenReturn(true);
        phoneVerificationService.verifyOtp(winnerId, verifyRequest("111111"));

        when(twilioVerifyClient.checkOtp(normalizedPhone, "222222")).thenReturn(true);

        assertThatThrownBy(() -> phoneVerificationService.verifyOtp(loserId, verifyRequest("222222")))
                .isInstanceOf(DuplicateResourceException.class)
                .hasMessageContaining("Phone number was verified by another account");

        assertThat(userRepository.findById(winnerId).orElseThrow().getVerifiedPhone()).isEqualTo(normalizedPhone);
        assertThat(userRepository.findById(loserId).orElseThrow().getVerifiedPhone()).isNull();
        assertThat(userRepository.findAll().stream()
                .filter(user -> normalizedPhone.equals(user.getVerifiedPhone()))
                .count()).isEqualTo(1);
    }

    @Test
    void sendOtp_quotaSurvivesFailureAndBlocksAfterHourlyCap() {
        Long userId = createUser();
        String phone = uniqueLocalPhone();
        doThrow(new ServiceUnavailableException("SMS down")).when(twilioVerifyClient).sendOtp(anyString());

        assertThatThrownBy(() -> phoneVerificationService.sendOtp(userId, sendRequest(phone)))
                .isInstanceOf(ServiceUnavailableException.class);

        PhoneVerificationRequest pvr = pvRequestRepository.findByUserId(userId).orElseThrow();
        pvr.setSentAt(Instant.now().minusSeconds(61));
        pvr.setSendCount(5);
        pvRequestRepository.saveAndFlush(pvr);
        Mockito.reset(twilioVerifyClient);

        assertThatThrownBy(() -> phoneVerificationService.sendOtp(userId, sendRequest(uniqueLocalPhone())))
                .hasMessageContaining("Too many verification attempts");
    }

    @Test
    void database_hasNamedVerifiedPhoneUniqueConstraint() {
        Integer count = jdbcTemplate.queryForObject("""
                select count(*)
                from information_schema.table_constraints
                where upper(table_name) = 'USERS'
                  and upper(constraint_name) = 'UK_USERS_VERIFIED_PHONE'
                  and constraint_type = 'UNIQUE'
                """, Integer.class);

        assertThat(count).isEqualTo(1);
    }

    @Test
    void database_rejectsDuplicateVerifiedPhoneWhenPrecheckBypassed() {
        String verifiedPhone = normalized(uniqueLocalPhone());
        User first = userRepository.saveAndFlush(User.builder()
                .email("db-phone-1-" + UUID.randomUUID() + "@x.com")
                .passwordHash("hash")
                .emailVerified(true)
                .phone(verifiedPhone)
                .phoneVerified(true)
                .verifiedPhone(verifiedPhone)
                .status(UserStatus.ACTIVE)
                .build());

        User second = User.builder()
                .email("db-phone-2-" + UUID.randomUUID() + "@x.com")
                .passwordHash("hash")
                .emailVerified(true)
                .phone(verifiedPhone)
                .phoneVerified(true)
                .verifiedPhone(verifiedPhone)
                .status(UserStatus.ACTIVE)
                .build();

        assertThatThrownBy(() -> userRepository.saveAndFlush(second))
                .isInstanceOf(DataIntegrityViolationException.class);

        assertThat(userRepository.findAll().stream()
                .filter(user -> verifiedPhone.equals(user.getVerifiedPhone()))
                .map(User::getId))
                .containsExactly(first.getId());
    }
}


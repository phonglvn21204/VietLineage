package com.company.project.module.auth.service.impl;

import com.company.project.common.exception.BadRequestException;
import com.company.project.common.exception.DuplicateResourceException;
import com.company.project.common.exception.ServiceUnavailableException;
import com.company.project.common.exception.TooManyRequestsException;
import com.company.project.common.exception.UnauthorizedException;
import com.company.project.module.auth.dto.request.SendPhoneOtpRequest;
import com.company.project.module.auth.dto.request.VerifyPhoneOtpRequest;
import com.company.project.module.auth.entity.PhoneVerificationRequest;
import com.company.project.module.auth.enums.PhoneVerificationStatus;
import com.company.project.module.auth.repository.PhoneVerificationRequestRepository;
import com.company.project.module.auth.service.PhoneNormalizer;
import com.company.project.module.auth.service.PhoneVerificationRateLimiter;
import com.company.project.module.auth.service.TwilioVerifyClient;
import com.company.project.module.user.entity.User;
import com.company.project.module.user.enums.UserStatus;
import com.company.project.module.user.repository.UserRepository;
import java.time.Instant;
import java.util.Optional;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.support.SimpleTransactionStatus;
import org.springframework.transaction.support.TransactionCallback;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PhoneVerificationServiceImplTest {

    @Mock
    private UserRepository userRepository;

    @Mock
    private PhoneVerificationRequestRepository pvRequestRepository;

    @Spy
    private PhoneNormalizer phoneNormalizer = new PhoneNormalizer();

    @Mock
    private TwilioVerifyClient twilioVerifyClient;

    @Mock
    private PhoneVerificationRateLimiter rateLimiter;

    @Mock
    private TransactionTemplate transactionTemplate;

    @InjectMocks
    private PhoneVerificationServiceImpl service;

    @BeforeEach
    @SuppressWarnings("unchecked")
    void injectProperties() {
        ReflectionTestUtils.setField(service, "cooldownSeconds", 60);
        ReflectionTestUtils.setField(service, "maxSendsPerHour", 5);

        lenient().when(transactionTemplate.execute(any())).thenAnswer(invocation -> {
            TransactionCallback<?> callback = invocation.getArgument(0);
            return callback.doInTransaction(new SimpleTransactionStatus());
        });
        lenient().doAnswer(invocation -> {
            Consumer<SimpleTransactionStatus> callback = invocation.getArgument(0);
            callback.accept(new SimpleTransactionStatus());
            return null;
        }).when(transactionTemplate).executeWithoutResult(any());
    }

    private static User activeUser(Long id) {
        return User.builder().id(id).email("u" + id + "@test.com")
                .status(UserStatus.ACTIVE).build();
    }

    private static SendPhoneOtpRequest sendRequest(String phone) {
        SendPhoneOtpRequest r = new SendPhoneOtpRequest();
        r.setPhone(phone);
        return r;
    }

    private static VerifyPhoneOtpRequest verifyRequest(String code) {
        VerifyPhoneOtpRequest r = new VerifyPhoneOtpRequest();
        r.setCode(code);
        return r;
    }

    private static PhoneVerificationRequest pvrFor(User user, String phone) {
        return PhoneVerificationRequest.builder()
                .user(user)
                .pendingPhone(phone)
                .requestId("mock-uuid")
                .status(PhoneVerificationStatus.SENT)
                .sentAt(Instant.now().minusSeconds(120)) // cooldown expired
                .sendCount(1)
                .windowStart(Instant.now().minusSeconds(120))
                .build();
    }

    @Test
    void tc03_validVietnameseLocalFormat_normalizedToE164() {
        User user = activeUser(1L);
        when(userRepository.findByIdAndStatus(1L, UserStatus.ACTIVE)).thenReturn(Optional.of(user));
        when(pvRequestRepository.findWithLockByUserId(1L)).thenReturn(Optional.empty());
        when(pvRequestRepository.save(any())).thenAnswer(i -> i.getArgument(0));

        service.sendOtp(1L, sendRequest("0912345678"));

        ArgumentCaptor<PhoneVerificationRequest> cap = ArgumentCaptor.forClass(PhoneVerificationRequest.class);
        verify(pvRequestRepository).save(cap.capture());
        assertThat(cap.getValue().getPendingPhone()).isEqualTo("+84912345678");
        assertThat(cap.getValue().getRequestId()).isNotNull();
        assertThat(cap.getValue().getStatus()).isEqualTo(PhoneVerificationStatus.RESERVED);

        verify(twilioVerifyClient).sendOtp("+84912345678");
    }

    @Test
    void tc03b_e164FormatAlreadyNormalized_noChange() {
        User user = activeUser(1L);
        when(userRepository.findByIdAndStatus(1L, UserStatus.ACTIVE)).thenReturn(Optional.of(user));
        when(pvRequestRepository.findWithLockByUserId(1L)).thenReturn(Optional.empty());
        when(pvRequestRepository.save(any())).thenAnswer(i -> i.getArgument(0));

        service.sendOtp(1L, sendRequest("+84912345678"));

        ArgumentCaptor<PhoneVerificationRequest> cap = ArgumentCaptor.forClass(PhoneVerificationRequest.class);
        verify(pvRequestRepository).save(cap.capture());
        assertThat(cap.getValue().getPendingPhone()).isEqualTo("+84912345678");
    }

    @Test
    void tc03c_localAndE164TreatAsSamePhone() {
        PhoneNormalizer normalizer = new PhoneNormalizer();
        assertThat(normalizer.normalize("0912345678")).isEqualTo(normalizer.normalize("+84912345678"));
    }

    @Test
    void tc04_invalidPhone_rejectedBeforeTwilio() {
        assertThatThrownBy(() -> service.sendOtp(1L, sendRequest("not-a-phone")))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("Invalid phone number");

        verifyNoInteractions(twilioVerifyClient);
        verifyNoInteractions(userRepository);
        verifyNoInteractions(pvRequestRepository);
    }

    @Test
    void tc04b_blankPhone_rejectedBeforeTwilio() {
        assertThatThrownBy(() -> service.sendOtp(1L, sendRequest("   ")))
                .isInstanceOf(BadRequestException.class);
        verifyNoInteractions(twilioVerifyClient);
    }

    @Test
    void tc04c_validUsNumber_rejectedBeforeTwilio() {
        assertThatThrownBy(() -> service.sendOtp(1L, sendRequest("+14155552671")))
                .isInstanceOf(BadRequestException.class)
                .hasMessage("Only Vietnamese phone numbers are supported");

        verifyNoInteractions(twilioVerifyClient);
        verifyNoInteractions(userRepository);
        verifyNoInteractions(pvRequestRepository);
    }

    @Test
    void tc04d_validUkNumber_rejectedBeforeTwilio() {
        assertThatThrownBy(() -> service.sendOtp(1L, sendRequest("+442071838750")))
                .isInstanceOf(BadRequestException.class)
                .hasMessage("Only Vietnamese phone numbers are supported");

        verifyNoInteractions(twilioVerifyClient);
        verifyNoInteractions(userRepository);
        verifyNoInteractions(pvRequestRepository);
    }

    @Test
    void tc05_sendSuccess_storesPendingState_notVerified() {
        User user = activeUser(1L);
        when(userRepository.findByIdAndStatus(1L, UserStatus.ACTIVE)).thenReturn(Optional.of(user));
        when(pvRequestRepository.findWithLockByUserId(1L)).thenReturn(Optional.empty());
        when(pvRequestRepository.save(any())).thenAnswer(i -> i.getArgument(0));

        service.sendOtp(1L, sendRequest("0912345678"));

        assertThat(user.isPhoneVerified()).isFalse();
        assertThat(user.getPhone()).isNull();

        ArgumentCaptor<PhoneVerificationRequest> cap = ArgumentCaptor.forClass(PhoneVerificationRequest.class);
        verify(pvRequestRepository).save(cap.capture());
        assertThat(cap.getValue().getPendingPhone()).isEqualTo("+84912345678");
        assertThat(cap.getValue().getSentAt()).isNotNull();

        verify(userRepository, never()).save(any());
    }

    @Test
    void tc06_twilioSendFailure_doesNotMarkVerified() {
        User user = activeUser(1L);
        ArgumentCaptor<PhoneVerificationRequest> cap = ArgumentCaptor.forClass(PhoneVerificationRequest.class);
        AtomicReference<PhoneVerificationRequest> savedRequest = new AtomicReference<>();
        AtomicInteger lockReads = new AtomicInteger();
        when(userRepository.findByIdAndStatus(1L, UserStatus.ACTIVE)).thenReturn(Optional.of(user));
        when(pvRequestRepository.save(any())).thenAnswer(i -> {
            PhoneVerificationRequest saved = i.getArgument(0);
            saved.setId(99L);
            savedRequest.set(saved);
            return saved;
        });
        when(pvRequestRepository.findWithLockByUserId(1L)).thenAnswer(invocation ->
                lockReads.getAndIncrement() == 0 ? Optional.empty() : Optional.ofNullable(savedRequest.get()));
        doThrow(new ServiceUnavailableException("SMS service temporarily unavailable"))
                .when(twilioVerifyClient).sendOtp(anyString());

        assertThatThrownBy(() -> service.sendOtp(1L, sendRequest("0912345678")))
                .isInstanceOf(ServiceUnavailableException.class);

        assertThat(user.isPhoneVerified()).isFalse();
        verify(pvRequestRepository, org.mockito.Mockito.times(2)).save(cap.capture());
        assertThat(cap.getAllValues().get(1).getStatus()).isEqualTo(PhoneVerificationStatus.FAILED);
        verify(userRepository, never()).save(any(User.class));
    }

    @Test
    void tc07_correctOtpApproved_verifiesAndBindsPhone() {
        User user = activeUser(1L);
        PhoneVerificationRequest pvr = pvrFor(user, "+84912345678");
        
        when(pvRequestRepository.findByUserId(1L)).thenReturn(Optional.of(pvr));
        when(pvRequestRepository.findWithLockByUserId(1L)).thenReturn(Optional.of(pvr));
        
        when(twilioVerifyClient.checkOtp("+84912345678", "123456")).thenReturn(true);
        when(userRepository.findByIdAndStatus(1L, UserStatus.ACTIVE)).thenReturn(Optional.of(user));
        when(userRepository.existsByVerifiedPhoneAndIdNot("+84912345678", 1L)).thenReturn(false);

        service.verifyOtp(1L, verifyRequest("123456"));

        assertThat(user.isPhoneVerified()).isTrue();
        assertThat(user.getPhone()).isEqualTo("+84912345678");
        assertThat(user.getVerifiedPhone()).isEqualTo("+84912345678");
        verify(userRepository).saveAndFlush(user);
        
        assertThat(pvr.getPendingPhone()).isNull();
        assertThat(pvr.getRequestId()).isNull();
        verify(pvRequestRepository).save(pvr);
    }

    @Test
    void sendOtp_twilioSuccess_marksMatchingRequestSent() {
        User user = activeUser(1L);
        ArgumentCaptor<PhoneVerificationRequest> cap = ArgumentCaptor.forClass(PhoneVerificationRequest.class);
        AtomicReference<PhoneVerificationRequest> savedRequest = new AtomicReference<>();
        AtomicInteger lockReads = new AtomicInteger();
        when(userRepository.findByIdAndStatus(1L, UserStatus.ACTIVE)).thenReturn(Optional.of(user));
        when(pvRequestRepository.save(any())).thenAnswer(i -> {
            PhoneVerificationRequest saved = i.getArgument(0);
            savedRequest.set(saved);
            return saved;
        });
        when(pvRequestRepository.findWithLockByUserId(1L)).thenAnswer(invocation ->
                lockReads.getAndIncrement() == 0 ? Optional.empty() : Optional.ofNullable(savedRequest.get()));

        service.sendOtp(1L, sendRequest("0912345678"));

        verify(pvRequestRepository, org.mockito.Mockito.times(2)).save(cap.capture());
        assertThat(cap.getAllValues().get(1).getStatus()).isEqualTo(PhoneVerificationStatus.SENT);
    }

    @Test
    void verifyOtp_reservedRequestRejectedBeforeTwilio() {
        User user = activeUser(1L);
        PhoneVerificationRequest pvr = pvrFor(user, "+84912345678");
        pvr.setStatus(PhoneVerificationStatus.RESERVED);
        when(pvRequestRepository.findByUserId(1L)).thenReturn(Optional.of(pvr));

        assertThatThrownBy(() -> service.verifyOtp(1L, verifyRequest("123456")))
                .isInstanceOf(BadRequestException.class)
                .hasMessage("No pending phone verification");

        verifyNoInteractions(twilioVerifyClient);
    }

    @Test
    void verifyOtp_failedRequestRejectedBeforeTwilio() {
        User user = activeUser(1L);
        PhoneVerificationRequest pvr = pvrFor(user, "+84912345678");
        pvr.setStatus(PhoneVerificationStatus.FAILED);
        when(pvRequestRepository.findByUserId(1L)).thenReturn(Optional.of(pvr));

        assertThatThrownBy(() -> service.verifyOtp(1L, verifyRequest("123456")))
                .isInstanceOf(BadRequestException.class)
                .hasMessage("No pending phone verification");

        verifyNoInteractions(twilioVerifyClient);
    }

    @Test
    void tc08_wrongOtp_doesNotVerifyPhone() {
        User user = activeUser(1L);
        PhoneVerificationRequest pvr = pvrFor(user, "+84912345678");
        when(pvRequestRepository.findByUserId(1L)).thenReturn(Optional.of(pvr));
        when(twilioVerifyClient.checkOtp("+84912345678", "000000")).thenReturn(false);

        assertThatThrownBy(() -> service.verifyOtp(1L, verifyRequest("000000")))
                .isInstanceOf(BadRequestException.class)
                .hasMessage("Invalid or expired verification code");

        assertThat(user.isPhoneVerified()).isFalse();
        verify(userRepository, never()).save(any());
        verify(pvRequestRepository, never()).deleteByUser_Id(anyLong());
    }

    @Test
    void tc09_expiredOtp_twilioReturnsFalse_doesNotVerify() {
        User user = activeUser(1L);
        PhoneVerificationRequest pvr = pvrFor(user, "+84912345678");
        when(pvRequestRepository.findByUserId(1L)).thenReturn(Optional.of(pvr));
        when(twilioVerifyClient.checkOtp("+84912345678", "123456")).thenReturn(false);

        assertThatThrownBy(() -> service.verifyOtp(1L, verifyRequest("123456")))
                .isInstanceOf(BadRequestException.class);

        assertThat(user.isPhoneVerified()).isFalse();
    }

    @Test
    void tc10_verifyWithNoPendingState_rejected() {
        when(pvRequestRepository.findByUserId(1L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.verifyOtp(1L, verifyRequest("123456")))
                .isInstanceOf(BadRequestException.class)
                .hasMessage("No pending phone verification");

        verifyNoInteractions(twilioVerifyClient);
        verifyNoInteractions(userRepository);
    }

    @Test
    void tc11_alreadyVerifiedSamePhone_sendOtpIsIdempotent() {
        User user = activeUser(1L);
        user.setPhone("+84912345678");
        user.setVerifiedPhone("+84912345678");
        user.setPhoneVerified(true);

        when(userRepository.findByIdAndStatus(1L, UserStatus.ACTIVE)).thenReturn(Optional.of(user));

        service.sendOtp(1L, sendRequest("0912345678"));

        verifyNoInteractions(twilioVerifyClient);
        verify(pvRequestRepository, never()).save(any());
    }

    @Test
    void tc12_existingVerifiedPhonePreserved_whenTwilioFails() {
        User user = activeUser(1L);
        user.setPhone("+84911111111");
        user.setVerifiedPhone("+84911111111");
        user.setPhoneVerified(true);

        when(userRepository.findByIdAndStatus(1L, UserStatus.ACTIVE)).thenReturn(Optional.of(user));
        when(pvRequestRepository.findWithLockByUserId(1L)).thenReturn(Optional.empty());
        when(pvRequestRepository.save(any())).thenAnswer(i -> i.getArgument(0));
        doThrow(new ServiceUnavailableException("SMS down"))
                .when(twilioVerifyClient).sendOtp(anyString());

        assertThatThrownBy(() -> service.sendOtp(1L, sendRequest("0912345678")))
                .isInstanceOf(ServiceUnavailableException.class);

        assertThat(user.getPhone()).isEqualTo("+84911111111");
        assertThat(user.isPhoneVerified()).isTrue();
    }

    @Test
    void tc13_anotherUserAlreadyOwnsPhone_409() {
        User user = activeUser(2L);
        when(userRepository.findByIdAndStatus(2L, UserStatus.ACTIVE)).thenReturn(Optional.of(user));
        when(userRepository.existsByVerifiedPhoneAndIdNot("+84912345678", 2L)).thenReturn(true);

        assertThatThrownBy(() -> service.sendOtp(2L, sendRequest("0912345678")))
                .isInstanceOf(DuplicateResourceException.class)
                .hasMessageContaining("Phone number already registered");

        verifyNoInteractions(twilioVerifyClient);
        verify(pvRequestRepository, never()).save(any());
    }

    @Test
    void tc13b_toctouRaceInCommit_secondUserCaughtByConflictCheck() {
        User user = activeUser(2L);
        PhoneVerificationRequest pvr = pvrFor(user, "+84912345678");
        when(pvRequestRepository.findByUserId(2L)).thenReturn(Optional.of(pvr));
        when(twilioVerifyClient.checkOtp("+84912345678", "123456")).thenReturn(true);
        when(userRepository.findByIdAndStatus(2L, UserStatus.ACTIVE)).thenReturn(Optional.of(user));
        when(pvRequestRepository.findWithLockByUserId(2L)).thenReturn(Optional.of(pvr));
        when(userRepository.existsByVerifiedPhoneAndIdNot("+84912345678", 2L)).thenReturn(true);

        assertThatThrownBy(() -> service.verifyOtp(2L, verifyRequest("123456")))
                .isInstanceOf(DuplicateResourceException.class)
                .hasMessageContaining("Phone number was verified by another account");

        assertThat(user.isPhoneVerified()).isFalse();
        verify(userRepository, never()).saveAndFlush(any());
    }

    @Test
    void commitVerification_verifiedPhoneUniqueViolationTranslatedOutsideTransaction() {
        User user = activeUser(2L);
        PhoneVerificationRequest pvr = pvrFor(user, "+84912345678");
        when(pvRequestRepository.findByUserId(2L)).thenReturn(Optional.of(pvr));
        when(twilioVerifyClient.checkOtp("+84912345678", "123456")).thenReturn(true);
        when(userRepository.findByIdAndStatus(2L, UserStatus.ACTIVE)).thenReturn(Optional.of(user));
        when(pvRequestRepository.findWithLockByUserId(2L)).thenReturn(Optional.of(pvr));
        when(userRepository.existsByVerifiedPhoneAndIdNot("+84912345678", 2L)).thenReturn(false);
        when(userRepository.saveAndFlush(user))
                .thenThrow(new DataIntegrityViolationException(
                        "Unique index or primary key violation: uk_users_verified_phone"));

        assertThatThrownBy(() -> service.verifyOtp(2L, verifyRequest("123456")))
                .isInstanceOf(DuplicateResourceException.class)
                .hasMessageContaining("Phone number was verified by another account");

        verify(pvRequestRepository, never()).save(pvr);
    }

    @Test
    void commitVerification_unrelatedDatabaseFailureIsNotMislabeledAsPhoneConflict() {
        User user = activeUser(2L);
        PhoneVerificationRequest pvr = pvrFor(user, "+84912345678");
        when(pvRequestRepository.findByUserId(2L)).thenReturn(Optional.of(pvr));
        when(twilioVerifyClient.checkOtp("+84912345678", "123456")).thenReturn(true);
        when(userRepository.findByIdAndStatus(2L, UserStatus.ACTIVE)).thenReturn(Optional.of(user));
        when(pvRequestRepository.findWithLockByUserId(2L)).thenReturn(Optional.of(pvr));
        when(userRepository.existsByVerifiedPhoneAndIdNot("+84912345678", 2L)).thenReturn(false);
        when(userRepository.saveAndFlush(user))
                .thenThrow(new DataIntegrityViolationException("foreign key violation"));

        assertThatThrownBy(() -> service.verifyOtp(2L, verifyRequest("123456")))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("foreign key violation");
    }

    @Test
    void commitVerification_unrelatedUniqueViolationIsNotMislabeledAsPhoneConflict() {
        User user = activeUser(2L);
        PhoneVerificationRequest pvr = pvrFor(user, "+84912345678");
        when(pvRequestRepository.findByUserId(2L)).thenReturn(Optional.of(pvr));
        when(twilioVerifyClient.checkOtp("+84912345678", "123456")).thenReturn(true);
        when(userRepository.findByIdAndStatus(2L, UserStatus.ACTIVE)).thenReturn(Optional.of(user));
        when(pvRequestRepository.findWithLockByUserId(2L)).thenReturn(Optional.of(pvr));
        when(userRepository.existsByVerifiedPhoneAndIdNot("+84912345678", 2L)).thenReturn(false);
        when(userRepository.saveAndFlush(user))
                .thenThrow(new DataIntegrityViolationException(
                        "SQLState 23505: Unique index or primary key violation: uk_users_email"));

        assertThatThrownBy(() -> service.verifyOtp(2L, verifyRequest("123456")))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("uk_users_email");
    }

    @Test
    void tc14_concurrentSendsFromSameUser_onlyOneSucceeds() throws Exception {
        User user = activeUser(1L);
        AtomicReference<PhoneVerificationRequest> stored = new AtomicReference<>();
        CountDownLatch firstReserved = new CountDownLatch(1);
        CountDownLatch releaseTwilio = new CountDownLatch(1);
        AtomicInteger successes = new AtomicInteger();
        AtomicInteger throttled = new AtomicInteger();
        ExecutorService pool = Executors.newFixedThreadPool(2);

        when(userRepository.findByIdAndStatus(1L, UserStatus.ACTIVE)).thenReturn(Optional.of(user));
        when(pvRequestRepository.findWithLockByUserId(1L)).thenAnswer(invocation -> Optional.ofNullable(stored.get()));
        when(pvRequestRepository.save(any())).thenAnswer(invocation -> {
            PhoneVerificationRequest saved = invocation.getArgument(0);
            stored.set(saved);
            firstReserved.countDown();
            return saved;
        });
        doAnswer(invocation -> {
            firstReserved.countDown();
            releaseTwilio.await();
            return null;
        }).when(twilioVerifyClient).sendOtp(anyString());

        Future<?> first = pool.submit(() -> {
            try {
                service.sendOtp(1L, sendRequest("0912345678"));
                successes.incrementAndGet();
            } catch (TooManyRequestsException ex) {
                throttled.incrementAndGet();
            }
        });
        firstReserved.await();
        Future<?> second = pool.submit(() -> {
            try {
                service.sendOtp(1L, sendRequest("0912345678"));
                successes.incrementAndGet();
            } catch (TooManyRequestsException ex) {
                throttled.incrementAndGet();
            }
        });
        second.get();
        releaseTwilio.countDown();
        first.get();
        pool.shutdown();

        assertThat(successes.get()).isEqualTo(1);
        assertThat(throttled.get()).isEqualTo(1);
    }

    @Test
    void tc15_cooldown_secondSendWithin60s_rejected() {
        User user = activeUser(1L);
        PhoneVerificationRequest pvr = PhoneVerificationRequest.builder()
                .user(user)
                .pendingPhone("+84912345678")
                .sentAt(Instant.now().minusSeconds(30)) // within cooldown
                .sendCount(1)
                .windowStart(Instant.now().minusSeconds(30))
                .build();
        when(userRepository.findByIdAndStatus(1L, UserStatus.ACTIVE)).thenReturn(Optional.of(user));
        when(pvRequestRepository.findWithLockByUserId(1L)).thenReturn(Optional.of(pvr));

        assertThatThrownBy(() -> service.sendOtp(1L, sendRequest("0912345678")))
                .isInstanceOf(TooManyRequestsException.class)
                .hasMessageContaining("Please wait");

        verifyNoInteractions(twilioVerifyClient);
        verify(pvRequestRepository, never()).save(any());
    }

    @Test
    void tc15b_cooldownExpired_secondSendSucceeds() {
        User user = activeUser(1L);
        PhoneVerificationRequest pvr = PhoneVerificationRequest.builder()
                .user(user)
                .pendingPhone("+84912345678")
                .sentAt(Instant.now().minusSeconds(90))
                .sendCount(1)
                .windowStart(Instant.now().minusSeconds(90))
                .build();
        when(userRepository.findByIdAndStatus(1L, UserStatus.ACTIVE)).thenReturn(Optional.of(user));
        when(pvRequestRepository.findWithLockByUserId(1L)).thenReturn(Optional.of(pvr));
        when(pvRequestRepository.save(any())).thenAnswer(i -> i.getArgument(0));

        service.sendOtp(1L, sendRequest("0912345678"));

        verify(twilioVerifyClient).sendOtp("+84912345678");
        verify(pvRequestRepository, org.mockito.Mockito.times(2)).save(any(PhoneVerificationRequest.class));
    }

    @Test
    void tc15c_hourlyCap_reachedMaxSends_rejected() {
        User user = activeUser(1L);
        PhoneVerificationRequest pvr = PhoneVerificationRequest.builder()
                .user(user)
                .pendingPhone("+84912345678")
                .sentAt(Instant.now().minusSeconds(120))
                .sendCount(5)
                .windowStart(Instant.now().minusSeconds(120))
                .build();
        when(userRepository.findByIdAndStatus(1L, UserStatus.ACTIVE)).thenReturn(Optional.of(user));
        when(pvRequestRepository.findWithLockByUserId(1L)).thenReturn(Optional.of(pvr));

        assertThatThrownBy(() -> service.sendOtp(1L, sendRequest("0912345678")))
                .isInstanceOf(TooManyRequestsException.class)
                .hasMessageContaining("Too many verification attempts");

        verifyNoInteractions(twilioVerifyClient);
    }

    @Test
    void tc15d_hourlyCap_windowExpired_resetsCount() {
        User user = activeUser(1L);
        PhoneVerificationRequest pvr = PhoneVerificationRequest.builder()
                .user(user)
                .pendingPhone("+84912345678")
                .sentAt(Instant.now().minusSeconds(3700))
                .sendCount(5)
                .windowStart(Instant.now().minusSeconds(3700))
                .build();
        when(userRepository.findByIdAndStatus(1L, UserStatus.ACTIVE)).thenReturn(Optional.of(user));
        when(pvRequestRepository.findWithLockByUserId(1L)).thenReturn(Optional.of(pvr));
        when(pvRequestRepository.save(any())).thenAnswer(i -> i.getArgument(0));

        service.sendOtp(1L, sendRequest("0912345678"));

        verify(twilioVerifyClient).sendOtp("+84912345678");
    }

    @Test
    void tc16_missingTwilioConfig_sendOtp_returns503() {
        User user = activeUser(1L);
        when(userRepository.findByIdAndStatus(1L, UserStatus.ACTIVE)).thenReturn(Optional.of(user));
        when(pvRequestRepository.findWithLockByUserId(1L)).thenReturn(Optional.empty());
        when(pvRequestRepository.save(any())).thenAnswer(i -> i.getArgument(0));
        doThrow(new ServiceUnavailableException("SMS service not configured"))
                .when(twilioVerifyClient).sendOtp(anyString());

        assertThatThrownBy(() -> service.sendOtp(1L, sendRequest("0912345678")))
                .isInstanceOf(ServiceUnavailableException.class)
                .hasMessageContaining("SMS service");

        assertThat(user.isPhoneVerified()).isFalse();
    }

    @Test
    void tc16b_missingTwilioConfig_verifyOtp_returns503() {
        User user = activeUser(1L);
        PhoneVerificationRequest pvr = pvrFor(user, "+84912345678");
        when(pvRequestRepository.findByUserId(1L)).thenReturn(Optional.of(pvr));
        doThrow(new ServiceUnavailableException("SMS service not configured"))
                .when(twilioVerifyClient).checkOtp(anyString(), anyString());

        assertThatThrownBy(() -> service.verifyOtp(1L, verifyRequest("123456")))
                .isInstanceOf(ServiceUnavailableException.class);

        assertThat(user.isPhoneVerified()).isFalse();
        verify(userRepository, never()).save(any());
    }

    @Test
    void tc01_inactiveUser_sendOtp_rejected() {
        when(userRepository.findByIdAndStatus(1L, UserStatus.ACTIVE)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.sendOtp(1L, sendRequest("0912345678")))
                .isInstanceOf(UnauthorizedException.class);
        verifyNoInteractions(twilioVerifyClient);
    }

    @Test
    void tc17_sendOtpDoesNotTouchEmailVerification() {
        User user = activeUser(1L);
        user.setPhoneVerified(false);

        when(userRepository.findByIdAndStatus(1L, UserStatus.ACTIVE)).thenReturn(Optional.of(user));
        when(pvRequestRepository.findWithLockByUserId(1L)).thenReturn(Optional.empty());
        when(pvRequestRepository.save(any())).thenAnswer(i -> i.getArgument(0));

        service.sendOtp(1L, sendRequest("0912345678"));

        assertThat(user.isEmailVerified()).isFalse();
        verify(userRepository, never()).save(any());
    }

    @Test
    void tc17b_verifyOtpDoesNotTouchEmailVerification() {
        User user = activeUser(1L);
        user.setEmailVerified(false);
        PhoneVerificationRequest pvr = pvrFor(user, "+84912345678");

        when(pvRequestRepository.findByUserId(1L)).thenReturn(Optional.of(pvr));
        when(pvRequestRepository.findWithLockByUserId(1L)).thenReturn(Optional.of(pvr));
        when(twilioVerifyClient.checkOtp("+84912345678", "123456")).thenReturn(true);
        when(userRepository.findByIdAndStatus(1L, UserStatus.ACTIVE)).thenReturn(Optional.of(user));
        when(userRepository.existsByVerifiedPhoneAndIdNot("+84912345678", 1L)).thenReturn(false);

        service.verifyOtp(1L, verifyRequest("123456"));

        assertThat(user.isEmailVerified()).isFalse();
        assertThat(user.isPhoneVerified()).isTrue();
    }

    @Test
    void verifyOtp_transactionInactiveDuringTwilioCall() {
        User user = activeUser(1L);
        PhoneVerificationRequest pvr = pvrFor(user, "+84912345678");
        
        when(pvRequestRepository.findByUserId(1L)).thenReturn(Optional.of(pvr));
        when(pvRequestRepository.findWithLockByUserId(1L)).thenReturn(Optional.of(pvr));
        
        doAnswer(invocation -> {
            assertThat(TransactionSynchronizationManager.isActualTransactionActive())
                .as("Transaction should NOT be active during Twilio call")
                .isFalse();
            return true;
        }).when(twilioVerifyClient).checkOtp(anyString(), anyString());

        when(userRepository.findByIdAndStatus(1L, UserStatus.ACTIVE)).thenReturn(Optional.of(user));
        when(userRepository.existsByVerifiedPhoneAndIdNot(anyString(), anyLong())).thenReturn(false);

        service.verifyOtp(1L, verifyRequest("123456"));
    }
}


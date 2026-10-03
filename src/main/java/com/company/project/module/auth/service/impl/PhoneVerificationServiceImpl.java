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
import com.company.project.module.auth.service.PhoneVerificationService;
import com.company.project.module.auth.service.TwilioVerifyClient;
import com.company.project.module.user.entity.User;
import com.company.project.module.user.enums.UserStatus;
import com.company.project.module.user.repository.UserRepository;
import java.sql.SQLException;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

@Service
@RequiredArgsConstructor
@Slf4j
class PhoneVerificationServiceImpl implements PhoneVerificationService {
    private static final String VERIFIED_PHONE_UNIQUE_CONSTRAINT = "uk_users_verified_phone";
    private static final String UNIQUE_VIOLATION_SQL_STATE = "23505";


    private final UserRepository userRepository;
    private final PhoneVerificationRequestRepository pvRequestRepository;
    private final PhoneNormalizer phoneNormalizer;
    private final TwilioVerifyClient twilioVerifyClient;
    private final PhoneVerificationRateLimiter rateLimiter;
    private final TransactionTemplate transactionTemplate;

    @Value("${app.phone-verification.cooldown-seconds:60}")
    private int cooldownSeconds;

    @Value("${app.phone-verification.max-sends-per-hour:5}")
    private int maxSendsPerHour;

    private record SendReservation(String requestId, String normalizedPhone, boolean alreadyVerified) {}

    @Override
    public void sendOtp(Long userId, SendPhoneOtpRequest request) {
        rateLimiter.check();
        String normalizedPhone = phoneNormalizer.normalize(request.getPhone());

        SendReservation reservation = transactionTemplate.execute(status -> reserveSend(userId, normalizedPhone));

        if (reservation.alreadyVerified()) {
            return;
        }

        try {
            log.debug("Sending Twilio Verify OTP to region prefix for user {}", userId);
            twilioVerifyClient.sendOtp(normalizedPhone);
        } catch (RuntimeException ex) {
            transactionTemplate.executeWithoutResult(status ->
                    finalizeSend(userId, reservation.requestId(), PhoneVerificationStatus.FAILED));
            log.warn("Twilio failed to send OTP for user {}. Cooldown remains active.", userId);
            throw ex;
        }

        transactionTemplate.executeWithoutResult(status ->
                finalizeSend(userId, reservation.requestId(), PhoneVerificationStatus.SENT));
        log.info("Phone OTP sent successfully for user {}", userId);
    }

    private SendReservation reserveSend(Long userId, String normalizedPhone) {
        User user = userRepository.findByIdAndStatus(userId, UserStatus.ACTIVE)
                .orElseThrow(() -> new UnauthorizedException("Account is not active"));

        if (user.isPhoneVerified() && normalizedPhone.equals(user.getVerifiedPhone())) {
            log.debug("Phone already verified for user {}", userId);
            return new SendReservation(null, normalizedPhone, true);
        }

        if (userRepository.existsByVerifiedPhoneAndIdNot(normalizedPhone, userId)) {
            throw new DuplicateResourceException("Phone number already registered");
        }

        PhoneVerificationRequest pvr = pvRequestRepository.findWithLockByUserId(userId).orElse(null);
        Instant now = Instant.now();

        if (pvr != null && pvr.getSentAt() != null) {
            long secondsSinceLast = now.getEpochSecond() - pvr.getSentAt().getEpochSecond();
            if (secondsSinceLast < cooldownSeconds) {
                throw new TooManyRequestsException("Please wait before requesting another verification code");
            }
        }

        if (pvr != null) {
            if (pvr.getWindowStart() != null && now.getEpochSecond() - pvr.getWindowStart().getEpochSecond() >= 3600) {
                pvr.setSendCount(0);
                pvr.setWindowStart(now);
            }
            if (pvr.getSendCount() >= maxSendsPerHour) {
                throw new TooManyRequestsException("Too many verification attempts, please try again later");
            }
        }

        String newRequestId = UUID.randomUUID().toString();

        if (pvr == null) {
            pvr = PhoneVerificationRequest.builder()
                    .user(user)
                    .pendingPhone(normalizedPhone)
                    .requestId(newRequestId)
                    .status(PhoneVerificationStatus.RESERVED)
                    .sentAt(now)
                    .sendCount(1)
                    .windowStart(now)
                    .build();
        } else {
            pvr.setPendingPhone(normalizedPhone);
            pvr.setRequestId(newRequestId);
            pvr.setStatus(PhoneVerificationStatus.RESERVED);
            pvr.setSentAt(now);
            pvr.setSendCount(pvr.getSendCount() + 1);
            if (pvr.getWindowStart() == null) {
                pvr.setWindowStart(now);
            }
        }
        pvRequestRepository.save(pvr);

        return new SendReservation(newRequestId, normalizedPhone, false);
    }

    private void finalizeSend(Long userId, String requestId, PhoneVerificationStatus finalStatus) {
        PhoneVerificationRequest pvr = pvRequestRepository.findWithLockByUserId(userId)
                .orElse(null);
        if (pvr == null || !Objects.equals(pvr.getRequestId(), requestId)) {
            log.debug("Skipping stale Twilio send finalization for user {}", userId);
            return;
        }
        pvr.setStatus(finalStatus);
        pvRequestRepository.save(pvr);
    }

    private record PendingSnapshot(String phone, String requestId) {}

    @Override
    public void verifyOtp(Long userId, VerifyPhoneOtpRequest request) {
        PendingSnapshot snapshot = transactionTemplate.execute(status -> {
            PhoneVerificationRequest pvr = pvRequestRepository.findByUserId(userId)
                    .orElseThrow(() -> new BadRequestException("No pending phone verification"));
            
            if (pvr.getPendingPhone() == null || pvr.getRequestId() == null) {
                throw new BadRequestException("No pending phone verification");
            }
            if (pvr.getStatus() != PhoneVerificationStatus.SENT) {
                throw new BadRequestException("No pending phone verification");
            }
            return new PendingSnapshot(pvr.getPendingPhone(), pvr.getRequestId());
        });

        boolean approved;
        try {
            approved = twilioVerifyClient.checkOtp(snapshot.phone(), request.getCode());
        } catch (ServiceUnavailableException e) {
            throw e;
        }

        if (!approved) {
            throw new BadRequestException("Invalid or expired verification code");
        }

        try {
            transactionTemplate.executeWithoutResult(status ->
                commitVerification(userId, snapshot.requestId(), snapshot.phone())
            );
        } catch (DataIntegrityViolationException ex) {
            if (isVerifiedPhoneUniqueViolation(ex)) {
                throw new DuplicateResourceException("Phone number was verified by another account");
            }
            throw ex;
        }
    }

    private void commitVerification(Long userId, String snapshotRequestId, String snapshotPhone) {
        User user = userRepository.findByIdAndStatus(userId, UserStatus.ACTIVE)
                .orElseThrow(() -> new UnauthorizedException("Account is not active"));

        PhoneVerificationRequest pvr = pvRequestRepository.findWithLockByUserId(userId)
                .orElseThrow(() -> new BadRequestException("No pending phone verification"));

        if (!Objects.equals(pvr.getRequestId(), snapshotRequestId) 
                || !Objects.equals(pvr.getPendingPhone(), snapshotPhone)) {
            throw new BadRequestException("Phone verification request has changed");
        }
        if (pvr.getStatus() != PhoneVerificationStatus.SENT) {
            throw new BadRequestException("No pending phone verification");
        }

        if (userRepository.existsByVerifiedPhoneAndIdNot(snapshotPhone, userId)) {
            throw new DuplicateResourceException("Phone number was verified by another account");
        }

        user.setPhone(snapshotPhone);
        user.setVerifiedPhone(snapshotPhone);
        user.setPhoneVerified(true);
        
        userRepository.saveAndFlush(user);

        pvr.setPendingPhone(null);
        pvr.setRequestId(null);
        pvr.setStatus(PhoneVerificationStatus.SENT);
        pvRequestRepository.save(pvr);

        log.info("Phone verified and bound for user {}", userId);
    }

    private boolean isVerifiedPhoneUniqueViolation(Throwable ex) {
        Throwable current = ex;
        while (current != null) {
            if (current instanceof org.hibernate.exception.ConstraintViolationException constraintEx
                    && constraintNameMatches(constraintEx.getConstraintName())) {
                return true;
            }
            if (current instanceof SQLException sqlException
                    && UNIQUE_VIOLATION_SQL_STATE.equals(sqlException.getSQLState())
                    && messageMentionsVerifiedPhoneConstraint(sqlException.getMessage())) {
                return true;
            }
            if (messageMentionsVerifiedPhoneConstraint(current.getMessage())) {
                return true;
            }
            current = current.getCause();
        }
        return false;
    }

    private boolean constraintNameMatches(String constraintName) {
        return constraintName != null
                && VERIFIED_PHONE_UNIQUE_CONSTRAINT.equalsIgnoreCase(stripConstraintDecorations(constraintName));
    }

    private boolean messageMentionsVerifiedPhoneConstraint(String message) {
        return message != null
                && message.toLowerCase().contains(VERIFIED_PHONE_UNIQUE_CONSTRAINT);
    }

    private String stripConstraintDecorations(String constraintName) {
        String normalized = constraintName.toLowerCase();
        int dotIndex = normalized.lastIndexOf('.');
        if (dotIndex >= 0) {
            normalized = normalized.substring(dotIndex + 1);
        }
        return normalized.replace("\"", "");
    }
}


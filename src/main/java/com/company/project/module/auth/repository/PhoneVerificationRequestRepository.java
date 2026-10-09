package com.company.project.module.auth.repository;

import com.company.project.module.auth.entity.PhoneVerificationRequest;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public interface PhoneVerificationRequestRepository extends JpaRepository<PhoneVerificationRequest, Long> {

    /**
     * Unlocked read: use only for read-only inspection outside a serialization
     * context (e.g. the verifyOtp read phase before the Twilio call).
     */
    Optional<PhoneVerificationRequest> findByUserId(Long userId);

    /**
     * Pessimistic write lock on the request row: concurrent OTP sends for the
     * same user serialize here. The caller must be inside a transaction.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<PhoneVerificationRequest> findWithLockByUserId(Long userId);

    /**
     * Removes the pending request row after successful phone verification so
     * the state is clean for a potential future re-verification.
     */
    void deleteByUser_Id(Long userId);
}



package com.company.project.module.auth.repository;

import com.company.project.module.auth.entity.EmailVerificationOtp;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

@Repository
public interface EmailVerificationOtpRepository extends JpaRepository<EmailVerificationOtp, Long> {

    /**
     * Latest still-unused code of a user, row-locked so concurrent guesses
     * serialize on the attempts counter and exactly one verification wins.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<EmailVerificationOtp> findFirstByUserIdAndUsedAtIsNullOrderByIdDesc(Long userId);

    List<EmailVerificationOtp> findByUserIdAndUsedAtIsNull(Long userId);

    /**
     * All still-unused codes, row-locked. Taken before the user-row lock so
     * resend keeps the same OTP -&gt; user order as verifyEmail (see note
     * there); the two flows serialize instead of deadlocking.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    List<EmailVerificationOtp> findByUserIdAndUsedAtIsNullOrderByIdDesc(Long userId);

    /**
     * Unlocked read for maintenance/tests (locked variant needs a TX).
     */
    List<EmailVerificationOtp> findByUserId(Long userId);

    Optional<EmailVerificationOtp> findFirstByUserIdOrderByIdDesc(Long userId);

    long countByUserIdAndCreatedAtAfter(Long userId, LocalDateTime after);
}


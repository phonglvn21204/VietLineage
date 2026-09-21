package com.company.project.repository;

import com.company.project.entity.PasswordResetOtp;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

@Repository
public interface PasswordResetOtpRepository extends JpaRepository<PasswordResetOtp, Long> {

    /**
     * Latest still-unused code of a user, row-locked so concurrent guesses
     * serialize on the attempts counter and exactly one verification wins.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<PasswordResetOtp> findFirstByUserIdAndUsedAtIsNullOrderByIdDesc(Long userId);

    List<PasswordResetOtp> findByUserIdAndUsedAtIsNull(Long userId);

    /** Unlocked read for maintenance/tests (locked variant needs a TX). */
    List<PasswordResetOtp> findByUserId(Long userId);

    Optional<PasswordResetOtp> findFirstByUserIdOrderByIdDesc(Long userId);

    long countByUserIdAndCreatedAtAfter(Long userId, LocalDateTime after);
}

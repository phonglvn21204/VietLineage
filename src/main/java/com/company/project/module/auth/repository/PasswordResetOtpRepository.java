package com.company.project.module.auth.repository;

import com.company.project.module.auth.entity.PasswordResetOtp;
import com.company.project.module.user.repository.UserRepository;
import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

@Repository
public interface PasswordResetOtpRepository extends JpaRepository<PasswordResetOtp, Long> {

    /**
     * Latest still-unused code of a user, row-locked so concurrent guesses
     * serialize on the attempts counter and exactly one verification wins.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<PasswordResetOtp> findFirstByUserIdAndUsedAtIsNullOrderByIdDesc(Long userId);

    List<PasswordResetOtp> findByUserIdAndUsedAtIsNull(Long userId);

    /**
     * ID-only lock acquisition for the pre-user-lock step of forgot-password:
     * {@code SELECT id ... FOR UPDATE} locks the OTP rows without loading any
     * entity into the persistence context, so later entity reads taken AFTER
     * the user-row lock stay the transaction's FIRST touch of those rows and
     * cannot hand back a stale copy (same pitfall as
     * {@code UserRepository#findIdByEmail}). A lock on an empty set locks
     * nothing — the user-row lock is then the serialization point. Deliberate
     * exception to the derived-query-only convention, like that scalar.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select o.id from PasswordResetOtp o where o.user.id = :userId and o.usedAt is null")
    List<Long> lockUnusedIds(@Param("userId") Long userId);

    /**
     * Atomically supersedes every still-unused code without loading entities:
     * a bulk {@code UPDATE} touches only {@code usedAt}, so a concurrent
     * verify's {@code attempts} increment on the same row cannot be
     * overwritten (lost update). Runs AFTER the user-row lock while the
     * pre-lock above still holds the OTP row locks, preserving OTP -&gt;
     * user order. Deliberate exception to the derived-query-only convention.
     */
    @Modifying
    @Query("update PasswordResetOtp o set o.usedAt = :now where o.user.id = :userId and o.usedAt is null")
    int supersedeUnused(@Param("userId") Long userId, @Param("now") Instant now);

    /** Unlocked read for maintenance/tests (locked variant needs a TX). */
    List<PasswordResetOtp> findByUserId(Long userId);

    Optional<PasswordResetOtp> findFirstByUserIdOrderByIdDesc(Long userId);

    long countByUserIdAndCreatedAtAfter(Long userId, LocalDateTime after);
}


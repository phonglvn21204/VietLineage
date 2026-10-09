package com.company.project.module.auth.repository;

import com.company.project.module.auth.entity.PasswordResetToken;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface PasswordResetTokenRepository extends JpaRepository<PasswordResetToken, Long> {

    /**
     * Row-level write lock: two concurrent resets with the same token
     * serialize, the loser observes the consumed row. This row lives in its
     * own table that no other flow locks, so taking it before the user row
     * cannot form a lock cycle (every other flow locks the user row first
     * and never touches this table).
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<PasswordResetToken> findByTokenHash(String tokenHash);

    List<PasswordResetToken> findByUserId(Long userId);
}


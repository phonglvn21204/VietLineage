package com.company.project.module.auth.repository;

import com.company.project.module.auth.entity.RefreshToken;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface RefreshTokenRepository extends JpaRepository<RefreshToken, Long> {

    /**
     * Derived query with a row-level write lock so two concurrent refreshes
     * with the same token serialize; the loser sees the revoked row.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<RefreshToken> findByTokenHash(String tokenHash);

    List<RefreshToken> findByUserId(Long userId);

    /**
     * All rows of one login session, for family revocation. Deliberately
     * unlocked: callers already hold the user-row write lock, which is the
     * single serialization point — no other flow locks these rows, so no
     * lock cycle is possible.
     */
    List<RefreshToken> findByFamilyId(String familyId);
}


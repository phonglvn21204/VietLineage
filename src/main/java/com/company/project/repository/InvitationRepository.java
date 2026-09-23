package com.company.project.repository;

import com.company.project.entity.Invitation;
import com.company.project.entity.enums.InvitationStatus;
import org.springframework.data.domain.Page;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public interface InvitationRepository extends JpaRepository<Invitation, Long> {
    Optional<Invitation> findByInviteCode(String inviteCode);
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select i from Invitation i where i.inviteCode = :code")
    Optional<Invitation> findLockedByInviteCode(@Param("code") String code);
    boolean existsByInviteCode(String inviteCode);
    Page<Invitation> findByClanId(Long clanId, Pageable pageable);
    Page<Invitation> findByClanIdAndStatus(Long clanId, InvitationStatus status, Pageable pageable);
    Page<Invitation> findByInviteeEmail(String inviteeEmail, Pageable pageable);
    Page<Invitation> findByInviteeId(Long inviteeId, Pageable pageable);
}

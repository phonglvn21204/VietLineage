package com.company.project.module.invitation.repository;

import com.company.project.module.invitation.entity.Invitation;
import com.company.project.module.invitation.enums.InvitationStatus;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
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

    @Query("select i from Invitation i where i.trustedIssuance = true "
            + "and lower(trim(i.inviteeEmail)) = :email "
            + "and (i.invitee is null or i.invitee.id = :callerId) "
            + "and (:status is null or i.status = :status)")
    Page<Invitation> findMine(@Param("callerId") Long callerId, @Param("email") String email,
            @Param("status") InvitationStatus status, Pageable pageable);
}


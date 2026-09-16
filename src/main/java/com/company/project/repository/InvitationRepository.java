package com.company.project.repository;

import com.company.project.entity.Invitation;
import com.company.project.entity.enums.InvitationStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public interface InvitationRepository extends JpaRepository<Invitation, Long> {
    Optional<Invitation> findByInviteCode(String inviteCode);
    boolean existsByInviteCode(String inviteCode);
    Page<Invitation> findByClanId(Long clanId, Pageable pageable);
    Page<Invitation> findByClanIdAndStatus(Long clanId, InvitationStatus status, Pageable pageable);
    Page<Invitation> findByInviteeEmail(String inviteeEmail, Pageable pageable);
    Page<Invitation> findByInviteeId(Long inviteeId, Pageable pageable);
}

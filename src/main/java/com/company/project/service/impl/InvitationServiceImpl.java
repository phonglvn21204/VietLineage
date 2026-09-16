package com.company.project.service.impl;

import com.company.project.dto.request.CreateInvitationRequest;
import com.company.project.dto.response.InvitationResponse;
import com.company.project.dto.response.PageResponse;
import com.company.project.entity.Clan;
import com.company.project.entity.ClanMembership;
import com.company.project.entity.Invitation;
import com.company.project.entity.enums.InvitationStatus;
import com.company.project.entity.enums.MembershipStatus;
import com.company.project.entity.User;
import com.company.project.exception.DuplicateResourceException;
import com.company.project.exception.ResourceNotFoundException;
import com.company.project.exception.ValidationException;
import com.company.project.mapper.InvitationMapper;
import com.company.project.repository.ClanMembershipRepository;
import com.company.project.repository.ClanRepository;
import com.company.project.repository.InvitationRepository;
import com.company.project.repository.UserRepository;
import com.company.project.service.InvitationService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.UUID;

@Service
@RequiredArgsConstructor
@Slf4j
@Transactional(readOnly = true)
class InvitationServiceImpl implements InvitationService {

    private final InvitationRepository invitationRepository;
    private final ClanRepository clanRepository;
    private final UserRepository userRepository;
    private final ClanMembershipRepository membershipRepository;
    private final InvitationMapper invitationMapper;

    @Override
    @Transactional
    @CacheEvict(value = "invitations", allEntries = true)
    public InvitationResponse createInvitation(CreateInvitationRequest request) {
        log.info("Creating invitation for {} to clan {}", request.getInviteeEmail(), request.getClanId());
        Clan clan = clanRepository.findById(request.getClanId())
                .orElseThrow(() -> new ResourceNotFoundException("Clan", request.getClanId()));
        User inviter = userRepository.findById(request.getInviterId())
                .orElseThrow(() -> new ResourceNotFoundException("User", request.getInviterId()));
        Invitation invitation = invitationMapper.toEntity(request);
        invitation.setClan(clan);
        invitation.setInviter(inviter);
        if (request.getInviteeId() != null) {
            User invitee = userRepository.findById(request.getInviteeId())
                    .orElseThrow(() -> new ResourceNotFoundException(
                            "Invitee user not found: " + request.getInviteeId()));
            invitation.setInvitee(invitee);
        }
        invitation.setInviteCode(generateUniqueCode());
        invitation.setStatus(InvitationStatus.PENDING);
        invitation.setExpiredAt(LocalDateTime.now().plusDays(7));
        return invitationMapper.toResponse(invitationRepository.save(invitation));
    }

    @Override
    @Cacheable(value = "invitations", key = "#id")
    public InvitationResponse getInvitationById(Long id) {
        return invitationRepository.findById(id)
                .map(invitationMapper::toResponse)
                .orElseThrow(() -> new ResourceNotFoundException("Invitation", id));
    }

    @Override
    public InvitationResponse getByInviteCode(String inviteCode) {
        return invitationRepository.findByInviteCode(inviteCode)
                .map(invitationMapper::toResponse)
                .orElseThrow(() -> new ResourceNotFoundException("Invitation with code " + inviteCode));
    }

    @Override
    public PageResponse<InvitationResponse> getInvitationsByClan(Long clanId, InvitationStatus status, Pageable pageable) {
        if (!clanRepository.existsById(clanId)) {
            throw new ResourceNotFoundException("Clan", clanId);
        }
        if (status != null) {
            return PageResponse.from(invitationRepository.findByClanIdAndStatus(clanId, status, pageable)
                    .map(invitationMapper::toResponse));
        }
        return PageResponse.from(invitationRepository.findByClanId(clanId, pageable)
                .map(invitationMapper::toResponse));
    }

    @Override
    @Transactional
    @CacheEvict(value = "invitations", allEntries = true)
    public InvitationResponse acceptInvitation(String inviteCode) {
        log.info("Accepting invitation code={}", inviteCode);
        Invitation invitation = invitationRepository.findByInviteCode(inviteCode)
                .orElseThrow(() -> new ResourceNotFoundException("Invitation with code " + inviteCode));
        assertPending(invitation);
        invitation.setStatus(InvitationStatus.ACCEPTED);
        createMembershipIfNeeded(invitation);
        return invitationMapper.toResponse(invitationRepository.save(invitation));
    }

    @Override
    @Transactional
    @CacheEvict(value = "invitations", allEntries = true)
    public InvitationResponse declineInvitation(String inviteCode) {
        log.info("Declining invitation code={}", inviteCode);
        Invitation invitation = invitationRepository.findByInviteCode(inviteCode)
                .orElseThrow(() -> new ResourceNotFoundException("Invitation with code " + inviteCode));
        assertPending(invitation);
        invitation.setStatus(InvitationStatus.DECLINED);
        return invitationMapper.toResponse(invitationRepository.save(invitation));
    }

    private void createMembershipIfNeeded(Invitation invitation) {
        if (invitation.getInvitee() == null) {
            log.warn("Invitation {} accepted without linked invitee (only inviteeEmail={}); membership not created, needs later linking",
                    invitation.getInviteCode(), invitation.getInviteeEmail());
            return;
        }
        Long userId = invitation.getInvitee().getId();
        Long clanId = invitation.getClan().getId();
        if (membershipRepository.existsByUserIdAndClanId(userId, clanId)) {
            log.info("User {} already member of clan {}, skipping auto-membership", userId, clanId);
            return;
        }
        ClanMembership membership = ClanMembership.builder()
                .clan(invitation.getClan())
                .user(invitation.getInvitee())
                .status(MembershipStatus.ACTIVE)
                .joinedAt(LocalDateTime.now())
                .build();
        membershipRepository.save(membership);
    }

    private void assertPending(Invitation invitation) {
        if (invitation.getStatus() != InvitationStatus.PENDING) {
            throw new ValidationException("Invitation is no longer pending: " + invitation.getInviteCode());
        }
        if (invitation.getExpiredAt() != null && invitation.getExpiredAt().isBefore(LocalDateTime.now())) {
            invitation.setStatus(InvitationStatus.EXPIRED);
            invitationRepository.save(invitation);
            throw new ValidationException("Invitation has expired: " + invitation.getInviteCode());
        }
    }

    private String generateUniqueCode() {
        String code = UUID.randomUUID().toString().replace("-", "").substring(0, 12).toUpperCase();
        if (invitationRepository.existsByInviteCode(code)) {
            throw new DuplicateResourceException("Failed to generate unique invite code, please retry");
        }
        return code;
    }
}

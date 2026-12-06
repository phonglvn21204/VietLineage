package com.company.project.module.invitation.service.impl;

import com.company.project.common.exception.AccessDeniedException;
import com.company.project.common.exception.BadRequestException;
import com.company.project.common.exception.DuplicateResourceException;
import com.company.project.common.exception.ResourceNotFoundException;
import com.company.project.common.exception.ValidationException;
import com.company.project.common.response.PageResponse;
import com.company.project.common.service.mail.MailService;
import com.company.project.module.clan.entity.Clan;
import com.company.project.module.clan.entity.ClanMembership;
import com.company.project.module.clan.enums.ClanRoleType;
import com.company.project.module.clan.enums.MembershipStatus;
import com.company.project.module.clan.repository.ClanMembershipRepository;
import com.company.project.module.clan.repository.ClanRepository;
import com.company.project.module.clan.repository.ClanRoleRepository;
import com.company.project.module.clan.service.ClanAuthorization;
import com.company.project.module.invitation.dto.request.CreateInvitationRequest;
import com.company.project.module.invitation.dto.response.InvitationResponse;
import com.company.project.module.invitation.entity.Invitation;
import com.company.project.module.invitation.enums.InvitationStatus;
import com.company.project.module.invitation.mapper.InvitationMapper;
import com.company.project.module.invitation.repository.InvitationRepository;
import com.company.project.module.invitation.service.InvitationService;
import com.company.project.module.user.entity.User;
import com.company.project.module.user.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.Locale;
import java.util.UUID;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
class InvitationServiceImpl implements InvitationService {

    private final InvitationRepository invitationRepository;
    private final ClanRepository clanRepository;
    private final UserRepository userRepository;
    private final ClanMembershipRepository membershipRepository;
    private final ClanRoleRepository roleRepository;
    private final InvitationMapper invitationMapper;
    private final ClanAuthorization clanAuthorization;
    private final MailService mailService;

    @Override
    @Transactional
    public InvitationResponse createInvitation(CreateInvitationRequest request) {
        Clan clan = clanRepository.findById(request.getClanId())
                .orElseThrow(() -> new ResourceNotFoundException("Clan", request.getClanId()));
        clanAuthorization.requireOwner(clan);
        User inviter = clanAuthorization.caller();
        if (!inviter.getId().equals(request.getInviterId())) {
            throw new AccessDeniedException("inviterId must be the authenticated caller");
        }
        Invitation invitation = invitationMapper.toEntity(request);
        invitation.setClan(clan);
        invitation.setInviter(inviter);
        if (request.getInviteeId() != null) {
            User invitee = userRepository.findById(request.getInviteeId())
                    .orElseThrow(() -> new ResourceNotFoundException(
                            "Invitee user not found: " + request.getInviteeId()));
            if (!invitee.getEmail().equalsIgnoreCase(request.getInviteeEmail().strip())) {
                throw new BadRequestException("inviteeEmail must match inviteeId");
            }
            invitation.setInvitee(invitee);
        }
        invitation.setTrustedIssuance(true);
        invitation.setInviteCode(generateUniqueCode());
        invitation.setStatus(InvitationStatus.PENDING);
        invitation.setExpiredAt(LocalDateTime.now().plusDays(7));
        Invitation saved = invitationRepository.save(invitation);
        mailService.sendClanInvitation(saved.getInviteeEmail(), clan.getName(), saved.getInviteCode());
        return invitationMapper.toResponse(saved);
    }

    @Override
    public InvitationResponse getInvitationById(Long id) {
        Invitation invitation = invitationRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Invitation", id));
        requireInvitationViewer(invitation);
        return invitationMapper.toResponse(invitation);
    }

    @Override
    public InvitationResponse getByInviteCode(String inviteCode) {
        Invitation invitation = invitationRepository.findByInviteCode(inviteCode)
                .orElseThrow(() -> new ResourceNotFoundException("Invitation"));
        requireInvitationViewer(invitation);
        return invitationMapper.toResponse(invitation);
    }

    @Override
    public PageResponse<InvitationResponse> getInvitationsByClan(Long clanId, InvitationStatus status, Pageable pageable) {
        Clan clan = clanRepository.findById(clanId)
                .orElseThrow(() -> new ResourceNotFoundException("Clan", clanId));
        clanAuthorization.requireOwner(clan);
        if (status != null) {
            return PageResponse.from(invitationRepository.findByClanIdAndStatus(clanId, status, pageable)
                    .map(invitationMapper::toResponse));
        }
        return PageResponse.from(invitationRepository.findByClanId(clanId, pageable)
                .map(invitationMapper::toResponse));
    }

    @Override
    public PageResponse<InvitationResponse> getMyInvitations(InvitationStatus status, Pageable pageable) {
        User caller = clanAuthorization.caller();
        return PageResponse.from(invitationRepository.findMine(caller.getId(),
                caller.getEmail().strip().toLowerCase(Locale.ROOT), status, pageable)
                .map(invitationMapper::toResponse));
    }

    @Override
    @Transactional(noRollbackFor = ValidationException.class)
    public InvitationResponse acceptInvitation(String inviteCode) {
        Invitation invitation = invitationRepository.findLockedByInviteCode(inviteCode)
                .orElseThrow(() -> new ResourceNotFoundException("Invitation"));
        User caller = requireTrustedInvitee(invitation);
        assertPending(invitation);
        invitation.setInvitee(caller);
        invitation.setStatus(InvitationStatus.ACCEPTED);
        createMembershipIfNeeded(invitation);
        return invitationMapper.toResponse(invitationRepository.save(invitation));
    }

    @Override
    @Transactional(noRollbackFor = ValidationException.class)
    public InvitationResponse declineInvitation(String inviteCode) {
        Invitation invitation = invitationRepository.findLockedByInviteCode(inviteCode)
                .orElseThrow(() -> new ResourceNotFoundException("Invitation"));
        User caller = requireTrustedInvitee(invitation);
        assertPending(invitation);
        invitation.setInvitee(caller);
        invitation.setStatus(InvitationStatus.DECLINED);
        return invitationMapper.toResponse(invitationRepository.save(invitation));
    }

    private void createMembershipIfNeeded(Invitation invitation) {
        User invitee = invitation.getInvitee(); // bound to authenticated caller by requireTrustedInvitee
        Long clanId = invitation.getClan().getId();
        if (membershipRepository.existsByUserIdAndClanId(invitee.getId(), clanId)) {
            // Existing BANNED/REMOVED/INACTIVE membership must not be silently reactivated.
            throw new DuplicateResourceException("Membership already exists");
        }
        membershipRepository.save(ClanMembership.builder()
                .clan(invitation.getClan()).user(invitee)
                .role(roleRepository.findByClanIdAndCode(clanId, ClanRoleType.CLAN_MEMBER)
                        .orElseThrow(() -> new ResourceNotFoundException("Default CLAN_MEMBER role for clan", clanId)))
                .status(MembershipStatus.ACTIVE).joinedAt(LocalDateTime.now()).build());
    }

    private User requireTrustedInvitee(Invitation invitation) {
        Clan clan = invitation.getClan();
        if (!invitation.isTrustedIssuance() || clan == null || clan.getOwner() == null ||
                invitation.getInviter() == null ||
                !clan.getOwner().getId().equals(invitation.getInviter().getId())) {
            throw new AccessDeniedException("Legacy or untrusted invitation cannot be accepted");
        }
        User caller = clanAuthorization.caller();
        if (!caller.getEmail().equalsIgnoreCase(invitation.getInviteeEmail().strip()) ||
                (invitation.getInvitee() != null && !caller.getId().equals(invitation.getInvitee().getId()))) {
            throw new AccessDeniedException("Invitation is not addressed to this account");
        }
        return caller;
    }

    private void requireInvitationViewer(Invitation invitation) {
        if (!invitation.isTrustedIssuance() || invitation.getClan() == null ||
                invitation.getClan().getOwner() == null) {
            throw new AccessDeniedException("Untrusted invitation");
        }
        Long id = clanAuthorization.callerId();
        if (id.equals(invitation.getClan().getOwner().getId())) return;
        User caller = clanAuthorization.caller();
        if (!caller.getEmail().equalsIgnoreCase(invitation.getInviteeEmail().strip()) ||
                (invitation.getInvitee() != null && !id.equals(invitation.getInvitee().getId()))) {
            throw new AccessDeniedException("Invitation is not addressed to this account");
        }
    }

    private void assertPending(Invitation invitation) {
        if (invitation.getStatus() != InvitationStatus.PENDING) {
            throw new ValidationException("Invitation is no longer pending");
        }
        if (invitation.getExpiredAt() != null && invitation.getExpiredAt().isBefore(LocalDateTime.now())) {
            invitation.setStatus(InvitationStatus.EXPIRED);
            invitationRepository.save(invitation);
            throw new ValidationException("Invitation has expired");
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


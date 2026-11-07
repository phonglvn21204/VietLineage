package com.company.project.module.familytree.service.impl;

import com.company.project.common.exception.AccessDeniedException;
import com.company.project.common.exception.BadRequestException;
import com.company.project.common.exception.ResourceNotFoundException;
import com.company.project.common.response.PageResponse;
import com.company.project.module.clan.entity.Clan;
import com.company.project.module.clan.repository.ClanRepository;
import com.company.project.module.clan.service.ClanAuthorization;
import com.company.project.module.familytree.dto.request.AcceptGenealogyLinkInvitationRequest;
import com.company.project.module.familytree.dto.request.CreateGenealogyLinkInvitationRequest;
import com.company.project.module.familytree.dto.response.GenealogyLinkInvitationPreviewResponse;
import com.company.project.module.familytree.dto.response.GenealogyLinkInvitationResponse;
import com.company.project.module.familytree.entity.ClanSharingGrant;
import com.company.project.module.familytree.entity.FamilyMember;
import com.company.project.module.familytree.entity.GenealogyLinkInvitation;
import com.company.project.module.familytree.entity.GenealogyLinkRequest;
import com.company.project.module.familytree.enums.ClanSharingGrantStatus;
import com.company.project.module.familytree.enums.Gender;
import com.company.project.module.familytree.enums.GenealogyLinkInvitationStatus;
import com.company.project.module.familytree.enums.GenealogyLinkStatus;
import com.company.project.module.familytree.enums.ParentRole;
import com.company.project.module.familytree.enums.ParentageKind;
import com.company.project.module.familytree.enums.RelationshipType;
import com.company.project.module.familytree.exception.GenealogyException;
import com.company.project.module.familytree.repository.ClanSharingGrantRepository;
import com.company.project.module.familytree.repository.FamilyMemberRepository;
import com.company.project.module.familytree.repository.GenealogyLinkInvitationRepository;
import com.company.project.module.familytree.repository.GenealogyLinkRequestRepository;
import com.company.project.module.familytree.service.GenealogyLinkInvitationService;
import com.company.project.module.familytree.support.FamilyTreeAuthorization;
import com.company.project.module.user.entity.User;
import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
class GenealogyLinkInvitationServiceImpl implements GenealogyLinkInvitationService {

    private static final String CODE_ALPHABET = "23456789ABCDEFGHJKLMNPQRSTUVWXYZ";
    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    private final GenealogyLinkInvitationRepository invitationRepository;
    private final GenealogyLinkRequestRepository linkRepository;
    private final ClanSharingGrantRepository sharingGrantRepository;
    private final FamilyMemberRepository memberRepository;
    private final ClanRepository clanRepository;
    private final FamilyTreeAuthorization authorization;
    private final ClanAuthorization clanAuthorization;

    @Override
    @Transactional
    public GenealogyLinkInvitationResponse create(Long clanId, CreateGenealogyLinkInvitationRequest request) {
        Clan clan = clanRepository.findById(clanId)
                .orElseThrow(() -> new ResourceNotFoundException("Clan", clanId));
        authorization.requireWrite(clan);

        FamilyMember member = memberRepository.findById(request.getMemberId())
                .orElseThrow(() -> new ResourceNotFoundException("FamilyMember", request.getMemberId()));
        if (!member.getFamilyTree().getClan().getId().equals(clanId)) {
            throw new BadRequestException("Member does not belong to the specified clan");
        }

        if (member.isArchived() || member.getMergedInto() != null) {
            throw new BadRequestException("Cannot create invitation for archived or merged members");
        }

        if (request.getRelationshipType() != RelationshipType.PARENT_CHILD
                && request.getRelationshipType() != RelationshipType.SPOUSE) {
            throw new BadRequestException("Only PARENT_CHILD and SPOUSE links are supported");
        }

        ParentRole parentRole = request.getParentRole();
        ParentageKind parentageKind = request.getParentageKind();
        if (request.getRelationshipType() == RelationshipType.PARENT_CHILD) {
            if (parentRole == null) {
                if (member.getGender() == Gender.MALE) {
                    parentRole = ParentRole.FATHER;
                } else if (member.getGender() == Gender.FEMALE) {
                    parentRole = ParentRole.MOTHER;
                } else {
                    parentRole = ParentRole.FATHER;
                }
            }
            if (parentageKind == null) {
                parentageKind = ParentageKind.BIOLOGICAL;
            }
        } else {
            parentRole = null;
            parentageKind = null;
        }

        int days = request.getExpiresInDays() != null ? request.getExpiresInDays() : 7;
        LocalDateTime expiresAt = LocalDateTime.now().plusDays(days);
        String code = generateUniqueCode();
        User caller = clanAuthorization.caller();

        GenealogyLinkInvitation invitation = GenealogyLinkInvitation.builder()
                .code(code)
                .clan(clan)
                .member(member)
                .createdBy(caller)
                .relationshipType(request.getRelationshipType())
                .parentRole(parentRole)
                .parentageKind(parentageKind)
                .status(GenealogyLinkInvitationStatus.PENDING)
                .revision(1L)
                .note(request.getNote())
                .expiresAt(expiresAt)
                .build();

        return toResponse(invitationRepository.save(invitation));
    }

    @Override
    @Transactional
    public GenealogyLinkInvitationPreviewResponse preview(String code) {
        GenealogyLinkInvitation invitation = invitationRepository.findByCode(code)
                .orElseThrow(() -> new ResourceNotFoundException("GenealogyLinkInvitation", code));

        boolean isExpired = invitation.getStatus() == GenealogyLinkInvitationStatus.EXPIRED
                || (invitation.getStatus() == GenealogyLinkInvitationStatus.PENDING
                        && LocalDateTime.now().isAfter(invitation.getExpiresAt()));

        if (isExpired && invitation.getStatus() == GenealogyLinkInvitationStatus.PENDING) {
            invitation.setStatus(GenealogyLinkInvitationStatus.EXPIRED);
            invitationRepository.save(invitation);
        }

        return toPreviewResponse(invitation, isExpired);
    }

    @Override
    @Transactional
    public GenealogyLinkInvitationResponse accept(Long clanId, AcceptGenealogyLinkInvitationRequest request) {
        GenealogyLinkInvitation invitation = invitationRepository.findByCode(request.getInviteCode())
                .orElseThrow(() -> new ResourceNotFoundException("GenealogyLinkInvitation", request.getInviteCode()));

        if (invitation.getClan().getId().equals(clanId)) {
            throw new BadRequestException("Cannot accept an invitation created by your own clan");
        }

        if (invitation.getStatus() == GenealogyLinkInvitationStatus.PENDING
                && LocalDateTime.now().isAfter(invitation.getExpiresAt())) {
            invitation.setStatus(GenealogyLinkInvitationStatus.EXPIRED);
            invitationRepository.save(invitation);
            throw new BadRequestException("Invitation has expired");
        }

        if (invitation.getStatus() != GenealogyLinkInvitationStatus.PENDING) {
            throw new BadRequestException("Invitation is not pending: " + invitation.getStatus());
        }

        // Lock both clans in consistent order to prevent deadlock
        Long firstClan = Math.min(clanId, invitation.getClan().getId());
        Long secondClan = Math.max(clanId, invitation.getClan().getId());
        clanRepository.lockId(firstClan).orElseThrow(() -> new ResourceNotFoundException("Clan", firstClan));
        clanRepository.lockId(secondClan).orElseThrow(() -> new ResourceNotFoundException("Clan", secondClan));

        Clan accepterClan = clanRepository.findById(clanId)
                .orElseThrow(() -> new ResourceNotFoundException("Clan", clanId));
        authorization.requireWrite(accepterClan);

        FamilyMember myMember = memberRepository.findById(request.getMyMemberId())
                .orElseThrow(() -> new ResourceNotFoundException("FamilyMember", request.getMyMemberId()));
        if (!myMember.getFamilyTree().getClan().getId().equals(clanId)) {
            throw new BadRequestException("Selected member does not belong to your clan");
        }

        if (myMember.isArchived() || myMember.getMergedInto() != null
                || invitation.getMember().isArchived() || invitation.getMember().getMergedInto() != null) {
            throw new BadRequestException("Cannot link archived or merged members");
        }

        if (linkRepository.existsActiveLinkBetweenMembers(invitation.getMember().getId(), myMember.getId())) {
            throw new GenealogyException(
                    "ACTIVE_LINK_EXISTS",
                    "A pending or accepted link already exists between these members",
                    HttpStatus.CONFLICT);
        }

        User caller = clanAuthorization.caller();

        String combinedNote = invitation.getNote();
        if (request.getNote() != null && !request.getNote().isBlank()) {
            combinedNote = (combinedNote != null && !combinedNote.isBlank())
                    ? combinedNote + " | " + request.getNote()
                    : request.getNote();
        }

        GenealogyLinkRequest link = GenealogyLinkRequest.builder()
                .sourceClan(invitation.getClan())
                .targetClan(accepterClan)
                .sourceMember(invitation.getMember())
                .targetMember(myMember)
                .relationshipType(invitation.getRelationshipType())
                .parentRole(invitation.getParentRole())
                .parentageKind(invitation.getParentageKind())
                .status(GenealogyLinkStatus.ACCEPTED)
                .revision(1L)
                .note(combinedNote)
                .proposedBy(invitation.getCreatedBy())
                .decidedBy(caller)
                .proposedAt(invitation.getCreatedAt())
                .decidedAt(LocalDateTime.now())
                .build();
        GenealogyLinkRequest savedLink = linkRepository.save(link);

        // Mutual data sharing grants
        ClanSharingGrant grantA = ClanSharingGrant.builder()
                .granterClan(invitation.getClan())
                .granteeClan(accepterClan)
                .linkRequest(savedLink)
                .status(ClanSharingGrantStatus.ACTIVE)
                .revision(1L)
                .build();

        ClanSharingGrant grantB = ClanSharingGrant.builder()
                .granterClan(accepterClan)
                .granteeClan(invitation.getClan())
                .linkRequest(savedLink)
                .status(ClanSharingGrantStatus.ACTIVE)
                .revision(1L)
                .build();

        sharingGrantRepository.save(grantA);
        sharingGrantRepository.save(grantB);

        invitation.setStatus(GenealogyLinkInvitationStatus.ACCEPTED);
        invitation.setAcceptedClan(accepterClan);
        invitation.setAcceptedMember(myMember);
        invitation.setAcceptedBy(caller);
        invitation.setAcceptedAt(LocalDateTime.now());
        invitation.setLinkRequest(savedLink);
        invitation.setRevision(invitation.getRevision() + 1);

        return toResponse(invitationRepository.save(invitation));
    }

    @Override
    @Transactional
    public GenealogyLinkInvitationResponse cancel(Long clanId, Long invitationId) {
        GenealogyLinkInvitation invitation = invitationRepository.findById(invitationId)
                .orElseThrow(() -> new ResourceNotFoundException("GenealogyLinkInvitation", invitationId));

        if (!invitation.getClan().getId().equals(clanId)) {
            throw new AccessDeniedException("Only the issuing clan owner can cancel this invitation");
        }

        authorization.lockClanForWrite(clanId);

        if (invitation.getStatus() != GenealogyLinkInvitationStatus.PENDING) {
            throw new BadRequestException("Invitation is not pending: " + invitation.getStatus());
        }

        invitation.setStatus(GenealogyLinkInvitationStatus.CANCELLED);
        invitation.setRevision(invitation.getRevision() + 1);
        return toResponse(invitationRepository.save(invitation));
    }

    @Override
    public GenealogyLinkInvitationResponse get(Long clanId, Long invitationId) {
        GenealogyLinkInvitation invitation = invitationRepository.findById(invitationId)
                .orElseThrow(() -> new ResourceNotFoundException("GenealogyLinkInvitation", invitationId));

        if (!invitation.getClan().getId().equals(clanId)
                && (invitation.getAcceptedClan() == null || !invitation.getAcceptedClan().getId().equals(clanId))) {
            throw new ResourceNotFoundException("GenealogyLinkInvitation", invitationId);
        }

        authorization.readClan(clanId);
        return toResponse(invitation);
    }

    @Override
    public PageResponse<GenealogyLinkInvitationResponse> list(
            Long clanId, GenealogyLinkInvitationStatus status, int page, int size) {
        authorization.readClan(clanId);
        Pageable pageable = PageRequest.of(page, size, Sort.by("id").descending());
        Page<GenealogyLinkInvitation> results = invitationRepository.findAllByClanId(clanId, status, pageable);

        return PageResponse.<GenealogyLinkInvitationResponse>builder()
                .content(results.getContent().stream().map(this::toResponse).toList())
                .pageNumber(results.getNumber())
                .pageSize(results.getSize())
                .totalElements(results.getTotalElements())
                .totalPages(results.getTotalPages())
                .last(results.isLast())
                .build();
    }

    private String generateUniqueCode() {
        for (int attempt = 0; attempt < 10; attempt++) {
            StringBuilder sb = new StringBuilder("GLK-");
            for (int i = 0; i < 8; i++) {
                sb.append(CODE_ALPHABET.charAt(SECURE_RANDOM.nextInt(CODE_ALPHABET.length())));
            }
            String candidate = sb.toString();
            if (!invitationRepository.existsByCode(candidate)) {
                return candidate;
            }
        }
        return "GLK-" + UUID.randomUUID().toString().replace("-", "").substring(0, 10).toUpperCase();
    }

    private GenealogyLinkInvitationResponse toResponse(GenealogyLinkInvitation entity) {
        return new GenealogyLinkInvitationResponse(
                entity.getId(),
                entity.getCode(),
                entity.getClan().getId(),
                entity.getClan().getName(),
                entity.getMember().getId(),
                entity.getMember().getFullName(),
                entity.getRelationshipType(),
                entity.getParentRole(),
                entity.getParentageKind(),
                entity.getStatus(),
                entity.getRevision(),
                entity.getNote(),
                entity.getExpiresAt(),
                entity.getAcceptedClan() != null ? entity.getAcceptedClan().getId() : null,
                entity.getAcceptedClan() != null ? entity.getAcceptedClan().getName() : null,
                entity.getAcceptedMember() != null ? entity.getAcceptedMember().getId() : null,
                entity.getAcceptedMember() != null ? entity.getAcceptedMember().getFullName() : null,
                entity.getAcceptedBy() != null ? entity.getAcceptedBy().getId() : null,
                entity.getAcceptedBy() != null ? entity.getAcceptedBy().getFullName() : null,
                entity.getAcceptedAt(),
                entity.getLinkRequest() != null ? entity.getLinkRequest().getId() : null,
                entity.getCreatedBy() != null ? entity.getCreatedBy().getId() : null,
                entity.getCreatedBy() != null ? entity.getCreatedBy().getFullName() : null,
                entity.getCreatedAt(),
                entity.getUpdatedAt());
    }

    private GenealogyLinkInvitationPreviewResponse toPreviewResponse(
            GenealogyLinkInvitation entity, boolean isExpired) {
        return new GenealogyLinkInvitationPreviewResponse(
                entity.getCode(),
                entity.getClan().getId(),
                entity.getClan().getName(),
                entity.getMember().getId(),
                entity.getMember().getFullName(),
                entity.getMember().getGender() != null ? entity.getMember().getGender().name() : null,
                entity.getRelationshipType(),
                entity.getParentRole(),
                entity.getParentageKind(),
                entity.getNote(),
                entity.getStatus(),
                entity.getExpiresAt(),
                entity.getCreatedAt(),
                isExpired);
    }
}

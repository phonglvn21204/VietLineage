package com.company.project.module.familytree.service.impl;

import com.company.project.common.exception.AccessDeniedException;
import com.company.project.common.exception.BadRequestException;
import com.company.project.common.exception.ResourceNotFoundException;
import com.company.project.common.response.PageResponse;
import com.company.project.module.clan.entity.Clan;
import com.company.project.module.clan.repository.ClanRepository;
import com.company.project.module.clan.service.ClanAuthorization;
import com.company.project.module.familytree.dto.request.CreateGenealogyLinkRequest;
import com.company.project.module.familytree.dto.request.GenealogyLinkDecisionRequest;
import com.company.project.module.familytree.dto.response.GenealogyLinkResponse;
import com.company.project.module.familytree.entity.ClanSharingGrant;
import com.company.project.module.familytree.entity.FamilyMember;
import com.company.project.module.familytree.entity.GenealogyLinkRequest;
import com.company.project.module.familytree.enums.ClanSharingGrantStatus;
import com.company.project.module.familytree.enums.Gender;
import com.company.project.module.familytree.enums.GenealogyLinkStatus;
import com.company.project.module.familytree.enums.ParentRole;
import com.company.project.module.familytree.enums.ParentageKind;
import com.company.project.module.familytree.enums.RelationshipType;
import com.company.project.module.familytree.exception.GenealogyException;
import com.company.project.module.familytree.repository.ClanSharingGrantRepository;
import com.company.project.module.familytree.repository.FamilyMemberRepository;
import com.company.project.module.familytree.repository.GenealogyLinkRequestRepository;
import com.company.project.module.familytree.service.GenealogyLinkService;
import com.company.project.module.familytree.support.FamilyTreeAuthorization;
import com.company.project.module.user.entity.User;
import java.time.LocalDateTime;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
class GenealogyLinkServiceImpl implements GenealogyLinkService {
    private final GenealogyLinkRequestRepository linkRepository;
    private final ClanSharingGrantRepository sharingGrantRepository;
    private final FamilyMemberRepository memberRepository;
    private final ClanRepository clanRepository;
    private final FamilyTreeAuthorization authorization;
    private final ClanAuthorization clanAuthorization;

    @Override
    @Transactional
    public GenealogyLinkResponse propose(Long clanId, CreateGenealogyLinkRequest request) {
        if (clanId.equals(request.getTargetClanId())) {
            throw new BadRequestException("Target clan must be different from source clan");
        }

        // Ordered locking to prevent deadlock
        Long firstClan = Math.min(clanId, request.getTargetClanId());
        Long secondClan = Math.max(clanId, request.getTargetClanId());
        clanRepository.lockId(firstClan).orElseThrow(() -> new ResourceNotFoundException("Clan", firstClan));
        clanRepository.lockId(secondClan).orElseThrow(() -> new ResourceNotFoundException("Clan", secondClan));

        Clan sourceClan = clanRepository.findById(clanId)
                .orElseThrow(() -> new ResourceNotFoundException("Clan", clanId));
        authorization.requireWrite(sourceClan);

        Clan targetClan = clanRepository.findById(request.getTargetClanId())
                .orElseThrow(() -> new ResourceNotFoundException("Clan", request.getTargetClanId()));

        FamilyMember sourceMember = memberRepository.findById(request.getSourceMemberId())
                .orElseThrow(() -> new ResourceNotFoundException("FamilyMember", request.getSourceMemberId()));
        if (!sourceMember.getFamilyTree().getClan().getId().equals(clanId)) {
            throw new BadRequestException("Source member does not belong to the source clan");
        }

        FamilyMember targetMember = memberRepository.findById(request.getTargetMemberId())
                .orElseThrow(() -> new ResourceNotFoundException("FamilyMember", request.getTargetMemberId()));
        if (!targetMember.getFamilyTree().getClan().getId().equals(targetClan.getId())) {
            throw new BadRequestException("Target member does not belong to the target clan");
        }

        if (sourceMember.isArchived() || targetMember.isArchived()
                || sourceMember.getMergedInto() != null || targetMember.getMergedInto() != null) {
            throw new BadRequestException("Cannot link archived or merged members");
        }

        if (request.getRelationshipType() != RelationshipType.PARENT_CHILD
                && request.getRelationshipType() != RelationshipType.SPOUSE) {
            throw new BadRequestException("Only PARENT_CHILD and SPOUSE links are supported");
        }

        ParentRole parentRole = request.getParentRole();
        if (request.getRelationshipType() == RelationshipType.PARENT_CHILD && parentRole == null) {
            if (sourceMember.getGender() == Gender.MALE) {
                parentRole = ParentRole.FATHER;
            } else if (sourceMember.getGender() == Gender.FEMALE) {
                parentRole = ParentRole.MOTHER;
            } else {
                parentRole = ParentRole.FATHER;
            }
        }

        if (linkRepository.existsActiveLinkBetweenMembers(sourceMember.getId(), targetMember.getId())) {
            throw new GenealogyException(
                    "ACTIVE_LINK_EXISTS",
                    "A pending or accepted link already exists between these members",
                    HttpStatus.CONFLICT);
        }

        User caller = clanAuthorization.caller();
        GenealogyLinkRequest link = GenealogyLinkRequest.builder()
                .sourceClan(sourceClan)
                .targetClan(targetClan)
                .sourceMember(sourceMember)
                .targetMember(targetMember)
                .relationshipType(request.getRelationshipType())
                .parentRole(parentRole)
                .parentageKind(request.getParentageKind() != null
                        ? request.getParentageKind()
                        : ParentageKind.BIOLOGICAL)
                .status(GenealogyLinkStatus.PENDING)
                .revision(1L)
                .note(request.getNote())
                .proposedBy(caller)
                .proposedAt(LocalDateTime.now())
                .build();

        return toResponse(linkRepository.save(link));
    }

    @Override
    @Transactional
    public GenealogyLinkResponse decide(Long clanId, Long requestId, GenealogyLinkDecisionRequest request) {
        GenealogyLinkRequest link = linkRepository.findById(requestId)
                .orElseThrow(() -> new ResourceNotFoundException("GenealogyLinkRequest", requestId));

        if (!link.getTargetClan().getId().equals(clanId)) {
            throw new AccessDeniedException("Only the target clan owner can decide on this link request");
        }

        Clan targetClan = authorization.lockClanForWrite(clanId);
        if (link.getStatus() != GenealogyLinkStatus.PENDING) {
            throw new BadRequestException("Link request is not pending: " + link.getStatus());
        }

        User caller = clanAuthorization.caller();
        if ("ACCEPT".equalsIgnoreCase(request.getAction())) {
            link.setStatus(GenealogyLinkStatus.ACCEPTED);
            link.setDecidedBy(caller);
            link.setDecidedAt(LocalDateTime.now());
            link.setRevision(link.getRevision() + 1);
            if (request.getNote() != null && !request.getNote().isBlank()) {
                link.setNote(request.getNote());
            }

            // Mutual data sharing grants between the two clans
            ClanSharingGrant grantA = ClanSharingGrant.builder()
                    .granterClan(link.getSourceClan())
                    .granteeClan(link.getTargetClan())
                    .linkRequest(link)
                    .status(ClanSharingGrantStatus.ACTIVE)
                    .revision(1L)
                    .build();

            ClanSharingGrant grantB = ClanSharingGrant.builder()
                    .granterClan(link.getTargetClan())
                    .granteeClan(link.getSourceClan())
                    .linkRequest(link)
                    .status(ClanSharingGrantStatus.ACTIVE)
                    .revision(1L)
                    .build();

            sharingGrantRepository.save(grantA);
            sharingGrantRepository.save(grantB);
        } else {
            link.setStatus(GenealogyLinkStatus.REJECTED);
            link.setDecidedBy(caller);
            link.setDecidedAt(LocalDateTime.now());
            link.setRevision(link.getRevision() + 1);
            if (request.getNote() != null && !request.getNote().isBlank()) {
                link.setNote(request.getNote());
            }
        }

        return toResponse(linkRepository.save(link));
    }

    @Override
    @Transactional
    public GenealogyLinkResponse cancel(Long clanId, Long requestId) {
        GenealogyLinkRequest link = linkRepository.findById(requestId)
                .orElseThrow(() -> new ResourceNotFoundException("GenealogyLinkRequest", requestId));

        if (!link.getSourceClan().getId().equals(clanId)) {
            throw new AccessDeniedException("Only the source clan owner can cancel this link request");
        }

        authorization.lockClanForWrite(clanId);
        if (link.getStatus() != GenealogyLinkStatus.PENDING) {
            throw new BadRequestException("Link request is not pending: " + link.getStatus());
        }

        link.setStatus(GenealogyLinkStatus.CANCELLED);
        link.setDecidedAt(LocalDateTime.now());
        link.setRevision(link.getRevision() + 1);
        return toResponse(linkRepository.save(link));
    }

    @Override
    public GenealogyLinkResponse get(Long clanId, Long requestId) {
        GenealogyLinkRequest link = linkRepository.findById(requestId)
                .orElseThrow(() -> new ResourceNotFoundException("GenealogyLinkRequest", requestId));

        if (!link.getSourceClan().getId().equals(clanId) && !link.getTargetClan().getId().equals(clanId)) {
            throw new ResourceNotFoundException("GenealogyLinkRequest", requestId);
        }

        authorization.readClan(clanId);
        return toResponse(link);
    }

    @Override
    public PageResponse<GenealogyLinkResponse> list(
            Long clanId, String type, GenealogyLinkStatus status, int page, int size) {
        authorization.readClan(clanId);
        Page<GenealogyLinkRequest> results;
        var pageable = PageRequest.of(page, size, Sort.by("id").descending());

        if ("INCOMING".equalsIgnoreCase(type)) {
            results = linkRepository.findIncoming(clanId, status, pageable);
        } else if ("OUTGOING".equalsIgnoreCase(type)) {
            results = linkRepository.findOutgoing(clanId, status, pageable);
        } else {
            results = linkRepository.findAllByClan(clanId, status, pageable);
        }

        return PageResponse.<GenealogyLinkResponse>builder()
                .content(results.getContent().stream().map(this::toResponse).toList())
                .pageNumber(results.getNumber())
                .pageSize(results.getSize())
                .totalElements(results.getTotalElements())
                .totalPages(results.getTotalPages())
                .last(results.isLast())
                .build();
    }

    @Override
    @Transactional
    public void revokeSharingGrant(Long clanId, Long requestId) {
        GenealogyLinkRequest link = linkRepository.findById(requestId)
                .orElseThrow(() -> new ResourceNotFoundException("GenealogyLinkRequest", requestId));

        if (!link.getSourceClan().getId().equals(clanId) && !link.getTargetClan().getId().equals(clanId)) {
            throw new AccessDeniedException("Clan is not part of this link");
        }

        authorization.lockClanForWrite(clanId);
        var grants = sharingGrantRepository.findAllByLinkRequestId(requestId);
        grants.forEach(g -> {
            g.setStatus(ClanSharingGrantStatus.REVOKED);
            g.setRevision(g.getRevision() + 1);
        });
        sharingGrantRepository.saveAll(grants);
    }

    private GenealogyLinkResponse toResponse(GenealogyLinkRequest entity) {
        return new GenealogyLinkResponse(
                entity.getId(),
                entity.getSourceClan().getId(),
                entity.getSourceClan().getName(),
                entity.getTargetClan().getId(),
                entity.getTargetClan().getName(),
                entity.getSourceMember().getId(),
                entity.getSourceMember().getFullName(),
                entity.getTargetMember().getId(),
                entity.getTargetMember().getFullName(),
                entity.getRelationshipType(),
                entity.getParentRole(),
                entity.getParentageKind(),
                entity.getStatus(),
                entity.getRevision(),
                entity.getNote(),
                entity.getProposedBy() != null ? entity.getProposedBy().getId() : null,
                entity.getProposedBy() != null ? entity.getProposedBy().getFullName() : null,
                entity.getDecidedBy() != null ? entity.getDecidedBy().getId() : null,
                entity.getDecidedBy() != null ? entity.getDecidedBy().getFullName() : null,
                entity.getProposedAt(),
                entity.getDecidedAt());
    }
}

package com.company.project.module.familytree.service.impl;

import com.company.project.common.exception.ResourceNotFoundException;
import com.company.project.module.audit.model.AuditEntry;
import com.company.project.module.audit.service.AuditLogService;
import com.company.project.module.clan.entity.Clan;
import com.company.project.module.clan.repository.ClanRepository;
import com.company.project.module.clan.service.ClanAuthorization;
import com.company.project.module.familytree.dto.response.TreeNavigationLinkResponse;
import com.company.project.module.familytree.entity.FamilyMember;
import com.company.project.module.familytree.entity.FamilyTree;
import com.company.project.module.familytree.entity.TreeNavigationLink;
import com.company.project.module.familytree.enums.GenealogyVisibility;
import com.company.project.module.familytree.enums.TreeNavigationStatus;
import com.company.project.module.familytree.exception.GenealogyException;
import com.company.project.module.familytree.repository.FamilyMemberRepository;
import com.company.project.module.familytree.repository.FamilyTreeRepository;
import com.company.project.module.familytree.repository.TreeNavigationLinkRepository;
import com.company.project.module.familytree.service.TreeNavigationLinkService;
import com.company.project.module.familytree.support.FamilyTreeAuthorization;
import com.company.project.module.familytree.validator.TreeNavigationLinkValidator;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
class TreeNavigationLinkServiceImpl implements TreeNavigationLinkService {
    private final TreeNavigationLinkRepository links;
    private final FamilyTreeAuthorization authorization;
    private final ClanAuthorization callers;
    private final ClanRepository clans;
    private final FamilyTreeRepository trees;
    private final FamilyMemberRepository members;
    private final EntityManager em;
    private final AuditLogService audit;

    @Override
    @Transactional
    public TreeNavigationLinkResponse invite(Long clanId, Long sourceMemberId, String label, int expiresInDays) {
        TreeNavigationLinkValidator.invitation(sourceMemberId, label, expiresInDays);
        Clan source = authorization.lockClanForWrite(clanId);
        FamilyMember member = members.findByIdAndFamilyTreeClanId(sourceMemberId, clanId)
                .orElseThrow(() -> new ResourceNotFoundException("FamilyMember", sourceMemberId));
        requireShareable(member);
        String code = "TNL-" + UUID.randomUUID().toString().replace("-", "").toUpperCase();
        TreeNavigationLink link = new TreeNavigationLink();
        link.setCodeHash(hash(code));
        link.setSourceClan(source);
        link.setSourceMember(member);
        link.setLabel(label.trim());
        link.setStatus(TreeNavigationStatus.PENDING);
        link.setExpiresAt(Instant.now().plus(expiresInDays, ChronoUnit.DAYS));
        links.saveAndFlush(link);
        audit.append(new AuditEntry(callers.callerId(), "TREE_NAVIGATION_INVITE", "TREE_NAVIGATION_LINK",
                link.getId(), Map.of("sourceClanId", clanId, "sourceMemberId", sourceMemberId)));
        return response(link, code);
    }

    @Override
    public TreeNavigationLinkResponse preview(String code) {
        TreeNavigationLink link = byCode(code);
        if (link.getStatus() != TreeNavigationStatus.PENDING || !link.getExpiresAt().isAfter(Instant.now())
                || !shareable(link.getSourceMember()) || link.getSourceClan().getOwner() == null) {
            throw missing();
        }
        return response(link, null);
    }

    @Override
    @Transactional
    public TreeNavigationLinkResponse accept(Long clanId, String code, Long targetTreeId, Long targetFocusMemberId) {
        TreeNavigationLinkValidator.acceptance(targetTreeId, targetFocusMemberId);
        TreeNavigationLink link = byCode(code);
        Long sourceId = link.getSourceClan().getId();
        if (sourceId.equals(clanId)) {
            throw conflict();
        }
        lockClans(sourceId, clanId);
        Clan target = clans.findById(clanId).orElseThrow(() -> new ResourceNotFoundException("Clan", clanId));
        authorization.requireWrite(target);
        em.lock(link, LockModeType.PESSIMISTIC_WRITE);
        em.refresh(link);
        if (link.getStatus() != TreeNavigationStatus.PENDING || !link.getExpiresAt().isAfter(Instant.now())) {
            throw conflict();
        }
        requireShareable(link.getSourceMember());
        FamilyTree tree = trees.findById(targetTreeId)
                .filter(t -> t.getClan().getId().equals(clanId))
                .orElseThrow(() -> new ResourceNotFoundException("FamilyTree", targetTreeId));
        FamilyMember focus = members.findByIdAndFamilyTreeId(targetFocusMemberId, targetTreeId)
                .orElseThrow(() -> new ResourceNotFoundException("FamilyMember", targetFocusMemberId));
        requireShareable(focus);
        if (links.existsBySourceMemberIdAndTargetTreeIdAndStatus(link.getSourceMember().getId(), targetTreeId,
                TreeNavigationStatus.ACTIVE)) {
            throw conflict();
        }
        link.setTargetClan(target);
        link.setTargetTree(tree);
        link.setTargetFocusMember(focus);
        link.setApprovedBy(callers.caller());
        link.setApprovedAt(Instant.now());
        link.setStatus(TreeNavigationStatus.ACTIVE);
        links.flush();
        audit.append(new AuditEntry(callers.callerId(), "TREE_NAVIGATION_ACCEPT", "TREE_NAVIGATION_LINK",
                link.getId(), Map.of("sourceClanId", sourceId, "targetClanId", clanId,
                        "targetTreeId", targetTreeId)));
        return response(link, null);
    }

    @Override
    public List<TreeNavigationLinkResponse> links(Long treeId, List<Long> memberIds) {
        authorization.readTree(treeId);
        TreeNavigationLinkValidator.memberIds(memberIds);
        return links.findBySourceMemberFamilyTreeIdAndSourceMemberIdInAndStatus(treeId, memberIds,
                TreeNavigationStatus.ACTIVE).stream()
                .filter(link -> shareable(link.getSourceMember()) && shareable(link.getTargetFocusMember())
                        && link.getTargetClan() != null && link.getTargetClan().getOwner() != null
                        && link.getTargetTree() != null
                        && link.getTargetTree().getClan().getId().equals(link.getTargetClan().getId()))
                .map(link -> response(link, null)).toList();
    }

    @Override
    public List<TreeNavigationLinkResponse> received(Long clanId) {
        Clan clan = clans.findById(clanId).orElseThrow(() -> new ResourceNotFoundException("Clan", clanId));
        authorization.requireWrite(clan);
        return links.findByTargetClanIdAndStatus(clanId, TreeNavigationStatus.ACTIVE).stream()
                .map(link -> response(link, null)).toList();
    }

    @Override
    @Transactional
    public void revoke(Long clanId, Long linkId) {
        TreeNavigationLink link = links.findById(linkId).orElseThrow(TreeNavigationLinkServiceImpl::missing);
        Long sourceId = link.getSourceClan().getId();
        Long targetId = link.getTargetClan() == null ? null : link.getTargetClan().getId();
        if (!sourceId.equals(clanId) && !clanId.equals(targetId)) {
            throw missing();
        }
        if (targetId == null) {
            authorization.lockClanForWrite(sourceId);
        } else {
            lockClans(sourceId, targetId);
            authorization.requireWrite(clans.findById(clanId).orElseThrow(TreeNavigationLinkServiceImpl::missing));
        }
        em.lock(link, LockModeType.PESSIMISTIC_WRITE);
        em.refresh(link);
        if (link.getStatus() != TreeNavigationStatus.REVOKED) {
            link.setStatus(TreeNavigationStatus.REVOKED);
            link.setRevokedAt(Instant.now());
            links.flush();
            audit.append(new AuditEntry(callers.callerId(), "TREE_NAVIGATION_REVOKE", "TREE_NAVIGATION_LINK",
                    link.getId(), Map.of("sourceClanId", sourceId,
                            "targetClanId", targetId == null ? 0L : targetId)));
        }
    }

    private void lockClans(Long first, Long second) {
        clans.lockId(Math.min(first, second)).orElseThrow(TreeNavigationLinkServiceImpl::missing);
        clans.lockId(Math.max(first, second)).orElseThrow(TreeNavigationLinkServiceImpl::missing);
    }

    private TreeNavigationLink byCode(String code) {
        if (!TreeNavigationLinkValidator.code(code)) {
            throw missing();
        }
        return links.findByCodeHash(hash(code)).orElseThrow(TreeNavigationLinkServiceImpl::missing);
    }

    private static String hash(String code) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(code.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException(ex);
        }
    }

    private static boolean shareable(FamilyMember member) {
        return member != null && member.getVisibility() == GenealogyVisibility.MEMBERS_ONLY
                && !member.isArchived() && member.getMergedInto() == null
                && !member.isErasurePending() && !member.isDirectIdentifiersRemoved();
    }

    private static void requireShareable(FamilyMember member) {
        if (!shareable(member)) {
            throw conflict();
        }
    }

    private static TreeNavigationLinkResponse response(TreeNavigationLink link, String code) {
        return new TreeNavigationLinkResponse(link.getId(), link.getSourceMember().getId(),
                link.getSourceMember().getFullName(), link.getSourceClan().getName(), link.getLabel(),
                link.getStatus(), link.getTargetTree() == null ? null : link.getTargetTree().getId(),
                link.getTargetTree() == null ? null : link.getTargetTree().getName(),
                link.getTargetFocusMember() == null ? null : link.getTargetFocusMember().getId(),
                link.getExpiresAt(), code);
    }

    private static GenealogyException conflict() {
        return new GenealogyException("TREE_NAVIGATION_LINK_CONFLICT", "Tree navigation link is unavailable",
                HttpStatus.CONFLICT);
    }

    private static ResourceNotFoundException missing() {
        return new ResourceNotFoundException("TreeNavigationLink", 0L);
    }
}

package com.company.project.module.familytree.service.impl;

import com.company.project.common.exception.AccessDeniedException;
import com.company.project.common.exception.ResourceNotFoundException;
import com.company.project.common.exception.UnauthorizedException;
import com.company.project.common.response.PageResponse;
import com.company.project.module.clan.enums.MembershipStatus;
import com.company.project.module.clan.repository.ClanMembershipRepository;
import com.company.project.module.clan.service.ClanAuthorization;
import com.company.project.module.familytree.dto.request.AccountLinkRequest;
import com.company.project.module.familytree.dto.response.AccountLinkResponse;
import com.company.project.module.familytree.entity.MemberAccountLink;
import com.company.project.module.familytree.enums.AccountLinkStatus;
import com.company.project.module.familytree.enums.GenealogyVisibility;
import com.company.project.module.familytree.exception.GenealogyException;
import com.company.project.module.familytree.mapper.AccountLinkMapper;
import com.company.project.module.familytree.repository.FamilyMemberRepository;
import com.company.project.module.familytree.repository.FamilyTreeRepository;
import com.company.project.module.familytree.repository.MemberAccountLinkRepository;
import com.company.project.module.familytree.service.MemberAccountLinkService;
import com.company.project.module.familytree.support.FamilyTreeAuthorization;
import com.company.project.module.user.enums.UserStatus;
import com.company.project.module.user.repository.UserRepository;

import lombok.RequiredArgsConstructor;

import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
class MemberAccountLinkServiceImpl implements MemberAccountLinkService {
    private final FamilyTreeAuthorization auth;
    private final ClanAuthorization caller;
    private final FamilyTreeRepository trees;
    private final FamilyMemberRepository members;
    private final MemberAccountLinkRepository links;
    private final ClanMembershipRepository memberships;
    private final UserRepository users;
    private final AccountLinkMapper mapper;

    @Override
    @Transactional
    public AccountLinkResponse propose(Long treeId, AccountLinkRequest request) {
        var tree = auth.lockTreeForWrite(treeId);
        var m =
                members.findByIdAndFamilyTreeId(request.getMemberId(), treeId)
                        .orElseThrow(
                                () ->
                                        new ResourceNotFoundException(
                                                "FamilyMember", request.getMemberId()));
        if (m.isArchived() || m.getMergedInto() != null) {
            conflict("MEMBER_INACTIVE");
        }
        var target =
                users.findByIdAndStatus(request.getTargetUserId(), UserStatus.ACTIVE)
                        .orElseThrow(
                                () ->
                                        new ResourceNotFoundException(
                                                "User", request.getTargetUserId()));
        boolean targetOwner = tree.getClan().getOwner().getId().equals(target.getId());
        if (!targetOwner
                && (!memberships.existsByUserIdAndClanIdAndStatus(
                                target.getId(), tree.getClan().getId(), MembershipStatus.ACTIVE)
                        || m.getVisibility() != GenealogyVisibility.MEMBERS_ONLY)) {
            conflict("LINK_TARGET_CANNOT_READ");
        }
        if (links.existsByConfirmedMemberId(m.getId())
                || links.existsByFamilyTreeIdAndConfirmedUserId(treeId, target.getId())
                || links.existsByMemberIdAndTargetUserIdAndStatus(
                        m.getId(), target.getId(), AccountLinkStatus.PENDING)) {
            conflict("LINK_EXISTS");
        }
        var link =
                MemberAccountLink.builder()
                        .familyTree(tree)
                        .member(m)
                        .targetUser(target)
                        .proposedBy(caller.caller())
                        .status(AccountLinkStatus.PENDING)
                        .build();
        tree.setUpdatedAt(LocalDateTime.now());
        return mapper.response(links.saveAndFlush(link));
    }

    private MemberAccountLink link(Long treeId, Long id) {
        return links.findByIdAndFamilyTreeId(id, treeId)
                .orElseThrow(() -> new ResourceNotFoundException("AccountLink", id));
    }

    @Override
    public PageResponse<AccountLinkResponse> list(Long treeId, Pageable page) {
        var tree = auth.readTree(treeId);
        boolean owner = auth.isOwner(tree.getClan());
        return PageResponse.from(
                links.findAll(
                                (r, q, cb) ->
                                        cb.and(
                                                cb.equal(r.get("familyTree").get("id"), treeId),
                                                owner
                                                        ? cb.conjunction()
                                                        : cb.and(
                                                                cb.equal(
                                                                        r.get("targetUser")
                                                                                .get("id"),
                                                                        caller.callerId()),
                                                                cb.equal(
                                                                        r.get("member")
                                                                                .get("visibility"),
                                                                        GenealogyVisibility
                                                                                .MEMBERS_ONLY),
                                                                cb.isFalse(
                                                                        r.get("member")
                                                                                .get("archived")))),
                                page)
                        .map(mapper::response));
    }

    @Override
    public AccountLinkResponse get(Long treeId, Long id) {
        var l = link(treeId, id);
        auth.readTree(treeId);
        if (!auth.isOwner(l.getFamilyTree().getClan())
                && !l.getTargetUser().getId().equals(caller.callerId())) {
            throw new ResourceNotFoundException("AccountLink", id);
        }
        auth.requireMemberRead(l.getMember());
        return mapper.response(l);
    }

    @Override
    @Transactional
    public AccountLinkResponse confirm(Long treeId, Long id, long version) {
        var tree =
                trees.findOneById(treeId)
                        .orElseThrow(() -> new ResourceNotFoundException("FamilyTree", treeId));
        var l = link(treeId, id);
        if (!l.getTargetUser().getId().equals(caller.callerId())) {
            throw new AccessDeniedException("Only the target account can confirm");
        }
        auth.requireMemberRead(l.getMember());
        check(l, version);
        if (l.getStatus() != AccountLinkStatus.PENDING) {
            conflict("LINK_NOT_PENDING");
        }
        if (l.getMember().isArchived() || l.getMember().getMergedInto() != null) {
            conflict("MEMBER_INACTIVE");
        }
        var target =
                users.findByIdAndStatus(caller.callerId(), UserStatus.ACTIVE)
                        .orElseThrow(() -> new UnauthorizedException("Active user required"));
        if (links.existsByConfirmedMemberId(l.getMember().getId())
                || links.existsByFamilyTreeIdAndConfirmedUserId(treeId, target.getId())) {
            conflict("LINK_EXISTS");
        }
        l.setConfirmedUser(target);
        l.setConfirmedMember(l.getMember());
        l.setConfirmedAt(LocalDateTime.now());
        l.setStatus(AccountLinkStatus.CONFIRMED);
        tree.setUpdatedAt(LocalDateTime.now());
        links.flush();
        return mapper.response(l);
    }

    @Override
    @Transactional
    public AccountLinkResponse revoke(Long treeId, Long id, long version) {
        var tree =
                trees.findOneById(treeId)
                        .orElseThrow(() -> new ResourceNotFoundException("FamilyTree", treeId));
        var l = link(treeId, id);
        if (!l.getTargetUser().getId().equals(caller.callerId())) {
            auth.requireWrite(tree.getClan());
        }
        check(l, version);
        if (l.getStatus() == AccountLinkStatus.REVOKED) {
            conflict("LINK_REVOKED");
        }
        l.setConfirmedUser(null);
        l.setConfirmedMember(null);
        l.setRevokedAt(LocalDateTime.now());
        l.setRevokedBy(caller.caller());
        l.setStatus(AccountLinkStatus.REVOKED);
        tree.setUpdatedAt(LocalDateTime.now());
        links.flush();
        return mapper.response(l);
    }

    private void check(MemberAccountLink l, long version) {
        if (l.getVersion() != version) {
            conflict("VERSION_CONFLICT");
        }
    }

    private void conflict(String code) {
        throw new GenealogyException(code, "Account link cannot be applied", HttpStatus.CONFLICT);
    }
}

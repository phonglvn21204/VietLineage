package com.company.project.module.familytree.support;

import com.company.project.common.exception.ResourceNotFoundException;
import com.company.project.module.clan.entity.Clan;
import com.company.project.module.clan.enums.MembershipStatus;
import com.company.project.module.clan.repository.ClanMembershipRepository;
import com.company.project.module.clan.repository.ClanRepository;
import com.company.project.module.clan.service.ClanAuthorization;
import com.company.project.module.familytree.entity.FamilyMember;
import com.company.project.module.familytree.entity.FamilyTree;
import com.company.project.module.familytree.enums.GenealogyVisibility;
import com.company.project.module.familytree.repository.FamilyTreeRepository;

import lombok.RequiredArgsConstructor;

import org.springframework.stereotype.Component;

/** All legacy and new genealogy use cases share the same persisted clan scope. */
@Component
@RequiredArgsConstructor
public class FamilyTreeAuthorization {
    private final ClanAuthorization clanAuthorization;
    private final ClanMembershipRepository memberships;
    private final FamilyTreeRepository trees;
    private final ClanRepository clans;

    public Clan readClan(Long id) {
        Clan clan = clans.findById(id).orElseThrow(() -> new ResourceNotFoundException("Clan", id));
        requireRead(clan);
        return clan;
    }

    public Clan lockClanForWrite(Long id) {
        clans.lockId(id).orElseThrow(() -> new ResourceNotFoundException("Clan", id));
        Clan clan = clans.findById(id).orElseThrow(() -> new ResourceNotFoundException("Clan", id));
        requireWrite(clan);
        return clan;
    }

    public boolean isOwner(Clan clan) {
        return clan.getOwner() != null
                && clanAuthorization.callerId().equals(clan.getOwner().getId());
    }

    public void requireRead(Clan clan) {
        Long callerId = clanAuthorization.callerId();
        if (clan.getOwner() == null
                || (!isOwner(clan)
                        && !memberships.existsByUserIdAndClanIdAndStatus(
                                callerId, clan.getId(), MembershipStatus.ACTIVE))) {
            throw new ResourceNotFoundException("Clan", clan.getId());
        }
    }

    public void requireWrite(Clan clan) {
        clanAuthorization.requireOwner(clan);
    }

    public FamilyTree readTree(Long id) {
        FamilyTree tree =
                trees.findById(id)
                        .orElseThrow(() -> new ResourceNotFoundException("FamilyTree", id));
        requireRead(tree.getClan());
        return tree;
    }

    public FamilyTree lockTreeForWrite(Long id) {
        trees.lockClanByTreeId(id)
                .orElseThrow(() -> new ResourceNotFoundException("FamilyTree", id));
        FamilyTree tree =
                trees.findOneById(id)
                        .orElseThrow(() -> new ResourceNotFoundException("FamilyTree", id));
        requireWrite(tree.getClan());
        return tree;
    }

    /** Manager access is limited to the member profile create/update use cases. */
    public FamilyTree lockTreeForMemberWrite(Long id) {
        trees.lockClanByTreeId(id)
                .orElseThrow(() -> new ResourceNotFoundException("FamilyTree", id));
        FamilyTree tree = trees.findOneById(id)
                .orElseThrow(() -> new ResourceNotFoundException("FamilyTree", id));
        clanAuthorization.requireOwnerOrManager(tree.getClan());
        return tree;
    }

    public void requireMemberRead(FamilyMember member) {
        requireRead(member.getFamilyTree().getClan());
        if (member.getVisibility() != GenealogyVisibility.MEMBERS_ONLY
                        && !isOwner(member.getFamilyTree().getClan())
                || member.isArchived() && !isOwner(member.getFamilyTree().getClan())) {
            throw new ResourceNotFoundException("FamilyMember", member.getId());
        }
    }
}

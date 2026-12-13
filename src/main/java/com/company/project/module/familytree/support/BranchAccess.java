package com.company.project.module.familytree.support;

import com.company.project.common.exception.AccessDeniedException;
import com.company.project.common.exception.ResourceNotFoundException;
import com.company.project.module.clan.enums.MembershipStatus;
import com.company.project.module.clan.repository.ClanMembershipRepository;
import com.company.project.module.clan.service.ClanAuthorization;
import com.company.project.module.familytree.entity.FamilyBranch;
import com.company.project.module.familytree.entity.FamilyMember;
import com.company.project.module.familytree.enums.BranchStatus;
import com.company.project.module.familytree.enums.GenealogyVisibility;
import com.company.project.module.familytree.exception.GenealogyException;
import com.company.project.module.familytree.repository.FamilyBranchRepository;
import com.company.project.module.familytree.repository.FamilyTreeRepository;
import com.company.project.module.user.enums.UserStatus;
import jakarta.persistence.EntityManager;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Authoritative ancestry, independent of graph pagination and display visibility. */
@Component
@RequiredArgsConstructor
public class BranchAccess {
    private static final int ANCESTOR_LIMIT = 10000;
    private final FamilyBranchRepository branches;
    private final FamilyTreeRepository trees;
    private final ClanMembershipRepository memberships;
    private final ClanAuthorization caller;
    private final EntityManager em;

    public FamilyBranch lockForWrite(Long treeId, Long branchId) {
        caller.caller();
        trees.lockClanByTreeId(treeId).orElseThrow(() -> new ResourceNotFoundException("FamilyTree", treeId));
        trees.findOneById(treeId).orElseThrow(() -> new ResourceNotFoundException("FamilyTree", treeId));
        FamilyBranch branch = find(treeId, branchId);
        requireManage(branch, caller.callerId());
        return branch;
    }

    public FamilyBranch find(Long treeId, Long branchId) {
        return branches.findByIdAndTreeId(branchId, treeId)
                .orElseThrow(() -> new ResourceNotFoundException("FamilyBranch", branchId));
    }

    public boolean active(FamilyBranch branch) {
        FamilyMember root = branch.getRootMember();
        return branch.getTree().getClan().getOwner() != null && branch.getStatus() == BranchStatus.ACTIVE && root != null
                && root.getMergedInto() == null && !root.isErasurePending() && !root.isDirectIdentifiersRemoved()
                && root.getVisibility() == GenealogyVisibility.MEMBERS_ONLY;
    }

    public boolean canManage(FamilyBranch branch, Long userId) {
        return active(branch) && branch.isManagementEnabled() && branch.getHeadUser() != null
                && userId.equals(branch.getHeadUser().getId())
                && branch.getHeadUser().getStatus() == UserStatus.ACTIVE
                && memberships.existsByUserIdAndClanIdAndStatus(userId, branch.getTree().getClan().getId(), MembershipStatus.ACTIVE);
    }

    public void requireManage(FamilyBranch branch, Long userId) {
        // Serialize grant use with account/membership revocation as well as the clan/tree lock.
        if (em.createNativeQuery("select id from users where id=:user and status='ACTIVE' for update")
                .setParameter("user", userId).getResultList().isEmpty()) {
            throw new AccessDeniedException("Active branch manager account required");
        }
        em.createNativeQuery("select id from clan_memberships where user_id=:user and clan_id=:clan for update")
                .setParameter("user", userId).setParameter("clan", branch.getTree().getClan().getId()).getResultList();
        if (branch.getTree().getClan().getOwner() != null
                && userId.equals(branch.getTree().getClan().getOwner().getId()) && active(branch)) {
            return;
        }
        if (!canManage(branch, userId)) {
            throw new AccessDeniedException("Active branch management grant required");
        }
    }

    public void requireMember(FamilyBranch branch, FamilyMember member) {
        if (!member.getFamilyTree().getId().equals(branch.getTree().getId())
                || !ownerBranches(branch.getTree().getId(), member.getId()).equals(Set.of(branch.getId()))) {
            throw new AccessDeniedException("Member is outside the exclusive branch scope");
        }
        member.requireEditableGenealogy();
        if (member.isArchived() || member.isErasurePending() || member.isDirectIdentifiersRemoved()
                || member.getMergedInto() != null || member.getVisibility() != GenealogyVisibility.MEMBERS_ONLY) {
            throw new AccessDeniedException("Member is not editable in this branch");
        }
    }

    /** Stop at every branch root, including archived branches; overlap never grants write access. */
    private Set<Long> ownerBranches(Long treeId, Long memberId) {
        Set<Long> owners = traceBranches(treeId, memberId, false);
        // A hidden second ancestry must still veto overlapping grants, but cannot grant access.
        return owners.size() == 1 && traceBranches(treeId, memberId, true).equals(owners) ? owners : Set.of();
    }

    private Set<Long> traceBranches(Long treeId, Long memberId, boolean readable) {
        Map<Long, Long> roots = new HashMap<>();
        em.createQuery("select b.rootMember.id,b.id from FamilyBranch b where b.tree.id=:tree and b.rootMember is not null", Object[].class)
                .setParameter("tree", treeId).getResultList().forEach(row -> roots.put((Long) row[0], (Long) row[1]));
        Set<Long> owners = new HashSet<>();
        Set<Long> visited = new HashSet<>();
        Set<Long> frontier = new HashSet<>(Set.of(memberId));
        while (!frontier.isEmpty()) {
            List<Long> expand = new ArrayList<>();
            for (Long id : frontier) {
                if (!visited.add(id)) {
                    continue;
                }
                if (visited.size() > ANCESTOR_LIMIT) {
                    throw new GenealogyException("BRANCH_SCOPE_LIMIT", "Branch ancestry exceeds the safe authorization limit", HttpStatus.CONFLICT);
                }
                if (roots.containsKey(id)) {
                    owners.add(roots.get(id));
                } else {
                    expand.add(id);
                }
            }
            frontier = new HashSet<>();
            for (int start = 0; start < expand.size(); start += 200) {
                List<Long> ids = expand.subList(start, Math.min(start + 200, expand.size()));
                List<Long> parents = em.createQuery("select distinct r.fromMember.id from FamilyRelationship r "
                        + "where r.familyTree.id=:tree and r.fromMember.familyTree.id=:tree and r.toMember.familyTree.id=:tree "
                        + "and r.toMember.id in :ids and r.status=ACCEPTED and r.relationshipType=PARENT_CHILD "
                        + "and r.fromMember.mergedInto is null and r.toMember.mergedInto is null "
                        + "and r.fromMember.erasurePending=false and r.toMember.erasurePending=false "
                        + "and r.fromMember.directIdentifiersRemoved=false and r.toMember.directIdentifiersRemoved=false "
                        + (readable ? "and r.visibility=MEMBERS_ONLY and r.fromMember.visibility=MEMBERS_ONLY and r.toMember.visibility=MEMBERS_ONLY" : ""), Long.class)
                        .setParameter("tree", treeId).setParameter("ids", ids).setMaxResults(ANCESTOR_LIMIT + 1).getResultList();
                if (parents.size() > ANCESTOR_LIMIT) {
                    throw new GenealogyException("BRANCH_SCOPE_LIMIT", "Branch ancestry exceeds the safe authorization limit", HttpStatus.CONFLICT);
                }
                frontier.addAll(parents);
            }
        }
        return Set.copyOf(owners);
    }

    public List<Long> audienceBranches(Long userId) {
        Set<Long> result = new HashSet<>();
        var links = em.createQuery("select l.familyTree.id,l.member.id from MemberAccountLink l "
                + "where l.status=CONFIRMED and l.confirmedUser.id=:user and l.confirmedMember=l.member and l.member.familyTree=l.familyTree "
                + "and l.confirmedUser.status=ACTIVE and l.member.archived=false and l.member.mergedInto is null "
                + "and l.member.erasurePending=false and l.member.directIdentifiersRemoved=false and l.member.visibility=MEMBERS_ONLY "
                + "and exists (select m.id from ClanMembership m where m.user.id=:user "
                + "and m.clan=l.familyTree.clan and m.status=ACTIVE)", Object[].class)
                .setParameter("user", userId).getResultList();
        for (Object[] link : links) {
            Set<Long> ids = ownerBranches((Long) link[0], (Long) link[1]);
            if (ids.size() == 1) {
                FamilyBranch branch = branches.findById(ids.iterator().next()).orElseThrow();
                if (active(branch)) {
                    result.add(branch.getId());
                }
            }
        }
        return result.isEmpty() ? List.of(0L) : List.copyOf(result);
    }

    public List<Long> managedBranches(Long userId, Long clanId) {
        return em.createQuery("select b from FamilyBranch b where b.tree.clan.id=:clan and b.headUser.id=:user", FamilyBranch.class)
                .setParameter("clan", clanId).setParameter("user", userId).getResultList().stream()
                .filter(b -> canManage(b, userId)).map(FamilyBranch::getId).toList();
    }
}

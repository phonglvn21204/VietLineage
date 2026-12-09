package com.company.project.module.clan.support;

import com.company.project.common.exception.AccessDeniedException;
import com.company.project.common.exception.ResourceNotFoundException;
import com.company.project.module.clan.entity.Clan;
import com.company.project.module.clan.entity.ClanMembership;
import com.company.project.module.clan.enums.ClanTermStatus;
import com.company.project.module.clan.enums.MembershipStatus;
import com.company.project.module.clan.repository.ClanCommitteeMembershipRepository;
import com.company.project.module.clan.repository.ClanCommitteeTermRepository;
import com.company.project.module.clan.repository.ClanMembershipRepository;
import com.company.project.module.clan.repository.ClanRepository;
import com.company.project.module.clan.service.ClanAuthorization;
import com.company.project.module.familytree.entity.FamilyBranch;
import com.company.project.module.familytree.entity.MemberAccountLink;
import com.company.project.module.familytree.enums.AccountLinkStatus;
import com.company.project.module.familytree.enums.BranchStatus;
import com.company.project.module.familytree.enums.LifeStatus;
import com.company.project.module.familytree.repository.FamilyBranchRepository;
import com.company.project.module.user.entity.User;
import com.company.project.module.user.enums.UserStatus;
import com.company.project.module.user.repository.UserRepository;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class SuccessionAccess {
    private final ClanRepository clans;
    private final ClanMembershipRepository memberships;
    private final UserRepository users;
    private final FamilyBranchRepository branches;
    private final ClanCommitteeTermRepository terms;
    private final ClanCommitteeMembershipRepository appointments;
    private final ClanAuthorization caller;
    private final EntityManager em;
    private final Clock clock;

    public Clan clan(Long id, boolean write) {
        caller.caller();
        if (write) {
            clans.lockId(id).orElseThrow(() -> new ResourceNotFoundException("Clan", id));
        }
        Clan clan = clans.findById(id).orElseThrow(() -> new ResourceNotFoundException("Clan", id));
        if (write) {
            em.refresh(clan, LockModeType.PESSIMISTIC_WRITE);
        }
        if (clan.getOwner() == null || !clan.getOwner().getId().equals(caller.callerId())
                && !memberships.existsByUserIdAndClanIdAndStatus(caller.callerId(), id, MembershipStatus.ACTIVE)) {
            throw new ResourceNotFoundException("Clan", id);
        }
        return clan;
    }

    public User member(Long clanId, Long userId, boolean lock) {
        User user = users.findById(userId).orElseThrow(() -> new ResourceNotFoundException("User", userId));
        if (lock) {
            em.refresh(user, LockModeType.PESSIMISTIC_READ);
        }
        if (user.getStatus() != UserStatus.ACTIVE || !user.isEmailVerified()) {
            throw new AccessDeniedException("Verified active clan member required");
        }
        ClanMembership membership = memberships.findByUserIdAndClanId(userId, clanId)
                .orElseThrow(() -> new ResourceNotFoundException("Clan member", userId));
        if (lock) {
            em.refresh(membership, LockModeType.PESSIMISTIC_READ);
        }
        if (membership.getStatus() != MembershipStatus.ACTIVE) {
            throw new AccessDeniedException("Active clan membership required");
        }
        return user;
    }

    public FamilyBranch branch(Long clanId, Long branchId) {
        FamilyBranch branch = branches.findById(branchId)
                .filter(b -> b.getTree().getClan().getId().equals(clanId) && b.getStatus() == BranchStatus.ACTIVE)
                .orElseThrow(() -> new ResourceNotFoundException("FamilyBranch", branchId));
        return branch;
    }

    public Long holder(Clan clan, Long branchId) {
        if (branchId == null) {
            return clan.getOwner().getId();
        }
        User head = branch(clan.getId(), branchId).getHeadUser();
        return head == null ? null : head.getId();
    }

    public long holderVersion(Clan clan, Long branchId) {
        return branchId == null ? clan.getOwnershipVersion() : branch(clan.getId(), branchId).getLeadershipVersion();
    }

    public Council council(Long clanId) {
        return council(clanId, false);
    }

    public Council lockedCouncil(Long clanId) {
        return council(clanId, true);
    }

    private Council council(Long clanId, boolean lock) {
        LocalDate today = LocalDate.now(clock.withZone(ZoneId.of("Asia/Ho_Chi_Minh")));
        var term = terms.findByClanIdAndStatus(clanId, ClanTermStatus.CURRENT)
                .filter(t -> t.getTermStartDate() != null && t.getTermEndDate() != null
                        && !today.isBefore(t.getTermStartDate()) && !today.isAfter(t.getTermEndDate()));
        if (term.isEmpty()) {
            return new Council(Set.of(), hash("NO_COUNCIL"));
        }
        Set<Long> ids = new TreeSet<>();
        List<String> facts = new ArrayList<>();
        facts.add(term.get().getId() + ":" + term.get().getTermStartDate() + ":" + term.get().getTermEndDate()
                + ":" + term.get().getUpdatedAt());
        for (var appointment : appointments.findByTermId(term.get().getId())) {
            User user = appointment.getUser();
            var person = appointment.getFamilyMember();
            if (user == null) {
                continue;
            }
            if (lock) {
                em.refresh(user, LockModeType.PESSIMISTIC_READ);
                em.refresh(person, LockModeType.PESSIMISTIC_READ);
            }
            if (user.getStatus() != UserStatus.ACTIVE || !user.isEmailVerified()
                    || appointment.getStartDate() == null
                    || appointment.getStartDate().isAfter(today)
                    || appointment.getEndDate() != null && appointment.getEndDate().isBefore(today)
                    || person.isArchived() || person.isErasurePending() || person.isDirectIdentifiersRemoved()
                    || person.getMergedInto() != null || person.getLifeStatus() == LifeStatus.DECEASED) {
                continue;
            }
            var membership = memberships.findByUserIdAndClanId(user.getId(), clanId)
                    .filter(m -> m.getStatus() == MembershipStatus.ACTIVE);
            if (lock && membership.isPresent()) {
                em.refresh(membership.get(), LockModeType.PESSIMISTIC_READ);
                membership = membership.filter(m -> m.getStatus() == MembershipStatus.ACTIVE);
            }
            List<MemberAccountLink> links = em.createQuery("select l from MemberAccountLink l where l.member.id=:member "
                            + "and l.targetUser.id=:user and l.status=:status", MemberAccountLink.class)
                    .setParameter("member", person.getId()).setParameter("user", user.getId())
                    .setParameter("status", AccountLinkStatus.CONFIRMED).getResultList();
            if (lock) {
                for (MemberAccountLink link : links) {
                    em.refresh(link, LockModeType.PESSIMISTIC_READ);
                }
            }
            links = links.stream().filter(l -> l.getStatus() == AccountLinkStatus.CONFIRMED
                    && l.getConfirmedUser() != null && l.getConfirmedUser().getId().equals(user.getId())
                    && l.getConfirmedMember() != null && l.getConfirmedMember().getId().equals(person.getId())).toList();
            if (membership.isEmpty() || links.isEmpty()) {
                continue;
            }
            ids.add(user.getId());
            facts.add(appointment.getId() + ":" + user.getId() + ":" + person.getId() + ":" + appointment.getPosition()
                    + ":" + appointment.getStartDate() + ":" + appointment.getEndDate() + ":" + appointment.getUpdatedAt()
                    + ":" + membership.get().getId() + ":" + membership.get().getUpdatedAt()
                    + ":" + links.get(0).getId() + ":" + links.get(0).getVersion()
                    + ":" + user.getUpdatedAt() + ":" + person.getVersion());
        }
        facts.sort(String::compareTo);
        return new Council(Set.copyOf(ids), hash(String.join("|", facts)));
    }

    public void requireCouncil(Council council) {
        if (!council.userIds().contains(caller.callerId())) {
            throw new AccessDeniedException("Current internal council member required");
        }
    }

    public static String scope(Long branchId) {
        return branchId == null ? "CLAN_OWNER" : "BRANCH_HEAD:" + branchId;
    }

    private static String hash(String value) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException failure) {
            throw new IllegalStateException(failure);
        }
    }

    public record Council(Set<Long> userIds, String fingerprint) {}
}

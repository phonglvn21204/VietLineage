package com.company.project.module.event.support;

import com.company.project.common.exception.AccessDeniedException;
import com.company.project.common.exception.ResourceNotFoundException;
import com.company.project.module.clan.entity.Clan;
import com.company.project.module.event.entity.Event;
import com.company.project.module.familytree.support.BranchAccess;
import java.util.List;
import java.util.HashSet;
import com.company.project.module.clan.enums.MembershipStatus;
import com.company.project.module.clan.enums.ClanRoleType;
import com.company.project.module.clan.repository.ClanMembershipRepository;
import com.company.project.module.clan.repository.ClanRepository;
import com.company.project.module.clan.service.ClanAuthorization;
import com.company.project.module.event.exception.EventException;
import com.company.project.module.user.entity.User;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronizationManager;

@Component
@RequiredArgsConstructor
public class EventAuthorization {
    private final ClanAuthorization caller;
    private final BranchAccess branches;
    private final ClanRepository clans;
    private final ClanMembershipRepository memberships;
    private final EntityManager em;

    public User caller(Long principalId) {
        User user = caller.caller();
        if (!user.getId().equals(principalId)) {
            throw new AccessDeniedException("Event caller mismatch");
        }
        return user;
    }

    public Clan clan(Long id) {
        requireId(id);
        if (TransactionSynchronizationManager.isActualTransactionActive()
                && !TransactionSynchronizationManager.isCurrentTransactionReadOnly()) {
            // Genealogy writers lock clan before tree. Take the shared authority lock first:
            // inserting an Event later also needs a clan foreign-key lock on PostgreSQL.
            Clan clan = em.find(Clan.class, id, LockModeType.PESSIMISTIC_READ);
            if (clan == null) {
                throw notFound();
            }
            em.refresh(clan);
            return clan;
        }
        return clans.findById(id).orElseThrow(EventAuthorization::notFound);
    }

    public boolean isOwner(User user, Clan clan) {
        return clan.getOwner() != null && user.getId().equals(clan.getOwner().getId());
    }

    public boolean canManageEvents(User user, Clan clan) {
        if (isOwner(user, clan)) return true;
        return memberships.findByUserIdAndClanId(user.getId(), clan.getId())
                .filter(m -> m.getStatus() == MembershipStatus.ACTIVE)
                .map(m -> m.getRole() != null && m.getRole().getCode() == ClanRoleType.CLAN_MANAGER)
                .orElse(false);
    }

    public void requireRead(User user, Clan clan) {
        if (clan.getOwner() == null || !isOwner(user, clan)
                && !memberships.existsByUserIdAndClanIdAndStatus(user.getId(), clan.getId(), MembershipStatus.ACTIVE)) {
            throw notFound();
        }
    }

    public void requireWrite(User user, Clan clan) {
        if (!canManageEvents(user, clan)) {
            throw new AccessDeniedException("Only the verified clan owner or active manager may manage events");
        }
    }

    public void requireWrite(User user, Event event) {
        if (canManageEvents(user, event.getClan())) {
            return;
        }
        if (event.getBranch() == null) {
            throw new AccessDeniedException("Clan-wide events require a clan manager");
        }
        branches.requireManage(event.getBranch(), user.getId());
    }

    public List<Long> managedBranches(User user, Clan clan) {
        List<Long> ids = branches.managedBranches(user.getId(), clan.getId());
        return ids.isEmpty() ? List.of(0L) : ids;
    }

    public List<Long> readableBranches(User user, Clan clan) {
        var ids = new HashSet<>(branches.audienceBranches(user.getId()));
        ids.addAll(managedBranches(user, clan));
        return List.copyOf(ids);
    }

    public Clan lockClan(Long id) {
        clans.lockId(id).orElseThrow(EventAuthorization::notFound);
        return clan(id);
    }

    public static void requireId(Long id) {
        if (id == null || id <= 0) {
            throw EventException.invalidRequest();
        }
    }

    public static ResourceNotFoundException notFound() {
        return new ResourceNotFoundException("Event resource not found");
    }
}

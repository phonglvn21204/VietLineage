package com.company.project.module.subscription.support;

import com.company.project.common.exception.AccessDeniedException;
import com.company.project.common.exception.ResourceNotFoundException;
import com.company.project.module.clan.entity.Clan;
import com.company.project.module.clan.enums.MembershipStatus;
import com.company.project.module.clan.repository.ClanMembershipRepository;
import com.company.project.module.clan.service.ClanAuthorization;
import com.company.project.module.user.entity.User;
import com.company.project.module.user.enums.UserStatus;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class SubscriptionAccess {
    private final ClanAuthorization callers;
    private final ClanMembershipRepository memberships;
    private final EntityManager em;

    public User caller() {
        return callers.caller();
    }

    public Clan owner(Long clanId, boolean write) {
        User user = callers.caller();
        if (clanId == null || clanId <= 0) {
            throw new ResourceNotFoundException("Clan", clanId);
        }
        if (write) {
            em.lock(user, LockModeType.PESSIMISTIC_READ);
            em.refresh(user);
            if (user.getStatus() != UserStatus.ACTIVE) {
                throw new AccessDeniedException("Active clan owner required");
            }
        }
        Clan clan = em.find(Clan.class, clanId, write ? LockModeType.PESSIMISTIC_WRITE : LockModeType.NONE);
        if (clan == null) {
            throw new ResourceNotFoundException("Clan", clanId);
        }
        if (write) {
            em.refresh(clan);
        }
        callers.requireOwner(clan);
        return clan;
    }

    public Clan reader(Long clanId) {
        User user = callers.caller();
        Clan clan = em.find(Clan.class, clanId);
        if (clan == null || clan.getOwner() == null) {
            throw new ResourceNotFoundException("Clan", clanId);
        }
        if (!user.getId().equals(clan.getOwner().getId())
                && !memberships.existsByUserIdAndClanIdAndStatus(user.getId(), clanId, MembershipStatus.ACTIVE)) {
            throw new ResourceNotFoundException("Clan", clanId);
        }
        return clan;
    }
}

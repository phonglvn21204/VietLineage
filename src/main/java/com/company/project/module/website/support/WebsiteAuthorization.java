package com.company.project.module.website.support;

import com.company.project.common.exception.AccessDeniedException;
import com.company.project.common.exception.ResourceNotFoundException;
import com.company.project.common.exception.UnauthorizedException;
import com.company.project.module.clan.entity.Clan;
import com.company.project.module.clan.enums.ClanRoleType;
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
public class WebsiteAuthorization {
    private final ClanAuthorization callers;
    private final EntityManager em;
    private final ClanMembershipRepository memberships;

    public User caller(Long id) {
        User caller = callers.caller();
        if (!caller.getId().equals(id)) {
            throw denied();
        }
        return caller;
    }

    public Clan owner(Long userId, Long clanId, boolean writing) {
        if (clanId == null || clanId <= 0) {
            throw denied();
        }
        User user = caller(userId);
        if (writing) {
            em.lock(user, LockModeType.PESSIMISTIC_READ);
            em.refresh(user);
            if (user.getStatus() != UserStatus.ACTIVE) {
                throw new UnauthorizedException("Active user required");
            }
        }
        Clan clan = em.find(Clan.class, clanId, writing ? LockModeType.PESSIMISTIC_READ : LockModeType.NONE);
        if (clan == null) {
            throw denied();
        }
        if (writing) {
            em.refresh(clan);
        }
        if (clan.getOwner() == null || !clan.getOwner().getId().equals(userId)) {
            throw denied();
        }
        return clan;
    }

    public Clan contentManager(Long userId, Long clanId, boolean writing) {
        if (clanId == null || clanId <= 0) throw denied();
        User user = caller(userId);
        if (writing) {
            em.lock(user, LockModeType.PESSIMISTIC_READ);
            em.refresh(user);
            if (user.getStatus() != UserStatus.ACTIVE) throw new UnauthorizedException("Active user required");
        }
        Clan clan = em.find(Clan.class, clanId, writing ? LockModeType.PESSIMISTIC_READ : LockModeType.NONE);
        if (clan == null) throw denied();
        if (writing) em.refresh(clan);
        if (clan.getOwner() != null && clan.getOwner().getId().equals(userId)) return clan;
        boolean manager = memberships.findByUserIdAndClanId(userId, clanId)
                .filter(m -> m.getStatus() == MembershipStatus.ACTIVE)
                .map(m -> m.getRole() != null && m.getRole().getCode() == ClanRoleType.CLAN_MANAGER)
                .orElse(false);
        if (!manager) throw denied();
        return clan;
    }

    public static ResourceNotFoundException notFound() {
        return new ResourceNotFoundException("Website resource not found");
    }

    private static AccessDeniedException denied() {
        return new AccessDeniedException("Website management is unavailable for this account");
    }
}

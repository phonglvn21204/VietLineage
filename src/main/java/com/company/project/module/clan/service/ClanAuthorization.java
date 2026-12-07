package com.company.project.module.clan.service;

import com.company.project.common.exception.AccessDeniedException;
import com.company.project.common.exception.UnauthorizedException;
import com.company.project.module.clan.entity.Clan;
import com.company.project.module.clan.enums.ClanRoleType;
import com.company.project.module.clan.enums.MembershipStatus;
import com.company.project.module.clan.repository.ClanMembershipRepository;
import com.company.project.module.user.entity.User;
import com.company.project.module.user.enums.UserStatus;
import com.company.project.module.user.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

/**
 * Trust comes ONLY from a server-persisted clan.owner_id, NEVER client role/membership.
 */
@Component
@RequiredArgsConstructor
public class ClanAuthorization {
    private final UserRepository users;
    private final ClanMembershipRepository memberships;

    public Long callerId() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !(auth.getPrincipal() instanceof Long id) || !auth.isAuthenticated()) {
            throw new UnauthorizedException("Valid access token required");
        }
        return id;
    }

    public User caller() {
        return users.findById(callerId())
                .filter(u -> u.getStatus() == UserStatus.ACTIVE)
                .orElseThrow(() -> new UnauthorizedException("Active user required"));
    }

    public void requireOwner(Clan clan) {
        if (clan.getOwner() == null || !callerId().equals(clan.getOwner().getId())) {
            // All historic clans have owner_id NULL until a separate verified recovery.
            throw new AccessDeniedException("Clan management is unavailable for this account");
        }
    }

    public void requireOwnerOrManager(Clan clan) {
        Long userId = callerId();
        if (clan.getOwner() != null && userId.equals(clan.getOwner().getId())) {
            return;
        }
        boolean manager = memberships.findByUserIdAndClanId(userId, clan.getId())
                .filter(m -> m.getStatus() == MembershipStatus.ACTIVE)
                .map(m -> m.getRole() != null && m.getRole().getCode() == ClanRoleType.CLAN_MANAGER)
                .orElse(false);
        if (!manager) {
            throw new AccessDeniedException("Clan owner or active clan manager required");
        }
    }
}


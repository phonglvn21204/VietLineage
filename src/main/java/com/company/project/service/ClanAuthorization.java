package com.company.project.service;

import com.company.project.entity.Clan;
import com.company.project.entity.User;
import com.company.project.entity.enums.UserStatus;
import com.company.project.exception.AccessDeniedException;
import com.company.project.exception.UnauthorizedException;
import com.company.project.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

/** Trust comes ONLY from a server-persisted clan.owner_id, NEVER client role/membership. */
@Component
@RequiredArgsConstructor
public class ClanAuthorization {
    private final UserRepository users;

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
}

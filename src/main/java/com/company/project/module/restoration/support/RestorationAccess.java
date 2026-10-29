package com.company.project.module.restoration.support;

import com.company.project.module.clan.entity.Clan;
import com.company.project.module.restoration.exception.RestorationException;
import com.company.project.module.user.entity.User;
import com.company.project.module.user.enums.UserStatus;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class RestorationAccess {
    private final EntityManager em;

    public long caller() {
        var auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !(auth.getPrincipal() instanceof Long id)) {
            throw RestorationException.forbidden();
        }
        return id;
    }

    public Clan owner(Long userId, Long clanId) {
        if (clanId == null || clanId <= 0 || userId == null) {
            throw RestorationException.missing();
        }
        User user = em.find(User.class, userId, LockModeType.PESSIMISTIC_READ);
        if (user != null) {
            em.refresh(user, LockModeType.PESSIMISTIC_READ);
        }
        Clan clan = em.find(Clan.class, clanId, LockModeType.PESSIMISTIC_WRITE);
        if (clan != null) {
            em.refresh(clan, LockModeType.PESSIMISTIC_WRITE);
        }
        if (user == null || user.getStatus() != UserStatus.ACTIVE || !user.isEmailVerified()
                || clan == null || clan.getOwner() == null || !userId.equals(clan.getOwner().getId())) {
            throw RestorationException.forbidden();
        }
        return clan;
    }
}

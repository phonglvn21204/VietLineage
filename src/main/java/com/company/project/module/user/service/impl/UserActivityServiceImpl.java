package com.company.project.module.user.service.impl;

import com.company.project.common.exception.UnauthorizedException;
import com.company.project.module.clan.service.ClanAuthorization;
import com.company.project.module.user.enums.UserStatus;
import com.company.project.module.user.repository.UserRepository;
import com.company.project.module.user.service.UserActivityService;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import java.time.Clock;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class UserActivityServiceImpl implements UserActivityService {
    private final UserRepository users;
    private final ClanAuthorization caller;
    private final EntityManager em;
    private final Clock clock;

    @Override
    @Transactional
    public void record() {
        var user = users.findByIdAndStatus(caller.callerId(), UserStatus.ACTIVE)
                .orElseThrow(() -> new UnauthorizedException("Active user required"));
        em.refresh(user, LockModeType.PESSIMISTIC_WRITE);
        if (user.getStatus() != UserStatus.ACTIVE) { throw new UnauthorizedException("Active user required"); }
        if (user.getLastInteractiveAt() == null || user.getLastInteractiveAt().isBefore(clock.instant())) {
            user.setLastInteractiveAt(clock.instant());
        }
    }
}

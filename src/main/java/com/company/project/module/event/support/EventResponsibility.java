package com.company.project.module.event.support;

import com.company.project.module.clan.entity.Clan;
import com.company.project.module.event.exception.EventException;
import com.company.project.module.event.repository.EventResponsibleRepository;
import com.company.project.module.user.entity.User;
import com.company.project.module.user.enums.UserStatus;
import jakarta.persistence.EntityManager;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/** Assignment records a duty; it grants neither event management nor financial permissions. */
@Component
@RequiredArgsConstructor
public class EventResponsibility {
    private final EventResponsibleRepository accounts;
    private final EntityManager em;

    public User resolve(Clan clan, Long requestedId, Long previousId) {
        if (requestedId == null) return null;
        // Keeping a historical assignment must not block an unrelated edit after that account leaves.
        if (requestedId.equals(previousId)) return em.getReference(User.class, requestedId);
        return accounts.assignable(clan.getId(), clan.getOwner().getId(), UserStatus.ACTIVE, requestedId)
                .orElseThrow(EventException::invalidReference);
    }
}

package com.company.project.module.donation.support;

import com.company.project.common.exception.AccessDeniedException;
import com.company.project.common.exception.ResourceNotFoundException;
import com.company.project.common.exception.UnauthorizedException;
import com.company.project.module.clan.entity.Clan;
import com.company.project.module.clan.entity.ClanMembership;
import com.company.project.module.clan.enums.MembershipStatus;
import com.company.project.module.clan.repository.ClanMembershipRepository;
import com.company.project.module.clan.repository.ClanRepository;
import com.company.project.module.clan.service.ClanAuthorization;
import com.company.project.module.donation.exception.DonationException;
import com.company.project.module.user.entity.User;
import com.company.project.module.user.enums.UserStatus;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronizationManager;

@Component
@RequiredArgsConstructor
public class DonationAuthorization {
    private final ClanAuthorization callers;
    private final ClanRepository clans;
    private final ClanMembershipRepository memberships;
    private final EntityManager em;

    public User caller(Long id) {
        User user = callers.caller();
        if (!user.getId().equals(id)) {
            throw new AccessDeniedException("Donation management is unavailable for this account");
        }
        if (writing()) {
            user = em.createQuery("select u from User u where u.id=:id", User.class).setParameter("id", id)
                    .setLockMode(LockModeType.PESSIMISTIC_READ).getResultStream().findFirst()
                    .orElseThrow(() -> new UnauthorizedException("Active user required"));
            em.refresh(user);
            if (user.getStatus() != UserStatus.ACTIVE) {
                throw new UnauthorizedException("Active user required");
            }
        }
        return user;
    }

    public Clan owner(User user, Long clanId) {
        requireId(clanId);
        Clan clan = clans.findById(clanId).orElseThrow(() ->
                new AccessDeniedException("Donation management is unavailable for this account"));
        clan = scope(clanId);
        if (!isOwner(user, clan)) {
            throw new AccessDeniedException("Donation management is unavailable for this account");
        }
        return clan;
    }

    public Clan reader(User user, Long clanId) {
        requireId(clanId);
        Clan clan = scope(clanId);
        if (clan.getOwner() == null || !isOwner(user, clan)
                && !activeMember(user.getId(), clanId)) {
            throw notFound();
        }
        return clan;
    }

    public boolean isOwner(User user, Clan clan) {
        return clan.getOwner() != null && user.getId().equals(clan.getOwner().getId());
    }

    public Clan scope(Long clanId) {
        requireId(clanId);
        if (!writing()) {
            return clans.findById(clanId).orElseThrow(DonationAuthorization::notFound);
        }
        // Clan writes serialize receipt reservations and event expenses before lower financial locks.
        Clan clan = em.createQuery("select c from Clan c where c.id=:id", Clan.class).setParameter("id", clanId)
                .setLockMode(LockModeType.PESSIMISTIC_WRITE).getResultStream().findFirst()
                .orElseThrow(DonationAuthorization::notFound);
        em.refresh(clan);
        return clan;
    }

    private boolean activeMember(Long callerId, Long clanId) {
        if (!writing()) {
            return memberships.existsByUserIdAndClanIdAndStatus(callerId, clanId, MembershipStatus.ACTIVE);
        }
        var found = em.createQuery("select m from ClanMembership m where m.user.id=:user and m.clan.id=:clan", ClanMembership.class)
                .setParameter("user", callerId).setParameter("clan", clanId).setLockMode(LockModeType.PESSIMISTIC_READ)
                .getResultStream().findFirst();
        if (found.isEmpty()) {
            return false;
        }
        ClanMembership member = found.get();
        em.refresh(member);
        return member.getStatus() == MembershipStatus.ACTIVE;
    }

    private boolean writing() {
        return TransactionSynchronizationManager.isActualTransactionActive()
                && !TransactionSynchronizationManager.isCurrentTransactionReadOnly();
    }

    public static void requireId(Long id) {
        if (id == null || id <= 0) {
            throw DonationException.invalidRequest();
        }
    }

    public static ResourceNotFoundException notFound() {
        return new ResourceNotFoundException("Donation resource not found");
    }
}

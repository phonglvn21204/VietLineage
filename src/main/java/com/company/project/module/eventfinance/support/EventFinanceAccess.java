package com.company.project.module.eventfinance.support;

import com.company.project.common.exception.AccessDeniedException;
import com.company.project.module.clan.entity.Clan;
import com.company.project.module.clan.enums.MembershipStatus;
import com.company.project.module.clan.repository.ClanMembershipRepository;
import com.company.project.module.donation.support.DonationAuthorization;
import com.company.project.module.event.entity.Event;
import com.company.project.module.event.repository.EventRepository;
import com.company.project.module.eventfinance.entity.EventFinancePlan;
import com.company.project.module.eventfinance.exception.EventFinanceException;
import com.company.project.module.eventfinance.repository.EventFinancePlanRepository;
import com.company.project.module.user.entity.User;
import com.company.project.module.user.enums.UserStatus;

import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;

import lombok.RequiredArgsConstructor;

import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronizationManager;

@Component
@RequiredArgsConstructor
public class EventFinanceAccess {
    private final DonationAuthorization auth;
    private final EventRepository events;
    private final EventFinancePlanRepository plans;
    private final ClanMembershipRepository memberships;
    private final EntityManager em;

    public User caller(Long id) {
        return auth.caller(id);
    }

    public Clan owner(User actor, Long clanId) {
        return auth.owner(actor, clanId);
    }

    public boolean isOwner(User actor, Clan clan) {
        return auth.isOwner(actor, clan);
    }

    public Event event(Clan clan, Long eventId, boolean owner) {
        DonationAuthorization.requireId(eventId);
        return events.findVisibleById(clan.getId(), eventId, owner)
                .orElseThrow(DonationAuthorization::notFound);
    }

    public EventFinancePlan plan(User actor, Long clanId, Long eventId, boolean owner) {
        Clan clan = owner ? auth.owner(actor, clanId) : auth.reader(actor, clanId);
        Event event = event(clan, eventId, auth.isOwner(actor, clan));
        boolean writing = !TransactionSynchronizationManager.isCurrentTransactionReadOnly();
        if (writing) {
            em.refresh(event, LockModeType.PESSIMISTIC_READ);
        }
        EventFinancePlan plan =
                plans.findByEventIdAndClanId(eventId, clanId)
                        .orElseThrow(DonationAuthorization::notFound);
        if (!auth.isOwner(actor, clan) && plan.getState().equals("DRAFT")) {
            throw DonationAuthorization.notFound();
        }
        if (writing) {
            em.lock(plan, LockModeType.PESSIMISTIC_WRITE);
            em.refresh(plan);
        }
        return plan;
    }

    public EventFinancePlan ownReceiptPlan(User actor, Long clanId, Long eventId) {
        EventFinancePlan plan =
                plans.findByEventIdAndClanId(eventId, clanId)
                        .orElseThrow(DonationAuthorization::notFound);
        // Receipt detail checks donor/current Owner afterwards; leaving a clan does not erase one's
        // own history.
        return plan;
    }

    public User member(Long id, Clan clan) {
        DonationAuthorization.requireId(id);
        User user = em.find(User.class, id);
        if (user == null
                || user.getStatus() != UserStatus.ACTIVE
                || !auth.isOwner(user, clan)
                        && !memberships.existsByUserIdAndClanIdAndStatus(
                                id, clan.getId(), MembershipStatus.ACTIVE)) {
            throw EventFinanceException.invalid();
        }
        return user;
    }

    public void requireOwnerOrDonor(User actor, EventFinancePlan plan, User donor) {
        if (!auth.isOwner(actor, plan.getClan()) && !actor.getId().equals(donor.getId())) {
            throw DonationAuthorization.notFound();
        }
    }

    public void requireOwner(User actor, EventFinancePlan plan) {
        if (!auth.isOwner(actor, plan.getClan())) {
            throw new AccessDeniedException("Only the current clan owner may manage event finance");
        }
    }

    public static void version(long actual, long expected) {
        if (actual != expected) {
            throw EventFinanceException.version();
        }
    }

    public static void mutable(EventFinancePlan plan) {
        if (plan.getState().equals("SETTLED")) {
            throw EventFinanceException.conflict();
        }
    }
}

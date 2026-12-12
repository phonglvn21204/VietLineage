package com.company.project.module.donation.support;

import com.company.project.module.donation.entity.DonationCampaign;
import com.company.project.module.donation.entity.FundAccount;
import com.company.project.module.donation.exception.DonationException;
import com.company.project.module.donation.repository.DonationCampaignRepository;
import com.company.project.module.donation.repository.FundAccountRepository;
import com.company.project.module.event.entity.Event;
import com.company.project.module.event.enums.EventStatus;
import com.company.project.module.event.repository.EventRepository;
import com.company.project.module.event.support.EventReferenceGuard;
import jakarta.persistence.EntityManager;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Objects;
import java.util.TreeSet;

@Component
@RequiredArgsConstructor
public class DonationConfigurationLocks {
    private final EventReferenceGuard references;
    private final EventRepository events;
    private final FundAccountRepository accounts;
    private final DonationCampaignRepository campaigns;
    private final EntityManager em;

    public DonationCampaign stopCampaign(Long clanId, Long id, long version) {
        DonationAuthorization.requireId(id);
        // Stopping intake never reads or changes a held Event or its references.
        campaigns.lockId(id, clanId).orElseThrow(DonationAuthorization::notFound);
        DonationCampaign campaign = campaigns.findById(id).orElseThrow(DonationAuthorization::notFound);
        em.refresh(campaign);
        if (campaign.getVersion() != version) {
            throw DonationException.versionConflict();
        }
        return campaign;
    }

    public DonationCampaign campaign(Long clanId, Long id, long version, Long candidateEvent, Long candidateAccount) {
        DonationAuthorization.requireId(id);
        List<Object[]> ids = campaigns.referenceIds(id, clanId);
        if (ids.isEmpty()) {
            throw DonationAuthorization.notFound();
        }
        Long oldEvent = (Long) ids.get(0)[0];
        Long oldAccount = (Long) ids.get(0)[1];
        lockEvents(clanId, oldEvent, candidateEvent);
        TreeSet<Long> accountIds = ids(oldAccount, candidateAccount);
        for (Long accountId : accountIds) {
            account(clanId, accountId);
        }
        campaigns.lockId(id, clanId).orElseThrow(DonationAuthorization::notFound);
        DonationCampaign campaign = campaigns.findById(id).orElseThrow(DonationAuthorization::notFound);
        em.refresh(campaign);
        Long currentEvent = campaign.getEvent() == null ? null : campaign.getEvent().getId();
        Long currentAccount = campaign.getFundAccountVersion() == null ? null
                : campaign.getFundAccountVersion().getFundAccount().getId();
        if (campaign.getVersion() != version || !Objects.equals(oldEvent, currentEvent)
                || !Objects.equals(oldAccount, currentAccount)) {
            throw DonationException.versionConflict();
        }
        return campaign;
    }

    public FundAccount account(Long clanId, Long id) {
        DonationAuthorization.requireId(id);
        accounts.lockId(id, clanId).orElseThrow(DonationException::invalidReference);
        FundAccount account = accounts.findById(id).orElseThrow(DonationException::invalidReference);
        em.refresh(account);
        return account;
    }

    public Event attachEvent(Long clanId, Long id, boolean opening) {
        if (id == null) {
            return null;
        }
        Event event = events.findByIdAndClanId(id, clanId).orElseThrow(DonationException::invalidReference);
        if (event.getBranch() != null) {
            throw DonationException.invalidReference();
        }
        if (opening && event.getStatus() != EventStatus.PUBLISHED) {
            throw DonationException.stateConflict();
        }
        if (events.findVisibleById(clanId, id, !opening).isEmpty()) {
            throw DonationException.invalidReference();
        }
        return event;
    }

    public void lockEvents(Long clanId, Long first, Long second) {
        TreeSet<Long> eventIds = ids(first, second);
        // Collect all tree IDs before any Event lock, including replacement references.
        TreeSet<Long> treeIds = new TreeSet<>();
        for (Long id : eventIds) {
            DonationAuthorization.requireId(id);
            events.findRelatedTreeId(clanId, id).ifPresent(treeIds::add);
        }
        for (Long treeId : treeIds) {
            em.createNativeQuery("select id from family_trees where id = :id for update")
                    .setParameter("id", treeId).getResultList();
        }
        TreeSet<Long> locationIds = new TreeSet<>();
        for (Long id : eventIds) {
            events.lockIdByIdAndClanId(id, clanId).orElseThrow(DonationException::invalidReference);
            Event event = events.findByIdAndClanId(id, clanId).orElseThrow(DonationException::invalidReference);
            if (event.getBranch() != null) {
                throw DonationException.invalidReference();
            }
            em.refresh(event);
            references.requireCurrent(event, treeIds);
            if (event.getLocation() != null) {
                locationIds.add(event.getLocation().getId());
            }
        }
        for (Long id : locationIds) {
            em.createNativeQuery("select id from locations where id = :id for update").setParameter("id", id)
                    .getResultList();
        }
    }

    private TreeSet<Long> ids(Long first, Long second) {
        TreeSet<Long> result = new TreeSet<>();
        if (first != null) {
            result.add(first);
        }
        if (second != null) {
            result.add(second);
        }
        return result;
    }
}

package com.company.project.module.donation.support;

import com.company.project.common.exception.AccessDeniedException;
import com.company.project.module.donation.entity.DonationCampaign;
import com.company.project.module.donation.exception.DonationException;
import com.company.project.module.donation.repository.DonationCampaignRepository;
import jakarta.persistence.EntityManager;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import java.util.List;
import java.util.Objects;
import java.util.TreeSet;

@Component
@RequiredArgsConstructor
public class DonationDispositionLocks {
    private final EntityManager em;
    private final DonationConfigurationLocks locks;
    private final DonationCampaignRepository campaigns;

    public CampaignPair lock(Long donation, Long targetId, Long caller) {
        List<?> rows = em.createNativeQuery("select clan_id,campaign_id from donations where id=:id and donor_id=:caller")
                .setParameter("id", donation).setParameter("caller", caller).getResultList();
        if (rows.isEmpty()) {
            throw new AccessDeniedException("Donation operation is unavailable for this account");
        }
        Object[] ids = (Object[]) rows.get(0);
        Long clan = ((Number) ids[0]).longValue();
        if (ids[1] == null || targetId == null) {
            throw DonationException.invalidReference();
        }
        Long sourceId = ((Number) ids[1]).longValue();
        if (sourceId.equals(targetId)) {
            throw DonationException.invalidReference();
        }
        List<Object[]> targetIds = campaigns.referenceIds(targetId, clan);
        List<Object[]> sourceIds = campaigns.referenceIds(sourceId, clan);
        if (targetIds.isEmpty() || sourceIds.isEmpty()) {
            throw DonationException.invalidReference();
        }
        Long event = (Long) targetIds.get(0)[0];
        Long account = (Long) targetIds.get(0)[1];
        locks.lockEvents(clan, null, event);
        TreeSet<Long> funds = new TreeSet<>();
        if (account != null) {
            funds.add(account);
        }
        if (sourceIds.get(0)[1] != null) {
            funds.add((Long) sourceIds.get(0)[1]);
        }
        for (Long fund : funds) {
            locks.account(clan, fund);
        }
        TreeSet<Long> campaignIds = new TreeSet<>(List.of(sourceId, targetId));
        for (Long campaign : campaignIds) {
            campaigns.lockId(campaign, clan).orElseThrow(DonationException::invalidReference);
        }
        DonationCampaign source = campaigns.findById(sourceId).orElseThrow(DonationException::invalidReference);
        DonationCampaign target = campaigns.findById(targetId).orElseThrow(DonationException::invalidReference);
        em.refresh(source);
        em.refresh(target);
        Long currentEvent = target.getEvent() == null ? null : target.getEvent().getId();
        Long currentAccount = target.getFundAccountVersion() == null ? null : target.getFundAccountVersion().getFundAccount().getId();
        if (!Objects.equals(event, currentEvent) || !Objects.equals(account, currentAccount)) {
            throw DonationException.versionConflict();
        }
        return new CampaignPair(source, target);
    }

    public record CampaignPair(DonationCampaign source, DonationCampaign target) {
    }
}

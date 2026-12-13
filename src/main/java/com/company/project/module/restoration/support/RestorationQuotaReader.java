package com.company.project.module.restoration.support;

import com.company.project.module.restoration.dto.response.RestorationUsageResponse;
import com.company.project.module.restoration.enums.RestorationQuotaState;
import com.company.project.module.restoration.exception.RestorationException;
import com.company.project.module.restoration.repository.RestorationRequestRepository;
import com.company.project.module.subscription.repository.ClanSubscriptionPeriodRepository;
import com.company.project.module.subscription.repository.SubscriptionOrderRepository;
import com.company.project.module.subscription.enums.SubscriptionOrderState;
import java.time.Instant;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class RestorationQuotaReader {
    private final ClanSubscriptionPeriodRepository periods;
    private final RestorationRequestRepository requests;
    private final SubscriptionOrderRepository orders;

    public RestorationUsageResponse read(Long clanId, Long periodId) {
        var period = periodId == null ? periods.current(clanId, Instant.now())
                : periods.findById(periodId).filter(p -> clanId.equals(p.getClan().getId()));
        if (periodId != null && period.isEmpty()) {
            throw RestorationException.missing();
        }
        Long standalone = periodId == null
                ? orders.sumStandaloneRestorationCredits(clanId, SubscriptionOrderState.PAID) : Long.valueOf(0);
        long standaloneCredits = standalone == null ? 0 : standalone;
        long standaloneReserved = periodId == null
                ? requests.countByClanIdAndSubscriptionPeriodIdIsNullAndQuotaState(clanId, RestorationQuotaState.RESERVED) : 0;
        long standaloneConsumed = periodId == null
                ? requests.countByClanIdAndSubscriptionPeriodIdIsNullAndQuotaState(clanId, RestorationQuotaState.CONSUMED) : 0;
        if (period.isEmpty()) {
            return usage(null, standaloneCredits, standaloneConsumed, standaloneReserved, null, null);
        }
        var p = period.get();
        Integer baseLimit = p.getOrder().getMaxRetroRestorationsSnapshot();
        if (baseLimit == null || baseLimit < 0 || baseLimit > 1_000_000) {
            throw RestorationException.unavailable();
        }
        Long purchased = orders.sumRestorationCredits(p.getId(), SubscriptionOrderState.PAID);
        long addonCredits = purchased == null ? 0 : purchased;
        long reserved = requests.countByClanIdAndSubscriptionPeriodIdAndQuotaState(clanId, p.getId(), RestorationQuotaState.RESERVED);
        long consumed = requests.countByClanIdAndSubscriptionPeriodIdAndQuotaState(clanId, p.getId(), RestorationQuotaState.CONSUMED);
        return usage(p.getId(), (long) baseLimit + addonCredits + standaloneCredits,
                consumed + standaloneConsumed, reserved + standaloneReserved, p.getStartsAt(), p.getEndsAt());
    }

    public Long admissionPeriodId(Long clanId) {
        var period = periods.current(clanId, Instant.now());
        if (period.isEmpty()) {
            return null;
        }
        var p = period.get();
        Long purchased = orders.sumRestorationCredits(p.getId(), SubscriptionOrderState.PAID);
        long limit = (long) p.getOrder().getMaxRetroRestorationsSnapshot() + (purchased == null ? 0 : purchased);
        long used = requests.countByClanIdAndSubscriptionPeriodIdAndQuotaState(clanId, p.getId(), RestorationQuotaState.RESERVED)
                + requests.countByClanIdAndSubscriptionPeriodIdAndQuotaState(clanId, p.getId(), RestorationQuotaState.CONSUMED);
        return used < limit ? p.getId() : null;
    }

    private RestorationUsageResponse usage(Long periodId, long limit, long consumed, long reserved,
            Instant startsAt, Instant endsAt) {
        if (limit < 0 || limit > 1_000_000) {
            throw RestorationException.unavailable();
        }
        return new RestorationUsageResponse(periodId, (int) limit, consumed, reserved,
                Math.max(0, limit - consumed - reserved), startsAt, endsAt);
    }
}

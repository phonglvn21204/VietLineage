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
        if (period.isEmpty()) {
            return new RestorationUsageResponse(null, 0, 0, 0, 0, null, null);
        }
        var p = period.get();
        Integer baseLimit = p.getOrder().getMaxRetroRestorationsSnapshot();
        if (baseLimit == null || baseLimit < 0 || baseLimit > 1_000_000) {
            throw RestorationException.unavailable();
        }
        Long purchased = orders.sumRestorationCredits(p.getId(), SubscriptionOrderState.PAID);
        long addonCredits = purchased == null ? 0 : purchased;
        long totalLimit = (long) baseLimit + addonCredits;
        if (addonCredits < 0 || totalLimit > 1_000_000) {
            throw RestorationException.unavailable();
        }
        int limit = (int) totalLimit;
        long reserved = requests.countByClanIdAndSubscriptionPeriodIdAndQuotaState(clanId, p.getId(), RestorationQuotaState.RESERVED);
        long consumed = requests.countByClanIdAndSubscriptionPeriodIdAndQuotaState(clanId, p.getId(), RestorationQuotaState.CONSUMED);
        return new RestorationUsageResponse(p.getId(), limit, consumed, reserved, Math.max(0, limit - consumed - reserved),
                p.getStartsAt(), p.getEndsAt());
    }
}

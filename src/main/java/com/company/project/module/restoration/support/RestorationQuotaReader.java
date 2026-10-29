package com.company.project.module.restoration.support;

import com.company.project.module.restoration.dto.response.RestorationUsageResponse;
import com.company.project.module.restoration.enums.RestorationQuotaState;
import com.company.project.module.restoration.exception.RestorationException;
import com.company.project.module.restoration.repository.RestorationRequestRepository;
import com.company.project.module.subscription.repository.ClanSubscriptionPeriodRepository;
import java.time.Instant;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class RestorationQuotaReader {
    private final ClanSubscriptionPeriodRepository periods;
    private final RestorationRequestRepository requests;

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
        Integer limit = p.getOrder().getMaxRetroRestorationsSnapshot();
        if (limit == null || limit < 0 || limit > 1000000) {
            throw RestorationException.unavailable();
        }
        long reserved = requests.countByClanIdAndSubscriptionPeriodIdAndQuotaState(clanId, p.getId(), RestorationQuotaState.RESERVED);
        long consumed = requests.countByClanIdAndSubscriptionPeriodIdAndQuotaState(clanId, p.getId(), RestorationQuotaState.CONSUMED);
        return new RestorationUsageResponse(p.getId(), limit, consumed, reserved, Math.max(0, limit - consumed - reserved),
                p.getStartsAt(), p.getEndsAt());
    }
}

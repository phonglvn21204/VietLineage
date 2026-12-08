package com.company.project.module.eventfinance.support;

import com.company.project.common.time.BusinessTime;

import com.company.project.module.eventfinance.entity.EventFinancePlan;
import com.company.project.module.eventfinance.exception.EventFinanceException;

import java.time.LocalDateTime;

public final class EventCollectionWindow {
    private EventCollectionWindow() {}

    public static LocalDateTime now() {
        return BusinessTime.nowVietnam();
    }

    public static LocalDateTime earlier(LocalDateTime first, LocalDateTime second) {
        return first == null || second != null && second.isBefore(first) ? second : first;
    }

    public static LocalDateTime cutoff(EventFinancePlan plan) {
        return earlier(plan.getCollectionClosesAt(), plan.getEvent().getEndTime());
    }

    public static boolean due(LocalDateTime cutoff, LocalDateTime time) {
        return cutoff != null && !time.isBefore(cutoff);
    }

    public static void requireIntake(EventFinancePlan plan, LocalDateTime time) {
        if (due(cutoff(plan), time)) {
            throw EventFinanceException.collectionEnded();
        }
    }
}

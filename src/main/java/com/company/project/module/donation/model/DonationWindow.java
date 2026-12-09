package com.company.project.module.donation.model;

import com.company.project.common.time.BusinessTime;

import com.company.project.module.donation.exception.DonationException;

import java.time.LocalDateTime;
import java.time.ZoneId;

public record DonationWindow(LocalDateTime opensAt, LocalDateTime closesAt) {
    public static final ZoneId BUSINESS_ZONE = BusinessTime.VIETNAM_ZONE;

    public DonationWindow {
        validateTime(opensAt);
        validateTime(closesAt);
        if (opensAt == null || (closesAt != null && !closesAt.isAfter(opensAt))) {
            throw DonationException.invalidRequest();
        }
    }

    public boolean contains(LocalDateTime now) {
        if (now == null) {
            throw DonationException.invalidRequest();
        }
        return !now.isBefore(opensAt) && (closesAt == null || now.isBefore(closesAt));
    }

    private static void validateTime(LocalDateTime value) {
        if (value != null && (value.getYear() < 1 || value.getYear() > 9999 || value.getNano() != 0)) {
            throw DonationException.invalidRequest();
        }
    }
}

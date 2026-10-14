package com.company.project.module.donation.dto.request;

import com.company.project.module.donation.enums.DonationCampaignStatus;
import com.company.project.module.donation.exception.DonationException;
import org.springframework.util.MultiValueMap;

import java.util.Set;

public record DonationListRequest(int page, int size, DonationCampaignStatus status) {
    public static DonationListRequest fromQuery(MultiValueMap<String, String> query, boolean campaign) {
        requireParameters(query, campaign ? Set.of("page", "size", "status") : Set.of("page", "size"));
        try {
            DonationCampaignStatus status = query.containsKey("status")
                    ? DonationCampaignStatus.valueOf(query.getFirst("status")) : null;
            int page = integer(query, "page", 0);
            int size = integer(query, "size", 20);
            if (size < 1 || size > 100 || (long) page * size > Integer.MAX_VALUE) {
                throw DonationException.invalidRequest();
            }
            return new DonationListRequest(page, size, status);
        } catch (IllegalArgumentException ex) {
            throw DonationException.invalidRequest();
        }
    }

    public static void requireParameters(MultiValueMap<String, String> query, Set<String> allowed) {
        query.forEach((key, values) -> {
            if (!allowed.contains(key) || values == null || values.size() != 1
                    || values.get(0) == null || values.get(0).isBlank()) {
                throw DonationException.invalidRequest();
            }
        });
    }

    private static int integer(MultiValueMap<String, String> query, String key, int fallback) {
        String value = query.getFirst(key);
        if (value == null) {
            return fallback;
        }
        if (!value.matches("[0-9]+")) {
            throw DonationException.invalidRequest();
        }
        return Integer.parseInt(value);
    }
}

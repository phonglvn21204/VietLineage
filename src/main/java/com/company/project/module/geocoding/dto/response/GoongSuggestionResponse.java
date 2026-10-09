package com.company.project.module.geocoding.dto.response;


/**
 * Public, allowlisted fields; Goong raw JSON and API key are never sent to clients.
 */
public record GoongSuggestionResponse(
        String placeId,
        String description,
        String mainText,
        String secondaryText,
        String commune,
        String district,
        String province) {
}


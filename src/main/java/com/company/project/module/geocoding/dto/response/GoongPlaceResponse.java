package com.company.project.module.geocoding.dto.response;


/**
 * Address and optional administrative fields, plus confirmed finite coordinates.
 */
public record GoongPlaceResponse(
        String placeId,
        String name,
        String formattedAddress,
        String commune,
        String district,
        String province,
        Double latitude,
        Double longitude) {
}


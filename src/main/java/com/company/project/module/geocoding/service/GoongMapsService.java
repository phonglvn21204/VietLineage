package com.company.project.module.geocoding.service;

import com.company.project.module.geocoding.dto.response.GoongPlaceResponse;
import com.company.project.module.geocoding.dto.response.GoongSuggestionResponse;

import java.util.List;

/**
 * Provider-independent contract for Task 12C. No location DB writes.
 */
public interface GoongMapsService {
    List<GoongSuggestionResponse> autocomplete(String input, Double latitude, Double longitude, int limit);

    GoongPlaceResponse detail(String placeId);

    List<GoongPlaceResponse> geocode(String address);

    List<GoongPlaceResponse> reverseGeocode(double latitude, double longitude);
}


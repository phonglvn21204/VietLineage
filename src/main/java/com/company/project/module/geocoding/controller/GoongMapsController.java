package com.company.project.module.geocoding.controller;

import com.company.project.common.exception.BadRequestException;
import com.company.project.common.response.ApiResponse;
import com.company.project.module.geocoding.dto.response.GoongPlaceResponse;
import com.company.project.module.geocoding.dto.response.GoongSuggestionResponse;
import com.company.project.module.geocoding.service.GoongMapsService;
import com.company.project.module.geocoding.service.GoongRateLimiter;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * Task 12C: Goong REST proxy. All routes remain JWT-protected through the
 * existing anyRequest().authenticated() rule. No clan/location writes.
 * Place ID is a QUERY PARAM because Goong IDs can contain '/' and '='.
 */
@RestController
@RequestMapping("/api/v1/maps")
@RequiredArgsConstructor
public class GoongMapsController {
    private final GoongMapsService maps;
    private final GoongRateLimiter rateLimiter;

    @GetMapping("/places/autocomplete")
    public ApiResponse<List<GoongSuggestionResponse>> autocomplete(
            @AuthenticationPrincipal Long callerId,
            @RequestParam(required = false) String input,
            @RequestParam(required = false) String latitude,
            @RequestParam(required = false) String longitude,
            @RequestParam(defaultValue = "5") String limit) {
        String keyword = requireText("input", input, 2, 120);
        int max = parseLimit(limit);
        if ((latitude == null) != (longitude == null)) {
            throw new BadRequestException("latitude and longitude must be provided together");
        }
        Double lat = latitude == null ? null : coordinate("latitude", latitude, 90);
        Double lng = longitude == null ? null : coordinate("longitude", longitude, 180);
        rateLimiter.acquire(callerId);
        return ApiResponse.success(maps.autocomplete(keyword, lat, lng, max));
    }

    @GetMapping("/places/detail")
    public ApiResponse<GoongPlaceResponse> detail(
            @AuthenticationPrincipal Long callerId, @RequestParam(required = false) String placeId) {
        String id = requireText("placeId", placeId, 1, 1024);
        rateLimiter.acquire(callerId);
        return ApiResponse.success(maps.detail(id));
    }

    @GetMapping("/geocode")
    public ApiResponse<List<GoongPlaceResponse>> geocode(
            @AuthenticationPrincipal Long callerId, @RequestParam(required = false) String address) {
        String normalized = requireText("address", address, 2, 255);
        rateLimiter.acquire(callerId);
        return ApiResponse.success(maps.geocode(normalized));
    }

    @GetMapping("/reverse-geocode")
    public ApiResponse<List<GoongPlaceResponse>> reverseGeocode(
            @AuthenticationPrincipal Long callerId,
            @RequestParam(required = false) String latitude,
            @RequestParam(required = false) String longitude) {
        double lat = coordinate("latitude", latitude, 90);
        double lng = coordinate("longitude", longitude, 180);
        rateLimiter.acquire(callerId);
        return ApiResponse.success(maps.reverseGeocode(lat, lng));
    }

    private String requireText(String name, String value, int min, int max) {
        if (value == null || value.strip().length() < min || value.strip().length() > max
                || value.indexOf('\r') >= 0 || value.indexOf('\n') >= 0) {
            throw new BadRequestException(name + " must contain " + min + " to " + max + " characters");
        }
        return value.strip();
    }

    private int parseLimit(String value) {
        try {
            int parsed = Integer.parseInt(value);
            if (parsed >= 1 && parsed <= 10) {
                return parsed;
            }
        } catch (NumberFormatException ignored) {
            // Deterministic 400 rather than global fallback 500.
        }
        throw new BadRequestException("limit must be between 1 and 10");
    }

    private double coordinate(String name, String value, int max) {
        if (value == null) {
            throw new BadRequestException(name + " is required");
        }
        try {
            double parsed = Double.parseDouble(value);
            if (Double.isFinite(parsed) && parsed >= -max && parsed <= max) {
                return parsed;
            }
        } catch (NumberFormatException ignored) {
            // Deliberately no provider request on malformed input.
        }
        throw new BadRequestException(name + " must be finite and within -" + max + " to " + max);
    }
}


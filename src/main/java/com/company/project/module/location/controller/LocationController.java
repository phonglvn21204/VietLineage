package com.company.project.module.location.controller;

import com.company.project.common.exception.BadRequestException;
import com.company.project.common.response.ApiResponse;
import com.company.project.common.response.PageResponse;
import com.company.project.module.location.dto.request.CreateLocationRequest;
import com.company.project.module.location.dto.request.UpdateLocationRequest;
import com.company.project.module.location.dto.response.LocationResponse;
import com.company.project.module.location.enums.AncestralLocationType;
import com.company.project.module.location.service.LocationService;
import com.fasterxml.jackson.databind.JsonNode;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * Task 12B.2: authenticated Location CRUD; PUBLIC / ACTIVE member / owner
 * visibility is enforced in the service and repository SQL predicates.
 * Only the server-persisted clan owner may POST/PATCH/DELETE.
 * Guest access remains closed by SecurityConfig.
 */
@RestController
@RequestMapping("/api/v1/clans/{clanId}/locations")
@RequiredArgsConstructor
@Slf4j
public class LocationController {
    private final LocationService locationService;

    @GetMapping
    public ApiResponse<PageResponse<LocationResponse>> list(
            @AuthenticationPrincipal Long userId,
            @PathVariable Long clanId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(required = false) String type) {
        if (page < 0) {
            throw new BadRequestException("page must be >= 0");
        }
        if (size < 1 || size > 100) {
            throw new BadRequestException("size must be between 1 and 100");
        }
        AncestralLocationType typeFilter = parseType(type);
        Pageable pageable = PageRequest.of(page, size, Sort.by("id").descending());
        return ApiResponse.success(locationService.listLocations(userId, clanId, typeFilter, pageable));
    }

    @GetMapping("/{locationId}")
    public ApiResponse<LocationResponse> detail(
            @AuthenticationPrincipal Long userId,
            @PathVariable Long clanId,
            @PathVariable Long locationId) {
        return ApiResponse.success(locationService.getLocation(userId, clanId, locationId));
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<LocationResponse> create(
            @AuthenticationPrincipal Long userId,
            @PathVariable Long clanId,
            @RequestBody JsonNode body) {
        return ApiResponse.created(locationService.createLocation(
                userId, clanId, CreateLocationRequest.fromJson(body)));
    }

    @PatchMapping("/{locationId}")
    public ApiResponse<LocationResponse> update(
            @AuthenticationPrincipal Long userId,
            @PathVariable Long clanId,
            @PathVariable Long locationId,
            @RequestBody JsonNode body) {
        return ApiResponse.success(locationService.updateLocation(
                userId, clanId, locationId, UpdateLocationRequest.fromJson(body)));
    }

    @DeleteMapping("/{locationId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(
            @AuthenticationPrincipal Long userId,
            @PathVariable Long clanId,
            @PathVariable Long locationId) {
        locationService.deleteLocation(userId, clanId, locationId);
    }

    private AncestralLocationType parseType(String type) {
        if (type == null) {
            return null;
        }
        try {
            return AncestralLocationType.valueOf(type);
        } catch (IllegalArgumentException e) {
            throw new BadRequestException("Invalid location type: " + type);
        }
    }
}


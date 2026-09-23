package com.company.project.service.impl;

import com.company.project.dto.request.CreateLocationRequest;
import com.company.project.dto.request.UpdateLocationRequest;
import com.company.project.dto.response.LocationResponse;
import com.company.project.dto.response.PageResponse;
import com.company.project.entity.Location;
import com.company.project.entity.enums.AncestralLocationType;
import com.company.project.entity.enums.LocationVisibility;
import com.company.project.exception.AccessDeniedException;
import com.company.project.exception.BadRequestException;
import com.company.project.exception.ResourceNotFoundException;
import com.company.project.repository.ClanRepository;
import com.company.project.repository.LocationRepository;
import com.company.project.service.LocationService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.data.domain.Pageable;

import java.util.Set;

/**
 * Task 12B safe interim policy: ONLY PUBLIC locations are readable while
 * Clan membership/role issuance can be forged through existing APIs.
 * POST/PATCH/DELETE are fail-closed; no database writes are performed.
 *
 * Restoring MEMBERS_ONLY/PRIVATE reads requires securing and testing ALL
 * Clan and Invitation grant/revoke paths first. Do not re-enable based on
 * caller-presented role names alone.
 */
@Service
@RequiredArgsConstructor
@Slf4j
@Transactional(readOnly = true)
class LocationServiceImpl implements LocationService {

    private static final int MAX_TEXT_LENGTH = 255;
    private final LocationRepository locationRepository;
    private final ClanRepository clanRepository;

    @Override
    public PageResponse<LocationResponse> listLocations(
            Long callerUserId, Long clanId, AncestralLocationType typeFilter, Pageable pageable) {
        requireClanExists(clanId);
        Set<LocationVisibility> visible = visibleTo(callerUserId, clanId);
        Page<Location> page = typeFilter == null
                ? locationRepository.findByClanIdAndVisibilityIn(clanId, visible, pageable)
                : locationRepository.findByClanIdAndVisibilityInAndLocationType(clanId, visible, typeFilter, pageable);
        return PageResponse.from(page, page.getContent().stream().map(LocationResponse::from).toList());
    }

    @Override
    public LocationResponse getLocation(Long callerUserId, Long clanId, Long locationId) {
        // Single clan-scoped lookup: wrong clan and nonexistent both answer 404, no leak.
        Location location = locationRepository
                .findByIdAndClanIdAndVisibilityIn(locationId, clanId, visibleTo(callerUserId, clanId))
                .orElseThrow(() -> new ResourceNotFoundException("Location", locationId));
        return LocationResponse.from(location);
    }

    @Override
    @Transactional
    public LocationResponse createLocation(Long callerUserId, Long clanId, CreateLocationRequest request) {
        requireClanExists(clanId);
        validateName(request.name());
        if (request.locationType() != null) {
            parseLocationType(request.locationType());
        }
        if (request.visibility() != null) {
            parseVisibility(request.visibility());
        }
        validateText("address", request.address());
        validateText("commune", request.commune());
        validateText("district", request.district());
        validateText("province", request.province());
        validateText("description", request.description());
        validateCoordinates(request.latitude(), request.longitude());
        requireTrustedManager();
        throw new IllegalStateException("Unreachable: writes are fail-closed");
    }

    @Override
    @Transactional
    public LocationResponse updateLocation(
            Long callerUserId, Long clanId, Long locationId, UpdateLocationRequest request) {
        requireClanExists(clanId);
        Location location = locationRepository.findByIdAndClanId(locationId, clanId)
                .orElseThrow(() -> new ResourceNotFoundException("Location", locationId));

        String name = request.nameProvided() ? normalizeName(request.name()) : location.getName();
        AncestralLocationType type = location.getLocationType();
        if (request.locationTypeProvided()) {
            if (request.locationType() == null) {
                throw new BadRequestException("locationType cannot be null");
            }
            type = parseLocationType(request.locationType());
        }
        LocationVisibility visibility = location.getVisibility();
        if (request.visibilityProvided()) {
            if (request.visibility() == null) {
                throw new BadRequestException("visibility cannot be null");
            }
            visibility = parseVisibility(request.visibility());
        }
        String address = request.addressProvided()
                ? normalizeNullableText("address", request.address()) : location.getAddress();
        String commune = request.communeProvided()
                ? normalizeNullableText("commune", request.commune()) : location.getCommune();
        String district = request.districtProvided()
                ? normalizeNullableText("district", request.district()) : location.getDistrict();
        String province = request.provinceProvided()
                ? normalizeNullableText("province", request.province()) : location.getProvince();
        String description = request.descriptionProvided()
                ? normalizeNullableText("description", request.description()) : location.getDescription();
        Double latitude = request.latitudeProvided() ? request.latitude() : location.getLatitude();
        Double longitude = request.longitudeProvided() ? request.longitude() : location.getLongitude();
        validateCoordinates(latitude, longitude);

        requireTrustedManager();
        throw new IllegalStateException("Unreachable: writes are fail-closed");
    }

    @Override
    @Transactional
    public void deleteLocation(Long callerUserId, Long clanId, Long locationId) {
        requireClanExists(clanId);
        locationRepository.findByIdAndClanId(locationId, clanId)
                .orElseThrow(() -> new ResourceNotFoundException("Location", locationId));
        requireTrustedManager();
    }

    /**
     * Fail-closed gate. Throws for EVERY caller until the clan self-grant
     * paths are closed and LEADER/CO_LEADER can be trusted. Unblocking means
     * implementing a real membership+role check here — nothing else changes.
     */
    private void requireTrustedManager() {
        throw new AccessDeniedException("Location writes are disabled pending clan authorization");
    }

    private Set<LocationVisibility> visibleTo(Long callerUserId, Long clanId) {
        // Security gate audit: a JWT holder can self-enroll and self-assign
        // LEADER, and invitation acceptance does not authenticate the invitee.
        // Neither ACTIVE membership nor role is currently proof of authorization.
        // Fail closed for all non-PUBLIC data until the Clan/Invitation fix lands.
        return Set.of(LocationVisibility.PUBLIC);
    }

    private void requireClanExists(Long clanId) {
        if (!clanRepository.existsById(clanId)) {
            throw new ResourceNotFoundException("Clan", clanId);
        }
    }

    private String validateName(String name) {
        return normalizeName(name);
    }

    private String normalizeName(String name) {
        if (name == null) {
            throw new BadRequestException("name cannot be null");
        }
        String normalized = name.strip();
        if (normalized.length() < 2 || normalized.length() > MAX_TEXT_LENGTH) {
            throw new BadRequestException("name must contain 2 to 255 characters");
        }
        return normalized;
    }

    private void validateText(String field, String value) {
        normalizeNullableText(field, value);
    }

    private String normalizeNullableText(String field, String value) {
        if (value == null) {
            return null;
        }
        String normalized = value.strip();
        if (normalized.isEmpty()) {
            return null;
        }
        if (normalized.length() > MAX_TEXT_LENGTH) {
            throw new BadRequestException(field + " must contain at most 255 characters");
        }
        return normalized;
    }

    private void validateCoordinates(Double latitude, Double longitude) {
        if (latitude == null && longitude == null) {
            return;
        }
        if (latitude == null || longitude == null) {
            throw new BadRequestException("latitude and longitude must be provided together or both omitted");
        }
        if (!Double.isFinite(latitude) || !Double.isFinite(longitude)) {
            throw new BadRequestException("latitude and longitude must be finite numbers");
        }
        if (latitude < -90 || latitude > 90) {
            throw new BadRequestException("latitude must be between -90 and 90");
        }
        if (longitude < -180 || longitude > 180) {
            throw new BadRequestException("longitude must be between -180 and 180");
        }
    }

    private AncestralLocationType parseLocationType(String raw) {
        try {
            return AncestralLocationType.valueOf(raw);
        } catch (IllegalArgumentException e) {
            throw new BadRequestException("Invalid location type: " + raw);
        }
    }

    private LocationVisibility parseVisibility(String raw) {
        try {
            return LocationVisibility.valueOf(raw);
        } catch (IllegalArgumentException e) {
            throw new BadRequestException("Invalid visibility: " + raw);
        }
    }
}

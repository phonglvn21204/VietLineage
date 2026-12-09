package com.company.project.module.location.service.impl;

import com.company.project.common.exception.AccessDeniedException;
import com.company.project.common.exception.BadRequestException;
import com.company.project.common.exception.BusinessException;
import com.company.project.common.exception.ResourceNotFoundException;
import com.company.project.common.response.PageResponse;
import com.company.project.module.clan.entity.Clan;
import com.company.project.module.clan.repository.ClanHeritageLocationRepository;
import com.company.project.module.clan.enums.MembershipStatus;
import com.company.project.module.clan.repository.ClanMembershipRepository;
import com.company.project.module.clan.repository.ClanRepository;
import com.company.project.module.clan.service.ClanAuthorization;
import com.company.project.module.event.repository.EventRepository;
import com.company.project.module.location.dto.request.CreateLocationRequest;
import com.company.project.module.location.dto.request.UpdateLocationRequest;
import com.company.project.module.location.dto.response.LocationResponse;
import com.company.project.module.location.support.LocationConstraintViolation;
import com.company.project.module.location.entity.Location;
import com.company.project.module.location.enums.AncestralLocationType;
import com.company.project.module.location.enums.LocationVisibility;
import com.company.project.module.location.repository.LocationRepository;
import com.company.project.module.location.service.LocationService;
import com.company.project.module.user.entity.User;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.EnumSet;
import java.util.Set;

/**
 * Task 12B.2 transitional policy: authenticated users see PUBLIC; ACTIVE members
 * of a trusted-owner clan also see MEMBERS_ONLY; only the persisted owner sees
 * PRIVATE and may write. Role labels NEVER grant Location management rights.
 * A legacy clan without owner_id remains PUBLIC-only and write-locked.
 * Do not use this authorization as a substitute for auditing other modules.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
class LocationServiceImpl implements LocationService {

    private static final int MAX_TEXT_LENGTH = 255;
    private final LocationRepository locationRepository;
    private final ClanRepository clanRepository;
    private final ClanMembershipRepository membershipRepository;
    private final EventRepository eventRepository;
    private final ClanHeritageLocationRepository heritageLocations;
    private final ClanAuthorization clanAuthorization;

    @Override
    public PageResponse<LocationResponse> listLocations(
            Long callerUserId, Long clanId, AncestralLocationType typeFilter, Pageable pageable) {
        User caller = authenticatedCaller(callerUserId);
        Clan clan = loadClan(clanId);
        Set<LocationVisibility> visible = visibleTo(caller, clan);
        Page<Location> page = typeFilter == null
                ? locationRepository.findByClanIdAndVisibilityIn(clanId, visible, pageable)
                : locationRepository.findByClanIdAndVisibilityInAndLocationType(clanId, visible, typeFilter, pageable);
        return PageResponse.from(page, page.getContent().stream().map(LocationResponse::from).toList());
    }

    @Override
    public LocationResponse getLocation(Long callerUserId, Long clanId, Long locationId) {
        User caller = authenticatedCaller(callerUserId);
        Clan clan = loadClan(clanId);
        return LocationResponse.from(locationRepository.findByIdAndClanIdAndVisibilityIn(
                        locationId, clanId, visibleTo(caller, clan))
                .orElseThrow(() -> new ResourceNotFoundException("Location", locationId)));
    }

    @Override
    @Transactional
    public LocationResponse createLocation(Long callerUserId, Long clanId, CreateLocationRequest request) {
        User caller = authenticatedCaller(callerUserId);
        Clan clan = loadClan(clanId);
        requireOwner(caller, clan);
        if (request == null) {
            throw new BadRequestException("Location request required");
        }
        Location location = Location.builder()
                .clan(clan)
                .name(normalizeName(request.name()))
                .locationType(request.locationType() == null
                        ? AncestralLocationType.OTHER : parseLocationType(request.locationType()))
                .visibility(request.visibility() == null
                        ? LocationVisibility.MEMBERS_ONLY : parseVisibility(request.visibility()))
                .address(normalizeNullableText("address", request.address()))
                .commune(normalizeNullableText("commune", request.commune()))
                .district(normalizeNullableText("district", request.district()))
                .province(normalizeNullableText("province", request.province()))
                .description(normalizeNullableText("description", request.description()))
                .latitude(request.latitude())
                .longitude(request.longitude())
                .build();
        validateCoordinates(location.getLatitude(), location.getLongitude());
        return LocationResponse.from(locationRepository.saveAndFlush(location));
    }

    @Override
    @Transactional
    public LocationResponse updateLocation(
            Long callerUserId, Long clanId, Long locationId, UpdateLocationRequest request) {
        User caller = authenticatedCaller(callerUserId);
        Clan clan = loadClan(clanId);
        requireOwner(caller, clan); // before detail lookup: no unauthorized row enumeration
        Location location = locationRepository.findByIdAndClanId(locationId, clanId)
                .orElseThrow(() -> new ResourceNotFoundException("Location", locationId));
        if (request == null) {
            throw new BadRequestException("Location update required");
        }

        // Fully validate a merged candidate BEFORE mutating the managed entity:
        // invalid PATCH is atomic and does not partially persist fields.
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

        location.setName(name);
        location.setLocationType(type);
        location.setVisibility(visibility);
        location.setAddress(address);
        location.setCommune(commune);
        location.setDistrict(district);
        location.setProvince(province);
        location.setDescription(description);
        location.setLatitude(latitude);
        location.setLongitude(longitude);
        return LocationResponse.from(locationRepository.saveAndFlush(location));
    }

    @Override
    @Transactional
    public void deleteLocation(Long callerUserId, Long clanId, Long locationId) {
        User caller = authenticatedCaller(callerUserId);
        Clan clan = loadClan(clanId);
        requireOwner(caller, clan);
        Location location = locationRepository.findByIdAndClanId(locationId, clanId)
                .orElseThrow(() -> new ResourceNotFoundException("Location", locationId));
        if (eventRepository.existsByLocationId(locationId) || heritageLocations.existsByLocationId(locationId)) {
            throw locationInUse();
        }
        try {
            locationRepository.delete(location);
            locationRepository.flush(); // surface FK violation inside this handler
        } catch (DataIntegrityViolationException ex) {
            // Covers concurrent reference insert between exists-check and delete.
            if (LocationConstraintViolation.eventReference(ex)) {
                throw locationInUse();
            }
            throw ex;
        }
    }

    private BusinessException locationInUse() {
        return new BusinessException("LOCATION_IN_USE",
                "Location is referenced and cannot be deleted", HttpStatus.CONFLICT);
    }

    private User authenticatedCaller(Long userIdFromController) {
        User caller = clanAuthorization.caller(); // JWT principal, NEVER body or role
        if (!caller.getId().equals(userIdFromController)) {
            throw new AccessDeniedException("Location caller mismatch");
        }
        return caller;
    }

    private Clan loadClan(Long clanId) {
        return clanRepository.findById(clanId)
                .orElseThrow(() -> new ResourceNotFoundException("Clan", clanId));
    }

    private boolean isOwner(User caller, Clan clan) {
        return clan.getOwner() != null && caller.getId().equals(clan.getOwner().getId());
    }

    private void requireOwner(User caller, Clan clan) {
        if (!isOwner(caller, clan)) {
            throw new AccessDeniedException("Only the verified clan owner may manage locations");
        }
    }

    private Set<LocationVisibility> visibleTo(User caller, Clan clan) {
        // owner_id null: legacy roles/memberships cannot be trusted; PUBLIC only.
        if (isOwner(caller, clan)) {
            return EnumSet.allOf(LocationVisibility.class);
        }
        if (clan.getOwner() != null && membershipRepository.existsByUserIdAndClanIdAndStatus(
                caller.getId(), clan.getId(), MembershipStatus.ACTIVE)) {
            // Membership creation/acceptance are protected by Task 12B.1 on
            // owner-bearing clans; role strings are never trusted as owner.
            return EnumSet.of(LocationVisibility.PUBLIC, LocationVisibility.MEMBERS_ONLY);
        }
        return Set.of(LocationVisibility.PUBLIC);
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


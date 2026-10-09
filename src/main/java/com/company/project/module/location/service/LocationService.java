package com.company.project.module.location.service;

import com.company.project.common.response.PageResponse;
import com.company.project.module.location.dto.request.CreateLocationRequest;
import com.company.project.module.location.dto.request.UpdateLocationRequest;
import com.company.project.module.location.dto.response.LocationResponse;
import com.company.project.module.location.enums.AncestralLocationType;
import org.springframework.data.domain.Pageable;

public interface LocationService {
    PageResponse<LocationResponse> listLocations(
            Long callerUserId, Long clanId, AncestralLocationType typeFilter, Pageable pageable);

    LocationResponse getLocation(Long callerUserId, Long clanId, Long locationId);

    LocationResponse createLocation(Long callerUserId, Long clanId, CreateLocationRequest request);

    LocationResponse updateLocation(Long callerUserId, Long clanId, Long locationId, UpdateLocationRequest request);

    void deleteLocation(Long callerUserId, Long clanId, Long locationId);
}


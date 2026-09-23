package com.company.project.service;

import com.company.project.dto.request.CreateLocationRequest;
import com.company.project.dto.request.UpdateLocationRequest;
import com.company.project.dto.response.LocationResponse;
import com.company.project.dto.response.PageResponse;
import com.company.project.entity.enums.AncestralLocationType;
import org.springframework.data.domain.Pageable;

public interface LocationService {
    PageResponse<LocationResponse> listLocations(
            Long callerUserId, Long clanId, AncestralLocationType typeFilter, Pageable pageable);
    LocationResponse getLocation(Long callerUserId, Long clanId, Long locationId);
    LocationResponse createLocation(Long callerUserId, Long clanId, CreateLocationRequest request);
    LocationResponse updateLocation(Long callerUserId, Long clanId, Long locationId, UpdateLocationRequest request);
    void deleteLocation(Long callerUserId, Long clanId, Long locationId);
}

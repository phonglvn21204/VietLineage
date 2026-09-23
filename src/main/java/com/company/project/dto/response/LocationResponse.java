package com.company.project.dto.response;

import com.company.project.entity.Location;
import com.company.project.entity.enums.AncestralLocationType;
import com.company.project.entity.enums.LocationVisibility;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;

/**
 * Allowlist view of a Location. Never exposes the JPA entity (no
 * {@code events}/{@code clan} graph, no lazy-loading risk).
 */
@Getter @Setter @Builder
@NoArgsConstructor @AllArgsConstructor
public class LocationResponse {
    private Long id;
    private Long clanId;
    private String name;
    private AncestralLocationType locationType;
    private LocationVisibility visibility;
    private String address;
    private String commune;
    private String district;
    private String province;
    private Double latitude;
    private Double longitude;
    private String description;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;

    public static LocationResponse from(Location location) {
        return LocationResponse.builder()
                .id(location.getId())
                .clanId(location.getClan().getId())
                .name(location.getName())
                .locationType(location.getLocationType())
                .visibility(location.getVisibility())
                .address(location.getAddress())
                .commune(location.getCommune())
                .district(location.getDistrict())
                .province(location.getProvince())
                .latitude(location.getLatitude())
                .longitude(location.getLongitude())
                .description(location.getDescription())
                .createdAt(location.getCreatedAt())
                .updatedAt(location.getUpdatedAt())
                .build();
    }
}

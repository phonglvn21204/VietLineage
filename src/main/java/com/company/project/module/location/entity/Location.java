package com.company.project.module.location.entity;

import com.company.project.common.entity.BaseEntity;
import com.company.project.module.clan.entity.Clan;
import com.company.project.module.event.entity.Event;
import com.company.project.module.location.enums.AncestralLocationType;
import com.company.project.module.location.enums.LocationVisibility;
import jakarta.persistence.*;
import lombok.*;

import java.util.ArrayList;
import java.util.List;

@Entity
@Table(name = "locations")
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class Location extends BaseEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "clan_id", nullable = false)
    private Clan clan;

    @Column(nullable = false)
    private String name;

    /**
     * Classified family location. Legacy records are backfilled to OTHER.
     */
    @Builder.Default
    @Enumerated(EnumType.STRING)
    @Column(name = "location_type", nullable = false, length = 32)
    private AncestralLocationType locationType = AncestralLocationType.OTHER;

    /**
     * Safe default: do not expose locations to guests unless explicitly published.
     */
    @Builder.Default
    @Enumerated(EnumType.STRING)
    @Column(name = "visibility", nullable = false, length = 16)
    private LocationVisibility visibility = LocationVisibility.MEMBERS_ONLY;

    private String address;

    private String commune;

    private String district;

    private String province;

    private Double latitude;

    private Double longitude;

    private String description;

    @Builder.Default
    @OneToMany(mappedBy = "location", fetch = FetchType.LAZY)
    private List<Event> events = new ArrayList<>();
}


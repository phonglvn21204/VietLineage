package com.company.project.module.clan.entity;

import com.company.project.module.clan.enums.HeritageLocationKind;
import com.company.project.module.location.entity.Location;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.ForeignKey;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.Getter;
import lombok.Setter;

@Entity
@Table(name = "clan_heritage_locations", uniqueConstraints = @UniqueConstraint(
        name = "uk_heritage_location", columnNames = {"profile_id", "location_id", "kind"}))
@Getter
@Setter
public class ClanHeritageLocation {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "profile_id", nullable = false, foreignKey = @ForeignKey(name = "fk_heritage_location_profile"))
    private ClanHeritageProfile profile;
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "location_id", nullable = false, foreignKey = @ForeignKey(name = "fk_heritage_location"))
    private Location location;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 32)
    private HeritageLocationKind kind;
}

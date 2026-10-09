package com.company.project.module.event.entity;

import com.company.project.common.entity.BaseEntity;
import com.company.project.module.clan.entity.Clan;
import com.company.project.module.donation.entity.Donation;
import com.company.project.module.familytree.entity.FamilyMember;
import com.company.project.module.location.entity.Location;
import com.company.project.module.media.entity.MediaAsset;
import com.company.project.module.notification.entity.NotificationRule;
import com.company.project.module.user.entity.User;
import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

@Entity
@Table(name = "events")
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class Event extends BaseEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "clan_id", nullable = false)
    private Clan clan;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "organizer_id")
    private User organizer;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "related_member_id")
    private FamilyMember relatedMember;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "location_id")
    private Location location;

    @Column(nullable = false)
    private String name;

    @Column(columnDefinition = "TEXT")
    private String description;

    private LocalDateTime startTime;

    private LocalDateTime endTime;

    @Builder.Default
    @OneToMany(mappedBy = "event", fetch = FetchType.LAZY)
    private List<NotificationRule> notificationRules = new ArrayList<>();

    @Builder.Default
    @OneToMany(mappedBy = "event", fetch = FetchType.LAZY)
    private List<Donation> donations = new ArrayList<>();

    @Builder.Default
    @ManyToMany(fetch = FetchType.LAZY)
    @JoinTable(
            name = "event_media",
            joinColumns = @JoinColumn(name = "event_id"),
            inverseJoinColumns = @JoinColumn(name = "media_asset_id")
    )
    private List<MediaAsset> mediaAssets = new ArrayList<>();
}


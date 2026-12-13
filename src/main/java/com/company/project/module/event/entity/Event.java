package com.company.project.module.event.entity;

import com.company.project.common.entity.BaseEntity;
import com.company.project.module.clan.entity.Clan;
import com.company.project.module.donation.entity.Donation;
import com.company.project.module.event.enums.EventStatus;
import com.company.project.module.event.enums.EventType;
import com.company.project.module.familytree.entity.FamilyMember;
import com.company.project.module.familytree.entity.FamilyBranch;
import com.company.project.module.location.entity.Location;
import com.company.project.module.media.entity.MediaAsset;
import com.company.project.module.notification.entity.NotificationRule;
import com.company.project.module.user.entity.User;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ForeignKey;
import jakarta.persistence.JoinTable;
import jakarta.persistence.ManyToMany;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToMany;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import jakarta.persistence.UniqueConstraint;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.Check;
import org.hibernate.annotations.Checks;
import org.hibernate.annotations.ColumnDefault;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

@Entity
@Table(name = "events", uniqueConstraints = {
        @UniqueConstraint(name = "uk_events_occurrence_key", columnNames = "occurrence_key"),
        @UniqueConstraint(name = "uk_events_recurrence_occurrence_key", columnNames = "recurrence_occurrence_key")
})
@Checks({
        @Check(name = "ck_event_occurrence_metadata", constraints =
                "(occurrence_key is null and occurrence_year is null and occurrence_leap_month is null) or "
                + "(occurrence_key is not null and occurrence_year is not null and occurrence_year between 1900 and 2098 "
                + "and occurrence_leap_month is not null)"),
        @Check(name = "ck_events_recurrence_metadata", constraints =
                "(recurrence_series_id is null and recurrence_index is null and recurrence_occurrence_key is null) or "
                + "(recurrence_series_id is not null and recurrence_index is not null and recurrence_index >= 0 "
                + "and recurrence_occurrence_key is not null)"),
        @Check(name = "ck_events_type",
                constraints = "event_type in ('MEMORIAL','CLAN_MEETING','CLAN_ACTIVITY','OTHER')"),
        @Check(name = "ck_events_status", constraints = "status in ('DRAFT','PUBLISHED','CANCELLED')"),
        @Check(name = "ck_events_version", constraints = "version >= 0"),
        @Check(name = "ck_events_published_time", constraints = "status = 'DRAFT' or "
                + "(start_time is not null and (end_time is null or end_time > start_time))")
})
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class Event extends BaseEntity {
    @Column(name = "finance_plan_required", nullable = false, updatable = false)
    @ColumnDefault("true")
    @Builder.Default
    private boolean financePlanRequired = true;
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Version
    @Column(nullable = false)
    @ColumnDefault("0")
    @Builder.Default
    private long version = 0;

    @Enumerated(EnumType.STRING)
    @Column(name = "event_type", nullable = false, length = 32)
    @ColumnDefault("'OTHER'")
    @Builder.Default
    private EventType type = EventType.OTHER;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 32)
    @ColumnDefault("'DRAFT'")
    @Builder.Default
    private EventStatus status = EventStatus.DRAFT;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "clan_id", nullable = false)
    private Clan clan;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "branch_id", foreignKey = @ForeignKey(name = "fk_event_branch"), updatable = false)
    private FamilyBranch branch;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "organizer_id")
    private User organizer;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "responsible_user_id", foreignKey = @ForeignKey(name = "fk_events_responsible_user"))
    private User responsibleUser;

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

    @Column(name = "occurrence_key", length = 120)
    private String occurrenceKey;

    private Integer occurrenceYear;

    private Boolean occurrenceLeapMonth;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "recurrence_series_id")
    private EventRecurrenceSeries recurrenceSeries;

    @Column(name = "recurrence_index")
    private Integer recurrenceIndex;

    @Column(name = "recurrence_occurrence_key", length = 120)
    private String recurrenceOccurrenceKey;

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
            inverseJoinColumns = @JoinColumn(name = "media_asset_id"),
            uniqueConstraints = @UniqueConstraint(name = "uk_event_media_pair", columnNames = {"event_id", "media_asset_id"})
    )
    private List<MediaAsset> mediaAssets = new ArrayList<>();
}


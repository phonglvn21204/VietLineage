package com.company.project.module.event.entity;

import com.company.project.common.entity.BaseEntity;
import com.company.project.module.clan.entity.Clan;
import com.company.project.module.event.enums.EventType;
import com.company.project.module.event.enums.RecurrenceEndCondition;
import com.company.project.module.event.enums.RecurrencePattern;
import com.company.project.module.event.enums.RecurrenceSeriesStatus;
import com.company.project.module.familytree.entity.FamilyMember;
import com.company.project.module.familytree.enums.AnniversaryDay30Policy;
import com.company.project.module.familytree.enums.AnniversaryLeapPolicy;
import com.company.project.module.location.entity.Location;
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
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.Check;
import org.hibernate.annotations.Checks;
import org.hibernate.annotations.ColumnDefault;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;

@Entity
@Table(name = "event_recurrence_series")
@Checks({
        @Check(name = "ck_recurrence_event_type",
                constraints = "event_type in ('MEMORIAL','CLAN_MEETING','CLAN_ACTIVITY','OTHER')"),
        @Check(name = "ck_recurrence_pattern",
                constraints = "pattern in ('WEEKLY','MONTHLY','YEARLY_SOLAR','YEARLY_LUNAR')"),
        @Check(name = "ck_recurrence_end_condition",
                constraints = "end_condition in ('NEVER','UNTIL_DATE','AFTER_COUNT')"),
        @Check(name = "ck_recurrence_status",
                constraints = "status in ('ACTIVE','STOPPED')"),
        @Check(name = "ck_recurrence_interval",
                constraints = "interval_count between 1 and 52")
})
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class EventRecurrenceSeries extends BaseEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Version
    @Column(nullable = false)
    @ColumnDefault("0")
    @Builder.Default
    private long version = 0;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "clan_id", nullable = false)
    private Clan clan;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "created_by_user_id")
    private User createdBy;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "responsible_user_id")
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

    @Enumerated(EnumType.STRING)
    @Column(name = "event_type", nullable = false, length = 32)
    private EventType eventType;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 32)
    private RecurrencePattern pattern;

    @Column(name = "interval_count", nullable = false)
    @Builder.Default
    private int intervalCount = 1;

    @Column(name = "start_date", nullable = false)
    private LocalDate startDate;

    @Column(name = "start_time_of_day", nullable = false)
    private LocalTime startTimeOfDay;

    @Column(name = "duration_minutes")
    private Integer durationMinutes;

    @Column(name = "lunar_month")
    private Integer lunarMonth;

    @Column(name = "lunar_day")
    private Integer lunarDay;

    @Column(name = "lunar_leap_month")
    private Boolean lunarLeapMonth;

    @Enumerated(EnumType.STRING)
    @Column(name = "leap_policy", length = 32)
    private AnniversaryLeapPolicy leapPolicy;

    @Enumerated(EnumType.STRING)
    @Column(name = "day30_policy", length = 32)
    private AnniversaryDay30Policy day30Policy;

    @Enumerated(EnumType.STRING)
    @Column(name = "end_condition", nullable = false, length = 32)
    private RecurrenceEndCondition endCondition;

    @Column(name = "until_date")
    private LocalDate untilDate;

    @Column(name = "max_occurrences")
    private Integer maxOccurrences;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 32)
    @ColumnDefault("'ACTIVE'")
    @Builder.Default
    private RecurrenceSeriesStatus status = RecurrenceSeriesStatus.ACTIVE;

    @Column(name = "generated_count", nullable = false)
    @ColumnDefault("0")
    @Builder.Default
    private int generatedCount = 0;

    @Column(name = "stopped_at")
    private LocalDateTime stoppedAt;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "stopped_by_user_id")
    private User stoppedBy;
}

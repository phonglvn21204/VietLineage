package com.company.project.module.moderation.entity;

import com.company.project.common.entity.BaseEntity;
import com.company.project.module.moderation.enums.ReportStatus;
import com.company.project.module.moderation.enums.ReportOrigin;
import com.company.project.module.moderation.enums.ReportOutcome;
import com.company.project.module.user.entity.User;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import jakarta.persistence.Version;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "reports", uniqueConstraints = {
    @UniqueConstraint(name = "uk_report_request", columnNames = {"reporter_id", "request_id"}),
    @UniqueConstraint(name = "uk_report_open", columnNames = {"reporter_id", "open_target_type", "open_target_id"})
})
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class Report extends BaseEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "reporter_id", nullable = false)
    private User reporter;

    @Column(nullable = false)
    private String targetType;

    @Column(nullable = false)
    private Long targetId;

    @Column(nullable = false)
    private String reason;

    @Column(columnDefinition = "TEXT")
    private String description;

    @Enumerated(EnumType.STRING)
    private ReportStatus status;

    @Builder.Default
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 32, columnDefinition = "varchar(32) default 'LEGACY_UNTRUSTED'")
    private ReportOrigin recordOrigin = ReportOrigin.LEGACY_UNTRUSTED;

    @Version
    @Column(nullable = false, columnDefinition = "bigint default 0")
    private long version;

    private Instant submittedAt;
    private Instant changedAt;
    private Long clanId;
    private Long treeId;
    private Long websiteScopeId;
    private Long liveClanId;
    private Long liveTreeId;
    private Long liveWebsiteId;
    private Long livePostId;
    private Long liveMemberId;
    private Long liveRelationshipId;
    private Boolean concernsOwner;
    private UUID requestId;

    @Column(length = 64)
    private String requestFingerprint;

    private Integer fingerprintVersion;

    @Column(length = 64)
    private String fingerprintKeyId;

    private Long reviewerId;
    private Instant reviewStartedAt;

    @Enumerated(EnumType.STRING)
    @Column(length = 32)
    private ReportOutcome outcomeCode;

    private String openTargetType;
    private Long openTargetId;
    private Instant descriptionScrubbedAt;
}


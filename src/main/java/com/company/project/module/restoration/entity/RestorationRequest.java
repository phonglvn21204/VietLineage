package com.company.project.module.restoration.entity;

import com.company.project.common.entity.BaseEntity;
import com.company.project.module.media.entity.MediaAsset;
import com.company.project.module.restoration.enums.RestorationStatus;
import com.company.project.module.restoration.enums.RestorationQuotaState;
import com.company.project.module.restoration.enums.RestorationMode;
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
import jakarta.persistence.OneToOne;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;
import java.time.Instant;

@Entity
@Table(name = "restoration_requests")
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class RestorationRequest extends BaseEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "original_media_id", nullable = false)
    private MediaAsset originalMedia;

    @OneToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "restored_media_id", unique = true)
    private MediaAsset restoredMedia;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "requester_id")
    private User requester;

    @Enumerated(EnumType.STRING)
    private RestorationStatus status;

    @Column(columnDefinition = "TEXT")
    private String note;

    @Column(columnDefinition = "TEXT")
    private String resultNote;

    private LocalDateTime requestedAt;

    @Version
    private Long version;
    private Long clanId;
    private Long subscriptionPeriodId;
    private Long sourceUploadId;
    @Enumerated(EnumType.STRING)
    private RestorationQuotaState quotaState;
    @Enumerated(EnumType.STRING)
    private RestorationMode mode;
    private String idempotencyKey;
    private String requestDigest;
    private String providerCode;
    private String model;
    private String promptVersion;
    private String adapterConfigRevision;
    private String dispatchToken;
    private String providerRequestId;
    private int attemptCount;
    private Instant nextAttemptAt;
    private Instant leaseUntil;
    private Instant queuedAt;
    private Instant dispatchedAt;
    private Instant completedAt;
    private String failureCode;
    private String resultKey;
    private String resultChecksum;
}


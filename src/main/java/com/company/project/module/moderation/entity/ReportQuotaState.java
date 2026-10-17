package com.company.project.module.moderation.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "report_quota_states")
@Getter
@Setter
@NoArgsConstructor
public class ReportQuotaState {
    @Id
    private Short id;
    @Column(nullable = false, length = 16)
    private String mode;
    @Column(nullable = false, updatable = false)
    private UUID scopeEpoch;
    @Column(length = 64)
    private String profileId;
    @Column(length = 64)
    private String profileFingerprint;
    @Column(nullable = false, updatable = false)
    private Instant initializedAt;
    @Column(nullable = false)
    private Instant lastObservedAt;
    private Instant coverageStartedAt;
}

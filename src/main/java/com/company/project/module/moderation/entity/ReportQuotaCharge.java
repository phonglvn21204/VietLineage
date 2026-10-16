package com.company.project.module.moderation.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.Instant;

@Entity
@Table(name = "report_quota_charges")
@Getter
@NoArgsConstructor
public class ReportQuotaCharge {
    @Id
    @Column(updatable = false)
    private Long reportId;
    @Column(nullable = false, updatable = false)
    private Short storeId;
    @Column(nullable = false, updatable = false)
    private Long actorId;
    @Column(nullable = false, updatable = false)
    private Long clanId;
    @Column(nullable = false, updatable = false)
    private Instant admittedAt;

    public ReportQuotaCharge(long reportId, long actorId, long clanId, Instant admittedAt) {
        this.reportId = reportId;
        this.storeId = 1;
        this.actorId = actorId;
        this.clanId = clanId;
        this.admittedAt = admittedAt;
    }
}

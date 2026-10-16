package com.company.project.module.moderation.entity;

import com.company.project.common.entity.BaseEntity;
import com.company.project.module.audit.entity.AuditLog;
import com.company.project.module.moderation.enums.ReportHistoryEvent;
import com.company.project.module.moderation.enums.ReportLifecycleSlot;
import com.company.project.module.moderation.enums.ReportOutcome;
import com.company.project.module.moderation.enums.ReportProvenance;
import com.company.project.module.moderation.enums.ReportStatus;
import com.company.project.module.user.entity.User;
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
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;

@Entity
@Table(name = "report_histories", uniqueConstraints = {
    @UniqueConstraint(name = "uk_report_history_version", columnNames = {"report_id", "report_version"}),
    @UniqueConstraint(name = "uk_report_history_slot", columnNames = {"report_id", "lifecycle_slot"}),
    @UniqueConstraint(name = "uk_report_history_audit", columnNames = "audit_id")
})
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ReportHistory extends BaseEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "report_id", nullable = false, foreignKey = @ForeignKey(name = "fk_report_history_report"))
    private Report report;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "actor_id", nullable = false, foreignKey = @ForeignKey(name = "fk_report_history_actor"))
    private User actor;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "audit_id", nullable = false, foreignKey = @ForeignKey(name = "fk_report_history_audit"))
    private AuditLog audit;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 32)
    private ReportHistoryEvent eventType;

    @Enumerated(EnumType.STRING)
    @Column(length = 16)
    private ReportLifecycleSlot lifecycleSlot;

    @Column(nullable = false)
    private long reportVersion;

    @Column(nullable = false)
    private Instant occurredAt;

    @Enumerated(EnumType.STRING)
    private ReportStatus fromStatus;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private ReportStatus toStatus;

    private Long ownerId;
    private Long observedTargetVersion;

    @Builder.Default
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private ReportProvenance provenance = ReportProvenance.UNKNOWN;

    @Column(length = 64)
    private String policyVersion;

    @Column(nullable = false)
    private boolean contextSealed;

    @Enumerated(EnumType.STRING)
    @Column(length = 32)
    private ReportOutcome outcomeCode;

    private Long reviewedTargetVersion;
    private Long currentTargetVersion;

    @Column(length = 64)
    private String actionKind;

    private Long actionId;
    private Long remedialActorId;
    private Long actionBeforeVersion;
    private Long actionAfterVersion;

    @Column(columnDefinition = "TEXT")
    private String note;

    private Instant noteScrubbedAt;
}

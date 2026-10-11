package com.company.project.module.notification.entity;

import com.company.project.common.entity.BaseEntity;
import com.company.project.module.notification.enums.ReminderJobStatus;
import com.company.project.module.user.entity.User;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.Check;

import java.time.Instant;

@Entity
@Table(name = "event_reminder_jobs", indexes = @Index(name = "idx_event_reminder_claim",
        columnList = "status,available_at,lease_until,id"), uniqueConstraints = {
        @UniqueConstraint(name = "uk_event_reminder_rule_recipient", columnNames = {"rule_id", "recipient_id"}),
        @UniqueConstraint(name = "uk_event_reminder_notification", columnNames = "notification_id")})
@Check(name = "ck_event_reminder_state", constraints = "status in ('PENDING','CLAIMED','SENT','CANCELLED','FAILED') "
        + "and attempts between 0 and 3 and event_version >= 0 and rule_version >= 0 "
        + "and available_at >= due_at and (status not in ('CLAIMED','SENT') or attempts >= 1) "
        + "and ((status = 'CLAIMED' and claim_token is not null and lease_until is not null) or "
        + "(status <> 'CLAIMED' and claim_token is null and lease_until is null)) "
        + "and ((status = 'SENT' and notification_id is not null) or (status <> 'SENT' and notification_id is null))")
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class EventReminderJob extends BaseEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "rule_id", nullable = false)
    private NotificationRule rule;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "recipient_id", nullable = false)
    private User recipient;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "notification_id")
    private Notification notification;

    @Column(nullable = false)
    private long eventVersion;

    @Column(nullable = false)
    private long ruleVersion;

    @Column(nullable = false)
    private Instant dueAt;

    @Column(nullable = false)
    private Instant availableAt;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 32)
    @Builder.Default
    private ReminderJobStatus status = ReminderJobStatus.PENDING;

    @Column(nullable = false)
    private int attempts;

    @Column(length = 36)
    private String claimToken;

    private Instant leaseUntil;
}

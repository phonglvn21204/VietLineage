package com.company.project.module.donation.entity;

import com.company.project.common.entity.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import jakarta.persistence.Version;
import java.time.Instant;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.Check;
import org.hibernate.annotations.ColumnDefault;

/** Minimal durable event receipt; the untrusted webhook body is never stored. */
@Entity
@Table(name = "donation_bank_hub_events", uniqueConstraints = @UniqueConstraint(
        name = "uk_bank_hub_event", columnNames = {"environment", "event_xid"}))
@Check(name = "ck_bank_hub_event", constraints = "version >= 0 and occurred_at > 0 and attempts >= 0 "
        + "and environment in ('SANDBOX','LIVE') and state in ('RECEIVED','APPLIED','IGNORED','REJECTED')")
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class BankHubEvent extends BaseEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Version
    @Column(nullable = false)
    @ColumnDefault("0")
    private long version;

    @Column(nullable = false, length = 16, updatable = false)
    private String environment;

    @Column(name = "event_xid", nullable = false, length = 128, updatable = false)
    private String eventXid;

    @Column(name = "event_type", nullable = false, length = 64, updatable = false)
    private String eventType;

    @Column(name = "provider_account_id", nullable = false, length = 128, updatable = false)
    private String providerAccountId;

    @Column(name = "link_token_xid", length = 128, updatable = false)
    private String linkTokenXid;

    @Column(name = "occurred_at", nullable = false, updatable = false)
    private long occurredAt;

    @Column(nullable = false, length = 32)
    private String state;

    @Column(nullable = false)
    @ColumnDefault("0")
    private int attempts;

    @Column(name = "next_attempt_at")
    private Instant nextAttemptAt;
}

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
import java.time.LocalDate;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.Check;
import org.hibernate.annotations.ColumnDefault;

@Entity
@Table(name = "donation_sepay_reconciliation_cursors", uniqueConstraints = @UniqueConstraint(
        name = "uk_sepay_reconciliation_account", columnNames = {"environment", "bank_account_xid"}))
@Check(name = "ck_sepay_reconciliation_cursor", constraints = "version >= 0 and next_page >= 1 "
        + "and environment in ('SANDBOX','LIVE') and ((window_from is null and window_to is null) "
        + "or (window_from is not null and window_to is not null and window_to >= window_from)) "
        + "and ((lease_token is null and lease_until is null) or (lease_token is not null and lease_until is not null))")
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class SePayReconciliationCursor extends BaseEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Version
    @Column(nullable = false)
    @ColumnDefault("0")
    private long version;

    @Column(nullable = false, length = 16, updatable = false)
    private String environment;

    @Column(name = "bank_account_xid", nullable = false, length = 128, updatable = false)
    private String bankAccountXid;

    @Column(name = "company_id", nullable = false, length = 128)
    private String companyId;

    private LocalDate windowFrom;
    private LocalDate windowTo;

    @Builder.Default
    @Column(nullable = false)
    @ColumnDefault("1")
    private int nextPage = 1;

    private LocalDate lastCompletedThrough;

    @Column(length = 36)
    private String leaseToken;
    private Instant leaseUntil;
    private Instant lastAttemptAt;
}

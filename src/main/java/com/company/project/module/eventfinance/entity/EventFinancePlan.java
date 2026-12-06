package com.company.project.module.eventfinance.entity;

import com.company.project.common.entity.BaseEntity;
import com.company.project.module.clan.entity.Clan;
import com.company.project.module.event.entity.Event;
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

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import org.hibernate.annotations.Check;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Entity
@Table(
        name = "event_finance_plans",
        uniqueConstraints =
                @UniqueConstraint(name = "uk_finance_plan_event", columnNames = "event_id"))
@Check(
        constraints =
                "version >= 0 and budget_total >= 0 and budget_total <= 999999999999 and"
                    + " budget_total=floor(budget_total) and budget_revision > 0 and environment in"
                    + " ('SANDBOX','LIVE') and state in"
                    + " ('DRAFT','APPROVED','FUNDRAISING','CLOSED','SETTLED')")
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class EventFinancePlan extends BaseEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Version
    @Column(nullable = false)
    @Builder.Default
    private long version = 0;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "event_id", nullable = false)
    private Event event;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "clan_id", nullable = false)
    private Clan clan;

    @Column(nullable = false, length = 255)
    private String name;

    @Column(nullable = false, length = 2000)
    private String purpose;

    @Column(nullable = false, length = 16)
    private String environment;

    @Column(nullable = false, length = 24)
    private String state;

    @Column(nullable = false, columnDefinition = "numeric")
    private BigDecimal budgetTotal;

    @Column(nullable = false)
    private int budgetRevision;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "created_by_id", nullable = true)
    private User createdBy;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "approved_by_id", nullable = true)
    private User approvedBy;

    @Column() private LocalDateTime approvedAt;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "settled_by_id", nullable = true)
    private User settledBy;

    @Column() private LocalDateTime settledAt;

    private LocalDateTime collectionClosesAt;

    private LocalDateTime collectionClosedAt;

    @Column(length = 8)
    private String collectionCloseMode;

    @Column(columnDefinition = "text")
    private String settlementJson;
}

package com.company.project.module.eventfinance.entity;

import com.company.project.common.entity.BaseEntity;
import com.company.project.module.clan.entity.Clan;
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

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

import org.hibernate.annotations.Immutable;

@Entity
@Table(
        name = "event_finance_commands",
        uniqueConstraints =
                @UniqueConstraint(
                        name = "uk_finance_command_key",
                        columnNames = {"actor_id", "idempotency_key"}))
@Getter
@Immutable
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class EventFinanceCommand extends BaseEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "plan_id", nullable = false)
    private EventFinancePlan plan;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "clan_id", nullable = false)
    private Clan clan;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "actor_id")
    private User actor;

    @Column(nullable = false, length = 128)
    private String idempotencyKey;

    @Column(nullable = false, length = 64)
    private String requestDigest;

    @Column(nullable = false, length = 64)
    private String operation;

    @Column(nullable = false)
    private Long resourceId;

    @Column(nullable = false, length = 2000)
    private String reason;

    @Column(nullable = false, columnDefinition = "text")
    private String responseJson;

    @Column(columnDefinition = "text")
    private String budgetChangeJson;
}

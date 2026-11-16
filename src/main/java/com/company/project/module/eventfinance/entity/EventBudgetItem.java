package com.company.project.module.eventfinance.entity;

import com.company.project.common.entity.BaseEntity;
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

@Entity
@Table(
        name = "event_budget_items",
        uniqueConstraints =
                @UniqueConstraint(
                        name = "uk_finance_budget_position",
                        columnNames = {"plan_id", "sort_order"}))
@Check(
        constraints =
                "version >= 0 and quantity between 1 and 1000000 and unit_cost>=0 and"
                    + " unit_cost=floor(unit_cost) and planned_amount=quantity*unit_cost and"
                    + " planned_amount<=999999999999 and work_state in"
                    + " ('TODO','IN_PROGRESS','DONE')")
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class EventBudgetItem extends BaseEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Version
    @Column(nullable = false)
    @Builder.Default
    private long version = 0;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "plan_id", nullable = false)
    private EventFinancePlan plan;

    @Column(name = "sort_order", nullable = false)
    private int position;

    @Column(nullable = false, length = 255)
    private String name;

    @Column(length = 2000)
    private String description;

    @Column(nullable = false)
    private long quantity;

    @Column(nullable = false, columnDefinition = "numeric")
    private BigDecimal unitCost;

    @Column(nullable = false, columnDefinition = "numeric")
    private BigDecimal plannedAmount;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "assignee_id", nullable = true)
    private User assignee;

    @Column(nullable = false, length = 24)
    private String workState;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "work_updated_by_id", nullable = true)
    private User workUpdatedBy;
}

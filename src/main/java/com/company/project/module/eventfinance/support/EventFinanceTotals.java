package com.company.project.module.eventfinance.support;

import com.company.project.module.eventfinance.dto.response.EventFinanceResponses;
import com.company.project.module.eventfinance.entity.EventFinancePlan;

import jakarta.persistence.EntityManager;

import lombok.RequiredArgsConstructor;

import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.Set;

/** Monetary aggregates are always read under the caller's transaction/snapshot. */
@Component
@RequiredArgsConstructor
public class EventFinanceTotals {
    private final EntityManager em;

    public EventFinanceResponses.SourceTotals source(EventFinancePlan plan, String method) {
        boolean cash = method.equals("CASH");
        BigDecimal received =
                cash
                        ? scalar(
                                "select coalesce(sum(amount),0) from event_cash_contributions where"
                                    + " plan_id=:plan and state='CONFIRMED'",
                                plan)
                        : bank("confirmed_amount", plan);
        BigDecimal refunded =
                cash
                        ? scalar(
                                "select coalesce(sum(refunded_amount),0) from"
                                    + " event_cash_contributions where plan_id=:plan and"
                                    + " state='CONFIRMED'",
                                plan)
                        : bank("refunded_amount", plan);
        BigDecimal reserved = cash ? BigDecimal.ZERO : bank("reserved_refund_amount", plan);
        BigDecimal allocationOut = cash ? BigDecimal.ZERO : bank("allocated_amount", plan);
        BigDecimal allocationIn =
                cash
                        ? BigDecimal.ZERO
                        : scalar(
                                """
select coalesce(sum(e.amount),0) from donation_financial_entries e
join donation_campaigns target on target.id=e.target_campaign_id
join donations d on d.id=e.donation_id left join donation_payment_intents p on p.donation_id=d.id
where e.kind='DISPOSITION' and target.event_id=:event
and ((p.id is not null and p.environment=:environment) or (p.id is null and :environment='LIVE'))
""",
                                plan);
        BigDecimal spent = expense("amount", "PAID", method, plan);
        BigDecimal returned = expense("returned_amount", "PAID", method, plan);
        BigDecimal expenseReserved = expense("amount", "APPROVED", method, plan);
        BigDecimal balance =
                received.subtract(refunded)
                        .subtract(spent)
                        .add(returned)
                        .add(allocationIn)
                        .subtract(allocationOut);
        return new EventFinanceResponses.SourceTotals(
                received,
                refunded,
                reserved,
                spent,
                returned,
                expenseReserved,
                allocationIn,
                allocationOut,
                balance,
                balance.subtract(reserved).subtract(expenseReserved));
    }

    public BigDecimal budgetUsed(Long itemId) {
        return number(
                em.createNativeQuery(
                                "select coalesce(sum(amount-returned_amount),0) from event_expenses"
                                    + " where budget_item_id=:item and state in"
                                    + " ('APPROVED','PAID')")
                        .setParameter("item", itemId)
                        .getSingleResult());
    }

    public BigDecimal budgetPaid(Long itemId) {
        return number(
                em.createNativeQuery(
                                "select coalesce(sum(amount-returned_amount),0) from event_expenses"
                                    + " where budget_item_id=:item and state='PAID'")
                        .setParameter("item", itemId)
                        .getSingleResult());
    }

    private BigDecimal bank(String column, EventFinancePlan plan) {
        if (!Set.of(
                        "confirmed_amount",
                        "refunded_amount",
                        "reserved_refund_amount",
                        "allocated_amount")
                .contains(column)) {
            throw new IllegalArgumentException("Unknown aggregate");
        }
        return scalar(
                "select coalesce(sum(d."
                        + column
                        + "),0) from donations d join donation_campaigns c on c.id=d.campaign_id"
                        + " left join donation_payment_intents p on p.donation_id=d.id where"
                        + " c.event_id=:event and d.record_origin='MVP_RECORDED' and ((p.id is not"
                        + " null and p.environment=:environment) or (p.id is null and"
                        + " :environment='LIVE'))",
                plan);
    }

    private BigDecimal expense(String column, String state, String method, EventFinancePlan plan) {
        return number(
                em.createNativeQuery(
                                "select coalesce(sum("
                                        + column
                                        + "),0) from event_expenses "
                                        + "where plan_id=:plan and method=:method and state=:state")
                        .setParameter("plan", plan.getId())
                        .setParameter("method", method)
                        .setParameter("state", state)
                        .getSingleResult());
    }

    private BigDecimal scalar(String sql, EventFinancePlan plan) {
        var query = em.createNativeQuery(sql);
        if (sql.contains(":plan")) {
            query.setParameter("plan", plan.getId());
        }
        if (sql.contains(":event")) {
            query.setParameter("event", plan.getEvent().getId());
        }
        if (sql.contains(":environment")) {
            query.setParameter("environment", plan.getEnvironment());
        }
        return number(query.getSingleResult());
    }

    private BigDecimal number(Object number) {
        return new BigDecimal(number.toString()).setScale(0);
    }
}

package com.company.project.module.eventfinance.support;

import com.company.project.common.response.PageResponse;
import com.company.project.module.donation.model.DonationWindow;
import com.company.project.module.eventfinance.dto.response.EventFinanceResponses;
import com.company.project.module.eventfinance.entity.EventFinancePlan;
import com.company.project.module.eventfinance.repository.EventBudgetItemRepository;

import jakarta.persistence.EntityManager;

import lombok.RequiredArgsConstructor;

import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

@Component
@RequiredArgsConstructor
public class EventFinanceReportReader {
    private final EventFinanceTotals totals;
    private final EventBudgetItemRepository items;
    private final EntityManager em;

    public EventFinanceResponses.Report current(EventFinancePlan p) {
        var bank = totals.source(p, "BANK_TRANSFER");
        var cash = totals.source(p, "CASH");
        var rows =
                items.findByPlanIdOrderByPosition(p.getId()).stream()
                        .map(
                                i -> {
                                    BigDecimal used = totals.budgetUsed(i.getId());
                                    BigDecimal paid = totals.budgetPaid(i.getId());
                                    return new EventFinanceResponses.BudgetResult(
                                            i.getId(),
                                            i.getName(),
                                            i.getWorkState(),
                                            i.getPlannedAmount(),
                                            paid,
                                            used.subtract(paid),
                                            i.getPlannedAmount().subtract(used));
                                })
                        .toList();
        return new EventFinanceResponses.Report(
                p.getId(),
                p.getEvent().getId(),
                p.getEvent().getName(),
                p.getEnvironment(),
                p.getState(),
                p.getBudgetRevision(),
                p.getBudgetTotal(),
                bank,
                cash,
                bank.received().add(cash.received()),
                bank.refunded().add(cash.refunded()),
                bank.spent().add(cash.spent()),
                bank.returned().add(cash.returned()),
                bank.balance().add(cash.balance()),
                bank.available().add(cash.available()),
                rows,
                LocalDateTime.now(DonationWindow.BUSINESS_ZONE),
                "RECORDED_EVENT_FINANCE_NOT_BANK_BALANCE");
    }

    public PageResponse<EventFinanceResponses.Contribution> contributions(
            EventFinancePlan p, Pageable page) {
        String union =
                """
select 'BANK_DONATION' as resource_type,d.id,c.id as campaign_id,u.id as donor_id,u.full_name as donor_name,
  'BANK_TRANSFER' as method,
  case when pi.environment='SANDBOX' then 'SEPAY_SANDBOX' when e.source='SEPAY' then 'SEPAY' else 'OWNER_ATTESTED' end as source,
  d.status as state,d.amount as declared_amount,d.confirmed_amount,d.refunded_amount,
  a.id as recorded_by_id,a.full_name as recorded_by_name,d.created_at as recorded_at
from donations d join donation_campaigns c on c.id=d.campaign_id join users u on u.id=d.donor_id
left join donation_payment_intents pi on pi.donation_id=d.id
left join donation_financial_entries e on e.donation_id=d.id and e.kind in ('CONFIRM_RECEIPT','SEPAY_RECEIPT')
left join users a on a.id=e.actor_id
where c.event_id=:event and d.record_origin='MVP_RECORDED'
and ((pi.id is not null and pi.environment=:environment) or (pi.id is null and :environment='LIVE'))
union all
select 'CASH_CONTRIBUTION',c.id,cast(null as bigint),u.id,u.full_name,'CASH','OWNER_ATTESTED',
  c.state,c.amount,case when c.state='CONFIRMED' then c.amount else 0 end,c.refunded_amount,
  a.id,a.full_name,c.created_at
from event_cash_contributions c join users u on u.id=c.donor_id join users a on a.id=c.recorded_by_id
where c.plan_id=:plan
""";
        long count =
                ((Number)
                                em.createNativeQuery("select count(*) from (" + union + ") r")
                                        .setParameter("event", p.getEvent().getId())
                                        .setParameter("environment", p.getEnvironment())
                                        .setParameter("plan", p.getId())
                                        .getSingleResult())
                        .longValue();
        List<?> rows =
                em.createNativeQuery(
                                "select * from ("
                                        + union
                                        + ") r order by recorded_at desc,resource_type,id desc")
                        .setParameter("event", p.getEvent().getId())
                        .setParameter("environment", p.getEnvironment())
                        .setParameter("plan", p.getId())
                        .setFirstResult((int) page.getOffset())
                        .setMaxResults(page.getPageSize())
                        .getResultList();
        List<EventFinanceResponses.Contribution> content = new ArrayList<>();
        for (Object row : rows) {
            Object[] v = (Object[]) row;
            content.add(
                    new EventFinanceResponses.Contribution(
                            (String) v[0],
                            id(v[1]),
                            id(v[2]),
                            id(v[3]),
                            (String) v[4],
                            (String) v[5],
                            (String) v[6],
                            (String) v[7],
                            money(v[8]),
                            money(v[9]),
                            money(v[10]),
                            id(v[11]),
                            (String) v[12],
                            date(v[13])));
        }
        var result = new PageImpl<>(content, page, count);
        return PageResponse.from(result, content);
    }

    private Long id(Object value) {
        return value == null ? null : ((Number) value).longValue();
    }

    private BigDecimal money(Object value) {
        return value == null ? BigDecimal.ZERO : new BigDecimal(value.toString()).setScale(0);
    }

    private LocalDateTime date(Object value) {
        return value instanceof LocalDateTime t ? t : ((Timestamp) value).toLocalDateTime();
    }
}

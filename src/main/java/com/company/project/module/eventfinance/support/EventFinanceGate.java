package com.company.project.module.eventfinance.support;

import com.company.project.module.donation.entity.Donation;
import com.company.project.module.donation.entity.DonationCampaign;
import com.company.project.module.donation.support.SePayBankHubProperties;
import com.company.project.module.eventfinance.entity.EventFinancePlan;
import com.company.project.module.eventfinance.exception.EventFinanceException;
import com.company.project.module.eventfinance.repository.EventFinancePlanRepository;

import jakarta.persistence.EntityManager;

import lombok.RequiredArgsConstructor;

import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.Objects;
import java.util.Set;

/** Called inside the existing clan financial lock; no external I/O or independent transactions. */
@Component
@RequiredArgsConstructor
public class EventFinanceGate {
    private final EventFinancePlanRepository plans;
    private final EventFinanceTotals totals;
    private final SePayBankHubProperties bank;
    private final EntityManager em;

    public void beforeOpen(DonationCampaign c) {
        EventFinancePlan p = plan(c);
        if (p == null) {
            if (c.getEvent() != null && c.getEvent().isFinancePlanRequired()) {
                throw EventFinanceException.conflict();
            }
            return;
        }
        if (!Set.of("APPROVED", "FUNDRAISING").contains(p.getState())
                || bank.isEnabled() && !bank.getEnvironment().equals(p.getEnvironment())
                || c.getTargetAmount() != null
                        && c.getTargetAmount().compareTo(p.getBudgetTotal()) > 0) {
            throw EventFinanceException.conflict();
        }
        c.setFinancePlanId(p.getId());
        c.setFinanceBudgetRevision(p.getBudgetRevision());
        if (c.getTargetAmount() == null) {
            c.setTargetAmount(p.getBudgetTotal());
        }
        p.setState("FUNDRAISING");
    }

    public void contribution(DonationCampaign c, String environment) {
        EventFinancePlan p = plan(c);
        if (p != null
                && (!p.getState().equals("FUNDRAISING")
                        || !p.getEnvironment().equals(environment))) {
            throw EventFinanceException.conflict();
        }
    }

    public void mutable(Donation d) {
        EventFinancePlan p = plan(d.getCampaign());
        if (p != null) {
            EventFinanceAccess.mutable(p);
        }
    }

    public void reserveBank(Donation d, BigDecimal amount) {
        EventFinancePlan p = plan(d.getCampaign());
        if (p != null) {
            EventFinanceAccess.mutable(p);
            if (totals.source(p, "BANK_TRANSFER").available().compareTo(amount) < 0) {
                throw EventFinanceException.funds();
            }
        }
    }

    public void disposition(Donation d, DonationCampaign target, BigDecimal amount) {
        EventFinancePlan from = plan(d.getCampaign());
        EventFinancePlan to = plan(target);
        if (from != null) {
            EventFinanceAccess.mutable(from);
        }
        if (to != null) {
            EventFinanceAccess.mutable(to);
        }
        if (from != null && to != null && !from.getEnvironment().equals(to.getEnvironment())) {
            throw EventFinanceException.conflict();
        }
        Long sourceEvent =
                d.getCampaign().getEvent() == null ? null : d.getCampaign().getEvent().getId();
        Long targetEvent = target.getEvent() == null ? null : target.getEvent().getId();
        if (!Objects.equals(sourceEvent, targetEvent)) {
            reserveBank(d, amount);
        }
    }

    public boolean settled(DonationCampaign c) {
        EventFinancePlan p = plan(c);
        return p != null && p.getState().equals("SETTLED");
    }

    public boolean expenseReferenceUsed(Long clanId, String reference) {
        return ((Number)
                                em.createNativeQuery(
                                                "select count(*) from event_finance_entries f join"
                                                    + " event_finance_plans p on p.id=f.plan_id"
                                                    + " where p.clan_id=:clan and"
                                                    + " f.method='BANK_TRANSFER' and"
                                                    + " f.reference_value=:reference")
                                        .setParameter("clan", clanId)
                                        .setParameter("reference", reference)
                                        .getSingleResult())
                        .longValue()
                > 0;
    }

    private EventFinancePlan plan(DonationCampaign c) {
        if (c == null || c.getEvent() == null) {
            return null;
        }
        return plans.findByEventIdAndClanId(c.getEvent().getId(), c.getClan().getId()).orElse(null);
    }
}

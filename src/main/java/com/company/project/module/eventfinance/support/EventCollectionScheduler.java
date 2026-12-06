package com.company.project.module.eventfinance.support;

import com.company.project.module.donation.support.DonationAuthorization;
import com.company.project.module.eventfinance.dto.response.EventFinanceResponses;
import com.company.project.module.eventfinance.entity.EventFinanceCommand;
import com.company.project.module.eventfinance.repository.EventFinanceCommandRepository;
import com.company.project.module.eventfinance.repository.EventFinancePlanRepository;
import com.fasterxml.jackson.databind.ObjectMapper;

import jakarta.persistence.EntityManager;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;

@Component
@EnableScheduling
@RequiredArgsConstructor
@Slf4j
@ConditionalOnProperty(name = "app.event-finance.auto-close-enabled", havingValue = "true")
public class EventCollectionScheduler {
    private final EntityManager em;
    private final TransactionTemplate transactions;
    private final DonationAuthorization authorization;
    private final EventFinancePlanRepository plans;
    private final EventFinanceCommandRepository commands;
    private final ObjectMapper json;

    @Scheduled(initialDelayString = "${app.event-finance.auto-close-delay-ms:15000}",
            fixedDelayString = "${app.event-finance.auto-close-delay-ms:15000}")
    public void tick() {
        processDue(EventCollectionWindow.now());
    }

    public void processDue(LocalDateTime now) {
        List<?> due = em.createNativeQuery("""
                select e.id, e.clan_id from events e
                left join event_finance_plans p on p.event_id=e.id
                where (p.state='FUNDRAISING' and
                       (e.end_time<=:now or p.collection_closes_at<=:now))
                   or exists(select 1 from donation_campaigns c
                       where c.event_id=e.id and c.status='OPEN' and
                         (c.closes_at<=:now or e.end_time<=:now or p.collection_closes_at<=:now))
                order by e.id
                """).setParameter("now", now).setMaxResults(50).getResultList();
        for (Object candidate : due) {
            Object[] row = (Object[]) candidate;
            Long event = ((Number) row[0]).longValue();
            Long clan = ((Number) row[1]).longValue();
            try {
                transactions.executeWithoutResult(status -> closeDue(clan, event, now));
            } catch (RuntimeException failure) {
                log.warn("Event collection closure failed for event {} ({})", event,
                        failure.getClass().getSimpleName());
            }
        }
    }

    private void closeDue(Long clan, Long event, LocalDateTime now) {
        authorization.scope(clan);
        List<?> locked = em.createNativeQuery("""
                select end_time from events where id=:event and clan_id=:clan for update
                """).setParameter("event", event).setParameter("clan", clan).getResultList();
        if (locked.isEmpty()) {
            return;
        }
        var plan = plans.findByEventIdAndClanId(event, clan).orElse(null);
        Object value = locked.get(0);
        LocalDateTime eventEnd = value instanceof Timestamp stamp ? stamp.toLocalDateTime()
                : (LocalDateTime) value;
        LocalDateTime cutoff = EventCollectionWindow.earlier(eventEnd,
                plan == null ? null : plan.getCollectionClosesAt());
        // The same clan lock serializes intake, financial commands and competing workers.
        em.createNativeQuery("""
                update donation_campaigns set status='CLOSED', closed_at=:now,
                    auto_closed_cutoff=case
                        when closes_at is null then cast(:cutoff as timestamp)
                        when cast(:cutoff as timestamp) is null or closes_at<cast(:cutoff as timestamp)
                            then closes_at
                        else cast(:cutoff as timestamp) end,
                    updated_at=:updatedAt, version=version+1
                where clan_id=:clan and event_id=:event and status='OPEN'
                    and (closes_at<=:now or cast(:cutoff as timestamp)<=:now)
                """).setParameter("now", now).setParameter("cutoff", cutoff)
                .setParameter("updatedAt", LocalDateTime.now(ZoneOffset.UTC))
                .setParameter("clan", clan).setParameter("event", event).executeUpdate();
        if (plan == null || !"FUNDRAISING".equals(plan.getState())
                || !EventCollectionWindow.due(cutoff, now)) {
            return;
        }
        plan.setState("CLOSED");
        plan.setCollectionClosedAt(now);
        plan.setCollectionCloseMode("AUTO");
        em.flush();
        var result = new EventFinanceResponses.Command("PLAN", plan.getId(), plan.getVersion(), "CLOSED");
        commands.saveAndFlush(EventFinanceCommand.builder().plan(plan).clan(plan.getClan())
                .operation("PLAN_AUTO_CLOSE:" + plan.getId()).idempotencyKey("auto-close:" + plan.getId())
                .resourceId(plan.getId()).requestDigest("0".repeat(64))
                .reason("Tự động đóng thu khi đến hạn")
                .responseJson(json.valueToTree(result).toString()).build());
    }
}

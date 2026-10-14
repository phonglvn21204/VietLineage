package com.company.project.module.website.support;

import com.company.project.module.website.entity.WebsiteAccessBudget;
import com.company.project.module.website.exception.WebsiteException;
import com.company.project.module.website.repository.WebsiteAccessBudgetRepository;
import jakarta.persistence.EntityManager;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;
import java.time.Instant;

@Component
@RequiredArgsConstructor
public class WebsiteAccessLimiter {
    private final WebsiteSharingPolicy policy;
    private final WebsiteSharingClock clock;
    private final WebsiteAccessBudgetRepository budgets;
    private final PlatformTransactionManager transactions;
    private final EntityManager em;

    public void consume(String peer) {
        policy.requireApproved();
        int shard = WebsiteSecrets.shard(peer, policy.limiterSecret());
        TransactionTemplate tx = new TransactionTemplate(transactions);
        tx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        try {
            tx.executeWithoutResult(status -> {
                Instant now = clock.now();
                WebsiteAccessBudget global = locked(0);
                WebsiteAccessBudget client = locked(shard);
                reset(global, now);
                reset(client, now);
                if (global.getAttempts() >= 500 || client.getAttempts() >= 30) {
                    throw WebsiteException.limited();
                }
                global.setAttempts(global.getAttempts() + 1);
                client.setAttempts(client.getAttempts() + 1);
                budgets.flush();
            });
        } catch (WebsiteException ex) {
            throw ex;
        } catch (RuntimeException ex) {
            throw WebsiteException.unavailable();
        }
    }

    private WebsiteAccessBudget locked(int id) {
        budgets.lockId(id).orElseThrow(WebsiteException::unavailable);
        WebsiteAccessBudget row = budgets.findById(id).orElseThrow(WebsiteException::unavailable);
        em.refresh(row);
        return row;
    }

    private void reset(WebsiteAccessBudget row, Instant now) {
        if (row.getWindowStart() == null || !now.isBefore(row.getWindowStart().plusSeconds(60))) {
            row.setWindowStart(now);
            row.setAttempts(0);
        }
        if (now.isBefore(row.getWindowStart())) {
            throw WebsiteException.unavailable();
        }
    }
}

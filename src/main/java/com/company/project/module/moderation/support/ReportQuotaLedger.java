package com.company.project.module.moderation.support;

import com.company.project.module.moderation.entity.ReportQuotaCharge;
import com.company.project.module.moderation.entity.ReportQuotaState;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import lombok.RequiredArgsConstructor;
import org.hibernate.Session;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.temporal.ChronoUnit;

/** Accounting only. This does not authorize intake or activate HTTP quotas. */
@Component
@RequiredArgsConstructor
public class ReportQuotaLedger {
    private final EntityManager em;

    @Transactional(propagation = Propagation.MANDATORY)
    public Instant lockAdmission() {
        // Domain locks must already be held. Refresh after locking, not before it.
        ReportQuotaState state = em.find(ReportQuotaState.class, (short) 1, LockModeType.PESSIMISTIC_WRITE);
        if (state == null) {
            throw new IllegalStateException("Report quota foundation is missing");
        }
        em.refresh(state, LockModeType.PESSIMISTIC_WRITE);
        Instant now = em.unwrap(Session.class).doReturningWork(connection -> {
            String vendor = connection.getMetaData().getDatabaseProductName();
            String sql;
            if ("PostgreSQL".equals(vendor)) {
                sql = "select clock_timestamp()";
            } else if ("H2".equals(vendor)) {
                // H2's transaction-start timestamp cannot prove the PostgreSQL admission clock.
                return Instant.now().truncatedTo(ChronoUnit.MICROS);
            } else {
                throw new IllegalStateException("Unsupported Report quota database");
            }
            try (var statement = connection.createStatement(); var row = statement.executeQuery(sql)) {
                if (!row.next()) {
                    throw new IllegalStateException("Report quota clock is unavailable");
                }
                return row.getTimestamp(1).toInstant();
            }
        });
        if (now.isBefore(state.getLastObservedAt())) {
            throw new IllegalStateException("Report quota clock moved backwards");
        }
        state.setLastObservedAt(now);
        em.flush();
        return now;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void append(long reportId, long actorId, long clanId, Instant admittedAt) {
        em.persist(new ReportQuotaCharge(reportId, actorId, clanId, admittedAt));
        em.flush();
    }
}

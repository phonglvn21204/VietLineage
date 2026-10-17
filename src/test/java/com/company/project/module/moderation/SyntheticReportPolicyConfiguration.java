package com.company.project.module.moderation;

import com.company.project.module.moderation.dto.request.ConcludeReportRequest.ActionReference;
import com.company.project.module.moderation.entity.ReportQuotaState;
import com.company.project.module.moderation.enums.ReportActorKind;
import com.company.project.module.moderation.enums.ReportProvenance;
import com.company.project.module.moderation.exception.ReportException;
import com.company.project.module.moderation.model.ReportActionEvidence;
import com.company.project.module.moderation.model.ReportActorEvidence;
import com.company.project.module.moderation.model.ReportAssessment;
import com.company.project.module.moderation.model.ReportTargetSnapshot;
import com.company.project.module.moderation.support.ReportFingerprint;
import com.company.project.module.moderation.support.ReportPolicy;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.boot.ApplicationRunner;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import jakarta.persistence.EntityManager;
import org.hibernate.Session;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.stream.LongStream;

/** Synthetic coverage/action declarations are not evidence of production provenance. */
@TestConfiguration
public class SyntheticReportPolicyConfiguration {
    @Bean
    ApplicationRunner syntheticH2QuotaFoundation(EntityManager em, PlatformTransactionManager transactions) {
        return args -> new TransactionTemplate(transactions).executeWithoutResult(status -> {
            if (em.find(ReportQuotaState.class, (short) 1) == null) {
                String vendor = em.unwrap(Session.class).doReturningWork(c -> c.getMetaData().getDatabaseProductName());
                if (!"H2".equals(vendor)) {
                    throw new IllegalStateException("Native quota migration must seed its own singleton");
                }
                ReportQuotaState state = new ReportQuotaState();
                state.setId((short) 1);
                state.setMode("CLOSED");
                state.setScopeEpoch(UUID.randomUUID());
                Instant now = Instant.now().truncatedTo(ChronoUnit.MICROS);
                state.setInitializedAt(now);
                state.setLastObservedAt(now);
                em.persist(state);
            }
        });
    }

    @Bean
    @Primary
    SyntheticPolicy syntheticReportPolicy() {
        return new SyntheticPolicy();
    }

    public static class SyntheticPolicy implements ReportPolicy {
        volatile Long sourceActor;
        volatile boolean intake = true;
        volatile boolean known = true;
        volatile boolean keyAvailable = true;
        volatile boolean supportedAction;
        volatile boolean oversized;
        volatile ReportActionEvidence action;

        void reset(Long actor) {
            sourceActor = actor;
            intake = true;
            known = true;
            keyAvailable = true;
            supportedAction = false;
            oversized = false;
            action = null;
        }

        @Override
        public void requireIntake(Long reporter, Long clan) {
            if (!intake) {
                throw ReportException.unavailable();
            }
        }

        @Override
        public String currentKeyId() {
            return "test-key-v1";
        }

        @Override
        public String fingerprint(String key, long reporter, long clan, ObjectNode input) {
            if (!keyAvailable || !"test-key-v1".equals(key)) {
                throw ReportException.unavailable();
            }
            return ReportFingerprint.compute("synthetic-report-key-not-for-runtime".getBytes(StandardCharsets.US_ASCII), reporter, clan, input);
        }

        @Override
        public ReportAssessment assess(ReportTargetSnapshot target) {
            if (!known) {
                return ReportAssessment.unknown();
            }
            List<ReportActorEvidence> evidence = oversized
                    ? LongStream.range(1_000_000, 1_000_260).mapToObj(id -> evidence(id, target)).toList()
                    : List.of(evidence(sourceActor, target));
            return new ReportAssessment(ReportProvenance.SUFFICIENT, "synthetic-test-v1", evidence);
        }

        private ReportActorEvidence evidence(Long actor, ReportTargetSnapshot target) {
            return new ReportActorEvidence(actor, ReportActorKind.EDITOR, "SYNTHETIC_TEST", target.id(), target.version(), "synthetic-test-v1");
        }

        @Override
        public boolean supportsAction(String kind) {
            return supportedAction && "SYNTHETIC_TEST_ACTION".equals(kind);
        }

        @Override
        public Optional<ReportActionEvidence> verifyAction(ReportTargetSnapshot target, long version, ActionReference reference) {
            return Optional.ofNullable(action);
        }
    }
}

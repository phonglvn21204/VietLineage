package com.company.project.module.eventfinance.service.impl;

import com.company.project.module.donation.support.DonationAuthorization;
import com.company.project.module.eventfinance.dto.request.EventFinanceRequests;
import com.company.project.module.eventfinance.dto.response.EventFinanceResponses;
import com.company.project.module.eventfinance.entity.EventFinancePlan;
import com.company.project.module.eventfinance.entity.EventFinanceProofUpload;
import com.company.project.module.eventfinance.exception.EventFinanceException;
import com.company.project.module.eventfinance.mapper.EventFinanceMapper;
import com.company.project.module.eventfinance.repository.EventCashContributionRepository;
import com.company.project.module.eventfinance.repository.EventExpenseRepository;
import com.company.project.module.eventfinance.repository.EventFinanceProofUploadRepository;
import com.company.project.module.eventfinance.service.EventFinanceProofService;
import com.company.project.module.eventfinance.support.EventFinanceAccess;
import com.company.project.module.storage.dto.response.PrivateMediaFileResponse;
import com.company.project.module.storage.support.PrivateFinancialObjects;
import com.company.project.module.user.entity.User;

import jakarta.persistence.EntityManager;

import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Supplier;

@Service
public class EventFinanceProofServiceImpl implements EventFinanceProofService {
    private final EventFinanceAccess access;
    private final EventCashContributionRepository cash;
    private final EventExpenseRepository expenses;
    private final EventFinanceProofUploadRepository uploads;
    private final EventFinanceMapper mapper;
    private final PrivateFinancialObjects objects;
    private final EntityManager em;
    private final TransactionTemplate tx;

    public EventFinanceProofServiceImpl(
            EventFinanceAccess access,
            EventCashContributionRepository cash,
            EventExpenseRepository expenses,
            EventFinanceProofUploadRepository uploads,
            EventFinanceMapper mapper,
            PrivateFinancialObjects objects,
            EntityManager em,
            PlatformTransactionManager transactions) {
        this.access = access;
        this.cash = cash;
        this.expenses = expenses;
        this.uploads = uploads;
        this.mapper = mapper;
        this.objects = objects;
        this.em = em;
        tx = new TransactionTemplate(transactions);
        tx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        tx.setTimeout(10);
    }

    @Override
    public EventFinanceResponses.Upload reserve(
            Long caller, Long clan, Long event, EventFinanceRequests.Proof r) {
        Work job =
                fresh(
                        () -> {
                            User actor = access.caller(caller);
                            EventFinancePlan p = access.plan(actor, clan, event, true);
                            EventFinanceAccess.mutable(p);
                            available();
                            EventFinanceProofUpload upload =
                                    EventFinanceProofUpload.builder()
                                            .plan(p)
                                            .actor(actor)
                                            .purpose(r.purpose())
                                            .mime(r.mime())
                                            .sizeBytes(r.sizeBytes())
                                            .targetVersion(r.expectedVersion())
                                            .state("PENDING")
                                            .pendingKey(
                                                    "private/event-finance/pending/"
                                                            + p.getId()
                                                            + "/"
                                                            + UUID.randomUUID())
                                            .expiresAt(Instant.now().plusSeconds(300))
                                            .build();
                            if (r.cashContributionId() != null) {
                                upload.setCashContribution(
                                        cash.findByIdAndPlanId(r.cashContributionId(), p.getId())
                                                .orElseThrow(DonationAuthorization::notFound));
                            } else {
                                upload.setExpense(
                                        expenses.findByIdAndPlanId(r.expenseId(), p.getId())
                                                .orElseThrow(DonationAuthorization::notFound));
                            }
                            target(upload, r.expectedVersion());
                            uploads.saveAndFlush(upload);
                            return work(upload);
                        });
        try {
            PrivateMediaFileResponse file = objects.upload(job.pending(), job.mime(), job.size());
            fresh(
                    () -> {
                        var p = access.plan(access.caller(caller), clan, event, true);
                        var upload = ticket(p, job.id());
                        if (!upload.getState().equals("PENDING")
                                || !Instant.now().isBefore(upload.getExpiresAt())) {
                            throw EventFinanceException.conflict();
                        }
                        target(upload, r.expectedVersion());
                        return true;
                    });
            return new EventFinanceResponses.Upload(job.proof(), file);
        } catch (RuntimeException failure) {
            fail(caller, clan, event, job.id(), null);
            throw failure;
        }
    }

    @Override
    public EventFinanceResponses.Proof finish(
            Long caller, Long clan, Long event, Long id, long expectedTargetVersion) {
        Work job =
                fresh(
                        () -> {
                            User actor = access.caller(caller);
                            EventFinancePlan p = access.plan(actor, clan, event, true);
                            var upload = ticket(p, id);
                            if (upload.getState().equals("READY")) {
                                return work(upload);
                            }
                            EventFinanceAccess.mutable(p);
                            available();
                            if (!upload.getActor().getId().equals(actor.getId())
                                    || upload.getState().equals("FAILED")
                                    || !Instant.now().isBefore(upload.getExpiresAt())
                                    || upload.getState().equals("VERIFYING")
                                            && Instant.now().isBefore(upload.getLeaseUntil())) {
                                throw EventFinanceException.conflict();
                            }
                            target(upload, expectedTargetVersion);
                            upload.setState("VERIFYING");
                            upload.setLeaseToken(UUID.randomUUID().toString());
                            upload.setLeaseUntil(Instant.now().plusSeconds(60));
                            upload.setSealedKey(
                                    "private/event-finance/sealed/"
                                            + p.getId()
                                            + "/"
                                            + UUID.randomUUID());
                            uploads.flush();
                            return work(upload);
                        });
        if (job.proof().state().equals("READY")) {
            return job.proof();
        }
        try {
            String sealed = objects.seal(job.pending(), job.sealed(), job.mime(), job.size());
            if (!job.sealed().equals(sealed)) {
                throw EventFinanceException.storage();
            }
            return fresh(
                    () -> {
                        var p = access.plan(access.caller(caller), clan, event, true);
                        EventFinanceAccess.mutable(p);
                        var upload = ticket(p, id);
                        if (!upload.getState().equals("VERIFYING")
                                || !Objects.equals(job.token(), upload.getLeaseToken())
                                || !Instant.now().isBefore(upload.getExpiresAt())
                                || !Instant.now().isBefore(upload.getLeaseUntil())) {
                            throw EventFinanceException.conflict();
                        }
                        target(upload, expectedTargetVersion);
                        upload.setState("READY");
                        upload.setLeaseToken(null);
                        upload.setLeaseUntil(null);
                        uploads.flush();
                        return mapper.proof(upload);
                    });
        } catch (RuntimeException failure) {
            fail(caller, clan, event, id, job.token());
            throw failure;
        }
    }

    @Override
    public PrivateMediaFileResponse download(Long caller, Long clan, Long event, Long id) {
        String key = fresh(() -> downloadable(caller, clan, event, id));
        PrivateMediaFileResponse url = objects.download(key);
        fresh(
                () -> {
                    if (!key.equals(downloadable(caller, clan, event, id))) {
                        throw EventFinanceException.conflict();
                    }
                    return true;
                });
        return url;
    }

    private String downloadable(Long caller, Long clan, Long event, Long id) {
        User actor = access.caller(caller);
        var p = access.ownReceiptPlan(actor, clan, event);
        var upload = ticket(p, id);
        if (upload.getCashContribution() != null) {
            access.requireOwnerOrDonor(actor, p, upload.getCashContribution().getDonor());
        } else {
            access.requireOwner(actor, p);
        }
        if (!upload.getState().equals("READY")) {
            throw EventFinanceException.proof();
        }
        return upload.getSealedKey();
    }

    private void target(EventFinanceProofUpload p, long expected) {
        if (p.getTargetVersion() != expected) {
            throw EventFinanceException.version();
        }
        long version;
        String state;
        if (p.getCashContribution() != null) {
            version = p.getCashContribution().getVersion();
            state = p.getCashContribution().getState();
        } else {
            version = p.getExpense().getVersion();
            state = p.getExpense().getState();
        }
        EventFinanceAccess.version(version, expected);
        String required =
                switch (p.getPurpose()) {
                    case "CASH_RECEIPT" -> "PENDING";
                    case "CASH_REFUND" -> "CONFIRMED";
                    case "EXPENSE_PAYMENT" -> "APPROVED";
                    case "EXPENSE_RETURN" -> "PAID";
                    default -> throw EventFinanceException.invalid();
                };
        if (!required.equals(state)) {
            throw EventFinanceException.conflict();
        }
    }

    private void fail(Long caller, Long clan, Long event, Long id, String token) {
        try {
            fresh(
                    () -> {
                        var p = access.plan(access.caller(caller), clan, event, true);
                        var upload = ticket(p, id);
                        if (!upload.getState().equals("READY")
                                && (token == null && upload.getState().equals("PENDING")
                                        || token != null && token.equals(upload.getLeaseToken()))) {
                            upload.setState("FAILED");
                            upload.setLeaseToken(null);
                            upload.setLeaseUntil(null);
                        }
                        return true;
                    });
        } catch (RuntimeException ignored) {
            // An ownership transfer or newer lease cannot be overwritten by the earlier job.
        }
    }

    private EventFinanceProofUpload ticket(EventFinancePlan p, Long id) {
        DonationAuthorization.requireId(id);
        return uploads.findByIdAndPlanId(id, p.getId())
                .orElseThrow(DonationAuthorization::notFound);
    }

    private void available() {
        if (!objects.available()) {
            throw EventFinanceException.storage();
        }
    }

    private <T> T fresh(Supplier<T> task) {
        return tx.execute(
                status -> {
                    em.clear();
                    return task.get();
                });
    }

    private Work work(EventFinanceProofUpload p) {
        return new Work(
                p.getId(),
                p.getPendingKey(),
                p.getSealedKey(),
                p.getLeaseToken(),
                p.getMime(),
                p.getSizeBytes(),
                mapper.proof(p));
    }

    private record Work(
            Long id,
            String pending,
            String sealed,
            String token,
            String mime,
            long size,
            EventFinanceResponses.Proof proof) {}
}

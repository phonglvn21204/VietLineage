package com.company.project.module.donation.service.impl;

import com.company.project.common.response.PageResponse;
import com.company.project.module.donation.dto.response.SePayBankEventResponse;
import com.company.project.module.donation.entity.DonationPaymentIntent;
import com.company.project.module.donation.entity.SePayBankEvent;
import com.company.project.module.donation.enums.ProviderReceiptResult;
import com.company.project.module.donation.exception.DonationException;
import com.company.project.module.donation.mapper.SePayBankEventMapper;
import com.company.project.common.integration.sepay.SePayIncomingTransaction;
import com.company.project.module.donation.model.DonationWindow;
import com.company.project.module.donation.repository.DonationPaymentIntentRepository;
import com.company.project.module.donation.repository.SePayBankEventRepository;
import com.company.project.module.donation.service.DonationProviderReceiptService;
import com.company.project.module.donation.service.SePayDonationService;
import com.company.project.module.donation.service.DonationSandboxRefundService;
import com.company.project.module.donation.support.DonationAuthorization;
import com.company.project.module.donation.support.SePayBankHubProperties;
import jakarta.persistence.EntityManager;
import java.time.LocalDateTime;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

@Service
@Slf4j
class SePayDonationServiceImpl implements SePayDonationService {
    private final DonationSandboxRefundService sandboxRefunds;
    private static final Pattern CODE = Pattern.compile("(?<![A-Z0-9])VL[A-Z0-9]{16}(?![A-Z0-9])");
    private final SePayBankEventRepository events;
    private final DonationPaymentIntentRepository intents;
    private final DonationProviderReceiptService receipts;
    private final DonationAuthorization auth;
    private final SePayBankHubProperties properties;
    private final SePayBankEventMapper mapper;
    private final EntityManager em;
    private final TransactionTemplate tx;
    private final TransactionTemplate readTx;

    SePayDonationServiceImpl(SePayBankEventRepository events, DonationPaymentIntentRepository intents,
            DonationProviderReceiptService receipts, DonationAuthorization auth, SePayBankHubProperties properties,
            SePayBankEventMapper mapper, EntityManager em, PlatformTransactionManager manager,
            DonationSandboxRefundService sandboxRefunds) {
        this.sandboxRefunds = sandboxRefunds;
        this.events = events;
        this.intents = intents;
        this.receipts = receipts;
        this.auth = auth;
        this.properties = properties;
        this.mapper = mapper;
        this.em = em;
        this.tx = new TransactionTemplate(manager);
        this.tx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        this.tx.setTimeout(5);
        this.readTx = new TransactionTemplate(manager);
        this.readTx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        this.readTx.setIsolationLevel(TransactionDefinition.ISOLATION_REPEATABLE_READ);
        this.readTx.setReadOnly(true);
        this.readTx.setTimeout(5);
    }

    @Override
    public Long receive(SePayIncomingTransaction incoming) {
        requireEnabled();
        // A provider transaction lock is independent of user-command idempotency. The unique index is the final guard.
        try {
            return tx.execute(status -> store(incoming));
        } catch (DataIntegrityViolationException ex) {
            Long existing = tx.execute(status -> events.findByEnvironmentAndBankAccountXidAndTransactionId(
                    properties.getEnvironment(), incoming.bankAccountXid(), incoming.transactionId())
                    .map(event -> same(event, incoming)).orElse(null));
            if (existing == null) {
                throw ex;
            }
            return existing;
        }
    }

    private Long store(SePayIncomingTransaction i) {
        var existing = events.findByEnvironmentAndBankAccountXidAndTransactionId(
                properties.getEnvironment(), i.bankAccountXid(), i.transactionId());
        if (existing.isPresent()) {
            return same(existing.get(), i);
        }
        return events.saveAndFlush(SePayBankEvent.builder().environment(properties.getEnvironment())
                .bankAccountXid(i.bankAccountXid()).transactionId(i.transactionId()).gateway(i.gateway())
                .accountNumber(i.accountNumber()).virtualAccount(i.virtualAccount()).paymentCode(i.paymentCode())
                .content(i.content()).transferType(i.transferType()).amount(i.amount()).referenceCode(i.referenceCode())
                .bankOccurredAt(i.bankOccurredAt()).payloadDigest(i.digest()).status("RECEIVED").build()).getId();
    }

    private Long same(SePayBankEvent e, SePayIncomingTransaction i) {
        if (!e.getPayloadDigest().equals(i.digest())) {
            throw DonationException.commandConflict();
        }
        return e.getId();
    }

    @Override
    public void process(Long id) {
        requireEnabled();
        try {
            tx.executeWithoutResult(status -> {
                SePayBankEvent e = locked(id);
                if (!properties.getEnvironment().equals(e.getEnvironment())
                        || !"RECEIVED".equals(e.getStatus()) && !recoverableClockError(e)) {
                    return;
                }
                e.setLastAttemptAt(LocalDateTime.now(ZoneOffset.UTC));
                e.setAttempts(e.getAttempts() + 1);
                if ("debit".equals(e.getTransferType()) && e.getAmount().signum() > 0) {
                    var refund = sandboxRefunds.process(e);
                    if (refund != null) {
                        if ("RECEIVED".equals(refund.status())) {
                            e.setReason(refund.reason());
                        } else {
                            finish(e, refund.status(), refund.reason());
                        }
                        return;
                    }
                }
                if (!"credit".equals(e.getTransferType()) || e.getAmount().signum() == 0) {
                    finish(e, "IGNORED", "NOT_A_RECEIPT");
                    return;
                }
                Set<String> codes = codes(e);
                if (codes.size() != 1) {
                    finish(e, "REVIEW_REQUIRED", codes.isEmpty() ? "MISSING_PAYMENT_CODE" : "AMBIGUOUS_PAYMENT_CODE");
                    return;
                }
                var intent = intents.findByPaymentCode(codes.iterator().next());
                if (intent.isEmpty()) {
                    finish(e, "REVIEW_REQUIRED", "UNKNOWN_PAYMENT_CODE");
                    return;
                }
                apply(e, intent.get());
            });
        } catch (RuntimeException ex) {
            // Receipt failure rolls back only processing. The committed inbox is retried after restart.
            log.warn("Donation bank event processing deferred: type={}", ex.getClass().getSimpleName());
        }
    }

    private void apply(SePayBankEvent e, DonationPaymentIntent intent) {
        if (!e.getEnvironment().equals(intent.getEnvironment())
                || !e.getBankAccountXid().equals(intent.getBankAccountXid())
                || !(intent.getAccountNumber().equals(e.getAccountNumber())
                || intent.getAccountNumber().equals(e.getVirtualAccount()))) {
            finish(e, "REVIEW_REQUIRED", "ACCOUNT_MISMATCH");
            return;
        }
        ProviderReceiptResult result = receipts.confirm(intent.getDonation().getId(), e.getId(), e.getEnvironment(),
                e.getBankAccountXid(), e.getTransactionId(), e.getAmount(), e.getBankOccurredAt());
        e.setDonationId(intent.getDonation().getId());
        finish(e, result == ProviderReceiptResult.CONFIRMED || result == ProviderReceiptResult.ALREADY_CONFIRMED
                ? "CONFIRMED" : "REVIEW_REQUIRED", result.name());
    }

    private Set<String> codes(SePayBankEvent e) {
        Set<String> codes = new HashSet<>();
        if (e.getPaymentCode() != null && e.getPaymentCode().matches("VL[A-Z0-9]{16}")) {
            codes.add(e.getPaymentCode());
        }
        Matcher matcher = CODE.matcher(e.getContent().toUpperCase(Locale.ROOT));
        while (matcher.find()) {
            codes.add(matcher.group());
        }
        return codes;
    }

    private void finish(SePayBankEvent e, String state, String reason) {
        e.setStatus(state);
        e.setReason(reason);
        e.setProcessedAt(LocalDateTime.now(ZoneOffset.UTC));
    }

    private boolean recoverableClockError(SePayBankEvent e) {
        if (!"REVIEW_REQUIRED".equals(e.getStatus()) || !"INVALID_BANK_TIME".equals(e.getReason())
                || e.getReviewedById() != null || e.getReviewReason() != null || e.getDonationId() == null
                || e.getBankOccurredAt().isAfter(businessNow())) {
            return false;
        }
        var intent = intents.findByDonationId(e.getDonationId()).orElse(null);
        return intent != null && !e.getBankOccurredAt().isBefore(intent.getIssuedAt())
                && e.getBankOccurredAt().isBefore(intent.getExpiresAt());
    }

    private LocalDateTime businessNow() {
        return LocalDateTime.ofInstant(Instant.now(), DonationWindow.BUSINESS_ZONE);
    }

    @Override
    public int retryPending(int limit) {
        if (!properties.isEnabled()) {
            return 0;
        }
        int bound = Math.max(1, Math.min(limit, 100));
        var pending = events.pending(properties.getEnvironment(), PageRequest.of(0, bound));
        pending.forEach(this::process);
        int remaining = bound - pending.size();
        if (remaining == 0) {
            return pending.size();
        }
        // A corrected machine clock can make a previously future bank time valid. Recheck only
        // unreviewed time errors; account, amount, intent window and receipt dedup still run in apply().
        var recovered = events.recoverableClockErrors(properties.getEnvironment(), businessNow(), PageRequest.of(0, remaining));
        recovered.forEach(this::process);
        return pending.size() + recovered.size();
    }

    @Override
    public PageResponse<SePayBankEventResponse> list(Long caller, Long clan, int page, int size) {
        return readTx.execute(status -> {
            auth.owner(auth.caller(caller), clan);
            String scope = " from SePayBankEvent e where exists (select a.id from BankHubAccount a "
                    + "where a.clan.id=:clan and a.environment=e.environment and a.providerAccountId=e.bankAccountXid)";
            long count = em.createQuery("select count(e)" + scope, Long.class).setParameter("clan", clan).getSingleResult();
            var rows = em.createQuery("select e" + scope + " order by e.id desc", SePayBankEvent.class)
                    .setParameter("clan", clan).setFirstResult(Math.multiplyExact(page, size)).setMaxResults(size)
                    .getResultList().stream().map(mapper::response).toList();
            return PageResponse.from(new PageImpl<>(rows, PageRequest.of(page, size), count), rows);
        });
    }

    @Override
    public SePayBankEventResponse review(Long caller, Long clan, Long eventId, long expectedVersion,
            Long donationId, String decision, String reason) {
        requireEnabled();
        // Authenticate before revealing event existence, without retaining an authority lock ahead of the event lock.
        readTx.executeWithoutResult(status -> auth.owner(auth.caller(caller), clan));
        return tx.execute(status -> {
            SePayBankEvent e = locked(eventId);
            // Repeat authority validation under fresh locks, following event -> clan -> campaign -> donation.
            auth.owner(auth.caller(caller), clan);
            long visible = em.createQuery("select count(a) from BankHubAccount a where a.clan.id=:clan "
                    + "and a.environment=:env and a.providerAccountId=:account", Long.class).setParameter("clan", clan)
                    .setParameter("env", e.getEnvironment()).setParameter("account", e.getBankAccountXid()).getSingleResult();
            if (visible == 0) {
                throw DonationAuthorization.notFound();
            }
            if (e.getVersion() != expectedVersion) {
                throw DonationException.versionConflict();
            }
            if (!"REVIEW_REQUIRED".equals(e.getStatus())) {
                throw DonationException.stateConflict();
            }
            if ("IGNORE".equals(decision)) {
                finish(e, "IGNORED", "OWNER_DISMISSED");
            } else if ("MATCH".equals(decision) && donationId != null && "credit".equals(e.getTransferType())) {
                DonationPaymentIntent intent = intents.findByDonationId(donationId).orElseThrow(DonationAuthorization::notFound);
                if (!intent.getDonation().getClan().getId().equals(clan)) {
                    throw DonationAuthorization.notFound();
                }
                apply(e, intent);
            } else {
                throw DonationException.invalidRequest();
            }
            e.setReviewReason(reason);
            e.setReviewedById(caller);
            events.flush();
            return mapper.response(e);
        });
    }

    private SePayBankEvent locked(Long id) {
        events.lockId(id).orElseThrow(DonationAuthorization::notFound);
        SePayBankEvent e = events.findById(id).orElseThrow(DonationAuthorization::notFound);
        em.refresh(e);
        return e;
    }

    private void requireEnabled() {
        if (!properties.isEnabled()) {
            throw DonationException.sepayUnavailable();
        }
    }
}

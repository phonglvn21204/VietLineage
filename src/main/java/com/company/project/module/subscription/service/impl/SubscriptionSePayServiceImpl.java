package com.company.project.module.subscription.service.impl;

import com.company.project.common.integration.sepay.SePayIncomingTransaction;
import com.company.project.module.audit.service.AuditLogService;
import com.company.project.module.audit.model.AuditEntry;
import com.company.project.module.clan.entity.Clan;
import com.company.project.module.subscription.entity.SubscriptionOrder;
import com.company.project.module.subscription.entity.SubscriptionPaymentEvent;
import com.company.project.module.subscription.entity.SubscriptionSePayEvent;
import com.company.project.module.subscription.enums.PaymentEventResult;
import com.company.project.module.subscription.enums.SubscriptionOrderState;
import com.company.project.module.subscription.exception.SubscriptionException;
import com.company.project.module.subscription.repository.SubscriptionOrderRepository;
import com.company.project.module.subscription.repository.SubscriptionPaymentEventRepository;
import com.company.project.module.subscription.repository.SubscriptionSePayEventRepository;
import com.company.project.module.subscription.service.SubscriptionSePayService;
import com.company.project.module.subscription.support.SubscriptionPaymentSettlement;
import com.company.project.module.subscription.support.SubscriptionSePayGateway;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Pattern;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

@Service
@Slf4j
class SubscriptionSePayServiceImpl implements SubscriptionSePayService {
    private static final Pattern CODE = Pattern.compile("(?<![A-Z0-9])VLS[A-F0-9]{16}(?![A-Z0-9])");
    private final SubscriptionSePayEventRepository inbox;
    private final SubscriptionOrderRepository orders;
    private final SubscriptionPaymentEventRepository receipts;
    private final SubscriptionPaymentSettlement settlement;
    private final SubscriptionSePayGateway gateway;
    private final AuditLogService audits;
    private final EntityManager em;
    private final TransactionTemplate tx;

    SubscriptionSePayServiceImpl(SubscriptionSePayEventRepository inbox, SubscriptionOrderRepository orders,
            SubscriptionPaymentEventRepository receipts, SubscriptionPaymentSettlement settlement,
            SubscriptionSePayGateway gateway, AuditLogService audits, EntityManager em,
            PlatformTransactionManager manager) {
        this.inbox = inbox;
        this.orders = orders;
        this.receipts = receipts;
        this.settlement = settlement;
        this.gateway = gateway;
        this.audits = audits;
        this.em = em;
        this.tx = new TransactionTemplate(manager);
        tx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        tx.setTimeout(5);
    }

    @Override
    public Long receive(SePayIncomingTransaction i) {
        gateway.requireAvailable();
        try {
            return tx.execute(status -> {
                var previous = inbox.findByEnvironmentAndBankAccountXidAndTransactionId(
                        gateway.getEnvironment(), i.bankAccountXid(), i.transactionId());
                if (previous.isPresent()) {
                    return same(previous.get(), i);
                }
                return inbox.saveAndFlush(SubscriptionSePayEvent.builder().environment(gateway.getEnvironment())
                        .bankAccountXid(i.bankAccountXid()).transactionId(i.transactionId()).accountNumber(i.accountNumber())
                        .virtualAccount(i.virtualAccount()).paymentCode(i.paymentCode()).content(i.content())
                        .transferType(i.transferType()).amount(i.amount())
                        .bankOccurredAt(i.bankOccurredAt().atZone(ZoneId.of("Asia/Ho_Chi_Minh")).toInstant())
                        .payloadDigest(digest(i.digest() + ":" + Objects.toString(i.paymentCode(), "")))
                        .state("RECEIVED").lastAttemptAt(Instant.EPOCH).build()).getId();
            });
        } catch (DataIntegrityViolationException ex) {
            Long previous = tx.execute(status -> inbox.findByEnvironmentAndBankAccountXidAndTransactionId(
                    gateway.getEnvironment(), i.bankAccountXid(), i.transactionId()).map(e -> same(e, i)).orElse(null));
            if (previous == null) {
                throw ex;
            }
            return previous;
        }
    }

    private Long same(SubscriptionSePayEvent e, SePayIncomingTransaction i) {
        if (!e.getPayloadDigest().equals(digest(i.digest() + ":" + Objects.toString(i.paymentCode(), "")))) {
            throw SubscriptionException.idempotency();
        }
        return e.getId();
    }

    @Override
    public void process(Long id) {
        try {
            tx.executeWithoutResult(status -> processLocked(id));
        } catch (RuntimeException ex) {
            // The admitted event remains durable; only settlement rolls back and the worker retries it.
            log.warn("Subscription SePay processing deferred: type={}", ex.getClass().getSimpleName());
        }
    }

    private void processLocked(Long id) {
        if (!gateway.isEnabled()) {
            return;
        }
        SubscriptionSePayEvent e = em.find(SubscriptionSePayEvent.class, id, LockModeType.PESSIMISTIC_WRITE);
        if (e == null) {
            return;
        }
        em.refresh(e);
        if (!"RECEIVED".equals(e.getState()) || !gateway.getEnvironment().equals(e.getEnvironment())) {
            return;
        }
        e.setLastAttemptAt(Instant.now());
        if (!"credit".equals(e.getTransferType()) || e.getAmount().signum() <= 0) {
            finish(e, "IGNORED", "NOT_A_RECEIPT");
            return;
        }
        Set<String> codes = new HashSet<>();
        for (String value : List.of(e.getContent(), Objects.toString(e.getPaymentCode(), ""))) {
            var matcher = CODE.matcher(value.toUpperCase(Locale.ROOT));
            while (matcher.find()) {
                codes.add(matcher.group());
            }
        }
        if (codes.size() != 1) {
            finish(e, "REVIEW", "MISSING_OR_AMBIGUOUS_CODE");
            return;
        }
        String code = codes.iterator().next();
        Long clanId = orders.findModernClanIdByOrderCode(code).orElse(null);
        if (clanId == null) {
            finish(e, "REVIEW", "UNKNOWN_ORDER");
            return;
        }
        Clan clan = em.find(Clan.class, clanId, LockModeType.PESSIMISTIC_WRITE);
        SubscriptionOrder order = orders.findByOrderCode(code).orElseThrow(SubscriptionException::missing);
        em.refresh(order, LockModeType.PESSIMISTIC_WRITE);
        e.setOrderId(order.getId());
        String reason = mismatch(e, order);
        if (reason == null && e.getBankOccurredAt().isAfter(Instant.now())) {
            e.setReason("CLOCK_AHEAD");
            return;
        }
        String transactionKey = "SEPAY:" + e.getId();
        if (reason == null && settlement.apply(order, clan, transactionKey) == null
                && order.getOrderState() != SubscriptionOrderState.PAID) {
            reason = "PLAN_CHANGE";
        }
        if (reason != null && order.isSePay() && order.getOrderState() == SubscriptionOrderState.PENDING) {
            order.setOrderState(SubscriptionOrderState.PAYMENT_REVIEW);
        }
        receipts.saveAndFlush(SubscriptionPaymentEvent.builder().order(order)
                .eventDigest(digest("SUBSCRIPTION_SEPAY:" + e.getId())).transactionNo(transactionKey)
                .amount(e.getAmount()).responseCode("00").transactionStatus("00")
                .result(reason == null ? PaymentEventResult.APPLIED : PaymentEventResult.REVIEW)
                .reviewReason(reason).build());
        orders.flush();
        finish(e, reason == null ? "APPLIED" : "REVIEW", reason);
        audits.append(new AuditEntry(null, "SUBSCRIPTION_PAYMENT_" + e.getState(), "SUBSCRIPTION_ORDER", order.getId(),
                Map.of("source", "SEPAY", "environment", e.getEnvironment(), "eventId", e.getId(),
                        "version", order.getVersion(), "toState", order.getOrderState().name())));
    }

    private String mismatch(SubscriptionSePayEvent e, SubscriptionOrder o) {
        if (!o.isSePay() || !e.getEnvironment().equals(o.getPaymentEnvironment())) {
            return "PROVIDER_MISMATCH";
        }
        if (!e.getBankAccountXid().equals(o.getPaymentBankAccountXid())
                || !e.getAccountNumber().equals(o.getPaymentAccountNumber())
                || !Objects.equals(e.getVirtualAccount(), o.getPaymentVirtualAccount())) {
            return "ACCOUNT_MISMATCH";
        }
        if (e.getAmount().compareTo(o.getAmount()) != 0 || !"VND".equals(o.getCurrency())) {
            return "AMOUNT_MISMATCH";
        }
        // SePay webhook dates have second precision; compare against the same precision at issuance.
        if (o.getCheckoutCreatedAt() == null
                || e.getBankOccurredAt().isBefore(o.getCheckoutCreatedAt().truncatedTo(ChronoUnit.SECONDS))
                || !e.getBankOccurredAt().isBefore(o.getPaymentExpiresAt())) {
            return "OUTSIDE_PAYMENT_WINDOW";
        }
        return o.getOrderState() == SubscriptionOrderState.PENDING ? null : "ORDER_NOT_PENDING";
    }

    private void finish(SubscriptionSePayEvent e, String state, String reason) {
        e.setState(state);
        e.setReason(reason);
        e.setProcessedAt(Instant.now());
    }

    @Override
    public void retryPending() {
        if (!gateway.isEnabled()) {
            return;
        }
        List<Long> ids = tx.execute(status -> inbox.findByEnvironmentAndStateOrderByLastAttemptAtAscIdAsc(
                gateway.getEnvironment(), "RECEIVED", PageRequest.of(0, 100)).stream().map(SubscriptionSePayEvent::getId).toList());
        if (ids != null) {
            ids.forEach(this::process);
        }
    }

    private String digest(String value) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 unavailable");
        }
    }
}

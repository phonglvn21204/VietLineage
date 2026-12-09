package com.company.project.module.subscription.service.impl;

import com.company.project.common.response.PageResponse;
import com.company.project.module.audit.model.AuditEntry;
import com.company.project.module.audit.service.AuditLogService;
import com.company.project.module.clan.entity.Clan;
import com.company.project.module.familytree.repository.FamilyMemberRepository;
import com.company.project.module.familytree.repository.FamilyTreeRepository;
import com.company.project.module.subscription.dto.request.CreateSubscriptionOrderRequest;
import com.company.project.module.subscription.dto.response.ClanSubscriptionResponse;
import com.company.project.module.subscription.dto.response.SubscriptionOrderResponse;
import com.company.project.module.subscription.dto.response.SubscriptionPlanResponse;
import com.company.project.module.subscription.dto.response.SubscriptionUsageResponse;
import com.company.project.module.subscription.dto.response.VnpayIpnResponse;
import com.company.project.module.subscription.entity.ClanSubscriptionPeriod;
import com.company.project.module.subscription.entity.Subscription;
import com.company.project.module.subscription.entity.SubscriptionOrder;
import com.company.project.module.subscription.entity.SubscriptionPaymentEvent;
import com.company.project.module.subscription.enums.PaymentEventResult;
import com.company.project.module.subscription.enums.SubscriptionOrderState;
import com.company.project.module.subscription.exception.SubscriptionException;
import com.company.project.module.subscription.model.PlanBenefits;
import com.company.project.module.subscription.repository.ClanSubscriptionPeriodRepository;
import com.company.project.module.subscription.repository.SubscriptionOrderRepository;
import com.company.project.module.subscription.repository.SubscriptionPaymentEventRepository;
import com.company.project.module.subscription.repository.SubscriptionRepository;
import com.company.project.module.subscription.service.SubscriptionEntitlementService;
import com.company.project.module.subscription.service.SubscriptionService;
import com.company.project.module.subscription.support.SubscriptionAccess;
import com.company.project.module.subscription.support.SubscriptionCatalog;
import com.company.project.module.subscription.support.SubscriptionPolicy;
import com.company.project.module.restoration.support.RestorationQuotaReader;
import com.company.project.module.subscription.support.VnpayGateway;
import com.company.project.module.subscription.support.SubscriptionSePayGateway;
import com.company.project.module.subscription.support.SubscriptionPaymentSettlement;
import com.company.project.module.user.entity.User;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.temporal.ChronoUnit;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
class SubscriptionServiceImpl implements SubscriptionService, SubscriptionEntitlementService {
    private static final DateTimeFormatter PAY_DATE = DateTimeFormatter.ofPattern("yyyyMMddHHmmss");
    private static final ZoneId VIETNAM = ZoneId.of("Asia/Ho_Chi_Minh");
    private final SubscriptionRepository plans;
    private final SubscriptionOrderRepository orders;
    private final SubscriptionPaymentEventRepository events;
    private final ClanSubscriptionPeriodRepository periods;
    private final SubscriptionCatalog catalog;
    private final SubscriptionAccess access;
    private final VnpayGateway vnpay;
    private final SubscriptionSePayGateway sepay;
    private final SubscriptionPaymentSettlement settlement;
    @Value("${app.subscription.payment-provider:SEPAY}")
    private String paymentProvider;
    private final FamilyTreeRepository trees;
    private final FamilyMemberRepository members;
    private final AuditLogService audits;
    private final EntityManager em;
    private final SubscriptionPolicy policy;
    private final RestorationQuotaReader restorationQuota;

    @Override
    public List<SubscriptionPlanResponse> plans() {
        access.caller();
        return plans.findBySaleEnabledTrueOrderByIdAsc().stream()
                .filter(plan -> !catalog.isRestorationPackage(catalog.benefits(plan)))
                .map(this::planResponse).toList();
    }

    @Override
    public List<SubscriptionPlanResponse> restorationPackages() {
        access.caller();
        return plans.findBySaleEnabledTrueOrderByIdAsc().stream()
                .filter(plan -> catalog.isRestorationPackage(catalog.benefits(plan)))
                .map(this::planResponse).toList();
    }

    @Override
    public SubscriptionPlanResponse plan(String code) {
        access.caller();
        Subscription plan = plans.findByCodeAndSaleEnabledTrue(code).orElseThrow(SubscriptionException::unavailable);
        if (catalog.isRestorationPackage(catalog.benefits(plan))) {
            throw SubscriptionException.unavailable();
        }
        return planResponse(plan);
    }

    @Override
    @Transactional
    public SubscriptionOrderResponse create(Long clanId, CreateSubscriptionOrderRequest request, String key, String clientIp) {
        return createOrder(clanId, request, key, clientIp, false);
    }

    @Override
    @Transactional
    public SubscriptionOrderResponse createRestorationPackageOrder(Long clanId, CreateSubscriptionOrderRequest request,
            String key, String clientIp) {
        return createOrder(clanId, request, key, clientIp, true);
    }

    private SubscriptionOrderResponse createOrder(Long clanId, CreateSubscriptionOrderRequest request, String key,
            String clientIp, boolean restorationPackageOrder) {
        if (request == null || request.planCode() == null || !request.planCode().matches("[A-Za-z0-9_-]{2,100}")
                || request.planVersion() == null || request.planVersion() < 0
                || key == null || !key.matches("[A-Za-z0-9_-]{8,64}")) {
            throw SubscriptionException.invalid();
        }
        Clan clan = access.owner(clanId, true);
        User buyer = access.caller();
        String digest = digest(clanId + ":" + (restorationPackageOrder ? "RESTORATION_PACKAGE:" : "")
                + request.planCode() + ":" + request.planVersion());
        var existing = orders.findByBuyerIdAndIdempotencyKey(buyer.getId(), key);
        if (existing.isPresent()) {
            SubscriptionOrder order = existing.get();
            if (!digest.equals(order.getRequestDigest())) {
                throw SubscriptionException.idempotency();
            }
            return orderResponse(order, clientIp);
        }
        boolean useSePay = "SEPAY".equals(paymentProvider);
        if (useSePay) {
            sepay.requireAvailable();
        } else if ("VNPAY".equals(paymentProvider)) {
            vnpay.requireAvailable();
        } else {
            throw SubscriptionException.payment();
        }
        var settings = policy.current();
        if (!settings.isNewOrdersEnabled()) {
            throw SubscriptionException.state();
        }
        var pending = orders.findByClanIdAndOrderState(clanId, SubscriptionOrderState.PENDING);
        if (pending.isPresent()) {
            if (pending.get().getPaymentExpiresAt().isAfter(Instant.now())) {
                throw SubscriptionException.state();
            }
            pending.get().setOrderState(SubscriptionOrderState.EXPIRED);
            orders.flush();
            audits.append(new AuditEntry(null, "SUBSCRIPTION_ORDER_EXPIRED", "SUBSCRIPTION_ORDER",
                    pending.get().getId(), Map.of("version", pending.get().getVersion(),
                            "source", "CHECKOUT_EXPIRY", "fromState", "PENDING", "toState", "EXPIRED")));
        }
        Subscription plan = plans.findByCodeAndSaleEnabledTrue(request.planCode())
                .orElseThrow(SubscriptionException::unavailable);
        em.refresh(plan, LockModeType.PESSIMISTIC_READ);
        if (!request.planVersion().equals(plan.getVersion())) {
            throw SubscriptionException.version();
        }
        PlanBenefits benefits = catalog.benefits(plan);
        boolean packageProduct = catalog.isRestorationPackage(benefits);
        if (packageProduct != restorationPackageOrder) {
            throw SubscriptionException.unavailable();
        }
        Instant checkoutCreatedAt = Instant.now();
        ClanSubscriptionPeriod restorationPeriod = null;
        if (!restorationPackageOrder) {
            var last = periods.findFirstByClanIdOrderByEndsAtDesc(clanId);
            if (!settings.isRenewalsEnabled() && last.isPresent() && last.get().getEndsAt().isAfter(checkoutCreatedAt)) {
                throw SubscriptionException.state();
            }
            if (last.isPresent() && last.get().getEndsAt().isAfter(checkoutCreatedAt)
                    && !plan.getCode().equals(last.get().getOrder().getPlanCodeSnapshot())) {
                throw SubscriptionException.state();
            }
        }
        Instant expires = checkoutCreatedAt.plusSeconds(settings.getCheckoutTtlMinutes() * 60L);
        if (restorationPeriod != null && restorationPeriod.getEndsAt().isBefore(expires)) {
            expires = restorationPeriod.getEndsAt();
        }
        SubscriptionOrder order = SubscriptionOrder.builder()
                .buyer(buyer).clan(clan).subscription(plan).orderCode(useSePay ? "VLS" + UUID.randomUUID().toString().replace("-", "").substring(0, 16).toUpperCase(Locale.ROOT)
                        : "S" + UUID.randomUUID().toString().replace("-", ""))
                .amount(plan.getPrice()).currency("VND").orderState(SubscriptionOrderState.PENDING)
                .idempotencyKey(key).requestDigest(digest).planVersion(plan.getVersion())
                .planCodeSnapshot(plan.getCode()).durationDaysSnapshot(plan.getDurationDays())
                .maxTreesSnapshot(benefits.maxTrees()).maxMembersSnapshot(benefits.maxMembers())
                .maxRetroRestorationsSnapshot(benefits.maxRetroRestorations()).planNameSnapshot(plan.getName())
                .settingsVersion(settings.getVersion()).checkoutCreatedAt(checkoutCreatedAt)
                .paymentExpiresAt(expires).paymentProvider(useSePay ? "SEPAY" : "VNPAY")
                .restorationPeriod(restorationPeriod).build();
        if (useSePay) {
            sepay.snapshot(order);
        }
        orders.saveAndFlush(order);
        audit(buyer, "SUBSCRIPTION_ORDER_CREATE", order);
        return orderResponse(order, clientIp);
    }

    @Override
    public PageResponse<SubscriptionOrderResponse> orders(int page, int size, String clientIp) {
        User buyer = access.caller();
        checkPage(page, size);
        var result = orders.findByBuyerIdAndOrderStateIsNotNull(buyer.getId(),
                PageRequest.of(page, size, Sort.by("id").descending()));
        return PageResponse.from(result, result.getContent().stream().map(o -> orderResponse(o, clientIp)).toList());
    }

    @Override
    public PageResponse<SubscriptionOrderResponse> clanOrders(Long clanId, int page, int size, String clientIp) {
        checkPage(page, size);
        access.reader(clanId);
        var result = orders.findByClanIdAndOrderStateIsNotNull(clanId,
                org.springframework.data.domain.PageRequest.of(page, size, org.springframework.data.domain.Sort.by("id").descending()));
        return PageResponse.from(result, result.getContent().stream().map(o -> orderResponse(o, clientIp)).toList());
    }

    @Override
    public SubscriptionOrderResponse order(Long orderId, String clientIp) {
        User buyer = access.caller();
        return orderResponse(orders.findByIdAndBuyerIdAndOrderStateIsNotNull(orderId, buyer.getId())
                .orElseThrow(SubscriptionException::missing), clientIp);
    }

    @Override
    @Transactional
    public SubscriptionOrderResponse cancel(Long orderId, long version) {
        access.caller();
        SubscriptionOrder row = orders.findByIdAndOrderStateIsNotNull(orderId)
                .orElseThrow(SubscriptionException::missing);
        access.owner(row.getClan().getId(), true);
        return cancelPending(row, version);
    }

    @Override
    public SubscriptionOrderResponse clanOrder(Long clanId, Long orderId, String clientIp) {
        access.reader(clanId);
        return orderResponse(orders.findByIdAndClanIdAndOrderStateIsNotNull(orderId, clanId)
                .orElseThrow(SubscriptionException::missing), clientIp);
    }

    @Override
    @Transactional
    public SubscriptionOrderResponse cancelClanOrder(Long clanId, Long orderId, long version) {
        access.owner(clanId, true);
        return cancelPending(orders.findByIdAndClanIdAndOrderStateIsNotNull(orderId, clanId)
                .orElseThrow(SubscriptionException::missing), version);
    }

    private SubscriptionOrderResponse cancelPending(SubscriptionOrder row, long version) {
        em.lock(row, LockModeType.PESSIMISTIC_WRITE);
        em.refresh(row);
        if (row.getVersion() != version) {
            throw SubscriptionException.version();
        }
        if (row.getOrderState() != SubscriptionOrderState.PENDING || !row.getPaymentExpiresAt().isAfter(Instant.now())) {
            throw SubscriptionException.state();
        }
        row.setOrderState(SubscriptionOrderState.CANCELLED);
        orders.flush();
        audit(access.caller(), "SUBSCRIPTION_ORDER_CANCEL", row);
        return orderResponse(row, null);
    }

    @Override
    @Transactional
    public ClanSubscriptionResponse cancelSubscription(Long clanId, long periodId) {
        access.owner(clanId, true);
        Instant now = Instant.now();
        ClanSubscriptionPeriod last = periods.findFirstByClanIdOrderByEndsAtDesc(clanId)
                .filter(period -> period.getEndsAt().isAfter(now)).orElseThrow(SubscriptionException::state);
        // The last paid period is the revision: do not cancel an unseen paid renewal.
        if (last.getId() != periodId) {
            throw SubscriptionException.version();
        }
        if (last.getCancellationRequestedAt() == null) {
            last.setCancellationRequestedAt(now.truncatedTo(ChronoUnit.MICROS));
            periods.flush();
            audits.append(new AuditEntry(access.caller().getId(), "SUBSCRIPTION_CANCEL_AT_PERIOD_END",
                    "CLAN_SUBSCRIPTION_PERIOD", last.getId(), Map.of("clanId", clanId,
                            "effectiveAtEpochMilli", last.getEndsAt().toEpochMilli())));
        }
        // A checkout opened before cancellation must not silently extend the paid term.
        orders.findByClanIdAndOrderState(clanId, SubscriptionOrderState.PENDING).ifPresent(pending -> {
            boolean expired = !pending.getPaymentExpiresAt().isAfter(now);
            pending.setOrderState(expired ? SubscriptionOrderState.EXPIRED : SubscriptionOrderState.CANCELLED);
            orders.flush();
            audit(access.caller(), expired ? "SUBSCRIPTION_ORDER_EXPIRED" : "SUBSCRIPTION_ORDER_CANCEL", pending);
        });
        return effective(clanId);
    }

    @Override
    public ClanSubscriptionResponse subscription(Long clanId) {
        access.reader(clanId);
        return effective(clanId);
    }

    @Override
    @Transactional
    public SubscriptionUsageResponse usage(Long clanId) {
        access.owner(clanId, true);
        var active = effective(clanId);
        long treeCount = trees.countByClanId(clanId);
        long memberCount = members.countByFamilyTreeClanId(clanId);
        return new SubscriptionUsageResponse(active, treeCount, memberCount,
                treeCount > active.maxTrees(), memberCount > active.maxMembers(), restorationQuota.read(clanId, null));
    }

    @Override
    @Transactional
    public void requireTreeSlot(Long clanId) {
        access.owner(clanId, true);
        if (trees.countByClanId(clanId) >= effective(clanId).maxTrees()) {
            throw SubscriptionException.quota();
        }
    }

    @Override
    @Transactional
    public void requireMemberSlot(Long clanId) {
        access.owner(clanId, true);
        if (members.countByFamilyTreeClanId(clanId) >= effective(clanId).maxMembers()) {
            throw SubscriptionException.quota();
        }
    }

    @Override
    public int memberLimitForImport(Long clanId) {
        return effective(clanId).maxMembers();
    }

    @Override
    @Transactional
    public VnpayIpnResponse ipn(Map<String, String> fields) {
        try {
            vnpay.requireAvailable();
        } catch (RuntimeException ex) {
            return new VnpayIpnResponse("99", "Payment service unavailable");
        }
        VnpayGateway.Notification notice;
        try {
            notice = vnpay.verify(fields);
        } catch (RuntimeException ex) {
            return new VnpayIpnResponse("97", "Invalid signature or notification");
        }
        Long clanId = orders.findModernClanIdByOrderCode(notice.orderCode()).orElse(null);
        if (clanId == null) {
            return new VnpayIpnResponse("01", "Order not found");
        }
        // Every order and quota writer takes the clan row before order/tree rows.
        Clan clan = em.find(Clan.class, clanId, LockModeType.PESSIMISTIC_WRITE);
        if (clan == null) {
            return new VnpayIpnResponse("01", "Clan not found");
        }
        SubscriptionOrder order = orders.findByOrderCode(notice.orderCode()).orElseThrow(SubscriptionException::missing);
        em.lock(order, LockModeType.PESSIMISTIC_WRITE);
        em.refresh(order);
        if (order.isSePay()) {
            return new VnpayIpnResponse("01", "Order not found");
        }
        if (events.existsByEventDigest(notice.digest())) {
            return new VnpayIpnResponse("02", "Already recorded");
        }
        SubscriptionPaymentEvent receipt = SubscriptionPaymentEvent.builder()
                .order(order).eventDigest(notice.digest()).transactionNo(notice.transactionNo())
                .amount(notice.amount().movePointLeft(2)).responseCode(notice.responseCode())
                .transactionStatus(notice.transactionStatus()).build();
        SubscriptionOrderState previousState = order.getOrderState();
        ClanSubscriptionPeriod appliedPeriod = null;
        if (!notice.amount().toPlainString().equals(VnpayGateway.amount(order.getAmount()))
                || !"VND".equals(order.getCurrency())) {
            review(order, receipt, "AMOUNT_MISMATCH");
        } else if (!notice.successful()) {
            if ("07".equals(notice.responseCode()) || "04".equals(notice.transactionStatus())) {
                review(order, receipt, "PROVIDER_REVIEW");
            } else {
                receipt.setResult(PaymentEventResult.FAILED);
            }
        } else if (order.getOrderState() == SubscriptionOrderState.PAID
                && notice.transactionNo().equals(order.getProviderTransactionNo())) {
            receipt.setResult(PaymentEventResult.DUPLICATE);
        } else if (order.getOrderState() != SubscriptionOrderState.PENDING
                || !paidBeforeExpiry(notice.payDate(), order.getPaymentExpiresAt())
                || orders.existsByProviderTransactionNo(notice.transactionNo())) {
            review(order, receipt, "LATE_OR_DUPLICATE_PAYMENT");
        } else {
            appliedPeriod = settlement.apply(order, clan, notice.transactionNo());
            if (appliedPeriod == null && order.getOrderState() != SubscriptionOrderState.PAID) {
                review(order, receipt, "PLAN_CHANGE");
            } else {
                receipt.setResult(PaymentEventResult.APPLIED);
            }
        }
        events.saveAndFlush(receipt);
        orders.flush();
        // Capture the final optimistic version only after all domain changes are flushed.
        Map<String, Object> metadata = new LinkedHashMap<>();
        metadata.put("version", order.getVersion());
        metadata.put("source", "VNPAY");
        metadata.put("receiptId", receipt.getId());
        metadata.put("fromState", previousState.name());
        metadata.put("toState", order.getOrderState().name());
        if (appliedPeriod != null) {
            metadata.put("periodId", appliedPeriod.getId());
        }
        if (receipt.getReviewReason() != null) {
            metadata.put("reason", receipt.getReviewReason());
        }
        audits.append(new AuditEntry(null, "SUBSCRIPTION_PAYMENT_" + receipt.getResult().name(),
                "SUBSCRIPTION_ORDER", order.getId(), metadata));
        return new VnpayIpnResponse("00", "Recorded");
    }

    private void review(SubscriptionOrder order, SubscriptionPaymentEvent receipt, String reason) {
        receipt.setResult(PaymentEventResult.REVIEW);
        receipt.setReviewReason(reason);
        if (order.getOrderState() == SubscriptionOrderState.PENDING) {
            order.setOrderState(SubscriptionOrderState.PAYMENT_REVIEW);
        }
    }

    private boolean paidBeforeExpiry(String payDate, Instant expires) {
        if (payDate == null) {
            return !Instant.now().isAfter(expires);
        }
        try {
            Instant paid = LocalDateTime.parse(payDate, PAY_DATE).atZone(VIETNAM).toInstant();
            return !paid.isAfter(expires);
        } catch (DateTimeParseException ex) {
            return false;
        }
    }

    private ClanSubscriptionResponse effective(Long clanId) {
        return periods.current(clanId, Instant.now()).map(period -> {
            var order = period.getOrder();
            if (order.getMaxTreesSnapshot() == null || order.getMaxMembersSnapshot() == null
                    || order.getMaxTreesSnapshot() < 0 || order.getMaxMembersSnapshot() < 0) {
                throw SubscriptionException.payment();
            }
            var last = periods.findFirstByClanIdOrderByEndsAtDesc(clanId).orElseThrow(SubscriptionException::payment);
            return new ClanSubscriptionResponse(clanId, order.getPlanCodeSnapshot(), period.getStartsAt(),
                    period.getEndsAt(), order.getMaxTreesSnapshot(), order.getMaxMembersSnapshot(),
                    last.getId(), last.getEndsAt(), last.getCancellationRequestedAt());
        }).orElseGet(() -> {
            var settings = policy.current();
            return new ClanSubscriptionResponse(clanId, "FREE", null, null,
                    settings.getFreeMaxTrees(), settings.getFreeMaxMembers(), null, null, null);
        });
    }

    private SubscriptionPlanResponse planResponse(Subscription plan) {
        var b = catalog.benefits(plan);
        return new SubscriptionPlanResponse(plan.getId(), plan.getCode(), plan.getName(), plan.getDescription(),
                plan.getPrice(), plan.getCurrency(), plan.getDurationDays(), b.maxTrees(), b.maxMembers(),
                b.maxRetroRestorations(), plan.getVersion());
    }

    private SubscriptionOrderResponse orderResponse(SubscriptionOrder order, String clientIp) {
        boolean payable = order.getOrderState() == SubscriptionOrderState.PENDING
                && order.getPaymentExpiresAt().isAfter(Instant.now());
        String url = payable && !order.isSePay() && vnpay.available() ? vnpay.paymentUrl(order, clientIp) : null;
        return new SubscriptionOrderResponse(order.getId(), order.getClan().getId(), order.getOrderCode(),
                order.getPlanCodeSnapshot(), order.getAmount(), order.getCurrency(),
                payable ? SubscriptionOrderState.PENDING : order.getOrderState() == SubscriptionOrderState.PENDING
                        ? SubscriptionOrderState.EXPIRED : order.getOrderState(), order.getVersion(),
                order.getPaymentExpiresAt(), url, order.isSePay() ? "SEPAY" : "VNPAY",
                payable && order.isSePay() ? sepay.instructions(order) : null);
    }

    private void audit(User actor, String action, SubscriptionOrder order) {
        audits.append(new AuditEntry(actor == null ? null : actor.getId(), action, "SUBSCRIPTION_ORDER",
                order.getId(), Map.of("version", order.getVersion())));
    }

    private void checkPage(int page, int size) {
        if (page < 0 || size < 1 || size > 100 || (long) page * size > Integer.MAX_VALUE) {
            throw SubscriptionException.invalid();
        }
    }

    private String digest(String value) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 unavailable");
        }
    }
}

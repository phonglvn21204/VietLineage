package com.company.project.module.subscription.service.impl;

import com.company.project.common.exception.ResourceNotFoundException;
import com.company.project.common.response.PageResponse;
import com.company.project.common.security.PlatformAdminAccess;
import com.company.project.module.audit.model.AuditEntry;
import com.company.project.module.audit.service.AuditLogService;
import com.company.project.module.subscription.dto.request.AdminPlanCommand;
import com.company.project.module.subscription.dto.request.AdminPlanTerms;
import com.company.project.module.subscription.dto.request.AdminSettingsCommand;
import com.company.project.module.subscription.dto.request.AdminSettingsTerms;
import com.company.project.module.subscription.dto.response.AdminClanSubscriptionResponse;
import com.company.project.module.subscription.dto.response.AdminOrderDetailResponse;
import com.company.project.module.subscription.dto.response.AdminOrderPeriodResponse;
import com.company.project.module.subscription.dto.response.AdminOrderResponse;
import com.company.project.module.subscription.dto.response.AdminPaymentEventResponse;
import com.company.project.module.subscription.dto.response.AdminPlanResponse;
import com.company.project.module.subscription.dto.response.AdminPreviewResponse;
import com.company.project.module.subscription.dto.response.AdminRevisionResponse;
import com.company.project.module.subscription.dto.response.AdminSettingsResponse;
import com.company.project.module.subscription.entity.ClanSubscriptionPeriod;
import com.company.project.module.subscription.entity.Subscription;
import com.company.project.module.subscription.entity.SubscriptionOrder;
import com.company.project.module.subscription.entity.SubscriptionPaymentEvent;
import com.company.project.module.subscription.entity.SubscriptionPlanRevision;
import com.company.project.module.subscription.entity.SubscriptionProperty;
import com.company.project.module.subscription.entity.SubscriptionSettings;
import com.company.project.module.subscription.entity.SubscriptionSettingsRevision;
import com.company.project.module.subscription.enums.PaymentEventResult;
import com.company.project.module.subscription.enums.SubscriptionOrderState;
import com.company.project.module.subscription.exception.SubscriptionException;
import com.company.project.module.subscription.mapper.SubscriptionAdminMapper;
import com.company.project.module.subscription.repository.ClanSubscriptionPeriodRepository;
import com.company.project.module.subscription.repository.SubscriptionOrderRepository;
import com.company.project.module.subscription.repository.SubscriptionPaymentEventRepository;
import com.company.project.module.subscription.repository.SubscriptionPlanRevisionRepository;
import com.company.project.module.subscription.repository.SubscriptionPropertyRepository;
import com.company.project.module.subscription.repository.SubscriptionRepository;
import com.company.project.module.subscription.repository.SubscriptionSettingsRepository;
import com.company.project.module.subscription.repository.SubscriptionSettingsRevisionRepository;
import com.company.project.module.subscription.service.SubscriptionAdminService;
import com.company.project.module.subscription.support.SubscriptionCatalog;
import com.company.project.module.subscription.support.SubscriptionPolicy;
import com.company.project.module.subscription.validator.PlatformAdminInput;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional
class SubscriptionAdminServiceImpl implements SubscriptionAdminService {
    private final PlatformAdminAccess access;
    private final SubscriptionRepository plans;
    private final SubscriptionPropertyRepository properties;
    private final SubscriptionPlanRevisionRepository planHistory;
    private final SubscriptionSettingsRevisionRepository settingsHistory;
    private final SubscriptionSettingsRepository settingsRepository;
    private final SubscriptionOrderRepository orderTable;
    private final SubscriptionPaymentEventRepository paymentReceipts;
    private final ClanSubscriptionPeriodRepository periods;
    private final SubscriptionCatalog catalog;
    private final SubscriptionPolicy policy;
    private final AuditLogService audit;
    private final EntityManager em;

    @Override
    public Long me() {
        return access.require().getId();
    }

    @Override
    public PageResponse<AdminPlanResponse> plans(int page, int size) {
        access.require();
        PlatformAdminInput.page(page, size);
        var rows = plans.findAll(PageRequest.of(page, size, Sort.by("id").descending()));
        return PageResponse.from(rows, rows.getContent().stream().map(this::response).toList());
    }

    @Override
    public AdminPlanResponse plan(Long id) {
        access.require();
        return response(find(id));
    }

    @Override
    public AdminPlanResponse create(AdminPlanCommand request) {
        Long actor = access.require().getId();
        // Serialize code allocation with catalog creation, including two administrators.
        lockSettings();
        if (plans.existsByCode(request.code())) {
            throw SubscriptionException.state();
        }
        Subscription plan = new Subscription();
        plan.setCode(request.code());
        apply(plan, request.terms());
        plans.saveAndFlush(plan);
        saveProperties(plan, request.terms());
        revision(plan, request, actor);
        return response(plan);
    }

    @Override
    public AdminPlanResponse update(Long id, AdminPlanCommand request) {
        Long actor = access.require().getId();
        Subscription plan = find(id);
        em.refresh(plan, LockModeType.PESSIMISTIC_WRITE);
        if (!plan.getVersion().equals(request.version())) {
            throw SubscriptionException.version();
        }
        if (request.sourceRevisionId() != null) {
            var old = planHistory.findById(request.sourceRevisionId()).orElseThrow(SubscriptionException::invalid);
            if (!old.getPlanId().equals(id) || !same(SubscriptionAdminMapper.terms(old), request.terms())) {
                throw SubscriptionException.invalid();
            }
        }
        if (same(response(plan).terms(), request.terms())) {
            return response(plan);
        }
        long before = plan.getVersion();
        apply(plan, request.terms());
        saveProperties(plan, request.terms());
        plans.flush();
        // Child property changes must invalidate a buyer's catalog version too.
        if (plan.getVersion() == before) {
            em.lock(plan, LockModeType.PESSIMISTIC_FORCE_INCREMENT);
        }
        revision(plan, request, actor);
        return response(plan);
    }

    @Override
    public AdminPreviewResponse previewPlan(Long id, AdminPlanCommand request) {
        access.require();
        var plan = find(id);
        if (!plan.getVersion().equals(request.version())) {
            throw SubscriptionException.version();
        }
        return new AdminPreviewResponse(plan.getVersion(), 0, false, "FUTURE_ORDERS_ONLY");
    }

    @Override
    public PageResponse<AdminRevisionResponse<AdminPlanTerms>> planRevisions(Long id, int page, int size) {
        access.require();
        find(id);
        PlatformAdminInput.page(page, size);
        return PageResponse.from(planHistory.findByPlanId(id, PageRequest.of(page, size, Sort.by("id").descending()))
                .map(SubscriptionAdminMapper::revision));
    }

    @Override
    public AdminSettingsResponse settings() {
        access.require();
        return settingsResponse(policy.current());
    }

    @Override
    public AdminPreviewResponse previewSettings(AdminSettingsCommand request) {
        access.require();
        var current = policy.current();
        if (current.getVersion() != request.version()) {
            throw SubscriptionException.version();
        }
        return preview(current, request.terms());
    }

    @Override
    public AdminSettingsResponse updateSettings(AdminSettingsCommand request) {
        Long actor = access.require().getId();
        SubscriptionSettings current = lockSettings();
        if (current.getVersion() != request.version()) {
            throw SubscriptionException.version();
        }
        if (request.sourceRevisionId() != null) {
            var old = settingsHistory.findById(request.sourceRevisionId()).orElseThrow(SubscriptionException::invalid);
            if (!SubscriptionAdminMapper.revision(old).terms().equals(request.terms())) {
                throw SubscriptionException.invalid();
            }
        }
        if (SubscriptionAdminMapper.terms(current).equals(request.terms())) {
            return settingsResponse(current);
        }
        if (preview(current, request.terms()).acknowledgementRequired() && !request.acknowledgeReduction()) {
            throw SubscriptionException.state();
        }
        SubscriptionAdminMapper.apply(current, request.terms());
        settingsRepository.flush();
        SubscriptionSettingsRevision r = new SubscriptionSettingsRevision();
        r.setVersion(current.getVersion());
        r.setActorId(actor);
        r.setRecordedAt(Instant.now());
        r.setReasonCode(request.reasonCode());
        r.setNote(request.note());
        r.setSourceRevisionId(request.sourceRevisionId());
        r.setFreeMaxTrees(current.getFreeMaxTrees());
        r.setFreeMaxMembers(current.getFreeMaxMembers());
        r.setNewOrdersEnabled(current.isNewOrdersEnabled());
        r.setRenewalsEnabled(current.isRenewalsEnabled());
        r.setCheckoutTtlMinutes(current.getCheckoutTtlMinutes());
        r.setRetroRequestsEnabled(current.isRetroRequestsEnabled());
        settingsHistory.saveAndFlush(r);
        audit.append(new AuditEntry(actor, "SUBSCRIPTION_SETTINGS_UPDATE", "SUBSCRIPTION_SETTINGS", 1L,
                Map.of("version", current.getVersion(), "revisionId", r.getId(), "reason", request.reasonCode())));
        return settingsResponse(current);
    }

    @Override
    public PageResponse<AdminRevisionResponse<AdminSettingsTerms>> settingsRevisions(int page, int size) {
        access.require();
        PlatformAdminInput.page(page, size);
        return PageResponse.from(settingsHistory.findAll(PageRequest.of(page, size, Sort.by("id").descending()))
                .map(SubscriptionAdminMapper::revision));
    }

    private AdminPreviewResponse preview(SubscriptionSettings current, AdminSettingsTerms next) {
        boolean reduction = next.freeMaxTrees() < current.getFreeMaxTrees()
                || next.freeMaxMembers() < current.getFreeMaxMembers();
        long impacted = em.createQuery("""
                select count(c) from Clan c where not exists
                (select p.id from ClanSubscriptionPeriod p where p.clan.id=c.id and p.startsAt<=:now and p.endsAt>:now)
                and ((select count(t) from FamilyTree t where t.clan.id=c.id)>:trees
                or (select count(m) from FamilyMember m where m.familyTree.clan.id=c.id)>:members)
                """, Long.class).setParameter("now", Instant.now()).setParameter("trees", (long) next.freeMaxTrees())
                .setParameter("members", (long) next.freeMaxMembers()).getSingleResult();
        return new AdminPreviewResponse(current.getVersion(), impacted, reduction, "FREE_AND_FUTURE_COMMANDS");
    }

    private SubscriptionSettings lockSettings() {
        SubscriptionSettings row = policy.current();
        em.refresh(row, LockModeType.PESSIMISTIC_WRITE);
        return row;
    }

    private Subscription find(Long id) {
        return plans.findById(id).orElseThrow(SubscriptionException::unavailable);
    }

    private AdminSettingsResponse settingsResponse(SubscriptionSettings s) {
        return new AdminSettingsResponse(s.getVersion(), SubscriptionAdminMapper.terms(s));
    }

    private AdminPlanResponse response(Subscription p) {
        try {
            var b = catalog.validatedBenefits(p);
            return new AdminPlanResponse(p.getId(), p.getCode(), p.getVersion(),
                    new AdminPlanTerms(p.getName(), p.getDescription(), p.getPrice(), p.getCurrency(),
                            p.getDurationDays(), b.maxTrees(), b.maxMembers(), b.maxRetroRestorations(),
                            Boolean.TRUE.equals(p.getSaleEnabled())), List.of());
        } catch (SubscriptionException ex) {
            return new AdminPlanResponse(p.getId(), p.getCode(), p.getVersion(), null, List.of("INVALID_PLAN_TERMS"));
        }
    }

    private boolean same(AdminPlanTerms a, AdminPlanTerms b) {
        return a != null && new AdminPlanTerms(a.name(), a.description(), a.price().stripTrailingZeros(), a.currency(),
                a.durationDays(), a.maxTrees(), a.maxMembers(), a.maxRetroRestorations(), a.saleEnabled())
                .equals(new AdminPlanTerms(b.name(), b.description(), b.price().stripTrailingZeros(), b.currency(),
                        b.durationDays(), b.maxTrees(), b.maxMembers(), b.maxRetroRestorations(), b.saleEnabled()));
    }

    private void apply(Subscription p, AdminPlanTerms t) {
        p.setName(t.name());
        p.setDescription(t.description());
        p.setPrice(t.price());
        p.setCurrency(t.currency());
        p.setDurationDays(t.durationDays());
        p.setSaleEnabled(t.saleEnabled());
    }

    private void saveProperties(Subscription p, AdminPlanTerms t) {
        var values = Map.of("MAX_TREES", t.maxTrees(), "MAX_MEMBERS", t.maxMembers(),
                "MAX_RETRO_RESTORATIONS", t.maxRetroRestorations());
        var existing = properties.findBySubscriptionId(p.getId());
        // Repair invalid legacy catalog properties only through an explicit complete replacement.
        for (SubscriptionProperty property : existing) {
            if (!values.containsKey(property.getPropertyKey())) {
                properties.delete(property);
            }
        }
        values.forEach((key, value) -> {
            SubscriptionProperty property = existing.stream().filter(v -> key.equals(v.getPropertyKey()))
                    .findFirst().orElseGet(() -> SubscriptionProperty.builder().subscription(p).propertyKey(key).build());
            property.setPropertyValue(Integer.toString(value));
            properties.save(property);
        });
        properties.flush();
    }

    private void revision(Subscription p, AdminPlanCommand command, Long actor) {
        var t = command.terms();
        SubscriptionPlanRevision r = new SubscriptionPlanRevision();
        r.setPlanId(p.getId());
        r.setVersion(p.getVersion());
        r.setActorId(actor);
        r.setRecordedAt(Instant.now());
        r.setReasonCode(command.reasonCode());
        r.setNote(command.note());
        r.setSourceRevisionId(command.sourceRevisionId());
        r.setName(t.name());
        r.setDescription(t.description());
        r.setPrice(t.price());
        r.setCurrency(t.currency());
        r.setDurationDays(t.durationDays());
        r.setMaxTrees(t.maxTrees());
        r.setMaxMembers(t.maxMembers());
        r.setMaxRetroRestorations(t.maxRetroRestorations());
        r.setSaleEnabled(t.saleEnabled());
        planHistory.saveAndFlush(r);
        audit.append(new AuditEntry(actor, "SUBSCRIPTION_PLAN_UPDATE", "SUBSCRIPTION_PLAN", p.getId(),
                Map.of("version", p.getVersion(), "revisionId", r.getId(), "reason", command.reasonCode())));
    }

    /**
     * Observation-only order search: a GET never expires an order or rewrites
     * state. Expired PENDING is reported as effectiveState instead.
     */
    @Override
    public PageResponse<AdminOrderResponse> orders(int page, int size, String orderCode, Long clanId, Long buyerId,
            String state, LocalDateTime from, LocalDateTime to) {
        access.require();
        PlatformAdminInput.page(page, size);
        SubscriptionOrderState stateFilter = state == null || state.isBlank() ? null : parseState(state);
        if (from != null && to != null && from.isAfter(to)) {
            throw SubscriptionException.invalid();
        }
        String code = orderCode == null || orderCode.isBlank() ? null : orderCode;
        if (code != null && code.length() > 100) {
            throw SubscriptionException.invalid();
        }
        identifier(clanId);
        identifier(buyerId);
        var rows = orderTable.searchForAdministration(code, clanId, buyerId, stateFilter, from, to,
                PageRequest.of(page, size, Sort.by("id").descending()));
        return PageResponse.from(rows, rows.getContent().stream().map(this::orderSummary).toList());
    }

    @Override
    public AdminOrderDetailResponse order(Long id) {
        access.require();
        SubscriptionOrder order = orderTable.findById(id).orElseThrow(SubscriptionException::missing);
        List<AdminOrderPeriodResponse> paidPeriods = periods.findByOrderId(order.getId())
                .map(period -> List.of(new AdminOrderPeriodResponse(period.getId(), period.getStartsAt(),
                        period.getEndsAt())))
                .orElseGet(List::of);
        SubscriptionOrderState stored = order.getOrderState();
        return new AdminOrderDetailResponse(order.getId(), order.getOrderCode(),
                order.getClan() == null ? null : order.getClan().getId(), order.getBuyer().getId(),
                order.getPlanCodeSnapshot(), order.getPlanNameSnapshot(), order.getAmount(), order.getCurrency(),
                stored, effectiveState(stored, order.getPaymentExpiresAt()), order.getVersion(),
                order.getDurationDaysSnapshot(), order.getMaxTreesSnapshot(), order.getMaxMembersSnapshot(),
                order.getMaxRetroRestorationsSnapshot(), order.getSettingsVersion(), order.getCheckoutCreatedAt(),
                order.getPaymentExpiresAt(), order.getProviderTransactionNo(), order.getCreatedAt(), paidPeriods);
    }

    @Override
    public PageResponse<AdminPaymentEventResponse> paymentEvents(int page, int size, String result, Long orderId,
            LocalDateTime from, LocalDateTime to) {
        access.require();
        PlatformAdminInput.page(page, size);
        PaymentEventResult resultFilter = result == null || result.isBlank() ? null : parseResult(result);
        if (from != null && to != null && from.isAfter(to)) {
            throw SubscriptionException.invalid();
        }
        identifier(orderId);
        var rows = paymentReceipts.searchForAdministration(resultFilter, orderId, from, to,
                PageRequest.of(page, size, Sort.by("id").descending()));
        return PageResponse.from(rows, rows.getContent().stream().map(event -> new AdminPaymentEventResponse(
                event.getId(), event.getOrder().getId(), event.getResult(), event.getAmount(),
                event.getResponseCode(), event.getTransactionStatus(), event.getReviewReason(), event.getCreatedAt()))
                .toList());
    }

    /**
     * Admin mirror of the buyer entitlement view: current snapshot terms when a
     * paid period is in effect, the FREE settings otherwise. Usage numbers stay
     * scalar counts; no genealogy content is read.
     */
    @Override
    public AdminClanSubscriptionResponse clanSubscription(Long clanId) {
        access.require();
        Long clans = em.createQuery("select count(c) from Clan c where c.id = :id", Long.class)
                .setParameter("id", clanId).getSingleResult();
        if (clans == 0) {
            throw new ResourceNotFoundException("Clan", clanId);
        }
        Instant now = Instant.now();
        var currentPeriod = periods.current(clanId, now);
        SubscriptionOrder current = null;
        Instant startsAt = null;
        Instant endsAt = null;
        if (currentPeriod.isPresent()) {
            current = currentPeriod.orElseThrow().getOrder();
            if (current.getMaxTreesSnapshot() == null || current.getMaxMembersSnapshot() == null
                    || current.getMaxRetroRestorationsSnapshot() == null || current.getMaxTreesSnapshot() < 0
                    || current.getMaxMembersSnapshot() < 0 || current.getMaxRetroRestorationsSnapshot() < 0) {
                throw SubscriptionException.payment();
            }
            startsAt = currentPeriod.orElseThrow().getStartsAt();
            endsAt = currentPeriod.orElseThrow().getEndsAt();
        }
        String planCode;
        Integer maxTrees;
        Integer maxMembers;
        Integer maxRetro;
        if (current != null) {
            planCode = current.getPlanCodeSnapshot();
            maxTrees = current.getMaxTreesSnapshot();
            maxMembers = current.getMaxMembersSnapshot();
            maxRetro = current.getMaxRetroRestorationsSnapshot();
        } else {
            var settings = policy.current();
            planCode = "FREE";
            maxTrees = settings.getFreeMaxTrees();
            maxMembers = settings.getFreeMaxMembers();
            maxRetro = null;
            startsAt = null;
            endsAt = null;
        }
        Long trees = em.createQuery("select count(t) from FamilyTree t where t.clan.id = :id", Long.class)
                .setParameter("id", clanId).getSingleResult();
        Long members = em.createQuery(
                "select count(m) from FamilyMember m where m.familyTree.clan.id = :id", Long.class)
                .setParameter("id", clanId).getSingleResult();
        List<AdminOrderPeriodResponse> future = periods
                .findFirst21ByClanIdAndEndsAtAfterOrderByStartsAtAsc(clanId, now).stream()
                .map(period -> new AdminOrderPeriodResponse(period.getId(), period.getStartsAt(), period.getEndsAt()))
                .toList();
        return new AdminClanSubscriptionResponse(clanId, planCode, startsAt, endsAt, maxTrees, maxMembers, maxRetro,
                trees, members, future);
    }

    private AdminOrderResponse orderSummary(SubscriptionOrder order) {
        SubscriptionOrderState stored = order.getOrderState();
        return new AdminOrderResponse(order.getId(), order.getOrderCode(),
                order.getClan() == null ? null : order.getClan().getId(), order.getBuyer().getId(),
                order.getPlanCodeSnapshot(), order.getAmount(), order.getCurrency(), stored,
                effectiveState(stored, order.getPaymentExpiresAt()), order.getVersion(),
                order.getPaymentExpiresAt(), order.getCreatedAt());
    }

    private SubscriptionOrderState effectiveState(SubscriptionOrderState stored, Instant paymentExpiresAt) {
        if (stored == SubscriptionOrderState.PENDING && paymentExpiresAt != null
                && !paymentExpiresAt.isAfter(Instant.now())) {
            return SubscriptionOrderState.EXPIRED;
        }
        return stored;
    }

    private SubscriptionOrderState parseState(String raw) {
        try {
            return SubscriptionOrderState.valueOf(raw);
        } catch (IllegalArgumentException ex) {
            throw SubscriptionException.invalid();
        }
    }

    private PaymentEventResult parseResult(String raw) {
        try {
            return PaymentEventResult.valueOf(raw);
        } catch (IllegalArgumentException ex) {
            throw SubscriptionException.invalid();
        }
    }

    private void identifier(Long id) {
        if (id != null && id < 1) {
            throw SubscriptionException.invalid();
        }
    }
}

package com.company.project.module.subscription.service.impl;

import com.company.project.common.security.PlatformAdminAccess;
import com.company.project.module.audit.service.AuditLogService;
import com.company.project.module.clan.entity.Clan;
import com.company.project.module.subscription.dto.request.AdminPlanCommand;
import com.company.project.module.subscription.dto.request.AdminPlanTerms;
import com.company.project.module.subscription.entity.ClanSubscriptionPeriod;
import com.company.project.module.subscription.entity.Subscription;
import com.company.project.module.subscription.entity.SubscriptionOrder;
import com.company.project.module.subscription.entity.SubscriptionPlanRevision;
import com.company.project.module.subscription.entity.SubscriptionSettings;
import com.company.project.module.subscription.enums.SubscriptionOrderState;
import com.company.project.module.subscription.exception.SubscriptionException;
import com.company.project.module.subscription.repository.ClanSubscriptionPeriodRepository;
import com.company.project.module.subscription.repository.SubscriptionOrderRepository;
import com.company.project.module.subscription.repository.SubscriptionPaymentEventRepository;
import com.company.project.module.subscription.repository.SubscriptionPlanRevisionRepository;
import com.company.project.module.subscription.repository.SubscriptionPropertyRepository;
import com.company.project.module.subscription.repository.SubscriptionRepository;
import com.company.project.module.subscription.repository.SubscriptionSettingsRepository;
import com.company.project.module.subscription.repository.SubscriptionSettingsRevisionRepository;
import com.company.project.module.subscription.support.SubscriptionCatalog;
import com.company.project.module.subscription.support.SubscriptionPolicy;
import com.company.project.module.user.entity.User;
import jakarta.persistence.EntityManager;
import jakarta.persistence.TypedQuery;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class SubscriptionAdminObservationBoundaryTest {
    private final PlatformAdminAccess access = mock(PlatformAdminAccess.class);
    private final SubscriptionRepository plans = mock(SubscriptionRepository.class);
    private final SubscriptionOrderRepository orders = mock(SubscriptionOrderRepository.class);
    private final SubscriptionPaymentEventRepository payments = mock(SubscriptionPaymentEventRepository.class);
    private final ClanSubscriptionPeriodRepository periods = mock(ClanSubscriptionPeriodRepository.class);
    private final SubscriptionPlanRevisionRepository planHistory = mock(SubscriptionPlanRevisionRepository.class);
    private final SubscriptionCatalog catalog = mock(SubscriptionCatalog.class);
    private final SubscriptionPolicy policy = mock(SubscriptionPolicy.class);
    private final EntityManager em = mock(EntityManager.class);
    private final SubscriptionAdminServiceImpl service = new SubscriptionAdminServiceImpl(access, plans,
            mock(SubscriptionPropertyRepository.class), planHistory, mock(SubscriptionSettingsRevisionRepository.class),
            mock(SubscriptionSettingsRepository.class), orders, payments, periods, catalog, policy,
            mock(AuditLogService.class), em);
    private SubscriptionOrder order;

    @BeforeEach
    void setup() {
        when(access.require()).thenReturn(User.builder().id(1L).build());
        order = SubscriptionOrder.builder().id(30L).orderCode("SYNTHETIC_ORDER").buyer(User.builder().id(2L).build())
                .clan(Clan.builder().id(10L).build()).orderState(SubscriptionOrderState.PENDING).version(3L)
                .planCodeSnapshot("SYNTHETIC_PLAN").maxTreesSnapshot(2).maxMembersSnapshot(100)
                .maxRetroRestorationsSnapshot(4).build();
    }

    @ParameterizedTest
    @ValueSource(strings = {"trees-null", "members-null", "retro-null", "trees-negative", "members-negative", "retro-negative"})
    void corruptPaidSnapshotCannotSilentlyFallBackToFreeEntitlements(String defect) {
        switch (defect) {
            case "trees-null" -> order.setMaxTreesSnapshot(null);
            case "members-null" -> order.setMaxMembersSnapshot(null);
            case "retro-null" -> order.setMaxRetroRestorationsSnapshot(null);
            case "trees-negative" -> order.setMaxTreesSnapshot(-1);
            case "members-negative" -> order.setMaxMembersSnapshot(-1);
            case "retro-negative" -> order.setMaxRetroRestorationsSnapshot(-1);
            default -> throw new IllegalArgumentException(defect);
        }
        clanCounts();
        when(periods.current(eq(10L), any())).thenReturn(Optional.of(period()));
        error("SUBSCRIPTION_PAYMENT_UNAVAILABLE", () -> service.clanSubscription(10L));
        verify(policy, never()).current();
    }

    @ParameterizedTest
    @ValueSource(strings = {"paid", "zero-paid", "free"})
    void entitlementObservationUsesThePaidSnapshotOrCurrentFreePolicyWithoutWriting(String state) {
        clanCounts();
        if (state.equals("free")) {
            var settings = new SubscriptionSettings();
            settings.setFreeMaxTrees(1);
            settings.setFreeMaxMembers(50);
            when(policy.current()).thenReturn(settings);
        } else {
            if (state.equals("zero-paid")) {
                order.setMaxTreesSnapshot(0);
                order.setMaxMembersSnapshot(0);
                order.setMaxRetroRestorationsSnapshot(0);
            }
            when(periods.current(eq(10L), any())).thenReturn(Optional.of(period()));
        }
        when(periods.findFirst21ByClanIdAndEndsAtAfterOrderByStartsAtAsc(eq(10L), any())).thenReturn(List.of(period()));
        var response = service.clanSubscription(10L);
        assertThat(response.usageTrees()).isEqualTo(7);
        assertThat(response.usageMembers()).isEqualTo(99);
        assertThat(response.planCode()).isEqualTo(state.equals("free") ? "FREE" : "SYNTHETIC_PLAN");
        assertThat(response.maxTrees()).isEqualTo(state.equals("free") ? 1 : order.getMaxTreesSnapshot());
        assertThat(response.maxMembers()).isEqualTo(state.equals("free") ? 50 : order.getMaxMembersSnapshot());
        assertThat(response.maxRetroRestorations()).isEqualTo(state.equals("free") ? null : order.getMaxRetroRestorationsSnapshot());
        assertThat(response.startsAt()).isEqualTo(state.equals("free") ? null : period().getStartsAt());
        assertThat(response.activeAndFuturePeriods()).singleElement().satisfies(row -> assertThat(row.periodId()).isEqualTo(40L));
        verify(orders, never()).save(any());
        verify(orders, never()).flush();
    }

    @ParameterizedTest
    @CsvSource({"PENDING,absent,PENDING", "PENDING,future,PENDING", "PENDING,past,EXPIRED", "PAID,past,PAID", "CANCELLED,past,CANCELLED"})
    void effectiveExpiryIsAnObservationAndDoesNotRewriteCommittedOrderState(SubscriptionOrderState stored,
            String expiry, SubscriptionOrderState effective) {
        order.setOrderState(stored);
        order.setPaymentExpiresAt(expiry.equals("absent") ? null : Instant.now().plusSeconds(expiry.equals("past") ? -60 : 60));
        when(orders.findById(30L)).thenReturn(Optional.of(order));
        var response = service.order(30L);
        assertThat(response.storedState()).isEqualTo(stored);
        assertThat(response.effectiveState()).isEqualTo(effective);
        assertThat(order.getOrderState()).isEqualTo(stored);
        assertThat(order.getVersion()).isEqualTo(3L);
        verify(orders, never()).save(any());
        verify(orders, never()).flush();
    }

    @ParameterizedTest
    @CsvSource({"false,false", "false,true", "true,false", "true,true"})
    void historicalOrderDetailsHandleAbsentClanAndOptionalPaidPeriod(boolean absentClan, boolean hasPeriod) {
        if (absentClan) {
            order.setClan(null);
        }
        when(orders.findById(30L)).thenReturn(Optional.of(order));
        when(periods.findByOrderId(30L)).thenReturn(hasPeriod ? Optional.of(period()) : Optional.empty());
        var response = service.order(30L);
        assertThat(response.clanId()).isEqualTo(absentClan ? null : 10L);
        assertThat(response.periods()).hasSize(hasPeriod ? 1 : 0);
    }

    @ParameterizedTest
    @ValueSource(strings = {"null", "blank", "code", "exact-limit"})
    void orderSearchNormalizesOnlyEmptyFiltersAndPreservesExactNonemptyOrderCode(String input) {
        String code = input.equals("null") ? null : input.equals("blank") ? "  " : input.equals("code") ? "SYNTHETIC_ORDER" : "a".repeat(100);
        String expected = input.equals("blank") ? null : code;
        when(orders.searchForAdministration(eq(expected), isNull(), isNull(), isNull(), isNull(), isNull(), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(order)));
        var result = service.orders(0, 20, code, null, null, input.equals("blank") ? " " : null, null, null);
        assertThat(result.getContent()).singleElement().satisfies(row -> assertThat(row.id()).isEqualTo(30L));
        verify(orders).searchForAdministration(eq(expected), isNull(), isNull(), isNull(), isNull(), isNull(), any(Pageable.class));
    }

    @ParameterizedTest
    @ValueSource(strings = {"state", "code", "clan-zero", "clan-negative", "buyer-zero", "buyer-negative", "date-range"})
    void invalidOrderSearchCannotReachTheSearchRepository(String defect) {
        LocalDateTime from = LocalDateTime.of(2026, 1, 2, 0, 0);
        error("SUBSCRIPTION_INVALID_REQUEST", () -> service.orders(0, 20, defect.equals("code") ? "a".repeat(101) : null,
                defect.startsWith("clan") ? defect.endsWith("zero") ? 0L : -1L : null,
                defect.startsWith("buyer") ? defect.endsWith("zero") ? 0L : -1L : null,
                defect.equals("state") ? "pending" : null, from, defect.equals("date-range") ? from.minusSeconds(1) : null));
        verify(orders, never()).searchForAdministration(any(), any(), any(), any(), any(), any(), any());
    }

    @ParameterizedTest
    @ValueSource(strings = {"null", "blank", "valid", "only-from", "only-to", "equal-range"})
    void paymentSearchAcceptsAbsentAndOpenDateBoundsWithoutWriting(String shape) {
        String result = shape.equals("blank") ? " " : shape.equals("valid") ? "APPLIED" : null;
        LocalDateTime point = LocalDateTime.of(2026, 1, 1, 0, 0);
        LocalDateTime from = shape.equals("only-from") || shape.equals("equal-range") ? point : null;
        LocalDateTime to = shape.equals("only-to") || shape.equals("equal-range") ? point : null;
        when(payments.searchForAdministration(any(), isNull(), eq(from), eq(to), any(Pageable.class))).thenReturn(new PageImpl<>(List.of()));
        assertThat(service.paymentEvents(0, 20, result, null, from, to).getContent()).isEmpty();
        verify(payments, never()).save(any());
    }

    @ParameterizedTest
    @ValueSource(strings = {"result", "order-zero", "order-negative", "date-range"})
    void invalidPaymentSearchIsRejectedBeforeRepositoryAccess(String defect) {
        LocalDateTime from = LocalDateTime.of(2026, 1, 2, 0, 0);
        error("SUBSCRIPTION_INVALID_REQUEST", () -> service.paymentEvents(0, 20, defect.equals("result") ? "applied" : null,
                defect.startsWith("order") ? defect.endsWith("zero") ? 0L : -1L : null,
                from, defect.equals("date-range") ? from.minusSeconds(1) : null));
        verify(payments, never()).searchForAdministration(any(), any(), any(), any(), any());
    }

    @ParameterizedTest
    @ValueSource(strings = {"missing", "other-plan", "different-terms"})
    void restoringARevisionMustUseTermsFromThatExactPlanRevision(String defect) {
        var plan = Subscription.builder().id(50L).version(2L).build();
        when(plans.findById(50L)).thenReturn(Optional.of(plan));
        var terms = new AdminPlanTerms("Synthetic", null, BigDecimal.TEN, "VND", 30, 2, 100, 4, true);
        if (!defect.equals("missing")) {
            var revision = new SubscriptionPlanRevision();
            revision.setPlanId(defect.equals("other-plan") ? 99L : 50L);
            revision.setName("Different synthetic terms");
            revision.setPrice(BigDecimal.ONE);
            when(planHistory.findById(60L)).thenReturn(Optional.of(revision));
        }
        error("SUBSCRIPTION_INVALID_REQUEST", () -> service.update(50L, new AdminPlanCommand(null, 2L, terms, "CORRECTION", null, 60L)));
        verify(plans, never()).flush();
        verify(planHistory, never()).saveAndFlush(any());
    }

    private ClanSubscriptionPeriod period() {
        return ClanSubscriptionPeriod.builder().id(40L).order(order).startsAt(Instant.parse("2026-12-01T00:00:00Z"))
                .endsAt(Instant.parse("2027-01-01T00:00:00Z")).build();
    }

    @SuppressWarnings("unchecked")
    private void clanCounts() {
        when(em.createQuery(anyString(), eq(Long.class))).thenAnswer(call -> {
            String queryText = call.getArgument(0);
            TypedQuery<Long> query = mock(TypedQuery.class);
            when(query.setParameter("id", 10L)).thenReturn(query);
            when(query.getSingleResult()).thenReturn(queryText.contains("from Clan ") ? 1L : queryText.contains("from FamilyTree ") ? 7L : 99L);
            return query;
        });
    }

    private void error(String code, Runnable operation) {
        assertThatThrownBy(operation::run).isInstanceOf(SubscriptionException.class)
                .satisfies(error -> assertThat(((SubscriptionException) error).getErrorCode()).isEqualTo(code));
    }
}

package com.company.project.module.subscription.service.impl;

import com.company.project.module.audit.service.AuditLogService;
import com.company.project.module.clan.entity.Clan;
import com.company.project.module.familytree.repository.FamilyMemberRepository;
import com.company.project.module.familytree.repository.FamilyTreeRepository;
import com.company.project.module.restoration.support.RestorationQuotaReader;
import com.company.project.module.subscription.dto.request.CreateSubscriptionOrderRequest;
import com.company.project.module.subscription.dto.response.SubscriptionOrderResponse;
import com.company.project.module.subscription.entity.ClanSubscriptionPeriod;
import com.company.project.module.subscription.entity.Subscription;
import com.company.project.module.subscription.entity.SubscriptionOrder;
import com.company.project.module.subscription.entity.SubscriptionSettings;
import com.company.project.module.subscription.enums.SubscriptionOrderState;
import com.company.project.module.subscription.exception.SubscriptionException;
import com.company.project.module.subscription.model.PlanBenefits;
import com.company.project.module.subscription.repository.ClanSubscriptionPeriodRepository;
import com.company.project.module.subscription.repository.SubscriptionOrderRepository;
import com.company.project.module.subscription.repository.SubscriptionPaymentEventRepository;
import com.company.project.module.subscription.repository.SubscriptionRepository;
import com.company.project.module.subscription.support.SubscriptionAccess;
import com.company.project.module.subscription.support.SubscriptionCatalog;
import com.company.project.module.subscription.support.SubscriptionPaymentSettlement;
import com.company.project.module.subscription.support.SubscriptionPolicy;
import com.company.project.module.subscription.support.SubscriptionSePayGateway;
import com.company.project.module.subscription.support.VnpayGateway;
import com.company.project.module.user.entity.User;
import jakarta.persistence.EntityManager;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.test.util.ReflectionTestUtils;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Checkout rules using mocked payment/persistence ports; no real bank or payment URL is called. */
class SubscriptionCheckoutBoundaryTest {
    private final SubscriptionRepository plans = mock(SubscriptionRepository.class);
    private final SubscriptionOrderRepository orders = mock(SubscriptionOrderRepository.class);
    private final ClanSubscriptionPeriodRepository periods = mock(ClanSubscriptionPeriodRepository.class);
    private final SubscriptionCatalog catalog = mock(SubscriptionCatalog.class);
    private final SubscriptionAccess access = mock(SubscriptionAccess.class);
    private final VnpayGateway vnpay = mock(VnpayGateway.class);
    private final SubscriptionSePayGateway sepay = mock(SubscriptionSePayGateway.class);
    private final SubscriptionPolicy policy = mock(SubscriptionPolicy.class);
    private final SubscriptionServiceImpl service = new SubscriptionServiceImpl(plans, orders,
            mock(SubscriptionPaymentEventRepository.class), periods, catalog, access, vnpay, sepay,
            mock(SubscriptionPaymentSettlement.class), mock(FamilyTreeRepository.class), mock(FamilyMemberRepository.class),
            mock(AuditLogService.class), mock(EntityManager.class), policy, mock(RestorationQuotaReader.class));
    private final User buyer = User.builder().id(1L).build();
    private final Clan clan = Clan.builder().id(2L).owner(buyer).build();
    private final Subscription plan = Subscription.builder().id(3L).version(0L).code("PREMIUM")
            .name("Synthetic plan").price(new BigDecimal("5000")).currency("VND").durationDays(30).build();
    private final PlanBenefits benefits = new PlanBenefits(2, 100, 5);
    private final SubscriptionSettings settings = new SubscriptionSettings();

    @BeforeEach
    void setup() {
        ReflectionTestUtils.setField(service, "paymentProvider", "VNPAY");
        when(access.owner(2L, true)).thenReturn(clan);
        when(access.caller()).thenReturn(buyer);
        when(plans.findByCodeAndSaleEnabledTrue("PREMIUM")).thenReturn(Optional.of(plan));
        when(catalog.benefits(plan)).thenReturn(benefits);
        settings.setVersion(0L);
        settings.setNewOrdersEnabled(true);
        settings.setRenewalsEnabled(true);
        settings.setCheckoutTtlMinutes(10);
        when(policy.current()).thenReturn(settings);
        when(orders.saveAndFlush(any())).thenAnswer(call -> {
            SubscriptionOrder row = call.getArgument(0);
            row.setId(4L);
            row.setVersion(0L);
            return row;
        });
    }

    @ParameterizedTest
    @MethodSource("invalidCheckouts")
    void malformedCheckoutCannotCreateAnOrder(CreateSubscriptionOrderRequest request, String key) {
        assertError("SUBSCRIPTION_INVALID_REQUEST", () -> service.create(2L, request, key, "127.0.0.1"));
        verify(orders, never()).saveAndFlush(any());
    }

    static Stream<Arguments> invalidCheckouts() {
        return Stream.of(Arguments.of(null, "synthetic-key"),
                Arguments.of(new CreateSubscriptionOrderRequest(null, 0L), "synthetic-key"),
                Arguments.of(new CreateSubscriptionOrderRequest("A", 0L), "synthetic-key"),
                Arguments.of(new CreateSubscriptionOrderRequest("A".repeat(101), 0L), "synthetic-key"),
                Arguments.of(new CreateSubscriptionOrderRequest("PLAN/OTHER", 0L), "synthetic-key"),
                Arguments.of(new CreateSubscriptionOrderRequest("PREMIUM", null), "synthetic-key"),
                Arguments.of(new CreateSubscriptionOrderRequest("PREMIUM", -1L), "synthetic-key"),
                Arguments.of(new CreateSubscriptionOrderRequest("PREMIUM", 0L), null),
                Arguments.of(new CreateSubscriptionOrderRequest("PREMIUM", 0L), "short"),
                Arguments.of(new CreateSubscriptionOrderRequest("PREMIUM", 0L), "x".repeat(65)),
                Arguments.of(new CreateSubscriptionOrderRequest("PREMIUM", 0L), "invalid/key"));
    }

    @Test
    void disabledIntakeOrUnknownPaymentProviderCannotAllocateAnOrder() {
        settings.setNewOrdersEnabled(false);
        assertError("SUBSCRIPTION_ORDER_STATE_CONFLICT", () -> checkout());
        settings.setNewOrdersEnabled(true);
        ReflectionTestUtils.setField(service, "paymentProvider", "UNCONFIGURED");
        assertError("SUBSCRIPTION_PAYMENT_UNAVAILABLE", () -> checkout());
        verify(orders, never()).saveAndFlush(any());
    }

    @Test
    void anUnexpiredPendingOrderBlocksASecondCheckout() {
        var pending = pending(Instant.now().plusSeconds(60));
        when(orders.findByClanIdAndOrderState(2L, SubscriptionOrderState.PENDING)).thenReturn(Optional.of(pending));
        assertError("SUBSCRIPTION_ORDER_STATE_CONFLICT", () -> checkout());
        assertThat(pending.getOrderState()).isEqualTo(SubscriptionOrderState.PENDING);
        verify(orders, never()).saveAndFlush(any());
    }

    @Test
    void anExpiredPendingOrderIsClosedBeforeANewSnapshotIsCreated() {
        var pending = pending(Instant.now().minusSeconds(60));
        when(orders.findByClanIdAndOrderState(2L, SubscriptionOrderState.PENDING)).thenReturn(Optional.of(pending));
        var result = checkout();
        assertThat(pending.getOrderState()).isEqualTo(SubscriptionOrderState.EXPIRED);
        assertThat(result.id()).isEqualTo(4L);
        assertThat(result.state()).isEqualTo(SubscriptionOrderState.PENDING);
        verify(orders).flush();
    }

    @ParameterizedTest
    @CsvSource({"false,true,PREMIUM,false", "true,true,BASIC,false", "false,false,BASIC,true", "true,true,PREMIUM,true"})
    void renewalPolicyAndCurrentPlanMustBothPermitCheckout(boolean renewals, boolean active, String oldCode, boolean allowed) {
        settings.setRenewalsEnabled(renewals);
        var prior = SubscriptionOrder.builder().planCodeSnapshot(oldCode).build();
        var period = ClanSubscriptionPeriod.builder().id(5L).clan(clan).order(prior)
                .endsAt(Instant.now().plusSeconds(active ? 300 : -300)).build();
        when(periods.findFirstByClanIdOrderByEndsAtDesc(2L)).thenReturn(Optional.of(period));
        if (allowed) {
            assertThat(checkout().state()).isEqualTo(SubscriptionOrderState.PENDING);
            verify(orders).saveAndFlush(any());
        } else {
            assertError("SUBSCRIPTION_ORDER_STATE_CONFLICT", () -> checkout());
            verify(orders, never()).saveAndFlush(any());
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void packageAndSubscriptionRoutesCannotBeUsedInterchangeably(boolean packageRoute) {
        when(catalog.isRestorationPackage(benefits)).thenReturn(!packageRoute);
        assertError("SUBSCRIPTION_PLAN_UNAVAILABLE", () -> {
            if (packageRoute) {
                service.createRestorationPackageOrder(2L, new CreateSubscriptionOrderRequest("PREMIUM", 0L),
                        "synthetic-key", "127.0.0.1");
            } else {
                checkout();
            }
        });
        verify(orders, never()).saveAndFlush(any());
    }

    @Test
    void priceRevisionAndSaleAvailabilityAreRecheckedAtCheckout() {
        assertError("SUBSCRIPTION_VERSION_CONFLICT", () -> service.create(2L,
                new CreateSubscriptionOrderRequest("PREMIUM", 1L), "synthetic-key", "127.0.0.1"));
        when(plans.findByCodeAndSaleEnabledTrue("PREMIUM")).thenReturn(Optional.empty());
        assertError("SUBSCRIPTION_PLAN_UNAVAILABLE", () -> checkout());
        verify(orders, never()).saveAndFlush(any());
    }

    @ParameterizedTest
    @ValueSource(strings = {"VNPAY", "SEPAY"})
    void aNewOrderFreezesTheChosenPlanAndUsesOnlyItsConfiguredProvider(String provider) {
        ReflectionTestUtils.setField(service, "paymentProvider", provider);
        when(vnpay.available()).thenReturn(true);
        when(vnpay.paymentUrl(any(), eq("127.0.0.1"))).thenReturn("https://synthetic.invalid/checkout");
        Instant before = Instant.now();
        var result = checkout();
        assertThat(result.amount()).isEqualByComparingTo("5000");
        assertThat(result.planCode()).isEqualTo("PREMIUM");
        assertThat(result.currency()).isEqualTo("VND");
        assertThat(result.paymentExpiresAt()).isBetween(before.plusSeconds(599), Instant.now().plusSeconds(601));
        assertThat(result.paymentProvider()).isEqualTo(provider);
        if (provider.equals("SEPAY")) {
            assertThat(result.paymentUrl()).isNull();
            verify(sepay).snapshot(any());
            verify(vnpay, never()).requireAvailable();
        } else {
            assertThat(result.paymentUrl()).isEqualTo("https://synthetic.invalid/checkout");
            verify(vnpay).requireAvailable();
            verify(sepay, never()).snapshot(any());
        }
    }

    @Test
    void regularCatalogNeverOffersRestorationPackagesAsSubscriptions() {
        var addOn = Subscription.builder().id(9L).version(0L).code("RESTORE").price(BigDecimal.TEN)
                .currency("VND").durationDays(30).build();
        var packageBenefits = new PlanBenefits(0, 0, 5);
        when(plans.findBySaleEnabledTrueOrderByIdAsc()).thenReturn(List.of(plan, addOn));
        when(catalog.benefits(addOn)).thenReturn(packageBenefits);
        when(catalog.isRestorationPackage(packageBenefits)).thenReturn(true);
        when(plans.findByCodeAndSaleEnabledTrue("RESTORE")).thenReturn(Optional.of(addOn));
        assertThat(service.plans()).extracting(p -> p.code()).containsExactly("PREMIUM");
        assertThat(service.restorationPackages()).extracting(p -> p.code()).containsExactly("RESTORE");
        assertError("SUBSCRIPTION_PLAN_UNAVAILABLE", () -> service.plan("RESTORE"));
    }

    @ParameterizedTest
    @CsvSource({"-1,20", "0,0", "0,101", "2147483647,100"})
    void orderPagingRejectsNegativeOversizedAndOverflowingQueries(int page, int size) {
        assertError("SUBSCRIPTION_INVALID_REQUEST", () -> service.orders(page, size, "127.0.0.1"));
        assertError("SUBSCRIPTION_INVALID_REQUEST", () -> service.clanOrders(2L, page, size, "127.0.0.1"));
    }

    private SubscriptionOrder pending(Instant expiry) {
        return SubscriptionOrder.builder().id(6L).version(0L).clan(clan).buyer(buyer)
                .orderState(SubscriptionOrderState.PENDING).paymentExpiresAt(expiry).build();
    }

    private SubscriptionOrderResponse checkout() {
        return service.create(2L, new CreateSubscriptionOrderRequest("PREMIUM", 0L), "synthetic-key", "127.0.0.1");
    }

    private void assertError(String code, Runnable action) {
        assertThatThrownBy(action::run).isInstanceOf(SubscriptionException.class)
                .satisfies(error -> assertThat(((SubscriptionException) error).getErrorCode()).isEqualTo(code));
    }
}

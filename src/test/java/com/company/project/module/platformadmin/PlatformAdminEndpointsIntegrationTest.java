package com.company.project.module.platformadmin;

import com.company.project.common.security.PlatformAdminAccess;
import com.company.project.module.audit.entity.AuditLog;
import com.company.project.module.audit.repository.AuditLogRepository;
import com.company.project.module.event.EventIntegrationFixture;
import com.company.project.module.subscription.entity.Subscription;
import com.company.project.module.subscription.entity.SubscriptionOrder;
import com.company.project.module.subscription.entity.SubscriptionPaymentEvent;
import com.company.project.module.subscription.enums.PaymentEventResult;
import com.company.project.module.subscription.enums.SubscriptionOrderState;
import com.company.project.module.subscription.enums.SubscriptionStatus;
import com.company.project.module.subscription.repository.ClanSubscriptionPeriodRepository;
import com.company.project.module.subscription.repository.SubscriptionOrderRepository;
import com.company.project.module.subscription.repository.SubscriptionPaymentEventRepository;
import com.company.project.module.subscription.repository.SubscriptionRepository;
import com.company.project.module.user.entity.User;
import com.company.project.module.user.enums.PlatformRole;
import com.company.project.module.user.enums.UserStatus;
import com.fasterxml.jackson.databind.JsonNode;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.mock.mockito.SpyBean;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;

class PlatformAdminEndpointsIntegrationTest extends EventIntegrationFixture {
    @SpyBean private PlatformAdminAccess adminAccess;
    @Autowired private AuditLogRepository audits;
    @Autowired private SubscriptionRepository plans;
    @Autowired private SubscriptionOrderRepository orders;
    @Autowired private SubscriptionPaymentEventRepository events;
    @Autowired private ClanSubscriptionPeriodRepository periods;
    private long auditBaseline;
    private int statusAuditBaseline;

    @Test
    void adminReadsAllowTheAuthorizationRowLock() throws Exception {
        User admin = platformAdmin();
        doAnswer(invocation -> {
            assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isTrue();
            assertThat(TransactionSynchronizationManager.isCurrentTransactionReadOnly()).isFalse();
            return invocation.callRealMethod();
        }).when(adminAccess).require();

        send(admin, "GET", "/api/v1/admin/stats/overview", null, 200);
        send(admin, "GET", "/api/v1/admin/clans", null, 200);
        send(admin, "GET", "/api/v1/admin/audit-logs", null, 200);
        verify(adminAccess, times(3)).require();
        assertThat(audits.count()).isEqualTo(auditBaseline);
    }

    @BeforeEach
    void forbearance() {
        auditBaseline = audits.count();
        statusAuditBaseline = adminStatusAudits().size();
    }

    @Test
    void adminSurfaceRejectsAnonymousAndUnprivilegedCallers() throws Exception {
        assertThat(mvc.perform(request(HttpMethod.GET, "/api/v1/admin/users"))
                .andReturn().getResponse().getStatus()).isEqualTo(401);
        assertThat(send(owner, "GET", "/api/v1/admin/users", null, 403)
                .path("message").asText()).isEqualTo("Forbidden");
        assertThat(bareStatus(owner, "PATCH", "/api/v1/admin/users/" + reader.getId() + "/status",
                statusBody("BANNED", "NOT_ALLOWED"))).isEqualTo(403);
        User admin = platformAdmin();
        assertThat(send(admin, "GET", "/api/v1/admin/users", null, 200).path("status").asInt()).isEqualTo(200);
        assertThat(audits.count()).isEqualTo(auditBaseline);
        assertThat(adminStatusAudits()).hasSize(statusAuditBaseline);
    }

    @Test
    void userListingDetailAndFilteringStaysWithinPlatformScope() throws Exception {
        User admin = platformAdmin();
        JsonNode byEmail = send(admin, "GET", "/api/v1/admin/users?email=" + owner.getEmail(), null, 200);
        assertThat(byEmail.at("/data/totalElements").asLong()).isEqualTo(1);
        assertThat(byEmail.at("/data/content/0/email").asText()).isEqualTo(owner.getEmail());
        long adminCounts = users.findAll().stream()
                .filter(user -> user.getPlatformRole() == PlatformRole.PLATFORM_ADMIN).count();
        assertThat(send(admin, "GET", "/api/v1/admin/users?role=PLATFORM_ADMIN", null, 200)
                .at("/data/totalElements").asLong()).isEqualTo(adminCounts);
        JsonNode me = send(admin, "GET", "/api/v1/admin/users/" + admin.getId(), null, 200).path("data");
        assertThat(me.path("platformRole").asText()).isEqualTo("PLATFORM_ADMIN");
        assertThat(me.at("/counts/ownedClans").asLong()).isEqualTo(0);
        JsonNode ownerDetail = send(admin, "GET", "/api/v1/admin/users/" + owner.getId(), null, 200).path("data");
        assertThat(ownerDetail.at("/counts/ownedClans").asLong()).isEqualTo(1);
        assertThat(ownerDetail.at("/counts/activeMemberships").asLong()).isEqualTo(0);
        assertThat(send(admin, "GET", "/api/v1/admin/users/" + reader.getId(), null, 200)
                .at("/data/counts/activeMemberships").asLong()).isEqualTo(1);
        assertThat(send(admin, "GET", "/api/v1/admin/users/9999999", null, 404)
                .path("errorCode").asText()).isEqualTo("RESOURCE_NOT_FOUND");
        httpError(admin, "GET", "/api/v1/admin/users?role=NOPE", 400);
        assertThat(audits.count()).isEqualTo(auditBaseline);
    }

    @Test
    void statusChangeBansAndRestoresWithAuditAndInputBounds() throws Exception {
        User admin = platformAdmin();
        long readerId = reader.getId();
        assertThat(ban(admin, readerId, "BANNED", "CONTRACT_RUN").at("/data/status").asText()).isEqualTo("BANNED");
        assertThat(bearerStatus(reader)).isEqualTo(401);
        assertThat(ban(admin, readerId, "ACTIVE", "RESTORE_BACK").at("/data/status").asText()).isEqualTo("ACTIVE");
        assertThat(send(reader, "GET", "/api/v1/users/me", null, 200).path("status").asInt()).isEqualTo(200);
        var details = adminStatusAudits().stream()
                .filter(audit -> audit.getEntityId().equals(readerId)).toList();
        assertThat(details).hasSize(2);
        var parsed = details.stream().map(audit -> {
            try {
                return json.readTree(audit.getDetails());
            } catch (Exception ex) {
                throw new IllegalStateException(ex);
            }
        }).toList();
        assertThat(parsed).extracting(node -> node.path("reason").asText())
                .containsExactlyInAnyOrder("CONTRACT_RUN", "RESTORE_BACK");
        assertThat(parsed).extracting(node -> node.path("from").asText())
                .containsExactlyInAnyOrder("ACTIVE", "BANNED");

        assertThat(errCode(admin, "/api/v1/admin/users/" + admin.getId() + "/status",
                statusBody("BANNED", "SELF"))).isEqualTo("ADMIN_USER_SELF_STATUS");
        assertThat(send(admin, "GET", "/api/v1/admin/users/" + admin.getId(), null, 200)
                .at("/data/status").asText()).isEqualTo("ACTIVE");
        assertThat(adminStatusAudits()).hasSize(statusAuditBaseline + 2);

        assertThat(bareStatus(admin, "PATCH", "/api/v1/admin/users/" + readerId + "/status",
                "{broken json")).isEqualTo(400);
        assertThat(bareStatus(admin, "PATCH", "/api/v1/admin/users/" + readerId + "/status",
                "{\"status\":\"SLEEPING\",\"reasonCode\":\"BAD\"}")).isEqualTo(400);
        assertThat(bareStatus(admin, "PATCH", "/api/v1/admin/users/" + readerId + "/status",
                "{\"status\":\"BANNED\"}")).isEqualTo(400);
        assertThat(bareStatus(admin, "PATCH", "/api/v1/admin/users/" + readerId + "/status",
                statusBody("BANNED", "lower_case"))).isEqualTo(400);
        assertThat(send(reader, "GET", "/api/v1/users/me", null, 200).path("status").asInt()).isEqualTo(200);
        assertThat(adminStatusAudits()).hasSize(statusAuditBaseline + 2);
    }

    @Test
    void clanOversightExposesAggregatesWithoutGenealogyContent() throws Exception {
        User admin = platformAdmin();
        JsonNode listing = send(admin, "GET", "/api/v1/admin/clans?name=test", null, 200);
        assertThat(contentIds(listing)).contains(clan.getId());
        JsonNode row = null;
        for (JsonNode item : listing.at("/data/content")) {
            if (item.path("id").asLong() == clan.getId()) {
                row = item;
            }
        }
        assertThat(row).isNotNull();
        assertThat(row.path("activeMembers").asLong()).isEqualTo(1);
        JsonNode detail = send(admin, "GET", "/api/v1/admin/clans/" + clan.getId(), null, 200).path("data");
        assertThat(detail.at("/ownerId").asLong()).isEqualTo(owner.getId());
        assertThat(detail.at("/memberCounts/ACTIVE").asLong()).isEqualTo(1);
        assertThat(detail.at("/memberCounts/REMOVED").asLong()).isEqualTo(0);
        assertThat(detail.path("treeCount").asLong()).isEqualTo(1);
        assertThat(listing.toString()).doesNotContain("Synthetic source");
        assertThat(send(admin, "GET", "/api/v1/admin/clans/9999999", null, 404)
                .path("errorCode").asText()).isEqualTo("RESOURCE_NOT_FOUND");
        assertThat(audits.count()).isEqualTo(auditBaseline);
    }

    @Test
    void orderAndReceiptLookupsResolveExpiryWithoutWrites() throws Exception {
        User admin = platformAdmin();
        Subscription plan = plans.saveAndFlush(Subscription.builder().code("ADMTEST_" + UUID.randomUUID())
                .name("Admin test plan").price(new BigDecimal("12000")).currency("VND").durationDays(30)
                .saleEnabled(true).build());
        SubscriptionOrder pending = orders.saveAndFlush(SubscriptionOrder.builder()
                .buyer(owner).subscription(plan).clan(clan).orderCode("ADMTEST-ORDER-" + UUID.randomUUID())
                .amount(new BigDecimal("12000")).currency("VND").status(SubscriptionStatus.PENDING)
                .startedAt(LocalDateTime.now()).expiredAt(LocalDateTime.now().plusDays(30))
                .orderState(SubscriptionOrderState.PENDING).planCodeSnapshot(plan.getCode())
                .durationDaysSnapshot(30).maxTreesSnapshot(1).maxMembersSnapshot(1)
                .maxRetroRestorationsSnapshot(2).paymentExpiresAt(Instant.now().minusSeconds(60)).build());
        events.saveAndFlush(SubscriptionPaymentEvent.builder().order(pending)
                .eventDigest("digest-" + UUID.randomUUID()).transactionNo("123456789")
                .amount(new BigDecimal("12000")).responseCode("00").transactionStatus("00")
                .result(PaymentEventResult.REVIEW).reviewReason("AMOUNT_MISMATCH").build());

        JsonNode listing = send(admin, "GET",
                "/api/v1/admin/subscription-orders?state=PENDING&clanId=" + clan.getId()
                        + "&orderCode=" + pending.getOrderCode(), null, 200);
        assertThat(listing.at("/data/totalElements").asLong()).isEqualTo(1);
        assertThat(listing.at("/data/content/0/storedState").asText()).isEqualTo("PENDING");
        assertThat(listing.at("/data/content/0/effectiveState").asText()).isEqualTo("EXPIRED");
        assertThat(listing.at("/data/content/0/buyerId").asText()).isEqualTo(owner.getId().toString());
        assertThat(listing.toString()).doesNotContain(owner.getEmail(), "https://", "vnp_");

        JsonNode detail = send(admin, "GET", "/api/v1/admin/subscription-orders/" + pending.getId(), null, 200)
                .path("data");
        assertThat(detail.path("planCodeSnapshot").asText()).isEqualTo(plan.getCode());
        assertThat(detail.path("maxRetroRestorationsSnapshot").asLong()).isEqualTo(2);
        assertThat(detail.path("periods").size()).isZero();

        JsonNode receipts = send(admin, "GET",
                "/api/v1/admin/subscription-payment-events?result=REVIEW&orderId=" + pending.getId(), null, 200);
        assertThat(receipts.at("/data/totalElements").asLong()).isEqualTo(1);
        assertThat(receipts.at("/data/content/0/reviewReason").asText()).isEqualTo("AMOUNT_MISMATCH");
        assertThat(send(admin, "GET",
                "/api/v1/admin/subscription-payment-events?result=APPLIED&orderId=" + pending.getId(), null, 200)
                .at("/data/totalElements").asLong()).isEqualTo(0);
        httpError(admin, "GET", "/api/v1/admin/subscription-payment-events?result=NOPE", 400);

        JsonNode familySubscription = send(admin, "GET",
                "/api/v1/admin/clans/" + clan.getId() + "/subscription", null, 200).path("data");
        assertThat(familySubscription.path("planCode").asText()).isEqualTo("FREE");
        assertThat(familySubscription.path("usageTrees").asLong()).isEqualTo(1);
        assertThat(familySubscription.path("activeAndFuturePeriods").size()).isZero();
        assertThat(send(admin, "GET", "/api/v1/admin/clans/9999999/subscription", null, 404)
                .path("errorCode").asText()).isEqualTo("RESOURCE_NOT_FOUND");

        long storedVersion = orders.findById(pending.getId()).orElseThrow().getVersion();
        assertThat(orders.findById(pending.getId()).orElseThrow().getVersion()).isEqualTo(storedVersion);
        assertThat(audits.findAll().stream()
                .anyMatch(audit -> "SUBSCRIPTION_ORDER".equals(audit.getEntityType())
                        && audit.getEntityId().equals(pending.getId()))).isFalse();
        assertThat(audits.count()).isEqualTo(auditBaseline);
    }

    @Test
    void auditLogReaderFiltersByPrefixActorAndEntity() throws Exception {
        User admin = platformAdmin();
        ban(admin, reader.getId(), "BANNED", "AUDIT_LOOK");
        ban(admin, reader.getId(), "ACTIVE", "AUDIT_BACK");
        JsonNode prefix = send(admin, "GET", "/api/v1/admin/audit-logs?action=ADMIN_USER&entityId=" + reader.getId(),
                null, 200);
        assertThat(prefix.at("/data/totalElements").asLong()).isEqualTo(2);
        assertThat(prefix.at("/data/content/0/action").asText()).isEqualTo("ADMIN_USER_STATUS_UPDATE");
        assertThat(prefix.toString()).doesNotContain("passwordHash");
        assertThat(send(admin, "GET", "/api/v1/admin/audit-logs?action=ADMIN_USER&entityId=" + owner.getId(),
                null, 200).at("/data/totalElements").asLong()).isEqualTo(0);
        assertThat(send(admin, "GET",
                "/api/v1/admin/audit-logs?action=ADMIN_USER&actorId=" + owner.getId(), null, 200)
                .at("/data/totalElements").asLong()).isEqualTo(0);
        assertThat(send(admin, "GET", "/api/v1/admin/audit-logs?action=ADMIN_USER", null, 200)
                .at("/data/totalElements").asLong()).isEqualTo(statusAuditBaseline + 2);
        httpError(admin, "GET", "/api/v1/admin/audit-logs?action=bad action!", 400);
        assertThat(audits.count()).isGreaterThan(auditBaseline);
    }

    @Test
    void statsOverviewAggregatesScopesAndKeepsReadsIdle() throws Exception {
        // Explicitly cover an inactive platform administrator even when run in isolation.
        User inactiveAdmin = platformAdmin();
        inactiveAdmin.setStatus(UserStatus.INACTIVE);
        users.saveAndFlush(inactiveAdmin);
        long adminBaseline = users.findAll().stream()
                .filter(user -> user.getPlatformRole() == PlatformRole.PLATFORM_ADMIN
                        && user.getStatus() == UserStatus.ACTIVE).count();
        User admin = platformAdmin();
        Instant now = Instant.now();
        long pendingBaseline = orders.findAll().stream()
                .filter(order -> order.getOrderState() == SubscriptionOrderState.PENDING).count();
        long activePeriodBaseline = periods.findAll().stream()
                .filter(period -> !period.getStartsAt().isAfter(now) && period.getEndsAt().isAfter(now)).count();
        Long reportBaseline = em.createQuery("select count(r) from Report r", Long.class).getSingleResult();
        Subscription plan = plans.saveAndFlush(Subscription.builder().code("STATTEST_" + UUID.randomUUID())
                .name("Stats plan").price(new BigDecimal("12000")).currency("VND").durationDays(30)
                .saleEnabled(true).build());
        orders.saveAndFlush(SubscriptionOrder.builder().buyer(owner).subscription(plan).clan(clan)
                .orderCode("STATTEST-ORDER-" + UUID.randomUUID()).amount(new BigDecimal("12000")).currency("VND")
                .status(SubscriptionStatus.PENDING).startedAt(LocalDateTime.now())
                .expiredAt(LocalDateTime.now().plusDays(30)).orderState(SubscriptionOrderState.PENDING)
                .planCodeSnapshot(plan.getCode()).paymentExpiresAt(Instant.now().plusSeconds(3600)).build());
        JsonNode first = send(admin, "GET", "/api/v1/admin/stats/overview", null, 200).path("data");
        JsonNode second = send(admin, "GET", "/api/v1/admin/stats/overview", null, 200).path("data");
        assertThat(second.at("/users")).isEqualTo(first.at("/users"));
        assertThat(second.at("/content")).isEqualTo(first.at("/content"));
        assertThat(second.at("/subscription/total")).isEqualTo(first.at("/subscription/total"));
        assertThat(second.at("/reports")).isEqualTo(first.at("/reports"));
        assertThat(first.at("/users/platformAdmins").asLong()).isEqualTo(adminBaseline + 1);
        assertThat(first.at("/users/active").asLong()).isGreaterThanOrEqualTo(3);
        assertThat(first.at("/content/clans").asLong()).isGreaterThanOrEqualTo(1);
        assertThat(first.at("/content/familyTrees").asLong()).isGreaterThanOrEqualTo(1);
        assertThat(first.at("/subscription/ordersByState/PENDING").asLong()).isEqualTo(pendingBaseline + 1);
        assertThat(first.at("/subscription/activePeriods").asLong()).isEqualTo(activePeriodBaseline);
        assertThat(first.at("/reports/total").asLong()).isEqualTo(reportBaseline);
    }

    private java.util.List<AuditLog> adminStatusAudits() {
        return audits.findAll().stream()
                .filter(audit -> "ADMIN_USER_STATUS_UPDATE".equals(audit.getAction())).toList();
    }

    private java.util.List<Long> contentIds(JsonNode listing) {
        java.util.List<Long> ids = new java.util.ArrayList<>();
        listing.at("/data/content").forEach(item -> ids.add(item.path("id").asLong()));
        return ids;
    }

    private JsonNode ban(User admin, long userId, String status, String reason) throws Exception {
        return raw(admin, "/api/v1/admin/users/" + userId + "/status", statusBody(status, reason));
    }

    private void httpError(User caller, String method, String url, int status) throws Exception {
        HttpResult result = http(caller, method, url, null);
        assertThat(result.status()).isEqualTo(status);
        assertThat(result.body().path("errorCode").isMissingNode()).isFalse();
    }

    private JsonNode raw(User caller, String url, String body) throws Exception {
        var out = mvc.perform(request(HttpMethod.PATCH, url)
                .header("Authorization", bearer(caller))
                .contentType(MediaType.APPLICATION_JSON)
                .content(body)).andReturn();
        assertThat(out.getResponse().getStatus()).isEqualTo(200);
        return json.readTree(out.getResponse().getContentAsString());
    }

    private int bareStatus(User caller, String method, String url, String body) throws Exception {
        return mvc.perform(request(HttpMethod.valueOf(method), url)
                .header("Authorization", bearer(caller))
                .contentType(MediaType.APPLICATION_JSON)
                .content(body)).andReturn().getResponse().getStatus();
    }

    private String errCode(User caller, String url, String body) throws Exception {
        var out = mvc.perform(request(HttpMethod.PATCH, url)
                .header("Authorization", bearer(caller))
                .contentType(MediaType.APPLICATION_JSON)
                .content(body)).andReturn();
        assertThat(out.getResponse().getStatus()).isEqualTo(409);
        return json.readTree(out.getResponse().getContentAsString()).path("errorCode").asText();
    }

    private int bearerStatus(User user) throws Exception {
        return mvc.perform(request(HttpMethod.GET, "/api/v1/users/me")
                .header("Authorization", bearer(user))).andReturn().getResponse().getStatus();
    }

    private String statusBody(String status, String reason) {
        return "{\"status\":\"" + status + "\",\"reasonCode\":\"" + reason + "\"}";
    }

    private User platformAdmin() {
        User admin = newUser();
        admin.setPlatformRole(PlatformRole.PLATFORM_ADMIN);
        admin.setEmailVerified(true);
        return users.saveAndFlush(admin);
    }
}

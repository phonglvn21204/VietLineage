package com.company.project.module.clan;

import com.company.project.common.service.mail.MailService;
import com.company.project.module.familytree.GenealogyTestFixture;
import com.company.project.module.clan.entity.Clan;
import com.company.project.module.clan.entity.SuccessionPlan;
import com.company.project.module.clan.enums.MembershipStatus;
import com.company.project.module.clan.repository.InactivitySuccessionRepository;
import com.company.project.module.clan.repository.SuccessionPlanRepository;
import com.company.project.module.clan.repository.SuccessionNoticeRepository;
import com.company.project.module.clan.service.InactivitySuccessionService;
import com.company.project.module.clan.support.InactivitySuccessionWorker;
import com.company.project.module.user.entity.User;
import com.fasterxml.jackson.databind.JsonNode;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.Map;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.times;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;

@SpringBootTest(properties = {"app.inactivity-succession.enabled=false",
        "spring.datasource.url=jdbc:h2:mem:inactivity_test;DB_CLOSE_DELAY=-1;MODE=PostgreSQL"})
@AutoConfigureMockMvc
class InactivitySuccessionIntegrationTest extends GenealogyTestFixture {
    @Autowired InactivitySuccessionRepository policies;
    @Autowired SuccessionPlanRepository plans;
    @Autowired SuccessionNoticeRepository notices;
    @Autowired InactivitySuccessionService service;
    @MockBean Clock clock;
    @MockBean MailService mail;
    private final AtomicReference<Instant> now = new AtomicReference<>();
    private User owner;
    private User candidate;
    private Clan clan;
    private SuccessionPlan plan;

    @BeforeEach
    void setup() {
        now.set(Instant.now().truncatedTo(ChronoUnit.MILLIS));
        when(clock.instant()).thenAnswer(i -> now.get());
        when(clock.getZone()).thenReturn(ZoneOffset.UTC);
        owner = newUser();
        candidate = newUser();
        candidate.setEmailVerified(true);
        users.saveAndFlush(candidate);
        clan = newClan(owner);
        membership(owner, clan, MembershipStatus.ACTIVE);
        membership(candidate, clan, MembershipStatus.ACTIVE);
        plan = new SuccessionPlan();
        plan.setClanId(clan.getId());
        plan.setScopeKey("CLAN_OWNER");
        plan.setHolderUserId(owner.getId());
        plan.setHolderVersion(0);
        plan.setRevision(1);
        plan.setPrimaryUserId(candidate.getId());
        plan.setPrimaryAcceptedRevision(1L);
        plan = plans.saveAndFlush(plan);
    }

    private String path() { return "/api/v1/clans/" + clan.getId() + "/inactivity-succession"; }
    private long version() { return policies.findById(clan.getId()).orElseThrow().getVersion(); }
    private JsonNode send(User actor, MockHttpServletRequestBuilder request, Object body, int status) throws Exception {
        request.header("Authorization", bearer(actor));
        if (body != null) { request.contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsBytes(body)); }
        var response = mvc.perform(request).andReturn().getResponse();
        assertThat(response.getStatus()).as(response.getContentAsString()).isEqualTo(status);
        return response.getContentAsByteArray().length == 0 ? json.nullNode() : json.readTree(response.getContentAsByteArray()).path("data");
    }
    private void configure() throws Exception {
        send(owner, put(path()), Map.of("inactiveDays", 30, "graceDays", 7, "expectedVersion", 0), 200);
    }
    private void activate() throws Exception {
        configure();
        send(candidate, post(path() + "/consent"), Map.of("expectedVersion", version(), "accept", true), 200);
    }
    private void advance(long days) { now.set(now.get().plusSeconds(days * 86400)); }

    @Test
    void oneTransferDeadlineWarnsByEmailSevenDaysBeforeTransfer() throws Exception {
        var pending = send(owner, put(path()), Map.of("candidateUserId", candidate.getId(),
                "transferDays", 30, "expectedVersion", 0), 200);
        assertThat(pending.path("inactiveDays").asInt()).isEqualTo(23);
        assertThat(pending.path("graceDays").asInt()).isEqualTo(7);
        send(candidate, post(path() + "/consent"), Map.of("expectedVersion", version(), "accept", true), 200);
        advance(22);
        service.evaluate(clan.getId());
        assertThat(policies.findById(clan.getId()).orElseThrow().getStatus()).isEqualTo("ACTIVE");
        advance(1);
        service.evaluate(clan.getId());
        var waiting = policies.findById(clan.getId()).orElseThrow();
        assertThat(waiting.getStatus()).isEqualTo("WAITING");
        assertThat(waiting.getTransferAfter()).isEqualTo(now.get().plusSeconds(7 * 86400));
        verify(mail).sendInactivityWarning(owner.getEmail(), clan.getName(), 7);
        service.evaluate(clan.getId());
        verify(mail, times(1)).sendInactivityWarning(owner.getEmail(), clan.getName(), 7);
        advance(6);
        service.evaluate(clan.getId());
        assertThat(clans.findById(clan.getId()).orElseThrow().getOwner().getId()).isEqualTo(owner.getId());
        advance(1);
        service.evaluate(clan.getId());
        assertThat(clans.findById(clan.getId()).orElseThrow().getOwner().getId()).isEqualTo(candidate.getId());
    }

    @Test
    void ownerSendsRecipientAndTermsWithoutPriorDesignationAndNomineeAcceptsOnce() throws Exception {
        plans.delete(plan);
        var pending = send(owner, put(path()), Map.of("candidateUserId", candidate.getId(),
                "inactiveDays", 30, "graceDays", 7, "expectedVersion", 0), 200);
        assertThat(pending.path("status").asText()).isEqualTo("PENDING");
        plan = plans.findByClanIdAndScopeKey(clan.getId(), "CLAN_OWNER").orElseThrow();
        assertThat(plan.getPrimaryAcceptedRevision()).isNull();
        advance(100);
        service.evaluate(clan.getId());
        assertThat(send(candidate, get(path()), null, 200).path("status").asText()).isEqualTo("PENDING");
        var accepted = send(candidate, post(path() + "/consent"),
                Map.of("expectedVersion", version(), "accept", true), 200);
        assertThat(accepted.path("status").asText()).isEqualTo("ACTIVE");
        plan = plans.findById(plan.getId()).orElseThrow();
        assertThat(plan.getPrimaryAcceptedRevision()).isEqualTo(plan.getRevision());
        advance(30);
        service.evaluate(clan.getId());
        advance(7);
        service.evaluate(clan.getId());
        assertThat(clans.findById(clan.getId()).orElseThrow().getOwner().getId()).isEqualTo(candidate.getId());
    }

    @Test
    void replacingRecipientInvalidatesOldConsentAndRejectsIneligibleRecipientAtomically() throws Exception {
        activate();
        User replacement = newUser();
        replacement.setEmailVerified(true);
        users.saveAndFlush(replacement);
        long originalVersion = version();
        send(owner, put(path()), Map.of("candidateUserId", replacement.getId(), "inactiveDays", 45,
                "graceDays", 5, "expectedVersion", originalVersion), 409);
        assertThat(version()).isEqualTo(originalVersion);
        assertThat(policies.findById(clan.getId()).orElseThrow().getCandidateId()).isEqualTo(candidate.getId());
        membership(replacement, clan, MembershipStatus.ACTIVE);
        send(owner, put(path()), Map.of("candidateUserId", replacement.getId(), "inactiveDays", 45,
                "graceDays", 5, "expectedVersion", originalVersion), 200);
        assertThat(policies.findById(clan.getId()).orElseThrow().getAcceptedAt()).isNull();
        send(candidate, post(path() + "/consent"), Map.of("expectedVersion", version(), "accept", true), 403);
        send(replacement, post(path() + "/consent"), Map.of("expectedVersion", originalVersion, "accept", true), 409);
        send(replacement, post(path() + "/consent"), Map.of("expectedVersion", version(), "accept", true), 200);
    }

    @Test
    void nomineeCanReadNotConfiguredStateWithoutExposingItToOtherMembers() throws Exception {
        var empty = send(candidate, get(path()), null, 200);
        assertThat(empty.path("status").asText()).isEqualTo("NONE");
        assertThat(empty.path("canManage").asBoolean()).isFalse();
        var outsider = newUser();
        membership(outsider, clan, MembershipStatus.ACTIVE);
        send(outsider, get(path()), null, 403);
        configure();
        plan.setPrimaryUserId(outsider.getId());
        plan.setRevision(plan.getRevision() + 1);
        plan.setPrimaryAcceptedRevision(null);
        plans.saveAndFlush(plan);
        var newNominee = send(outsider, get(path()), null, 200);
        assertThat(newNominee.path("status").asText()).isEqualTo("NONE");
        assertThat(newNominee.path("candidateId").isNull()).isTrue();
        assertThat(newNominee.path("inactiveDays").isNull()).isTrue();
    }

    @Test
    void configuredDaysAndConsentGateThenWarningAndExactlyOneTransfer() throws Exception {
        configure();
        advance(60);
        service.evaluate(clan.getId());
        assertThat(policies.findById(clan.getId()).orElseThrow().getStatus()).isEqualTo("PENDING");
        send(candidate, post(path() + "/consent"), Map.of("expectedVersion", version(), "accept", true), 200);
        advance(29);
        service.evaluate(clan.getId());
        assertThat(policies.findById(clan.getId()).orElseThrow().getStatus()).isEqualTo("ACTIVE");
        advance(1);
        var worker = new InactivitySuccessionWorker(policies, service);
        worker.tick();
        var waiting = policies.findById(clan.getId()).orElseThrow();
        assertThat(waiting.getStatus()).isEqualTo("WAITING");
        assertThat(waiting.getTransferAfter()).isEqualTo(now.get().plusSeconds(7 * 86400));
        long noticeCount = notices.count();
        worker.tick();
        assertThat(notices.count()).isEqualTo(noticeCount);
        advance(6);
        worker.tick();
        assertThat(clans.findById(clan.getId()).orElseThrow().getOwnershipVersion()).isZero();
        advance(1);
        worker.tick();
        worker.tick();
        assertThat(policies.findById(clan.getId()).orElseThrow().getStatus()).isEqualTo("COMPLETED");
        assertThat(clans.findById(clan.getId()).orElseThrow().getOwnershipVersion()).isEqualTo(1);
    }

    @Test
    void genuineActivityCancelsWarningButBackgroundReadsDoNot() throws Exception {
        activate();
        advance(30);
        service.evaluate(clan.getId());
        send(owner, get("/api/v1/users/me"), null, 200);
        assertThat(users.findById(owner.getId()).orElseThrow().getLastInteractiveAt()).isNull();
        advance(7);
        send(owner, post("/api/v1/users/me/activity"), null, 204);
        service.evaluate(clan.getId());
        var row = policies.findById(clan.getId()).orElseThrow();
        assertThat(row.getStatus()).isEqualTo("ACTIVE");
        assertThat(row.getTransferAfter()).isNull();
        assertThat(clans.findById(clan.getId()).orElseThrow().getOwnershipVersion()).isZero();
    }

    @Test
    void ownerCheckInAndDisableStopPendingTransfer() throws Exception {
        activate();
        advance(30);
        service.evaluate(clan.getId());
        advance(1);
        send(owner, post(path() + "/check-in"), null, 200);
        assertThat(policies.findById(clan.getId()).orElseThrow().getStatus()).isEqualTo("ACTIVE");
        send(owner, delete(path()).param("expectedVersion", Long.toString(version())), null, 200);
        advance(100);
        service.evaluate(clan.getId());
        assertThat(policies.findById(clan.getId()).orElseThrow().getStatus()).isEqualTo("DISABLED");
    }

    @Test
    void invalidNumbersWrongActorAndStaleVersionAreRejected() throws Exception {
        send(owner, put(path()), Map.of("transferDays", 7, "expectedVersion", 0), 400);
        send(owner, put(path()), Map.of("transferDays", 36501, "expectedVersion", 0), 400);
        send(owner, put(path()), Map.of("transferDays", 30, "graceDays", 7, "expectedVersion", 0), 400);
        send(owner, put(path()), Map.of("inactiveDays", 0, "graceDays", 7, "expectedVersion", 0), 400);
        send(owner, put(path()), Map.of("inactiveDays", 1.5, "graceDays", 7, "expectedVersion", 0), 400);
        send(owner, put(path()), Map.of("inactiveDays", 30, "graceDays", 7, "expectedVersion", 0, "ownerId", candidate.getId()), 400);
        send(owner, put(path()), Map.of("inactiveDays", 30, "graceDays", -1, "expectedVersion", 0), 400);
        send(candidate, put(path()), Map.of("inactiveDays", 30, "graceDays", 7, "expectedVersion", 0), 403);
        configure();
        send(owner, put(path()), Map.of("inactiveDays", 30, "graceDays", 7, "expectedVersion", 0), 409);
        send(owner, post(path() + "/consent"), Map.of("expectedVersion", version(), "accept", true), 403);
        send(newUser(), get(path()), null, 403);
    }

    @Test
    void changingDaysRequiresFreshConsentAndRestartsBaseline() throws Exception {
        activate();
        advance(30);
        service.evaluate(clan.getId());
        send(owner, put(path()), Map.of("inactiveDays", 90, "graceDays", 3, "expectedVersion", version()), 200);
        var row = policies.findById(clan.getId()).orElseThrow();
        assertThat(row.getStatus()).isEqualTo("PENDING");
        assertThat(row.getAcceptedAt()).isNull();
        assertThat(row.getTransferAfter()).isNull();
        advance(100);
        service.evaluate(clan.getId());
        assertThat(clans.findById(clan.getId()).orElseThrow().getOwnershipVersion()).isZero();
    }

    @Test
    void withdrawnConsentAndRevokedPlanStopAutomation() throws Exception {
        activate();
        advance(30);
        service.evaluate(clan.getId());
        send(candidate, post(path() + "/consent"), Map.of("expectedVersion", version(), "accept", false), 200);
        advance(7);
        service.evaluate(clan.getId());
        assertThat(policies.findById(clan.getId()).orElseThrow().getStatus()).isEqualTo("DISABLED");
        send(owner, put(path()), Map.of("inactiveDays", 30, "graceDays", 7, "expectedVersion", version()), 200);
        plan = plans.findById(plan.getId()).orElseThrow();
        plan.setRevoked(true);
        plans.saveAndFlush(plan);
        service.evaluate(clan.getId());
        assertThat(policies.findById(clan.getId()).orElseThrow().getStatus()).isEqualTo("INVALIDATED");
    }

    @Test
    void formerMemberCannotReceiveAndRestoredMembershipDoesNotSilentlyResume() throws Exception {
        activate();
        advance(30);
        service.evaluate(clan.getId());
        var membership = memberships.findByUserIdAndClanId(candidate.getId(), clan.getId()).orElseThrow();
        membership.setStatus(MembershipStatus.INACTIVE);
        memberships.saveAndFlush(membership);
        advance(7);
        service.evaluate(clan.getId());
        assertThat(policies.findById(clan.getId()).orElseThrow().getStatus()).isEqualTo("BLOCKED");
        membership.setStatus(MembershipStatus.ACTIVE);
        memberships.saveAndFlush(membership);
        service.evaluate(clan.getId());
        assertThat(clans.findById(clan.getId()).orElseThrow().getOwnershipVersion()).isZero();
    }

    @Test
    void concurrentWorkersTransferOnlyOnce() throws Exception {
        activate();
        advance(30);
        service.evaluate(clan.getId());
        advance(7);
        var executor = Executors.newFixedThreadPool(2);
        try {
            var first = executor.submit(() -> service.evaluate(clan.getId()));
            var second = executor.submit(() -> service.evaluate(clan.getId()));
            first.get(15, TimeUnit.SECONDS);
            second.get(15, TimeUnit.SECONDS);
        } finally {
            executor.shutdownNow();
        }
        assertThat(clans.findById(clan.getId()).orElseThrow().getOwnershipVersion()).isEqualTo(1);
        assertThat(policies.findById(clan.getId()).orElseThrow().getStatus()).isEqualTo("COMPLETED");
    }

    @Test
    void withdrawingAndReacceptingDesignationNeverResumesOldAutomation() throws Exception {
        activate();
        String designation = "/api/v1/clans/" + clan.getId() + "/succession/designation/accept";
        send(candidate, post(designation), Map.of("expectedVersion", plans.findById(plan.getId()).orElseThrow().getVersion(),
                "choice", "PRIMARY", "accept", false), 200);
        send(candidate, post(designation), Map.of("expectedVersion", plans.findById(plan.getId()).orElseThrow().getVersion(),
                "choice", "PRIMARY", "accept", true), 200);
        service.evaluate(clan.getId());
        assertThat(policies.findById(clan.getId()).orElseThrow().getStatus()).isEqualTo("INVALIDATED");
    }

    @Test
    void downtimeStartsFullGracePeriodWhenWarningIsActuallyRecorded() throws Exception {
        activate();
        advance(200);
        service.evaluate(clan.getId());
        var row = policies.findById(clan.getId()).orElseThrow();
        assertThat(row.getStatus()).isEqualTo("WAITING");
        assertThat(row.getWarningAt()).isEqualTo(now.get());
        assertThat(row.getTransferAfter()).isEqualTo(now.get().plusSeconds(7 * 86400));
    }
}

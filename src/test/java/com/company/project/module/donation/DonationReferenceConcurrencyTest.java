package com.company.project.module.donation;

import com.company.project.module.donation.support.DonationConfigurationLocks;
import com.company.project.module.event.enums.EventStatus;
import com.company.project.module.familytree.repository.FamilyTreeRepository;
import com.company.project.module.location.repository.LocationRepository;
import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.invocation.InvocationOnMock;
import org.springframework.boot.test.mock.mockito.SpyBean;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.nullable;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mockingDetails;

@Tag("postgres-concurrency")
class DonationReferenceConcurrencyTest extends DonationFinancialFixture {
    @SpyBean private DonationConfigurationLocks locks;
    @SpyBean private FamilyTreeRepository treeRows;
    @SpyBean private LocationRepository locationRows;

    @ParameterizedTest
    @CsvSource({"privacy,true", "privacy,false", "location,true", "location,false", "merge,true", "merge,false"})
    void referenceChangeAndClaimRespectBothCommitOrders(String kind, boolean referenceFirst) throws Exception {
        var event = event(EventStatus.PUBLISHED, START, null, member, location);
        JsonNode c = campaign(account(), event.getId());
        String writerPath;
        Object writerBody;
        Long targetId = null;
        if ("privacy".equals(kind)) {
            JsonNode request = privacyRequest();
            writerPath = privacyBase() + "/" + request.path("id").asLong() + "/process";
            writerBody = privacyBody(request, false);
        } else if ("location".equals(kind)) {
            writerPath = locationPath();
            writerBody = Map.of("visibility", "PRIVATE");
        } else {
            var target = newMember(tree, "Synthetic target");
            targetId = target.getId();
            writerPath = treeBase() + "/merge";
            writerBody = mergeBody(target);
        }
        CountDownLatch entered = new CountDownLatch(1);
        CountDownLatch resume = new CountDownLatch(1);
        AtomicBoolean first = new AtomicBoolean(true);
        AtomicInteger claimPid = new AtomicInteger();
        AtomicInteger writerPid = new AtomicInteger();
        if (referenceFirst) {
            doAnswer(call -> {
                if (first.getAndSet(false)) {
                    claimPid.set(pid());
                    entered.countDown();
                    assertThat(resume.await(15, TimeUnit.SECONDS)).isTrue();
                }
                return delegate(call);
            }).when(locks).lockEvents(anyLong(), nullable(Long.class), nullable(Long.class));
        } else {
            doAnswer(call -> {
                claimPid.set(pid());
                entered.countDown();
                assertThat(resume.await(15, TimeUnit.SECONDS)).isTrue();
                return null;
            }).when(bankPolicy).requireSource(any());
        }
        if ("location".equals(kind)) {
            doAnswer(call -> {
                writerPid.set(pid());
                return delegate(call);
            }).when(locationRows).findByIdAndClanId(anyLong(), anyLong());
        } else {
            doAnswer(call -> {
                writerPid.set(pid());
                return delegate(call);
            }).when(treeRows).lockClanByTreeId(anyLong());
        }
        var executor = Executors.newFixedThreadPool(2);
        try {
            var claim = executor.submit(() -> finance(reader, "POST", campaignsPath() + "/" + c.path("id").asLong() + "/donations",
                    claim(c, 100), UUID.randomUUID().toString()));
            assertThat(entered.await(15, TimeUnit.SECONDS)).isTrue();
            final String path = writerPath;
            final Object body = writerBody;
            var writer = executor.submit(() -> http(owner, "location".equals(kind) ? "PATCH" : "POST", path, body));
            if (referenceFirst) {
                assertThat(writer.get(20, TimeUnit.SECONDS).status()).isEqualTo(200);
            } else {
                long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
                boolean blocked = false;
                while (System.nanoTime() < deadline && !writer.isDone()) {
                    if (writerPid.get() > 0 && Boolean.TRUE.equals(jdbc.queryForObject("select cardinality(pg_blocking_pids(?))>0",
                            Boolean.class, writerPid.get()))) {
                        blocked = true;
                        break;
                    }
                }
                assertThat(blocked).as("reference writer must wait on tree/location lock").isTrue();
            }
            resume.countDown();
            int expected = !referenceFirst || "merge".equals(kind) ? 201 : "privacy".equals(kind) ? 409 : 400;
            assertThat(claim.get(20, TimeUnit.SECONDS).status()).isEqualTo(expected);
            assertThat(writer.get(20, TimeUnit.SECONDS).status()).isEqualTo(200);
            assertThat(writerPid.get()).isPositive().isNotEqualTo(claimPid.get());
            assertThat(jdbc.queryForObject("select count(*) from donations where campaign_id=?", Long.class, c.path("id").asLong()))
                    .isEqualTo(expected == 201 ? 1 : 0);
            assertThat(jdbc.queryForObject("select count(*) from donations d left join events e on e.id=d.event_id where d.campaign_id=? and e.id is null",
                    Long.class, c.path("id").asLong())).isZero();
            if (targetId != null) {
                assertThat(jdbc.queryForObject("select related_member_id from events where id=?", Long.class, event.getId())).isEqualTo(targetId);
            }
            if ("privacy".equals(kind)) {
                hidden(event, reader);
            }
        } finally {
            resume.countDown();
            executor.shutdownNow();
            assertThat(executor.awaitTermination(10, TimeUnit.SECONDS)).isTrue();
        }
    }

    private Object delegate(InvocationOnMock call) throws Throwable {
        return mockingDetails(call.getMock()).getMockCreationSettings().getDefaultAnswer().answer(call);
    }

    private int pid() {
        assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isTrue();
        return ((Number) em.createNativeQuery("select pg_backend_pid()").getSingleResult()).intValue();
    }
}

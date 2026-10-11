package com.company.project.module.notification.controller;

import com.company.project.module.event.repository.EventRepository;
import com.company.project.module.notification.NotificationIntegrationFixture;
import com.company.project.module.notification.model.ReminderClaim;
import com.company.project.module.notification.repository.EventReminderJobRepository;
import com.company.project.module.notification.support.ReminderEventGuard;
import org.hibernate.Session;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.mock.mockito.SpyBean;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.sql.Statement;
import javax.sql.DataSource;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.Callable;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mockingDetails;

@Tag("postgres-concurrency")
class NotificationConcurrencyTest extends NotificationIntegrationFixture {
    @SpyBean private EventReminderJobRepository reservations;
    @SpyBean private ReminderEventGuard eventLocks;
    @SpyBean private EventRepository eventRows;
    @Autowired private DataSource dataSource;
    private final Set<Integer> sessions = ConcurrentHashMap.newKeySet();

    private void rendezvous(CyclicBarrier barrier) throws Exception {
        assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isTrue();
        em.unwrap(Session.class).doWork(connection -> {
            String query = connection.getMetaData().getDatabaseProductName().equals("PostgreSQL")
                    ? "select pg_backend_pid()" : "select session_id()";
            try (Statement statement = connection.createStatement(); var result = statement.executeQuery(query)) {
                result.next();
                sessions.add(result.getInt(1));
            }
        });
        barrier.await(10, TimeUnit.SECONDS);
    }

    private <T> List<T> race(Callable<T> first, Callable<T> second) throws Exception {
        var pool = Executors.newFixedThreadPool(2);
        try {
            var a = pool.submit(first);
            var b = pool.submit(second);
            return List.of(a.get(30, TimeUnit.SECONDS), b.get(30, TimeUnit.SECONDS));
        } finally {
            pool.shutdownNow();
            assertThat(pool.awaitTermination(10, TimeUnit.SECONDS)).isTrue();
        }
    }

    @Test
    void twoClaimersUseDifferentTransactionsAndOneCommittedCapability() throws Exception {
        ownerOnly();
        plan(due);
        var barrier = new CyclicBarrier(2);
        doAnswer(call -> {
            rendezvous(barrier);
            return mockingDetails(call.getMock()).getMockCreationSettings().getDefaultAnswer().answer(call);
        }).when(reservations).claimIds(any(), anyInt());
        var results = race(() -> worker.claim(due, 100), () -> worker.claim(due, 100));
        List<ReminderClaim> claims = results.stream().flatMap(List::stream)
                .filter(claim -> claim.jobId().equals(ownJob().getId())).toList();
        assertThat(claims).hasSize(1);
        assertThat(sessions).hasSize(2);
        assertThat(ownJob().getAttempts()).isEqualTo(1);
        assertThat(worker.deliver(claims.get(0), due)).isTrue();
    }

    @Test
    void sameClaimDeliveredByTwoWorkersCreatesOneNotificationAndDelivery() throws Exception {
        ownerOnly();
        plan(due);
        var claim = ownClaims(due).get(0);
        var barrier = new CyclicBarrier(2);
        doAnswer(call -> {
            rendezvous(barrier);
            return call.callRealMethod();
        }).when(eventLocks).lock(anyLong(), anyLong());
        assertThat(race(() -> worker.deliver(claim, due), () -> worker.deliver(claim, due)))
                .containsExactlyInAnyOrder(true, false);
        assertThat(sessions).hasSize(2);
        assertThat(ownJob().getNotification()).isNotNull();
        tx(() -> {
            assertThat(em.createNativeQuery("select count(*) from notifications where user_id=:id")
                    .setParameter("id", owner.getId()).getSingleResult()).isEqualTo(1L);
            assertThat(em.createNativeQuery("select count(*) from notification_deliveries where notification_id=:id")
                    .setParameter("id", ownJob().getNotification().getId()).getSingleResult()).isEqualTo(1L);
        });
    }

    @Test
    void reservationIsVisibleOnAnotherDatabaseConnectionBeforeDeliveryWrite() throws Exception {
        ownerOnly();
        plan(due);
        var claim = ownClaims(due).get(0);
        Long id = ownJob().getId();
        doAnswer(call -> {
            try (var other = dataSource.getConnection();
                 var query = other.prepareStatement("select status,attempts from event_reminder_jobs where id=?")) {
                query.setLong(1, id);
                try (var row = query.executeQuery()) {
                    assertThat(row.next()).isTrue();
                    assertThat(row.getString(1)).isEqualTo("CLAIMED");
                    assertThat(row.getInt(2)).isEqualTo(1);
                }
            }
            return mockingDetails(call.getMock()).getMockCreationSettings().getDefaultAnswer().answer(call);
        }).when(eventRows).lockIdByIdAndClanId(anyLong(), anyLong());
        assertThat(worker.deliver(claim, due)).isTrue();
    }
}

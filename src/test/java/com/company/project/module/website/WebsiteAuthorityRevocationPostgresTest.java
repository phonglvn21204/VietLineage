package com.company.project.module.website;

import com.company.project.module.clan.entity.Clan;
import com.company.project.module.clan.entity.ClanMembership;
import com.company.project.module.clan.enums.MembershipStatus;
import com.company.project.module.user.entity.User;
import com.company.project.module.user.enums.UserStatus;
import com.fasterxml.jackson.databind.JsonNode;
import jakarta.persistence.LockModeType;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

import java.time.Instant;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mockingDetails;

@Tag("postgres-concurrency")
class WebsiteAuthorityRevocationPostgresTest extends WebsiteSharingFixture {
    @Autowired private JdbcTemplate jdbc;

    @ParameterizedTest
    @CsvSource({"revoke,true", "revoke,false", "unpublish,true", "unpublish,false"})
    void authorizedGuestMayFinishButReadsAfterStopCommitAreDenied(String operation, boolean readFirst)
            throws Exception {
        nativeOnly();
        JsonNode site = site("PROTECTED");
        post("synthetic-article");
        JsonNode code = code(3);
        String token = exchange(code).path("accessToken").asText();
        Boundary boundary = new Boundary(readFirst);
        doAnswer(call -> boundary.read(() -> mockingDetails(call.getMock()).getMockCreationSettings()
                .getDefaultAnswer().answer(call))).when(websites).guest(eq(slug), anyString(), any(Instant.class), anyBoolean());
        AtomicInteger writerPid = new AtomicInteger();
        doAnswer(call -> {
            writerPid.set(jdbc.queryForObject("select pg_backend_pid()", Integer.class));
            return mockingDetails(call.getMock()).getMockCreationSettings().getDefaultAnswer().answer(call);
        }).when(websites).lockId(eq(clan.getId()));
        ordered(boundary, writerPid,
                () -> guestCall("GET", "", token, null, readFirst ? 200 : 404),
                () -> send(owner, "POST", web() + (operation.equals("revoke")
                        ? "/access-codes/" + code.at("/metadata/id").asLong() + "/revoke" : "/unpublish"),
                        Map.of("version", operation.equals("revoke") ? 1 : site.path("version").asLong()), 200));
        guestCall("GET", "", token, null, 404);
        guestCall("GET", "/posts", token, null, 404);
        guestCall("GET", "/posts/synthetic-article", token, null, 404);
        assertThat(codes.findById(code.at("/metadata/id").asLong()).orElseThrow().getUsedCount()).isEqualTo(1);
        assertThat(jdbc.queryForObject("select count(*) from website_access_grants where access_code_id=?",
                Long.class, code.at("/metadata/id").asLong())).isEqualTo(1);
    }

    @ParameterizedTest
    @CsvSource({"member,true", "member,false", "owner-null,true", "owner-null,false", "owner-inactive,true", "owner-inactive,false"})
    void memberReadRechecksLiveAuthorityAfterRevocationCommit(String operation, boolean readFirst) throws Exception {
        nativeOnly();
        site("PRIVATE");
        post("synthetic-article");
        Boundary boundary = new Boundary(readFirst);
        doAnswer(call -> boundary.read(() -> mockingDetails(call.getMock()).getMockCreationSettings()
                .getDefaultAnswer().answer(call))).when(websites).readable(eq(clan.getId()), eq(reader.getId()));
        AtomicInteger writerPid = new AtomicInteger();
        ordered(boundary, writerPid,
                () -> send(reader, "GET", web() + "/content", null, readFirst ? 200 : 404),
                () -> {
                    tx(() -> {
                        writerPid.set(jdbc.queryForObject("select pg_backend_pid()", Integer.class));
                        if (operation.equals("owner-inactive")) {
                            User current = em.find(User.class, owner.getId(), LockModeType.PESSIMISTIC_WRITE);
                            em.refresh(current);
                            current.setStatus(UserStatus.INACTIVE);
                        } else {
                            em.find(User.class, operation.equals("member") ? reader.getId() : owner.getId(), LockModeType.PESSIMISTIC_READ);
                            Clan current = em.find(Clan.class, clan.getId(), LockModeType.PESSIMISTIC_WRITE);
                            em.refresh(current);
                            if (operation.equals("owner-null")) {
                                current.setOwner(null);
                            } else {
                                ClanMembership membership = memberships.findByUserIdAndClanId(reader.getId(), clan.getId()).orElseThrow();
                                em.lock(membership, LockModeType.PESSIMISTIC_WRITE);
                                em.refresh(membership);
                                membership.setStatus(MembershipStatus.REMOVED);
                            }
                        }
                        em.flush();
                    });
                    return json.createObjectNode();
                });
        send(reader, "GET", web() + "/content", null, 404);
        send(reader, "GET", web() + "/content/posts", null, 404);
        send(reader, "GET", web() + "/content/posts/synthetic-article", null, 404);
        assertThat(jdbc.queryForObject("select count(*) from posts p join clan_websites w on w.id=p.website_id where w.clan_id=?",
                Long.class, clan.getId())).isEqualTo(1);
    }

    private void ordered(Boundary boundary, AtomicInteger writerPid, Callable<JsonNode> read, Callable<JsonNode> revoke)
            throws Exception {
        var workers = Executors.newFixedThreadPool(2);
        try {
            var reading = workers.submit(read);
            assertThat(boundary.arrived.await(20, TimeUnit.SECONDS)).isTrue();
            // For read-first, the query is already authorized. For revoke-first, it has not run yet.
            var revoking = workers.submit(revoke);
            revoking.get(30, TimeUnit.SECONDS);
            boundary.release.countDown();
            reading.get(30, TimeUnit.SECONDS);
            assertThat(boundary.pid.get()).isPositive().isNotEqualTo(writerPid.get());
            assertThat(writerPid.get()).isPositive();
            boundary.finished = true;
        } finally {
            boundary.release.countDown();
            boundary.finished = true;
            workers.shutdownNow();
            assertThat(workers.awaitTermination(15, TimeUnit.SECONDS)).isTrue();
        }
    }

    private void nativeOnly() {
        assertThat(jdbc.queryForObject("select current_setting('server_version_num')::integer", Integer.class)).isBetween(160000, 169999);
    }

    private final class Boundary {
        private final boolean readFirst;
        private final AtomicInteger pid = new AtomicInteger();
        private final CountDownLatch arrived = new CountDownLatch(1);
        private final CountDownLatch release = new CountDownLatch(1);
        private volatile boolean finished;

        private Boundary(boolean readFirst) {
            this.readFirst = readFirst;
        }

        private Object read(Query query) throws Throwable {
            if (finished) {
                return query.run();
            }
            pid.set(jdbc.queryForObject("select pg_backend_pid()", Integer.class));
            Object result = readFirst ? query.run() : null;
            arrived.countDown();
            assertThat(release.await(20, TimeUnit.SECONDS)).isTrue();
            return readFirst ? result : query.run();
        }
    }

    @FunctionalInterface
    private interface Query {
        Object run() throws Throwable;
    }
}

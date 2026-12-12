package com.company.project.module.familytree.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.doAnswer;

import com.company.project.module.familytree.DuplicateReviewFixture;
import com.company.project.module.familytree.DuplicateReviewPostgresGuard;
import com.company.project.module.familytree.support.DuplicateReviewAccess;
import com.company.project.module.familytree.support.FamilyTreeAuthorization;
import org.mockito.stubbing.Answer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.mock.mockito.SpyBean;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import javax.sql.DataSource;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

@Tag("postgres-concurrency")
class DuplicateReviewPostgresConcurrencyTest extends DuplicateReviewFixture {
    @Autowired DataSource source;
    @SpyBean DuplicateReviewAccess access;
    @SpyBean FamilyTreeAuthorization authority;

    @DynamicPropertySource
    static void onlyOwnedDatabase(DynamicPropertyRegistry ignored) {
        DuplicateReviewPostgresGuard.configuration();
    }

    @BeforeEach
    void ownedDatabase() throws Exception {
        DuplicateReviewPostgresGuard.database(source);
    }

    @ParameterizedTest
    @CsvSource({"false", "true"})
    void twoCommandsFromTheSameReviewVersionHaveExactlyOneWinner(boolean existing) throws Exception {
        if (existing) {
            decide("CONFIRM", 201);
        }
        var p = preview();
        var a = command(p, "DISMISS");
        var b = command(preview(candidate.getId(), member.getId()), existing ? "REOPEN" : "CONFIRM");
        var start = new CyclicBarrier(2);
        var pool = Executors.newFixedThreadPool(2);
        try {
            var first = pool.submit(() -> { start.await(20, TimeUnit.SECONDS); return http(owner, "POST", reviewBase, a); });
            var second = pool.submit(() -> { start.await(20, TimeUnit.SECONDS); return http(owner, "POST", reviewBase, b); });
            var responses = List.of(first.get(40, TimeUnit.SECONDS), second.get(40, TimeUnit.SECONDS));
            assertThat(responses.stream().map(HttpResult::status).toList())
                    .containsExactlyInAnyOrder(existing ? 200 : 201, 409);
            assertThat(reviewCount()).isEqualTo(1);
            assertThat(auditCount()).isEqualTo(existing ? 2 : 1);
            assertThat(reviews.findById(preview().at("/review/id").asLong()).orElseThrow().getVersion())
                    .isEqualTo(existing ? 1 : 0);
            assertThat(responses.stream().filter(r -> r.status() == 409).findFirst().orElseThrow()
                    .body().path("errorCode").asText()).isEqualTo("VERSION_CONFLICT");
        } finally {
            pool.shutdownNow();
            assertThat(pool.awaitTermination(30, TimeUnit.SECONDS)).isTrue();
        }
    }

    @ParameterizedTest
    @CsvSource({"profile,true", "profile,false", "alias,true", "alias,false", "relationship,true",
            "relationship,false", "merge,true", "merge,false", "privacy,true", "privacy,false", "delete,true", "delete,false"})
    void referenceWritersAndReviewSerializeInBothCommitOrders(String operation, boolean reviewFirst) throws Exception {
        Callable<HttpResult> writer = writer(operation);
        var command = command(preview(), "DISMISS");
        var held = new CountDownLatch(1);
        var secondEntered = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        var once = new AtomicBoolean();
        if (reviewFirst) {
            doAnswer(call -> {
                Object result = call.callRealMethod();
                held.countDown();
                assertThat(release.await(30, TimeUnit.SECONDS)).isTrue();
                return result;
            }).when(access).write(anyLong());
            if (List.of("profile", "alias").contains(operation)) {
                doAnswer(call -> { secondEntered.countDown(); return call.callRealMethod(); })
                        .when(authority).lockTreeForMemberWrite(anyLong());
            } else {
                doAnswer(call -> { secondEntered.countDown(); return call.callRealMethod(); })
                        .when(authority).lockTreeForWrite(anyLong());
            }
        } else {
            Answer<Object> holdWriter = call -> {
                Object result = call.callRealMethod();
                if (once.compareAndSet(false, true)) {
                    held.countDown();
                    assertThat(release.await(30, TimeUnit.SECONDS)).isTrue();
                }
                return result;
            };
            if (List.of("profile", "alias").contains(operation)) {
                doAnswer(holdWriter).when(authority).lockTreeForMemberWrite(anyLong());
            } else {
                doAnswer(holdWriter).when(authority).lockTreeForWrite(anyLong());
            }
            doAnswer(call -> { secondEntered.countDown(); return call.callRealMethod(); }).when(access).write(anyLong());
        }
        var pool = Executors.newFixedThreadPool(2);
        try {
            Callable<HttpResult> review = () -> http(owner, "POST", reviewBase, command);
            var first = pool.submit(reviewFirst ? review : writer);
            assertThat(held.await(30, TimeUnit.SECONDS)).isTrue();
            var second = pool.submit(reviewFirst ? writer : review);
            assertThat(secondEntered.await(30, TimeUnit.SECONDS)).isTrue();
            release.countDown();
            var firstResult = first.get(40, TimeUnit.SECONDS);
            var secondResult = second.get(40, TimeUnit.SECONDS);
            HttpResult reviewed = reviewFirst ? firstResult : secondResult;
            HttpResult written = reviewFirst ? secondResult : firstResult;
            assertThat(reviewed.status()).isEqualTo(reviewFirst ? 201
                    : List.of("merge", "privacy", "delete").contains(operation) ? 404 : 409);
            assertThat(written.status()).isEqualTo("delete".equals(operation) ? reviewFirst ? 409 : 204 : 200);
            assertThat(reviewCount()).isEqualTo(reviewFirst ? 1 : 0);
            assertThat(auditCount()).isEqualTo(reviewFirst ? 1 : 0);
            if (List.of("merge", "privacy", "delete").contains(operation) && !("delete".equals(operation) && reviewFirst)) {
                assertThat(send(owner, "GET", reviewBase, null, 200).at("/data/totalElements").asInt()).isZero();
            } else if (reviewFirst && !"delete".equals(operation)) {
                assertThat(preview().at("/review/currentness").asText()).isEqualTo("STALE_CONTEXT");
            }
            if ("privacy".equals(operation)) {
                assertThat(members.findById(member.getId()).orElseThrow().isDirectIdentifiersRemoved()).isTrue();
            }
            if ("merge".equals(operation)) {
                assertThat(members.findById(member.getId()).orElseThrow().getMergedInto().getId()).isEqualTo(candidate.getId());
            }
            if ("delete".equals(operation)) {
                assertThat(members.existsById(candidate.getId())).isEqualTo(reviewFirst);
            }
        } finally {
            release.countDown();
            pool.shutdownNow();
            assertThat(pool.awaitTermination(30, TimeUnit.SECONDS)).isTrue();
        }
    }

    @ParameterizedTest
    @CsvSource({"deactivate,true", "deactivate,false", "owner,true", "owner,false"})
    void authorityChangeCannotAuthorizeAFormerOwnerAfterItsCommit(String operation, boolean reviewFirst) throws Exception {
        var body = command(preview(), "DISMISS");
        var entered = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        doAnswer(call -> {
            if (reviewFirst) {
                Object result = call.callRealMethod();
                entered.countDown();
                assertThat(release.await(30, TimeUnit.SECONDS)).isTrue();
                return result;
            }
            entered.countDown();
            return call.callRealMethod();
        }).when(access).write(anyLong());
        String sql = "deactivate".equals(operation) ? "update users set status='INACTIVE' where id=?"
                : "update clans set owner_id=" + reader.getId() + " where id=?";
        long id = "deactivate".equals(operation) ? owner.getId() : clan.getId();
        var pool = Executors.newFixedThreadPool(2);
        try {
            if (reviewFirst) {
                var review = pool.submit(() -> http(owner, "POST", reviewBase, body));
                assertThat(entered.await(30, TimeUnit.SECONDS)).isTrue();
                var started = new CountDownLatch(1);
                var change = pool.submit(() -> { started.countDown(); return jdbc.update(sql, id); });
                assertThat(started.await(30, TimeUnit.SECONDS)).isTrue();
                release.countDown();
                assertThat(review.get(40, TimeUnit.SECONDS).status()).isEqualTo(201);
                assertThat(change.get(40, TimeUnit.SECONDS)).isEqualTo(1);
            } else {
                try (var c = source.getConnection()) {
                    c.setAutoCommit(false);
                    try (var statement = c.prepareStatement(sql)) {
                        statement.setLong(1, id);
                        assertThat(statement.executeUpdate()).isEqualTo(1);
                    }
                    var review = pool.submit(() -> http(owner, "POST", reviewBase, body));
                    assertThat(entered.await(30, TimeUnit.SECONDS)).isTrue();
                    c.commit();
                    var result = review.get(40, TimeUnit.SECONDS);
                    if ("deactivate".equals(operation)) {
                        assertThat(result.status()).isEqualTo(401);
                    } else {
                        assertThat(result.status()).isIn(403, 404);
                    }
                }
            }
            assertThat(reviewCount()).isEqualTo(reviewFirst ? 1 : 0);
            assertThat(auditCount()).isEqualTo(reviewFirst ? 1 : 0);
        } finally {
            release.countDown();
            pool.shutdownNow();
            assertThat(pool.awaitTermination(30, TimeUnit.SECONDS)).isTrue();
        }
    }

    private Callable<HttpResult> writer(String operation) throws Exception {
        return switch (operation) {
            case "profile" -> () -> http(owner, "PATCH", "/api/v1/family-members/" + member.getId(), patchBody("gender", "FEMALE"));
            case "alias" -> () -> http(owner, "PATCH", "/api/v1/family-members/" + member.getId(),
                    patchBody("names", List.of(Map.of("value", "Synthetic alias", "nameType", "ALIAS"))));
            case "relationship" -> {
                var edge = send(owner, "POST", treeBase() + "/relationships", Map.of("fromMemberId", member.getId(),
                        "toMemberId", candidate.getId(), "relationshipType", "PARTNER", "partnershipState", "ACTIVE", "episode", "synthetic",
                        "sourceNote", "Synthetic source", "status", "ACCEPTED"), 201).path("data");
                yield () -> http(owner, "PATCH", treeBase() + "/relationships/" + edge.path("id").asLong(),
                        Map.of("expectedVersion", edge.path("version").asLong(), "status", "DISPUTED"));
            }
            case "merge" -> {
                var body = mergeBody(candidate);
                yield () -> http(owner, "POST", treeBase() + "/merge", body);
            }
            case "privacy" -> {
                var request = privacyRequest();
                yield () -> http(owner, "POST", privacyBase() + "/" + request.path("id").asLong() + "/process",
                        privacyBody(request, true));
            }
            case "delete" -> () -> http(owner, "DELETE", "/api/v1/family-members/" + candidate.getId(), null);
            default -> throw new IllegalArgumentException("Unknown synthetic operation");
        };
    }
}


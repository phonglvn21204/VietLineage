package com.company.project.module.event;

import com.company.project.module.event.entity.Event;
import com.company.project.module.event.enums.EventMediaUploadStatus;
import com.company.project.module.event.enums.EventStatus;
import com.company.project.module.familytree.entity.FamilyMember;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.time.Instant;
import com.company.project.module.event.entity.EventMediaUpload;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;

@Tag("postgres-concurrency")
class EventMediaConcurrencyTest extends EventMediaFixture {
    @Test
    void concurrentFinalizeHasOneClaimOneAssetAndOneVersionIncrement() throws Exception {
        Event event = event(EventStatus.DRAFT);
        long ticket = issue(event);
        var entered = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        doAnswer(call -> {
            outsideTransaction();
            assertThat(uploads.findById(ticket).orElseThrow().getStatus()).isEqualTo(EventMediaUploadStatus.VERIFYING);
            entered.countDown();
            assertThat(release.await(15, TimeUnit.SECONDS)).isTrue();
            return call.getArgument(1);
        }).when(storage).sealPrivateMedia(anyString(), anyString(), anyString(), anyLong());
        var pool = Executors.newSingleThreadExecutor();
        try {
            var first = pool.submit(() -> http(owner, "POST", media(event) + "/uploads/" + ticket + "/finalize",
                    Map.of("expectedVersion", 0)));
            assertThat(entered.await(10, TimeUnit.SECONDS)).isTrue();
            finish(event, ticket, 0, 409);
            release.countDown();
            assertThat(first.get(20, TimeUnit.SECONDS).status()).isEqualTo(200);
            assertThat(events.countMedia(event.getId())).isEqualTo(1);
            assertThat(events.findById(event.getId()).orElseThrow().getVersion()).isEqualTo(1);
        } finally {
            release.countDown();
            pool.shutdownNow();
            assertThat(pool.awaitTermination(10, TimeUnit.SECONDS)).isTrue();
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"patch", "delete", "privacy", "merge"})
    void lateFinalizeCannotUndoCommittedEventMutation(String change) throws Exception {
        Event event = event(EventStatus.DRAFT, START, null, member, null);
        long ticket = issue(event);
        var entered = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        doAnswer(call -> {
            outsideTransaction();
            entered.countDown();
            assertThat(release.await(15, TimeUnit.SECONDS)).isTrue();
            return call.getArgument(1);
        }).when(storage).sealPrivateMedia(anyString(), anyString(), anyString(), anyLong());
        var pool = Executors.newSingleThreadExecutor();
        try {
            var pending = pool.submit(() -> http(owner, "POST", media(event) + "/uploads/" + ticket + "/finalize",
                    Map.of("expectedVersion", 0)));
            assertThat(entered.await(10, TimeUnit.SECONDS)).isTrue();
            switch (change) {
                case "patch" -> send(owner, "PATCH", path(event), Map.of("expectedVersion", 0, "name", "Changed"), 200);
                case "delete" -> send(owner, "DELETE", path(event) + "?expectedVersion=0", null, 204);
                case "privacy" -> {
                    var request = privacyRequest();
                    send(owner, "POST", privacyBase() + "/" + request.path("id").longValue() + "/process",
                            privacyBody(request, false), 200);
                }
                case "merge" -> {
                    FamilyMember target = newMember(tree, "Synthetic target");
                    send(owner, "POST", treeBase() + "/merge", mergeBody(target), 200);
                }
                default -> throw new AssertionError("Unknown case");
            }
            release.countDown();
            var result = pending.get(20, TimeUnit.SECONDS);
            assertThat(result.status()).isEqualTo(change.equals("delete") ? 404 : 409);
            assertThat(result.body().has("data")).isFalse();
            assertThat(events.countMedia(event.getId())).isZero();
            if (!change.equals("delete")) {
                assertThat(uploads.findById(ticket).orElseThrow().getStatus()).isEqualTo(EventMediaUploadStatus.PENDING);
            } else {
                assertThat(uploads.existsById(ticket)).isFalse();
            }
        } finally {
            release.countDown();
            pool.shutdownNow();
            assertThat(pool.awaitTermination(10, TimeUnit.SECONDS)).isTrue();
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"detach", "privacy", "visibility"})
    void changedAclOrLinkDuringPresignPreventsReturningUrl(String change) throws Exception {
        Event event = event(EventStatus.PUBLISHED, START, null, member, location);
        long asset = verified(event);
        var entered = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        doAnswer(call -> {
            outsideTransaction();
            entered.countDown();
            assertThat(release.await(15, TimeUnit.SECONDS)).isTrue();
            return file("GET");
        }).when(storage).privateMediaDownload(anyString());
        var pool = Executors.newSingleThreadExecutor();
        try {
            var pending = pool.submit(() -> http(reader, "GET", media(event) + "/" + asset + "/download", null));
            assertThat(entered.await(10, TimeUnit.SECONDS)).isTrue();
            if (change.equals("detach")) {
                send(owner, "DELETE", media(event) + "/" + asset + "?expectedVersion=1", null, 204);
            } else if (change.equals("privacy")) {
                var request = privacyRequest();
                send(owner, "POST", privacyBase() + "/" + request.path("id").longValue() + "/process",
                        privacyBody(request, false), 200);
            } else {
                send(owner, "PATCH", locationPath(), Map.of("visibility", "PRIVATE"), 200);
            }
            release.countDown();
            var result = pending.get(20, TimeUnit.SECONDS);
            assertThat(result.status()).isEqualTo(404);
            assertThat(result.body().toString()).doesNotContain("private.invalid", "url");
            assertThat(assets.existsById(asset)).isTrue();
        } finally {
            release.countDown();
            pool.shutdownNow();
            assertThat(pool.awaitTermination(10, TimeUnit.SECONDS)).isTrue();
        }
    }

    @Test
    void expiredClaimCanBeReplacedAndLateResponseCannotReleaseNewerVerifiedClaim() throws Exception {
        Event event = event(EventStatus.DRAFT);
        long ticket = issue(event);
        var entered = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        var calls = new AtomicInteger();
        doAnswer(call -> {
            outsideTransaction();
            if (calls.incrementAndGet() == 1) {
                entered.countDown();
                assertThat(release.await(15, TimeUnit.SECONDS)).isTrue();
            }
            return call.getArgument(1);
        }).when(storage).sealPrivateMedia(anyString(), anyString(), anyString(), anyLong());
        var pool = Executors.newSingleThreadExecutor();
        try {
            var late = pool.submit(() -> http(owner, "POST", media(event) + "/uploads/" + ticket + "/finalize",
                    Map.of("expectedVersion", 0)));
            assertThat(entered.await(10, TimeUnit.SECONDS)).isTrue();
            // Advance only the synthetic lease, without sleeping or changing a business identity/status.
            tx(() -> em.find(EventMediaUpload.class, ticket).setLeaseUntil(Instant.now().minusSeconds(1)));
            finish(event, ticket, 0, 200);
            release.countDown();
            assertThat(late.get(20, TimeUnit.SECONDS).status()).isEqualTo(409);
            assertThat(uploads.findById(ticket).orElseThrow().getStatus()).isEqualTo(EventMediaUploadStatus.VERIFIED);
            assertThat(events.countMedia(event.getId())).isEqualTo(1);
            assertThat(events.findById(event.getId()).orElseThrow().getVersion()).isEqualTo(1);
        } finally {
            release.countDown();
            pool.shutdownNow();
            assertThat(pool.awaitTermination(10, TimeUnit.SECONDS)).isTrue();
        }
    }

    @Test
    void simultaneousAttachConsumesVersionOnlyOnceAndCannotDuplicateLink() throws Exception {
        Event event = event(EventStatus.DRAFT);
        long asset = verified(event);
        send(owner, "DELETE", media(event) + "/" + asset + "?expectedVersion=1", null, 204);
        var barrier = new CyclicBarrier(2);
        var pool = Executors.newFixedThreadPool(2);
        try {
            var first = pool.submit(() -> {
                barrier.await(10, TimeUnit.SECONDS);
                return http(owner, "POST", media(event) + "/" + asset, Map.of("expectedVersion", 2));
            });
            var second = pool.submit(() -> {
                barrier.await(10, TimeUnit.SECONDS);
                return http(owner, "POST", media(event) + "/" + asset, Map.of("expectedVersion", 2));
            });
            assertThat(new int[] {first.get(30, TimeUnit.SECONDS).status(), second.get(30, TimeUnit.SECONDS).status()})
                    .containsExactlyInAnyOrder(200, 409);
            assertThat(events.countMedia(event.getId())).isEqualTo(1);
            assertThat(events.findById(event.getId()).orElseThrow().getVersion()).isEqualTo(3);
        } finally {
            pool.shutdownNow();
            assertThat(pool.awaitTermination(10, TimeUnit.SECONDS)).isTrue();
        }
    }
}

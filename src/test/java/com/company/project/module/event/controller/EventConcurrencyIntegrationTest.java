package com.company.project.module.event.controller;

import com.company.project.module.donation.entity.Donation;
import com.company.project.module.donation.enums.DonationStatus;
import com.company.project.module.event.EventIntegrationFixture;
import com.company.project.module.event.entity.Event;
import com.company.project.module.event.enums.EventStatus;
import com.company.project.module.event.repository.EventRepository;
import com.company.project.module.event.support.EventReferenceGuard;
import com.company.project.module.event.support.EventAuthorization;
import com.company.project.module.familytree.entity.FamilyMember;
import com.company.project.module.familytree.repository.FamilyTreeRepository;
import com.company.project.module.location.entity.Location;
import com.company.project.module.location.repository.LocationRepository;
import com.company.project.module.media.entity.MediaAsset;
import com.company.project.module.notification.entity.NotificationRule;
import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.invocation.InvocationOnMock;
import org.hibernate.exception.ConstraintViolationException;
import org.hibernate.Session;
import org.springframework.boot.test.mock.mockito.SpyBean;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.math.BigDecimal;
import java.sql.SQLException;
import java.util.Map;
import java.util.Locale;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.nullable;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mockingDetails;

/** Spies only observe real lock boundaries; every query and mutation still reaches the database. */
@ExtendWith(OutputCaptureExtension.class)
@Tag("postgres-concurrency")
class EventConcurrencyIntegrationTest extends EventIntegrationFixture {
    @SpyBean private EventRepository eventLocks;
    @SpyBean private FamilyTreeRepository treeLocks;
    @SpyBean private LocationRepository locationLocks;
    @SpyBean private EventReferenceGuard referenceLocks;
    @SpyBean private EventAuthorization eventAuthority;
    private final AtomicReference<Gate> gate = new AtomicReference<>();

    @BeforeEach
    void observeRealDatabaseBoundaries() {
        doAnswer(invocation -> observe(invocation, "scope")).when(eventAuthority).clan(anyLong());
        doAnswer(invocation -> observe(invocation, "scope")).when(treeLocks).lockClanByTreeId(anyLong());
        doAnswer(invocation -> observe(invocation, "event")).when(eventLocks)
                .findOneByIdAndClanId(anyLong(), anyLong());
        doAnswer(invocation -> observe(invocation, "tree")).when(treeLocks).findOneById(anyLong());
        doAnswer(invocation -> observe(invocation, "references")).when(referenceLocks)
                .resolve(anyLong(), any(), nullable(Long.class), anyBoolean());
        doAnswer(invocation -> observe(invocation, "location-read")).when(locationLocks)
                .findByIdAndClanId(anyLong(), anyLong());
        doAnswer(invocation -> observe(invocation, "location-save")).when(locationLocks).saveAndFlush(any(Location.class));
        doAnswer(invocation -> observe(invocation, "location-delete")).when(locationLocks).flush();
        doAnswer(invocation -> observe(invocation, "dependency-count")).when(eventLocks).countMedia(anyLong());
    }

    @Test
    void twoPatchesConsumeExactlyOneVersionAndPreserveWinnerFields() throws Exception {
        Event event = event(EventStatus.DRAFT);
        Race<HttpResult, HttpResult> result = ordered("event", "event",
                () -> http(owner, "PATCH", path(event), Map.of("expectedVersion", 0, "name", "Winner",
                        "description", "Winner description")),
                () -> http(owner, "PATCH", path(event), Map.of("expectedVersion", 0, "name", "Loser")));
        ok(result.first(), 200);
        conflict(result.second(), "EVENT_VERSION_CONFLICT");
        Event saved = events.findById(event.getId()).orElseThrow();
        assertThat(saved.getVersion()).isEqualTo(1);
        assertThat(saved.getName()).isEqualTo("Winner");
        assertThat(saved.getDescription()).isEqualTo("Winner description");
    }

    @Test
    void oppositeCrossTreeReferenceChangesUseAscendingTreeLocksWithoutDeadlock() throws Exception {
        FamilyMember other = newMember(newTree(clan), "Synthetic other tree");
        Event first = event(EventStatus.DRAFT, START, null, member, null);
        Event second = event(EventStatus.DRAFT, START, null, other, null);
        Race<HttpResult, HttpResult> result = ordered("tree", "tree",
                () -> http(owner, "PATCH", path(first), Map.of("expectedVersion", 0, "relatedMemberId", other.getId())),
                () -> http(owner, "PATCH", path(second), Map.of("expectedVersion", 0, "relatedMemberId", member.getId())));
        ok(result.first(), 200);
        ok(result.second(), 200);
        Event firstSaved = events.findById(first.getId()).orElseThrow();
        Event secondSaved = events.findById(second.getId()).orElseThrow();
        assertThat(firstSaved.getRelatedMember().getId()).isEqualTo(other.getId());
        assertThat(secondSaved.getRelatedMember().getId()).isEqualTo(member.getId());
        assertThat(firstSaved.getVersion()).isEqualTo(1);
        assertThat(secondSaved.getVersion()).isEqualTo(1);
    }

    @ParameterizedTest
    @CsvSource({"publish,patch", "patch,publish", "publish,delete", "delete,publish",
            "cancel,patch", "patch,cancel"})
    void lifecycleRacesHaveOneWinnerAndAValidCommittedState(String first, String second) throws Exception {
        Event event = event(first.equals("cancel") || second.equals("cancel")
                ? EventStatus.PUBLISHED : EventStatus.DRAFT);
        Race<HttpResult, HttpResult> result = ordered("event", "event",
                () -> command(event, first), () -> command(event, second));
        ok(result.first(), first.equals("delete") ? 204 : 200);
        if (first.equals("delete")) {
            assertThat(result.second().status()).isEqualTo(404);
            assertThat(result.second().body().path("errorCode").asText()).isEqualTo("RESOURCE_NOT_FOUND");
            assertThat(events.existsById(event.getId())).isFalse();
        } else {
            conflict(result.second(), "EVENT_VERSION_CONFLICT");
            Event saved = events.findById(event.getId()).orElseThrow();
            assertThat(saved.getVersion()).isEqualTo(1);
            assertThat(saved.getStatus()).isEqualTo(first.equals("publish") ? EventStatus.PUBLISHED
                    : first.equals("cancel") ? EventStatus.CANCELLED : event.getStatus());
            assertThat(saved.getName()).isEqualTo(first.equals("patch") ? "Winner patch" : event.getName());
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void patchAndMergeNeverRestoreTheSourceReference(boolean mergeFirst) throws Exception {
        Event event = event(EventStatus.DRAFT, START, null, member, null);
        FamilyMember target = newMember(tree, "Synthetic canonical");
        Map<String, Object> merge = mergeBody(target);
        Checked<HttpResult> patch = () -> http(owner, "PATCH", path(event),
                Map.of("expectedVersion", 0, "name", "Winner patch", "relatedMemberId", member.getId()));
        Checked<HttpResult> merging = () -> http(owner, "POST", treeBase() + "/merge", merge);
        Race<HttpResult, HttpResult> result = mergeFirst
                ? ordered("tree", "scope", merging, patch) : ordered("tree", "scope", patch, merging);
        ok(result.first(), 200);
        if (mergeFirst) {
            conflict(result.second(), "EVENT_VERSION_CONFLICT");
        } else {
            ok(result.second(), 200);
        }
        Event saved = events.findById(event.getId()).orElseThrow();
        assertThat(saved.getRelatedMember().getId()).isEqualTo(target.getId());
        assertThat(saved.getVersion()).isEqualTo(mergeFirst ? 1 : 2);
        assertThat(saved.getName()).isEqualTo(mergeFirst ? event.getName() : "Winner patch");
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void attachingMemberAndMergeEitherCanonicalizeViaMergeOrRejectOldId(boolean mergeFirst) throws Exception {
        FamilyMember target = newMember(tree, "Synthetic canonical");
        Map<String, Object> merge = mergeBody(target);
        Checked<HttpResult> attach = () -> http(owner, "POST", base,
                Map.of("name", "Synthetic attach", "relatedMemberId", member.getId()));
        Checked<HttpResult> merging = () -> http(owner, "POST", treeBase() + "/merge", merge);
        Race<HttpResult, HttpResult> result = mergeFirst
                ? ordered("tree", "scope", merging, attach) : ordered("tree", "scope", attach, merging);
        ok(result.first(), mergeFirst ? 200 : 201);
        if (mergeFirst) {
            assertThat(result.second().status()).isEqualTo(400);
            assertThat(result.second().body().path("errorCode").asText()).isEqualTo("INVALID_EVENT_REFERENCE");
            assertThat(ids(send(owner, "GET", base, null, 200))).isEmpty();
        } else {
            ok(result.second(), 200);
            Event saved = events.findById(result.first().body().at("/data/id").longValue()).orElseThrow();
            assertThat(saved.getRelatedMember().getId()).isEqualTo(target.getId());
            assertThat(saved.getVersion()).isEqualTo(1);
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void patchAndPrivacyCompletionCannotRestoreContent(boolean privacyFirst) throws Exception {
        Event event = event(EventStatus.PUBLISHED, START, null, member, null);
        JsonNode request = privacyRequest();
        Checked<HttpResult> patch = () -> http(owner, "PATCH", path(event),
                Map.of("expectedVersion", 0, "name", PRIVATE_MARKER + "-restored"));
        Checked<HttpResult> remove = () -> http(owner, "POST",
                privacyBase() + "/" + request.path("id").longValue() + "/process", privacyBody(request, true));
        Race<HttpResult, HttpResult> result = privacyFirst
                ? ordered("tree", "scope", remove, patch) : ordered("tree", "scope", patch, remove);
        ok(result.first(), 200);
        if (privacyFirst) {
            conflict(result.second(), "EVENT_PRIVACY_HOLD");
        } else {
            ok(result.second(), 200);
        }
        Event saved = events.findById(event.getId()).orElseThrow();
        assertThat(saved.getName()).doesNotContain(PRIVATE_MARKER);
        assertThat(saved.getDescription()).isNull();
        assertThat(members.findById(member.getId()).orElseThrow().isDirectIdentifiersRemoved()).isTrue();
        hidden(event, owner);
        hidden(event, reader);
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void newMemberAttachmentAndPrivacyHoldCannotBypassTheHold(boolean privacyFirst) throws Exception {
        JsonNode request = privacyRequest();
        Checked<HttpResult> attach = () -> http(owner, "POST", base,
                Map.of("name", PRIVATE_MARKER, "relatedMemberId", member.getId()));
        Checked<HttpResult> hold = () -> http(owner, "POST",
                privacyBase() + "/" + request.path("id").longValue() + "/process", privacyBody(request, false));
        Race<HttpResult, HttpResult> result = privacyFirst
                ? ordered("tree", "scope", hold, attach) : ordered("tree", "scope", attach, hold);
        ok(result.first(), privacyFirst ? 200 : 201);
        assertThat(members.findById(member.getId()).orElseThrow().isErasurePending()).isTrue();
        if (privacyFirst) {
            assertThat(result.second().status()).isEqualTo(400);
            assertThat(result.second().body().path("errorCode").asText()).isEqualTo("INVALID_EVENT_REFERENCE");
            assertThat(ids(send(owner, "GET", base, null, 200))).isEmpty();
        } else {
            ok(result.second(), 200);
            Event saved = events.findById(result.first().body().at("/data/id").longValue()).orElseThrow();
            assertThat(saved.getRelatedMember().getId()).isEqualTo(member.getId());
            hidden(saved, owner);
            hidden(saved, reader);
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void locationAttachAndDeleteNeverLeaveAnOrphan(boolean deleteFirst) throws Exception {
        Checked<HttpResult> attach = () -> http(owner, "POST", base,
                Map.of("name", "Synthetic place event", "locationId", location.getId()));
        Checked<HttpResult> deleting = () -> http(owner, "DELETE", locationPath(), null);
        Race<HttpResult, HttpResult> result = deleteFirst
                ? ordered("location-delete", "references", deleting, attach)
                : ordered("references", "location-read", attach, deleting);
        ok(result.first(), deleteFirst ? 204 : 201);
        if (deleteFirst) {
            assertThat(result.second().status()).isEqualTo(400);
            assertThat(result.second().body().path("errorCode").asText()).isEqualTo("INVALID_EVENT_REFERENCE");
            assertThat(locations.existsById(location.getId())).isFalse();
            assertThat(ids(send(owner, "GET", base, null, 200))).isEmpty();
        } else {
            conflict(result.second(), "LOCATION_IN_USE");
            long id = result.first().body().at("/data/id").longValue();
            assertThat(events.findById(id).orElseThrow().getLocation().getId()).isEqualTo(location.getId());
            assertThat(locations.existsById(location.getId())).isTrue();
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void publishedPatchAndLocationRestrictionNeverExposePrivateEvent(boolean restrictionFirst) throws Exception {
        Event event = event(EventStatus.PUBLISHED, START, null, null, location);
        Checked<HttpResult> patch = () -> http(owner, "PATCH", path(event),
                Map.of("expectedVersion", 0, "name", "Winner patch"));
        Checked<HttpResult> restrict = () -> http(owner, "PATCH", locationPath(), Map.of("visibility", "PRIVATE"));
        Race<HttpResult, HttpResult> result = restrictionFirst
                ? ordered("location-save", "references", restrict, patch)
                : ordered("references", "location-read", patch, restrict);
        ok(result.first(), 200);
        if (restrictionFirst) {
            conflict(result.second(), "EVENT_REFERENCE_NOT_SHAREABLE");
        } else {
            ok(result.second(), 200);
        }
        Event saved = events.findById(event.getId()).orElseThrow();
        assertThat(saved.getVersion()).isEqualTo(restrictionFirst ? 0 : 1);
        assertThat(saved.getName()).isEqualTo(restrictionFirst ? event.getName() : "Winner patch");
        hidden(event, reader);
    }

    @ParameterizedTest
    @ValueSource(strings = {"donation", "rule", "media"})
    void committedDependencyWinsAgainstDeleteInAnotherTransaction(String dependency) throws Exception {
        Event event = event(EventStatus.DRAFT);
        Race<Long, HttpResult> result = ordered("dependency", "event", () -> {
            AtomicReference<Long> id = new AtomicReference<>();
            tx(() -> {
                id.set(insertDependency(event, dependency));
                em.flush();
                gate.get().after("dependency");
            });
            return id.get();
        }, () -> http(owner, "DELETE", path(event) + "?expectedVersion=0", null));
        assertThat(result.first()).isPositive();
        conflict(result.second(), "EVENT_IN_USE");
        assertThat(events.existsById(event.getId())).isTrue();
        assertThat(dependencyCount(event)).isEqualTo(1);
    }

    @ParameterizedTest
    @ValueSource(strings = {"donation", "rule", "media"})
    void dependencyInsertedDuringDeleteCannotDisappearThroughCascade(String dependency) throws Exception {
        Event event = event(EventStatus.DRAFT);
        Race<HttpResult, Throwable> result = ordered("dependency-count", "dependency",
                () -> http(owner, "DELETE", path(event) + "?expectedVersion=0", null),
                () -> catchThrowable(() -> tx(() -> {
                    gate.get().before("dependency");
                    insertDependency(event, dependency);
                    em.flush();
                })));
        if (result.first().status() == 204) {
            assertThat(events.existsById(event.getId())).isFalse();
            assertThat(dependencyCount(event)).isZero();
            ConstraintViolationException fk = foreignKeyFailure(result.second());
            assertThat(fk.getSQLState()).isIn("23503", "23506");
            String name = fk.getConstraintName().split(":", 2)[0].replace("\"", "").toLowerCase(Locale.ROOT);
            assertThat(name).isEqualTo(switch (dependency) {
                case "donation" -> "fkfmuc0iur9gdu3nnlxjmslbito";
                case "rule" -> "fkelftp4x6uecyry3nbjg8wv3rn";
                default -> "fkh1op3uneorrw24lyv4eya6mg3";
            });
        } else {
            conflict(result.first(), "EVENT_IN_USE");
            assertThat(result.second()).isNull();
            assertThat(events.existsById(event.getId())).isTrue();
            assertThat(dependencyCount(event)).isEqualTo(1);
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"23505", "23502", "23503"})
    void unrelatedLocationConstraintFailureIsNotReportedAsEventInUse(String state, CapturedOutput output) throws Exception {
        String privateSql = "LOCATION-SQL-PRIVATE-MARKER";
        DataIntegrityViolationException error = new DataIntegrityViolationException(privateSql,
                new ConstraintViolationException(privateSql, new SQLException(privateSql, state),
                        "unrelated_constraint"));
        doThrow(error).when(locationLocks).flush();
        JsonNode body = send(owner, "DELETE", locationPath(), null, 500);
        assertThat(body.path("errorCode").asText()).isNotEqualTo("LOCATION_IN_USE");
        assertThat(body.toString()).doesNotContain("unrelated_constraint", "SQLException", "Synthetic database");
        assertThat(locations.existsById(location.getId())).isTrue();
        assertThat(output.getAll()).doesNotContain(privateSql);
    }

    @Test
    void actualLocationForeignKeyStillReturns409WhenJavaPrecheckIsBypassed() throws Exception {
        Event event = event(EventStatus.DRAFT, START, null, null, location);
        doReturn(false).when(eventLocks).existsByLocationId(location.getId());
        error(owner, "DELETE", locationPath(), null, 409, "LOCATION_IN_USE");
        assertThat(locations.existsById(location.getId())).isTrue();
        assertThat(events.findById(event.getId()).orElseThrow().getLocation().getId()).isEqualTo(location.getId());
    }

    @Test
    void unknownEventDatabaseFailureRollsBackWithoutInventingConflict() throws Exception {
        Event event = event(EventStatus.DRAFT);
        doThrow(new DataIntegrityViolationException("Synthetic SQL marker",
                new SQLException("Synthetic SQL marker", "23505"))).when(eventLocks).flush();
        JsonNode body = send(owner, "PATCH", path(event), Map.of("expectedVersion", 0, "name", "Changed"), 500);
        assertThat(body.toString()).doesNotContain("Synthetic SQL marker", "SQLException", "Changed");
        assertThat(body.path("errorCode").asText()).isNotIn("EVENT_IN_USE", "EVENT_VERSION_CONFLICT");
        Event saved = events.findById(event.getId()).orElseThrow();
        assertThat(saved.getVersion()).isZero();
        assertThat(saved.getName()).isEqualTo(event.getName());
    }

    private long insertDependency(Event event, String kind) {
        Event parent = em.getReference(Event.class, event.getId());
        if (kind.equals("donation")) {
            Donation donation = Donation.builder().clan(clan).donor(owner).event(parent)
                    .amount(BigDecimal.ONE).status(DonationStatus.FAILED).build();
            em.persist(donation);
            return donation.getId();
        }
        if (kind.equals("rule")) {
            NotificationRule rule = NotificationRule.builder().event(parent).enabled(false).build();
            em.persist(rule);
            return rule.getId();
        }
        MediaAsset asset = new MediaAsset();
        em.persist(asset);
        // Insert the join itself, not a stale managed Event collection that increments its version.
        em.createNativeQuery("insert into event_media(event_id,media_asset_id) values (:event,:asset)")
                .setParameter("event", event.getId()).setParameter("asset", asset.getId()).executeUpdate();
        return asset.getId();
    }

    private long dependencyCount(Event event) {
        return events.countDonations(event.getId()) + events.countNotificationRules(event.getId())
                + events.countMedia(event.getId());
    }

    private ConstraintViolationException foreignKeyFailure(Throwable failure) {
        StringBuilder metadata = new StringBuilder();
        for (Throwable cause = failure; cause != null; cause = cause.getCause()) {
            if (cause instanceof ConstraintViolationException constraint) {
                return constraint;
            }
            metadata.append(cause.getClass().getSimpleName());
            if (cause instanceof SQLException sql) {
                metadata.append('[').append(sql.getSQLState()).append(']');
            }
            metadata.append(' ');
        }
        throw new AssertionError("Expected a database foreign-key rejection; types/states=" + metadata);
    }

    private HttpResult command(Event event, String operation) throws Exception {
        return switch (operation) {
            case "patch" -> http(owner, "PATCH", path(event), Map.of("expectedVersion", 0, "name", "Winner patch"));
            case "delete" -> http(owner, "DELETE", path(event) + "?expectedVersion=0", null);
            default -> http(owner, "POST", path(event) + "/" + operation, Map.of("expectedVersion", 0));
        };
    }

    private void ok(HttpResult result, int expected) {
        assertThat(result.status()).isEqualTo(expected);
        if (expected != 204) {
            assertThat(result.body().path("status").intValue()).isEqualTo(expected);
        }
    }

    private void conflict(HttpResult result, String code) {
        assertThat(result.status()).isEqualTo(409);
        assertThat(result.body().path("errorCode").asText()).isEqualTo(code);
        assertThat(result.body().has("data")).isFalse();
        assertThat(result.body().toString()).doesNotContain(PRIVATE_MARKER, "passwordHash", "email", "phone");
    }

    private Object observe(InvocationOnMock invocation, String point) throws Throwable {
        Gate current = gate.get();
        if (current != null) {
            current.before(point);
        }
        // Spring Data JDK proxies use a delegate answer, not a concrete method on the spy.
        Object result = mockingDetails(invocation.getMock()).getMockCreationSettings()
                .getDefaultAnswer().answer(invocation);
        if (current != null) {
            current.after(point);
        }
        return result;
    }

    private <A, B> Race<A, B> ordered(String winnerPoint, String contenderPoint,
            Checked<A> winner, Checked<B> contender) throws Exception {
        Gate current = new Gate(winnerPoint, contenderPoint);
        gate.set(current);
        var pool = Executors.newFixedThreadPool(2);
        try {
            var first = pool.submit(() -> {
                Thread.currentThread().setName("event01d-winner");
                return winner.run();
            });
            await(current.held);
            var second = pool.submit(() -> {
                Thread.currentThread().setName("event01d-contender");
                return contender.run();
            });
            await(current.attempted);
            assertThat(current.contenderConnection.get()).isNotEqualTo(current.winnerConnection.get());
            current.release.countDown();
            return new Race<>(first.get(20, TimeUnit.SECONDS), second.get(20, TimeUnit.SECONDS));
        } finally {
            current.release.countDown();
            pool.shutdownNow();
            assertThat(pool.awaitTermination(20, TimeUnit.SECONDS)).isTrue();
            gate.set(null);
        }
    }

    private static void await(CountDownLatch latch) throws InterruptedException {
        assertThat(latch.await(15, TimeUnit.SECONDS)).as("bounded database race gate").isTrue();
    }

    private final class Gate {
        private final String winnerPoint;
        private final String contenderPoint;
        private final CountDownLatch held = new CountDownLatch(1);
        private final CountDownLatch attempted = new CountDownLatch(1);
        private final CountDownLatch release = new CountDownLatch(1);
        private final AtomicReference<Integer> winnerConnection = new AtomicReference<>();
        private final AtomicReference<Integer> contenderConnection = new AtomicReference<>();

        private Gate(String winnerPoint, String contenderPoint) {
            this.winnerPoint = winnerPoint;
            this.contenderPoint = contenderPoint;
        }

        private void before(String point) {
            if (Thread.currentThread().getName().equals("event01d-contender") && point.equals(contenderPoint)) {
                assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isTrue();
                contenderConnection.set(connectionIdentity());
                attempted.countDown();
            }
        }

        private void after(String point) {
            if (Thread.currentThread().getName().equals("event01d-winner") && point.equals(winnerPoint)
                    && held.getCount() != 0) {
                assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isTrue();
                winnerConnection.set(connectionIdentity());
                held.countDown();
                try {
                    await(release);
                } catch (InterruptedException ex) {
                    Thread.currentThread().interrupt();
                    throw new AssertionError("Database race interrupted", ex);
                }
            }
        }

        private int connectionIdentity() {
            return em.unwrap(Session.class).doReturningWork(connection ->
                    System.identityHashCode(connection.getMetaData().getConnection()));
        }
    }

    @FunctionalInterface
    private interface Checked<T> {
        T run() throws Exception;
    }

    private record Race<A, B>(A first, B second) {
    }
}

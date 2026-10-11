package com.company.project.module.event.controller;

import com.company.project.module.event.EventIntegrationFixture;
import com.company.project.module.event.entity.Event;
import com.company.project.module.event.enums.EventStatus;
import com.company.project.module.familytree.entity.FamilyMember;
import com.company.project.module.familytree.enums.GenealogyVisibility;
import com.company.project.module.location.enums.LocationVisibility;
import com.company.project.module.location.support.LocationConstraintViolation;
import com.company.project.module.media.entity.MediaAsset;
import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.util.HashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

class EventReferenceIntegrationTest extends EventIntegrationFixture {
    @ParameterizedTest
    @EnumSource(GenealogyVisibility.class)
    void realMergeMovesEventIncrementsVersionAndRejectsStaleSourceRestoration(GenealogyVisibility visibility) throws Exception {
        Event event = event(EventStatus.PUBLISHED, START, null, member, location);
        FamilyMember target = newMember(tree, "Synthetic target");
        tx(() -> em.find(FamilyMember.class, target.getId()).setVisibility(visibility));
        send(owner, "POST", treeBase() + "/merge", mergeBody(target), 200);
        Event saved = events.findById(event.getId()).orElseThrow();
        assertThat(saved.getRelatedMember().getId()).isEqualTo(target.getId());
        assertThat(saved.getVersion()).isEqualTo(event.getVersion() + 1);
        if (visibility == GenealogyVisibility.MEMBERS_ONLY) {
            JsonNode detail = send(reader, "GET", path(event), null, 200);
            assertThat(detail.at("/data/relatedMemberId").longValue()).isEqualTo(target.getId());
        } else {
            hidden(event, reader);
            send(owner, "GET", path(event), null, 200);
        }
        error(owner, "PATCH", path(event), Map.of("expectedVersion", event.getVersion(),
                "relatedMemberId", member.getId(), "name", PRIVATE_MARKER), 409, "EVENT_VERSION_CONFLICT");
        error(owner, "PATCH", path(event), Map.of("expectedVersion", saved.getVersion(),
                "relatedMemberId", member.getId()), 400, "INVALID_EVENT_REFERENCE");
        assertThat(events.findById(event.getId()).orElseThrow().getVersion()).isEqualTo(saved.getVersion());
    }

    @Test
    void realPrivacyHoldBlocksDetachPublishDeleteAndCompletionSanitizesEventAndMedia() throws Exception {
        Event event = event(EventStatus.DRAFT, START, null, member, location);
        tx(() -> {
            MediaAsset asset = new MediaAsset();
            em.persist(asset);
            em.find(Event.class, event.getId()).getMediaAssets().add(asset);
        });
        long oldVersion = events.findById(event.getId()).orElseThrow().getVersion();
        JsonNode request = privacyRequest();
        JsonNode held = send(owner, "POST", privacyBase() + "/" + request.path("id").longValue() + "/process",
                privacyBody(request, false), 200).path("data");
        assertThat(held.path("status").asText()).isEqualTo("REQUIRES_MANUAL_REVIEW");
        assertThat(members.findById(member.getId()).orElseThrow().isErasurePending()).isTrue();
        hidden(event, owner);
        hidden(event, reader);
        Map<String, Object> detach = new HashMap<>();
        detach.put("expectedVersion", oldVersion);
        detach.put("relatedMemberId", null);
        detach.put("name", PRIVATE_MARKER);
        error(owner, "PATCH", path(event), detach, 409, "EVENT_PRIVACY_HOLD");
        error(owner, "POST", path(event) + "/publish", Map.of("expectedVersion", oldVersion),
                409, "EVENT_PRIVACY_HOLD");
        error(owner, "DELETE", path(event) + "?expectedVersion=" + oldVersion, null, 409, "EVENT_PRIVACY_HOLD");
        JsonNode completed = send(owner, "POST", privacyBase() + "/" + held.path("id").longValue() + "/process",
                privacyBody(held, true), 200).path("data");
        assertThat(completed.path("status").asText()).isEqualTo("COMPLETED");
        Event saved = events.findById(event.getId()).orElseThrow();
        assertThat(saved.getVersion()).isGreaterThan(oldVersion);
        assertThat(saved.getName()).doesNotContain(PRIVATE_MARKER);
        assertThat(saved.getDescription()).isNull();
        assertThat(events.countMedia(event.getId())).isZero();
        assertThat(saved.getRelatedMember().getId()).isEqualTo(member.getId());
        error(owner, "PATCH", path(event), detach, 409, "EVENT_PRIVACY_HOLD");
        hidden(event, owner);
        hidden(event, reader);
        assertThat(events.findById(event.getId()).orElseThrow().getName()).isEqualTo(saved.getName());
    }

    @ParameterizedTest
    @EnumSource(value = LocationVisibility.class, names = {"PUBLIC", "MEMBERS_ONLY", "PRIVATE"})
    void realLocationVisibilityChangeRechecksEventDetailAndCollection(LocationVisibility visibility) throws Exception {
        Event event = event(EventStatus.PUBLISHED, START, null, null, location);
        send(owner, "PATCH", locationPath(), Map.of("visibility", visibility.name()), 200);
        if (visibility == LocationVisibility.PRIVATE) {
            hidden(event, reader);
            error(owner, "PATCH", path(event), Map.of("expectedVersion", 0, "name", "Changed"),
                    409, "EVENT_REFERENCE_NOT_SHAREABLE");
        } else {
            send(reader, "GET", path(event), null, 200);
            assertThat(ids(send(reader, "GET", base, null, 200))).containsExactly(event.getId());
        }
        send(owner, "GET", path(event), null, 200);
        assertThat(events.findById(event.getId()).orElseThrow().getVersion()).isZero();
    }

    @Test
    void locationCannotBeDeletedUntilDraftReferenceIsDetached() throws Exception {
        Event event = event(EventStatus.DRAFT, START, null, null, location);
        error(owner, "DELETE", locationPath(), null, 409, "LOCATION_IN_USE");
        assertThat(locations.existsById(location.getId())).isTrue();
        Map<String, Object> body = new HashMap<>();
        body.put("expectedVersion", 0);
        body.put("locationId", null);
        send(owner, "PATCH", path(event), body, 200);
        send(owner, "DELETE", locationPath(), null, 204);
        assertThat(locations.existsById(location.getId())).isFalse();
        assertThat(events.findById(event.getId()).orElseThrow().getLocation()).isNull();
    }

    @Test
    void realMemberArchiveAndRestoreRecalculateEventVisibilityWithoutChangingEventVersion() throws Exception {
        Event event = event(EventStatus.PUBLISHED, START, null, member, null);
        send(owner, "POST", treeBase() + "/members/" + member.getId() + "/archive",
                Map.of("expectedVersion", member.getVersion()), 200);
        hidden(event, reader);
        send(owner, "GET", path(event), null, 200);
        FamilyMember archived = members.findById(member.getId()).orElseThrow();
        send(owner, "POST", treeBase() + "/members/" + member.getId() + "/restore",
                Map.of("expectedVersion", archived.getVersion()), 200);
        send(reader, "GET", path(event), null, 200);
        assertThat(ids(send(reader, "GET", base, null, 200))).containsExactly(event.getId());
        assertThat(events.findById(event.getId()).orElseThrow().getVersion()).isZero();
    }

    @Test
    void actualDatabaseLocationForeignKeyIsRecognizedAndRollbackPreservesEvent() {
        Event event = event(EventStatus.DRAFT, START, null, null, location);
        Throwable failure = catchThrowable(() -> tx(() -> em.createNativeQuery("delete from locations where id=:id")
                .setParameter("id", location.getId()).executeUpdate()));
        assertThat(failure).isNotNull();
        assertThat(LocationConstraintViolation.eventReference(failure)).isTrue();
        assertThat(locations.existsById(location.getId())).isTrue();
        assertThat(events.findById(event.getId()).orElseThrow().getLocation().getId()).isEqualTo(location.getId());
    }
}

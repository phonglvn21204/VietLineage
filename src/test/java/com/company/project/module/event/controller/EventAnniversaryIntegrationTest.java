package com.company.project.module.event.controller;

import com.company.project.module.event.EventIntegrationFixture;
import com.company.project.module.event.enums.EventStatus;
import com.company.project.module.familytree.entity.GenealogyDate;
import com.company.project.module.familytree.enums.DatePrecision;
import com.company.project.module.familytree.enums.DateQualifier;
import com.company.project.module.familytree.enums.GenealogyCalendar;
import com.company.project.module.familytree.enums.GenealogyVisibility;
import com.company.project.module.familytree.enums.LifeStatus;
import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.Map;
import java.util.HashMap;

import static org.assertj.core.api.Assertions.assertThat;

class EventAnniversaryIntegrationTest extends EventIntegrationFixture {
    private String anniversary;

    @BeforeEach
    void source() {
        anniversary = "/api/v1/clans/" + clan.getId() + "/members/" + member.getId() + "/anniversaries";
        tx(() -> members.findById(member.getId()).orElseThrow().setDeathAnniversary(GenealogyDate.builder()
                .calendar(GenealogyCalendar.LUNAR).precision(DatePrecision.DAY).qualifier(DateQualifier.EXACT)
                .month(1).day(1).leapMonth(false).build()));
    }

    private Map<String, Object> body() throws Exception {
        JsonNode p = send(owner, "GET", anniversary + "?year=2024", null, 200).path("data");
        return Map.of("year", 2024, "time", "09:00:00", "name", "Synthetic anniversary",
                "expectedTreeVersion", p.path("treeVersion").longValue(),
                "expectedMemberVersion", p.path("memberVersion").longValue());
    }

    @Test
    void generatedMemorialKeepsChosenCoordinatorAndDoesNotSilentlyReassignOnRetry() throws Exception {
        Map<String, Object> assigned = new HashMap<>(body());
        assigned.put("responsibleUserId", reader.getId());
        JsonNode first = send(owner, "POST", anniversary, assigned, 200).at("/data/0");
        assertThat(first.path("responsibleUserId").longValue()).isEqualTo(reader.getId());
        assertThat(first.path("organizerId").longValue()).isEqualTo(owner.getId());
        assertThat(send(owner, "POST", anniversary, assigned, 200).at("/data/0/id")).isEqualTo(first.path("id"));
        assigned.put("responsibleUserId", owner.getId());
        send(owner, "POST", anniversary, assigned, 409);
    }

    @Test
    void previewAndIdempotentDraftCreationDoNotPublishOrModifySource() throws Exception {
        JsonNode p = send(owner, "GET", anniversary + "?year=2024", null, 200).path("data");
        assertThat(p.path("status").asText()).isEqualTo("READY");
        assertThat(p.at("/occurrences/0/solarDate").asText()).isEqualTo("2024-02-10");
        Map<String, Object> body = body();
        JsonNode first = send(owner, "POST", anniversary, body, 200).at("/data/0");
        JsonNode second = send(owner, "POST", anniversary, body, 200).at("/data/0");
        assertThat(second.path("id")).isEqualTo(first.path("id"));
        assertThat(second.path("version")).isEqualTo(first.path("version"));
        assertThat(second.path("startTime")).isEqualTo(first.path("startTime"));
        assertThat(first.path("status").asText()).isEqualTo("DRAFT");
        assertThat(first.path("type").asText()).isEqualTo("MEMORIAL");
        assertThat(events.findByRelatedMemberIdAndOccurrenceYear(member.getId(), 2024)).hasSize(1);
        assertThat(members.findById(member.getId()).orElseThrow().getVersion()).isEqualTo(p.path("memberVersion").longValue());
        assertThat(first.toString()).doesNotContain("occurrenceKey", "rawText", "email", "phone");
        assertThat(ids(send(reader, "GET", base, null, 200))).isEmpty();
    }

    @Test
    void staleSourceVersionRollsBackWithoutCreatingEvent() throws Exception {
        var body = body();
        tx(() -> members.findById(member.getId()).orElseThrow().setBiography("Synthetic changed source"));
        error(owner, "POST", anniversary, body, 409, "EVENT_VERSION_CONFLICT");
        assertThat(events.findByRelatedMemberIdAndOccurrenceYear(member.getId(), 2024)).isEmpty();
    }

    @Test
    void privacyHoldBlocksPreviewAndMaterialization() throws Exception {
        var body = body();
        JsonNode request = privacyRequest();
        send(owner, "POST", privacyBase() + "/" + request.path("id").longValue() + "/process",
                privacyBody(request, false), 200);
        error(owner, "GET", anniversary + "?year=2024", null, 409, "EVENT_PRIVACY_HOLD");
        error(owner, "POST", anniversary, body, 409, "EVENT_PRIVACY_HOLD");
    }

    @Test
    void readerAndOutsiderCannotGenerateOrInspectPrivateSource() throws Exception {
        var body = body();
        send(reader, "GET", anniversary + "?year=2024", null, 403);
        send(reader, "POST", anniversary, body, 403);
        send(newUser(), "GET", anniversary + "?year=2024", null, 403);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "?year=1899", "?year=2099", "?year=2024&year=2025", "?year=2024&rawText=x"})
    void queryIsStrict(String suffix) throws Exception {
        send(owner, "GET", anniversary + suffix, null, 400);
    }

    @Test
    void directoryShowsOnlyVisibleDeceasedProfilesAndDoesNotLeakDraftEventIds() throws Exception {
        tx(() -> {
            var profile = members.findById(member.getId()).orElseThrow();
            profile.setLifeStatus(LifeStatus.DECEASED);
            profile.setVisibility(GenealogyVisibility.MEMBERS_ONLY);
        });
        String directory = "/api/v1/clans/" + clan.getId() + "/anniversaries";
        String query = "?year=2024&month=2&search=synthetic&page=0&size=1";
        JsonNode initial = send(reader, "GET", directory + query, null, 200).path("data");
        assertThat(initial.path("totalElements").longValue()).isEqualTo(1);
        assertThat(initial.at("/content/0/memberId").longValue()).isEqualTo(member.getId());
        assertThat(initial.at("/content/0/solarDate").asText()).isEqualTo("2024-02-10");
        long eventId = send(owner, "POST", anniversary, body(), 200).at("/data/0/id").longValue();
        JsonNode managed = send(owner, "GET", directory + query, null, 200).at("/data/content/0");
        assertThat(managed.path("eventId").longValue()).isEqualTo(eventId);
        assertThat(managed.path("creationStatus").asText()).isEqualTo("CREATED");
        JsonNode read = send(reader, "GET", directory + query, null, 200).at("/data/content/0");
        assertThat(read.path("eventId").isNull() || read.path("eventId").isMissingNode()).isTrue();
        assertThat(read.path("creationStatus").asText()).isEqualTo("NOT_VISIBLE_OR_NOT_CREATED");
        tx(() -> members.findById(member.getId()).orElseThrow().setVisibility(GenealogyVisibility.RESTRICTED));
        assertThat(send(reader, "GET", directory + query, null, 200).at("/data/totalElements").longValue()).isZero();
        assertThat(send(owner, "GET", directory + query, null, 200).at("/data/totalElements").longValue()).isEqualTo(1);
        send(newUser(), "GET", directory + query, null, 404);
        tx(() -> members.findById(member.getId()).orElseThrow().setLifeStatus(LifeStatus.ALIVE));
        assertThat(send(owner, "GET", directory + query, null, 200).at("/data/totalElements").longValue()).isZero();
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "?year=2024&month=13", "?year=2024&size=101", "?year=2024&from=2024-02-30&to=2024-03-01",
            "?year=2024&from=2024-01-01", "?year=2024&year=2025"})
    void directoryValidatesQuery(String query) throws Exception {
        send(owner, "GET", "/api/v1/clans/" + clan.getId() + "/anniversaries" + query, null, 400);
    }

    @Test
    void unknownSourceDoesNotInferFromDeathDate() throws Exception {
        tx(() -> members.findById(member.getId()).orElseThrow().setDeathAnniversary(null));
        JsonNode p = send(owner, "GET", anniversary + "?year=2024", null, 200).path("data");
        assertThat(p.path("status").asText()).isEqualTo("NOT_SCHEDULED");
        assertThat(p.path("occurrences")).isEmpty();
        send(owner, "POST", anniversary, body(), 409);
    }

    @Test
    void invalidLegacyAliveProfileDoesNotBecomeAMemorialOccurrence() throws Exception {
        tx(() -> members.findById(member.getId()).orElseThrow().setLifeStatus(LifeStatus.ALIVE));
        JsonNode p = send(owner, "GET", anniversary + "?year=2024", null, 200).path("data");
        assertThat(p.path("reason").asText()).isEqualTo("ALIVE_PROFILE_NOT_ELIGIBLE");
        send(owner, "POST", anniversary, body(), 409);
        assertThat(events.findByRelatedMemberIdAndOccurrenceYear(member.getId(), 2024)).isEmpty();
    }

    @Test
    void changedGeneratedEventIsNotOverwrittenByRetry() throws Exception {
        var body = body();
        long id = send(owner, "POST", anniversary, body, 200).at("/data/0/id").longValue();
        send(owner, "PATCH", base + "/" + id, Map.of("expectedVersion", 0, "name", "Edited"), 200);
        send(owner, "POST", anniversary, body, 409);
        assertThat(events.findById(id).orElseThrow().getName()).isEqualTo("Edited");
        assertThat(events.findById(id).orElseThrow().getStatus()).isEqualTo(EventStatus.DRAFT);
    }

    @Test
    void mergeMovesGeneratedReferenceAndSourceCannotBeReattached() throws Exception {
        long id = send(owner, "POST", anniversary, body(), 200).at("/data/0/id").longValue();
        var target = newMember(tree, "Synthetic target");
        send(owner, "POST", treeBase() + "/merge", mergeBody(target), 200);
        assertThat(events.findById(id).orElseThrow().getRelatedMember().getId()).isEqualTo(target.getId());
        send(owner, "GET", anniversary + "?year=2024", null, 400);
        assertThat(events.findById(id).orElseThrow().getVersion()).isGreaterThan(0);
    }

    @Test
    void detachedOccurrenceCannotCauseDuplicateKeyOrRestoreOldReference() throws Exception {
        var body = body();
        long id = send(owner, "POST", anniversary, body, 200).at("/data/0/id").longValue();
        Map<String, Object> patch = new HashMap<>();
        patch.put("expectedVersion", 0);
        patch.put("relatedMemberId", null);
        send(owner, "PATCH", base + "/" + id, patch, 200);
        send(owner, "POST", anniversary, body, 409);
        assertThat(events.findById(id).orElseThrow().getRelatedMember()).isNull();
    }
}

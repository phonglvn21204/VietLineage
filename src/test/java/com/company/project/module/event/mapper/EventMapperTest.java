package com.company.project.module.event.mapper;

import com.company.project.module.clan.entity.Clan;
import com.company.project.module.event.entity.Event;
import com.company.project.module.event.enums.EventStatus;
import com.company.project.module.event.enums.EventType;
import com.company.project.module.familytree.entity.FamilyMember;
import com.company.project.module.familytree.entity.FamilyTree;
import com.company.project.module.location.entity.Location;
import com.company.project.module.user.entity.User;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.mapstruct.factory.Mappers;

import java.time.LocalDateTime;
import java.util.ArrayList;

import static org.assertj.core.api.Assertions.assertThat;

class EventMapperTest {
    private final EventMapper mapper = Mappers.getMapper(EventMapper.class);

    @Test
    void detailMapsPersistentMetadataAndReferenceIdsWithoutProfiles() {
        Event event = fixture();
        var response = mapper.toResponse(event);

        assertThat(response.id()).isEqualTo(1L);
        assertThat(response.clanId()).isEqualTo(2L);
        assertThat(response.organizerId()).isEqualTo(3L);
        assertThat(response.relatedMemberId()).isEqualTo(4L);
        assertThat(response.relatedTreeId()).isEqualTo(5L);
        assertThat(response.locationId()).isEqualTo(6L);
        assertThat(response.type()).isEqualTo(EventType.MEMORIAL);
        assertThat(response.status()).isEqualTo(EventStatus.PUBLISHED);
        assertThat(response.version()).isEqualTo(7);
        assertThat(response.name()).isEqualTo(event.getName());
        assertThat(response.description()).isEqualTo(event.getDescription());
        assertThat(response.startTime()).isEqualTo(event.getStartTime());
        assertThat(response.endTime()).isEqualTo(event.getEndTime());
        assertThat(response.createdAt()).isEqualTo(event.getCreatedAt());
        assertThat(response.updatedAt()).isEqualTo(event.getUpdatedAt());
        assertThat(response.getTimeZone()).isEqualTo("Asia/Ho_Chi_Minh");
    }

    @Test
    void summaryContainsOnlyScalarContractFields() {
        var json = new ObjectMapper().findAndRegisterModules().valueToTree(mapper.toSummary(fixture()));
        var fields = new ArrayList<String>();
        json.fieldNames().forEachRemaining(fields::add);

        assertThat(fields).containsExactlyInAnyOrder(
                "id", "clanId", "organizerId", "name", "type", "status", "startTime",
                "endTime", "relatedMemberId", "relatedTreeId", "locationId", "version",
                "createdAt", "updatedAt", "timeZone");
        assertThat(fields).doesNotContain("description", "organizer", "relatedMember", "location",
                "email", "phone", "passwordHash", "mediaAssets", "donations", "notificationRules");
        assertThat(json.path("version").asLong()).isEqualTo(7);
    }

    @Test
    void nullableReferencesAndNullEntityStayNullWithoutInventingIds() {
        Event event = Event.builder().name("Fixture").build();
        var detail = mapper.toResponse(event);
        var summary = mapper.toSummary(event);

        assertThat(detail.clanId()).isNull();
        assertThat(detail.organizerId()).isNull();
        assertThat(detail.relatedMemberId()).isNull();
        assertThat(detail.relatedTreeId()).isNull();
        assertThat(detail.locationId()).isNull();
        assertThat(summary.relatedTreeId()).isNull();
        assertThat(detail.type()).isEqualTo(EventType.OTHER);
        assertThat(detail.status()).isEqualTo(EventStatus.DRAFT);
        assertThat(detail.version()).isZero();
        assertThat(mapper.toResponse(null)).isNull();
        assertThat(mapper.toSummary(null)).isNull();
        assertThat(mapper.toValues(null)).isNull();
    }

    @Test
    void candidateSnapshotPreservesLegacyValuesWithoutMutatingEntity() {
        Event event = fixture();
        event.setEndTime(event.getStartTime().minusHours(1));
        var values = mapper.toValues(event);

        assertThat(values.name()).isEqualTo(event.getName());
        assertThat(values.description()).isEqualTo(event.getDescription());
        assertThat(values.type()).isEqualTo(event.getType());
        assertThat(values.startTime()).isEqualTo(event.getStartTime());
        assertThat(values.endTime()).isEqualTo(event.getEndTime());
        assertThat(values.relatedMemberId()).isEqualTo(4L);
        assertThat(values.locationId()).isEqualTo(6L);
        assertThat(event.getVersion()).isEqualTo(7);
    }

    private Event fixture() {
        var start = LocalDateTime.of(2026, 11, 15, 9, 0);
        var event = Event.builder().id(1L).clan(Clan.builder().id(2L).build())
                .organizer(User.builder().id(3L).email("hidden@example.invalid").phone("hidden").build())
                .relatedMember(FamilyMember.builder().id(4L)
                        .familyTree(FamilyTree.builder().id(5L).build()).fullName("Private fixture").build())
                .location(Location.builder().id(6L).address("Private fixture").build())
                .name("Fixture").description("Description").type(EventType.MEMORIAL)
                .status(EventStatus.PUBLISHED).startTime(start).endTime(start.plusHours(1)).version(7).build();
        event.setCreatedAt(start.minusDays(1));
        event.setUpdatedAt(start.minusHours(1));
        return event;
    }
}

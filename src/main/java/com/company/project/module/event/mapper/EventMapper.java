package com.company.project.module.event.mapper;

import com.company.project.module.event.dto.response.EventResponse;
import com.company.project.module.event.dto.response.EventSummaryResponse;
import com.company.project.module.event.entity.Event;
import com.company.project.module.event.model.EventValues;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.ReportingPolicy;

/** Call only after authorization of the Event and all its references. */
@Mapper(componentModel = "spring", unmappedTargetPolicy = ReportingPolicy.ERROR)
public interface EventMapper {
    @Mapping(target = "clanId", source = "clan.id")
    @Mapping(target = "organizerId", source = "organizer.id")
    @Mapping(target = "relatedMemberId", source = "relatedMember.id")
    @Mapping(target = "relatedTreeId", source = "relatedMember.familyTree.id")
    @Mapping(target = "locationId", source = "location.id")
    EventResponse toResponse(Event event);

    @Mapping(target = "clanId", source = "clan.id")
    @Mapping(target = "organizerId", source = "organizer.id")
    @Mapping(target = "relatedMemberId", source = "relatedMember.id")
    @Mapping(target = "relatedTreeId", source = "relatedMember.familyTree.id")
    @Mapping(target = "locationId", source = "location.id")
    EventSummaryResponse toSummary(Event event);

    @Mapping(target = "relatedMemberId", source = "relatedMember.id")
    @Mapping(target = "locationId", source = "location.id")
    EventValues toValues(Event event);
}

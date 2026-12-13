package com.company.project.module.event.mapper;

import com.company.project.module.event.dto.response.EventResponse;
import com.company.project.module.event.dto.response.EventSummaryResponse;
import com.company.project.module.event.entity.Event;
import com.company.project.module.event.model.EventValues;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.ReportingPolicy;
import org.mapstruct.Named;
import com.company.project.module.user.entity.User;
import com.company.project.module.user.enums.UserStatus;

/** Call only after authorization of the Event and all its references. */
@Mapper(componentModel = "spring", unmappedTargetPolicy = ReportingPolicy.ERROR)
public interface EventMapper {
    @Mapping(target = "branchId", source = "branch.id")
    @Mapping(target = "clanId", source = "clan.id")
    @Mapping(target = "organizerId", source = "organizer.id")
    @Mapping(target = "relatedMemberId", source = "relatedMember.id")
    @Mapping(target = "relatedTreeId", source = "relatedMember.familyTree.id")
    @Mapping(target = "locationId", source = "location.id")
    @Mapping(target = "responsibleUserId", source = "responsibleUser.id")
    @Mapping(target = "responsibleName", source = "responsibleUser", qualifiedByName = "activeResponsibleName")
    EventResponse toResponse(Event event);

    @Mapping(target = "branchId", source = "branch.id")
    @Mapping(target = "clanId", source = "clan.id")
    @Mapping(target = "organizerId", source = "organizer.id")
    @Mapping(target = "relatedMemberId", source = "relatedMember.id")
    @Mapping(target = "relatedTreeId", source = "relatedMember.familyTree.id")
    @Mapping(target = "locationId", source = "location.id")
    EventSummaryResponse toSummary(Event event);

    @Mapping(target = "relatedMemberId", source = "relatedMember.id")
    @Mapping(target = "locationId", source = "location.id")
    @Mapping(target = "responsibleUserId", source = "responsibleUser.id")
    EventValues toValues(Event event);

    @Named("activeResponsibleName")
    default String activeResponsibleName(User user) {
        return user != null && user.getStatus() == UserStatus.ACTIVE ? user.getFullName() : null;
    }
}

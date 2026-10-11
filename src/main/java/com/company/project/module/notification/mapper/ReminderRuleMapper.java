package com.company.project.module.notification.mapper;

import com.company.project.module.notification.dto.response.ReminderRuleResponse;
import com.company.project.module.notification.entity.NotificationRule;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.ReportingPolicy;

@Mapper(componentModel = "spring", unmappedTargetPolicy = ReportingPolicy.ERROR)
public interface ReminderRuleMapper {
    @Mapping(target = "eventId", source = "event.id")
    ReminderRuleResponse toResponse(NotificationRule rule);
}

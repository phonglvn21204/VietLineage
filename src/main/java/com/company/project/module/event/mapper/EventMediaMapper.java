package com.company.project.module.event.mapper;

import com.company.project.module.event.dto.response.EventMediaResponse;
import com.company.project.module.media.entity.MediaAsset;
import org.mapstruct.Mapper;
import org.mapstruct.ReportingPolicy;

@Mapper(componentModel = "spring", unmappedTargetPolicy = ReportingPolicy.ERROR)
public interface EventMediaMapper {
    EventMediaResponse toResponse(MediaAsset asset);
}

package com.company.project.module.familytree.mapper;

import com.company.project.module.familytree.dto.response.EvidenceResponse;
import com.company.project.module.familytree.entity.SourceEvidence;

import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper(componentModel = "spring")
public interface SourceEvidenceMapper {
    @Mapping(target = "memberId", source = "familyMember.id")
    @Mapping(target = "providedById", source = "providedBy.id")
    @Mapping(target = "checkedById", source = "checkedBy.id")
    @Mapping(target = "fileState", ignore = true)
    @Mapping(target = "relationshipIds", ignore = true)
    EvidenceResponse response(SourceEvidence source);
}

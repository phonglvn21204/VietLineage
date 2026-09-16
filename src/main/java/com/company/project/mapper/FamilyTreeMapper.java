package com.company.project.mapper;

import com.company.project.dto.request.CreateFamilyTreeRequest;
import com.company.project.dto.response.FamilyTreeResponse;
import com.company.project.entity.FamilyTree;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper(componentModel = "spring")
public interface FamilyTreeMapper {
    @Mapping(target = "clanId", source = "clan.id")
    FamilyTreeResponse toResponse(FamilyTree familyTree);

    @Mapping(target = "id", ignore = true)
    @Mapping(target = "clan", ignore = true)
    @Mapping(target = "members", ignore = true)
    @Mapping(target = "proposals", ignore = true)
    @Mapping(target = "histories", ignore = true)
    FamilyTree toEntity(CreateFamilyTreeRequest request);
}


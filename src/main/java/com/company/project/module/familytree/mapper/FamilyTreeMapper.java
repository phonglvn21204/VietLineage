package com.company.project.module.familytree.mapper;

import com.company.project.module.familytree.dto.request.CreateFamilyTreeRequest;
import com.company.project.module.familytree.dto.response.FamilyTreeResponse;
import com.company.project.module.familytree.entity.FamilyTree;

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
    @Mapping(target = "kinshipVocabulary", ignore = true)
    @Mapping(target = "kinshipJuniorAddress", ignore = true)
    @Mapping(target = "kinshipTermOverrides", ignore = true)
    FamilyTree toEntity(CreateFamilyTreeRequest request);
}

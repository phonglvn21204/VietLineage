package com.company.project.module.familytree.mapper;

import com.company.project.module.familytree.dto.request.CreateFamilyMemberRequest;
import com.company.project.module.familytree.dto.response.FamilyMemberResponse;
import com.company.project.module.familytree.entity.FamilyMember;

import org.mapstruct.InheritConfiguration;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.MappingTarget;

@Mapper(componentModel = "spring")
public interface FamilyMemberMapper {
    @Mapping(target = "familyTreeId", source = "familyTree.id")
    @Mapping(target = "userId", ignore = true)
    @Mapping(target = "names", ignore = true)
    @Mapping(target = "mergedIntoId", source = "mergedInto.id")
    @Mapping(target = "lunarConversionStatus", ignore = true)
    FamilyMemberResponse toResponse(FamilyMember member);

    @Mapping(target = "version", ignore = true)
    @Mapping(target = "normalizedName", ignore = true)
    @Mapping(target = "foldedName", ignore = true)
    @Mapping(target = "normalizedHometown", ignore = true)
    @Mapping(target = "archived", ignore = true)
    @Mapping(target = "archivedAt", ignore = true)
    @Mapping(target = "mergedInto", ignore = true)
    @Mapping(target = "names", ignore = true)
    @Mapping(target = "id", ignore = true)
    @Mapping(target = "familyTree", ignore = true)
    @Mapping(target = "user", ignore = true)
    @Mapping(target = "evidences", ignore = true)
    @Mapping(target = "outgoingRelationships", ignore = true)
    @Mapping(target = "incomingRelationships", ignore = true)
    @Mapping(target = "sourceSuggestions", ignore = true)
    @Mapping(target = "duplicateSuggestions", ignore = true)
    @Mapping(target = "relatedEvents", ignore = true)
    @Mapping(target = "mediaAssets", ignore = true)
    FamilyMember toEntity(CreateFamilyMemberRequest request);

    @InheritConfiguration(name = "toEntity")
    void copyProfile(CreateFamilyMemberRequest source, @MappingTarget FamilyMember target);
}

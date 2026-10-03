package com.company.project.module.familytree.mapper;

import com.company.project.module.familytree.dto.request.CreateFamilyMemberRequest;
import com.company.project.module.familytree.dto.response.FamilyMemberResponse;
import com.company.project.module.familytree.entity.FamilyMember;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper(componentModel = "spring")
public interface FamilyMemberMapper {
    @Mapping(target = "familyTreeId", source = "familyTree.id")
    @Mapping(target = "userId", source = "user.id")
    FamilyMemberResponse toResponse(FamilyMember member);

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
}



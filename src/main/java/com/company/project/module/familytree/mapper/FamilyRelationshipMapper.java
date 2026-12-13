package com.company.project.module.familytree.mapper;

import com.company.project.module.familytree.dto.response.FamilyRelationshipResponse;
import com.company.project.module.familytree.entity.FamilyRelationship;

import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.MappingTarget;

@Mapper(componentModel = "spring")
public interface FamilyRelationshipMapper {
    @Mapping(target = "familyTreeId", source = "familyTree.id")
    @Mapping(target = "fromMemberId", source = "fromMember.id")
    @Mapping(target = "toMemberId", source = "toMember.id")
    @Mapping(target = "warnings", ignore = true)
    @Mapping(target = "affectedPartnerships", ignore = true)
    @Mapping(target = "affectedPartnershipsTruncated", ignore = true)
    FamilyRelationshipResponse toResponse(FamilyRelationship entity);

    @Mapping(target = "id", ignore = true)
    @Mapping(target = "version", ignore = true)
    @Mapping(target = "createdAt", ignore = true)
    @Mapping(target = "updatedAt", ignore = true)
    void copy(FamilyRelationship source, @MappingTarget FamilyRelationship target);
}

package com.company.project.module.familytree.mapper;

import com.company.project.module.familytree.dto.response.SiblingOrderResponse;
import com.company.project.module.familytree.entity.SiblingOrderAssertion;

import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper(componentModel = "spring")
public interface SiblingOrderMapper {
    @Mapping(target = "parentId", source = "parent.id")
    @Mapping(target = "olderMemberId", source = "olderMember.id")
    @Mapping(target = "youngerMemberId", source = "youngerMember.id")
    SiblingOrderResponse response(SiblingOrderAssertion source);
}

package com.company.project.module.familytree.mapper;

import com.company.project.module.familytree.dto.response.PrivacyRequestResponse;
import com.company.project.module.familytree.entity.MemberPrivacyRequest;

import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper(componentModel = "spring")
public interface MemberPrivacyRequestMapper {
    @Mapping(target = "memberId", source = "member.id")
    @Mapping(target = "memberVersion", source = "member.version")
    @Mapping(target = "scope", constant = "DIRECT_IDENTIFIERS")
    PrivacyRequestResponse response(MemberPrivacyRequest request);
}

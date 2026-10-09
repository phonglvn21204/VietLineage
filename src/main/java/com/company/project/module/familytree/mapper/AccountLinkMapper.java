package com.company.project.module.familytree.mapper;

import com.company.project.module.familytree.dto.response.AccountLinkResponse;
import com.company.project.module.familytree.entity.MemberAccountLink;

import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper(componentModel = "spring")
public interface AccountLinkMapper {
    @Mapping(target = "treeId", source = "familyTree.id")
    @Mapping(target = "memberId", source = "member.id")
    @Mapping(target = "targetUserId", source = "targetUser.id")
    AccountLinkResponse response(MemberAccountLink link);
}

package com.company.project.module.familytree.dto.response;

public record ClanMemberSearchResponse(MemberSearchResponse member, Long treeId, String treeName) {}

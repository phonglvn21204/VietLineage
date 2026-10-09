package com.company.project.module.familytree.dto.response;

public record MemberMergeResponse(
        Long mergeRecordId,
        Long sourceMemberId,
        Long targetMemberId,
        long sourceVersion,
        long targetVersion,
        long graphVersion,
        String recoveryMode) {}

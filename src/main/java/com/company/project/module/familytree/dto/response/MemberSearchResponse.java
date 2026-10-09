package com.company.project.module.familytree.dto.response;

import com.company.project.module.familytree.enums.Gender;
import com.company.project.module.familytree.enums.LifeStatus;

public record MemberSearchResponse(
        Long id,
        String fullName,
        Gender gender,
        Integer birthYear,
        LifeStatus lifeStatus,
        String hometown,
        String avatarUrl,
        boolean archived,
        String matchedBy) {}

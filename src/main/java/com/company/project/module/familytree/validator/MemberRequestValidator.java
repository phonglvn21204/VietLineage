package com.company.project.module.familytree.validator;

import com.company.project.common.exception.BadRequestException;

/** Guards member creation requests that belong to separate workflows. */
public final class MemberRequestValidator {
    private MemberRequestValidator() {}

    public static void requireNoAccountLink(Long userId) {
        if (userId != null) {
            throw new BadRequestException(
                    "Account links require the separate confirmation workflow");
        }
    }
}

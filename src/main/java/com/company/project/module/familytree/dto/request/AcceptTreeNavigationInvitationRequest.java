package com.company.project.module.familytree.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

public record AcceptTreeNavigationInvitationRequest(@NotBlank String code,
        @NotNull @Positive Long targetTreeId, @NotNull @Positive Long targetFocusMemberId) {
}

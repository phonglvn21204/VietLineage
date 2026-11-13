package com.company.project.module.familytree.dto.request;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

public record CreateTreeNavigationInvitationRequest(@NotNull @Positive Long sourceMemberId,
        @NotBlank @Size(max = 80) String label, @Min(1) @Max(30) Integer expiresInDays) {
}

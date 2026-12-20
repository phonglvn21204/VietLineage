package com.company.project.module.clan.dto.request;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.NotNull;

public record InactivitySuccessionRequest(@NotNull @Min(0) Long expectedVersion,
        @NotNull @Min(1) @Max(36500) Integer inactiveDays, @NotNull @Min(1) @Max(36500) Integer graceDays,
        @Min(1) Long candidateUserId) {
    public InactivitySuccessionRequest(Long expectedVersion, Integer inactiveDays, Integer graceDays) {
        this(expectedVersion, inactiveDays, graceDays, null);
    }
}

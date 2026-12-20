package com.company.project.module.clan.dto.request;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

public record InactivityConsentRequest(@NotNull @Min(0) Long expectedVersion, @NotNull Boolean accept) { }

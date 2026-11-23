package com.company.project.module.clan.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;

public record CreateCommitteeTermRequest(
        @NotBlank @Size(max = 255) String termName,
        @NotNull LocalDate termStartDate,
        @NotNull LocalDate termEndDate,
        @Size(max = 255) String description,
        boolean historical) { }

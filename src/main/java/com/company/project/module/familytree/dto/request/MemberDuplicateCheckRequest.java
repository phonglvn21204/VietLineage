package com.company.project.module.familytree.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Max;
import java.util.Set;

public record MemberDuplicateCheckRequest(
        @NotBlank @Size(max = 255) String fullName,
        @Min(1) @Max(9999) Integer birthYear,
        @Size(max = 2) Set<@NotNull @Positive Long> parentIds) {}

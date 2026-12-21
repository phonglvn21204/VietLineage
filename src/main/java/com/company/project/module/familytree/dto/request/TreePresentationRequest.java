package com.company.project.module.familytree.dto.request;

import com.fasterxml.jackson.databind.JsonNode;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

public record TreePresentationRequest(@NotNull @Min(0) Long expectedVersion, @NotNull JsonNode value) {}

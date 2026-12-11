package com.company.project.module.media.dto.request;

import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.constraints.Positive;

/** Explicit null removes the classification; an omitted property is invalid. */
public record AlbumBranchRequest(@JsonProperty(required = true) @Positive Long branchId) {
}

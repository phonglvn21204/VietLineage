package com.company.project.module.familytree.dto.request;

import com.company.project.module.familytree.enums.ReviewDecision;
import com.fasterxml.jackson.annotation.JsonAnySetter;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import lombok.Data;

@Data
public class ProposalReviewRequest {
    @NotNull
    @Min(0)
    private Long expectedVersion;

    @NotNull private ReviewDecision decision;

    @NotBlank
    @Size(max = 2000)
    private String comment;

    @JsonAnySetter
    public void unknown(String name, Object value) {
        throw new IllegalArgumentException("Unsupported review field");
    }
}

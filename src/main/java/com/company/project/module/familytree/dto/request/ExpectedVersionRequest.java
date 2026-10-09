package com.company.project.module.familytree.dto.request;

import com.fasterxml.jackson.annotation.JsonAnySetter;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

import lombok.Data;

@Data
public class ExpectedVersionRequest {
    @NotNull
    @Min(0)
    private Long expectedVersion;

    @JsonAnySetter
    public void unknown(String name, Object value) {
        throw new IllegalArgumentException("Unsupported field");
    }
}

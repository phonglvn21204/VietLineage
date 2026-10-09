package com.company.project.module.familytree.dto.request;

import com.fasterxml.jackson.annotation.JsonAnySetter;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

import lombok.Data;

@Data
public class PrivacyProcessRequest {
    @NotNull
    @Min(0)
    private Long expectedVersion;

    @NotNull
    @Min(0)
    private Long expectedMemberVersion;

    private boolean externalCopiesHandled;

    @NotBlank
    @Pattern(regexp = "REMOVE_DIRECT_IDENTIFIERS")
    private String confirmation;

    @JsonAnySetter
    public void unknown(String name, Object value) {
        throw new IllegalArgumentException("Unsupported privacy process field");
    }
}

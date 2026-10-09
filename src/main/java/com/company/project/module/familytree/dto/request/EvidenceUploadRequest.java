package com.company.project.module.familytree.dto.request;

import com.fasterxml.jackson.annotation.JsonAnySetter;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

import lombok.Data;

@Data
public class EvidenceUploadRequest {
    @NotNull
    @Min(0)
    private Long expectedVersion;

    @NotBlank
    @Pattern(regexp = "application/pdf|image/jpeg|image/png|image/webp")
    private String contentType;

    @NotNull
    @Min(1)
    @Max(26214400)
    private Long fileSize;

    @JsonAnySetter
    public void unknown(String name, Object value) {
        throw new IllegalArgumentException("Unsupported upload field");
    }
}

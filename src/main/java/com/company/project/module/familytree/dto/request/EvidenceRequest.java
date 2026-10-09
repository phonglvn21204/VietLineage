package com.company.project.module.familytree.dto.request;

import com.company.project.module.familytree.enums.GenealogyVisibility;
import com.fasterxml.jackson.annotation.JsonAnySetter;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import lombok.Data;

import java.util.ArrayList;
import java.util.List;

@Data
public class EvidenceRequest {
    @NotNull private Long memberId;

    @NotBlank
    @Size(max = 255)
    private String title;

    @Size(max = 10000)
    private String description;

    @NotBlank
    @Size(max = 100)
    private String sourceType;

    @Size(max = 2000)
    private String sourceUrl;

    @NotNull private GenealogyVisibility visibility = GenealogyVisibility.RESTRICTED;

    @NotNull
    @Size(max = 30)
    private List<@NotNull Long> relationshipIds = new ArrayList<>();

    @Min(0)
    private Long expectedVersion;

    @JsonAnySetter
    public void unknown(String name, Object value) {
        throw new IllegalArgumentException("Unsupported evidence field");
    }
}

package com.company.project.module.familytree.dto.request;

import com.company.project.module.familytree.enums.GenealogyVisibility;
import com.fasterxml.jackson.annotation.JsonAnySetter;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import lombok.Data;

@Data
public class SiblingOrderRequest {
    @NotNull private Long parentId;
    @NotNull private Long olderMemberId;
    @NotNull private Long youngerMemberId;

    @NotBlank
    @Size(max = 2000)
    private String sourceNote;

    @NotNull private GenealogyVisibility visibility = GenealogyVisibility.MEMBERS_ONLY;

    @JsonAnySetter
    public void unknown(String name, Object value) {
        throw new IllegalArgumentException("Unsupported order field");
    }
}

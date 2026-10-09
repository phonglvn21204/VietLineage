package com.company.project.module.familytree.dto.request;

import com.fasterxml.jackson.annotation.JsonAnySetter;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import lombok.Data;

@Data
public class MemberPrivacyRequestBody {
    @NotNull private Long memberId;

    @NotBlank
    @Size(max = 2000)
    private String reason;

    @JsonAnySetter
    public void unknown(String name, Object value) {
        throw new IllegalArgumentException("Unsupported privacy field");
    }
}

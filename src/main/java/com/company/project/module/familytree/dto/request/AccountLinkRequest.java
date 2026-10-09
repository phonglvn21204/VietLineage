package com.company.project.module.familytree.dto.request;

import com.fasterxml.jackson.annotation.JsonAnySetter;

import jakarta.validation.constraints.NotNull;

import lombok.Data;

@Data
public class AccountLinkRequest {
    @NotNull private Long memberId;
    @NotNull private Long targetUserId;

    @JsonAnySetter
    public void unknown(String name, Object value) {
        throw new IllegalArgumentException("Unsupported link field");
    }
}

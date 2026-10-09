package com.company.project.module.familytree.dto.request;

import com.fasterxml.jackson.annotation.JsonAnySetter;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import lombok.Data;

import java.util.HashSet;
import java.util.Set;

@Data
public class MemberMergeRequest {
    @NotNull private Long sourceMemberId;
    @NotNull private Long targetMemberId;

    @NotNull
    @Min(0)
    private Long expectedTreeVersion;

    @NotNull
    @Min(0)
    private Long expectedSourceVersion;

    @NotNull
    @Min(0)
    private Long expectedTargetVersion;

    @NotNull
    @Size(max = 11)
    private Set<@NotNull String> preferSourceFields = new HashSet<>();

    private boolean revokeSourceConsent;

    @JsonAnySetter
    public void unknown(String name, Object value) {
        throw new IllegalArgumentException("Unsupported merge field");
    }
}

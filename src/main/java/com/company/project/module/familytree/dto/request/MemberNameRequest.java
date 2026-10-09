package com.company.project.module.familytree.dto.request;

import com.company.project.module.familytree.enums.GenealogyVisibility;
import com.fasterxml.jackson.annotation.JsonAnySetter;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class MemberNameRequest {
    @NotBlank
    @Size(max = 255)
    private String value;

    @NotBlank
    @Pattern(regexp = "ALIAS|FORMER|TABOO|HOUSEHOLD|RELIGIOUS|ROMANIZED|COURTESY|PEN_NAME")
    private String nameType = "ALIAS";

    @NotNull private GenealogyVisibility visibility = GenealogyVisibility.MEMBERS_ONLY;

    @Size(max = 2000)
    private String sourceNote;

    @JsonAnySetter
    public void unknown(String name, Object value) {
        throw new IllegalArgumentException("Unsupported name field");
    }
}

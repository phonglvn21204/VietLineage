package com.company.project.module.familytree.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class GenealogyLinkDecisionRequest {
    @NotBlank
    @Pattern(regexp = "^(ACCEPT|REJECT)$", message = "Action must be ACCEPT or REJECT")
    private String action;

    @Size(max = 1000)
    private String note;
}

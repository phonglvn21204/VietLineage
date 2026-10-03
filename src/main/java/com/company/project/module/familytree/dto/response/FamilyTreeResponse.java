package com.company.project.module.familytree.dto.response;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter @Setter @Builder
@NoArgsConstructor @AllArgsConstructor
public class FamilyTreeResponse {
    private Long id;
    private Long clanId;
    private String name;
    private String description;
    private String avatarUrl;
}


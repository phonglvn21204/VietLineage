package com.company.project.module.clan.dto.response;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter @Setter @Builder
@NoArgsConstructor @AllArgsConstructor
public class ClanResponse {
    private Long id;
    private String name;
    private String code;
    private String description;
    private String avatarUrl;
    private String coverUrl;
}


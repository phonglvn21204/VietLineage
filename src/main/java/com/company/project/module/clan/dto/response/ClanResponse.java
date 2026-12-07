package com.company.project.module.clan.dto.response;

import lombok.*;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ClanResponse {
    private Long id;
    private String name;
    private String code;
    private String description;
    private String avatarUrl;
    private String coverUrl;
    private boolean canManageMemberProfiles;
    private boolean canManageEvents;
    private boolean canManagePosts;
}


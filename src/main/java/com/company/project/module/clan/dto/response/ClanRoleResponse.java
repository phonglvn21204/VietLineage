package com.company.project.module.clan.dto.response;

import com.company.project.module.clan.enums.ClanRoleType;
import lombok.*;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ClanRoleResponse {
    private Long id;
    private Long clanId;
    private String name;
    private ClanRoleType code;
    private String description;
}


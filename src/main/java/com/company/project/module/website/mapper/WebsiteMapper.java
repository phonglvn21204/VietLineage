package com.company.project.module.website.mapper;

import com.company.project.module.website.dto.response.WebsiteContentResponse;
import com.company.project.module.website.dto.response.WebsiteManagementResponse;
import com.company.project.module.website.entity.ClanWebsite;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper(componentModel = "spring")
public interface WebsiteMapper {
    @Mapping(target = "clanId", source = "clan.id")
    WebsiteManagementResponse management(ClanWebsite website);

    WebsiteContentResponse content(ClanWebsite website);
}

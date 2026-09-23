package com.company.project.mapper;

import com.company.project.dto.request.CreateClanRequest;
import com.company.project.dto.request.CreateClanRoleRequest;
import com.company.project.dto.response.ClanResponse;
import com.company.project.dto.response.ClanRoleResponse;
import com.company.project.dto.response.MembershipResponse;
import com.company.project.entity.Clan;
import com.company.project.entity.ClanMembership;
import com.company.project.entity.ClanRole;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper(componentModel = "spring")
public interface ClanMapper {
    ClanResponse toResponse(Clan clan);

    @Mapping(target = "id", ignore = true)
    @Mapping(target = "owner", ignore = true)
    @Mapping(target = "memberships", ignore = true)
    @Mapping(target = "invitations", ignore = true)
    @Mapping(target = "familyTrees", ignore = true)
    @Mapping(target = "mediaAlbums", ignore = true)
    @Mapping(target = "events", ignore = true)
    @Mapping(target = "locations", ignore = true)
    @Mapping(target = "committeeTerms", ignore = true)
    @Mapping(target = "website", ignore = true)
    Clan toEntity(CreateClanRequest request);

    @Mapping(target = "userId", source = "user.id")
    @Mapping(target = "clanId", source = "clan.id")
    @Mapping(target = "roleId", source = "role.id")
    @Mapping(target = "roleName", source = "role.name")
    MembershipResponse toMembershipResponse(ClanMembership membership);

    @Mapping(target = "clanId", source = "clan.id")
    ClanRoleResponse toRoleResponse(ClanRole role);

    @Mapping(target = "id", ignore = true)
    @Mapping(target = "clan", ignore = true)
    @Mapping(target = "memberships", ignore = true)
    ClanRole toRoleEntity(CreateClanRoleRequest request);
}


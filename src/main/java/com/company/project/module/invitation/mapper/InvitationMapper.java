package com.company.project.module.invitation.mapper;

import com.company.project.module.invitation.dto.request.CreateInvitationRequest;
import com.company.project.module.invitation.dto.response.InvitationResponse;
import com.company.project.module.invitation.entity.Invitation;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper(componentModel = "spring")
public interface InvitationMapper {
    @Mapping(target = "clanId", source = "clan.id")
    @Mapping(target = "inviterId", source = "inviter.id")
    @Mapping(target = "inviteeId", source = "invitee.id")
    InvitationResponse toResponse(Invitation invitation);

    @Mapping(target = "id", ignore = true)
    @Mapping(target = "clan", ignore = true)
    @Mapping(target = "inviter", ignore = true)
    @Mapping(target = "invitee", ignore = true)
    @Mapping(target = "inviteCode", ignore = true)
    @Mapping(target = "status", ignore = true)
    @Mapping(target = "expiredAt", ignore = true)
    @Mapping(target = "trustedIssuance", ignore = true)
    Invitation toEntity(CreateInvitationRequest request);
}



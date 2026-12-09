package com.company.project.module.clan.mapper;

import com.company.project.module.clan.dto.response.ClanHeritageResponse;
import com.company.project.module.clan.entity.ClanHeritageProfile;
import com.company.project.module.familytree.entity.FamilyMember;
import com.company.project.module.location.dto.response.LocationResponse;
import org.springframework.stereotype.Component;
import java.util.List;

@Component
public class ClanHeritageMapper {
    public ClanHeritageResponse response(Long clanId, ClanHeritageProfile profile, FamilyMember founder,
            List<LocationResponse> temples, List<LocationResponse> tombs) {
        return new ClanHeritageResponse(clanId, profile.getVersion(), profile.isConfigured(),
                profile.getOriginHistory(), profile.getAncestralHomeland(),
                founder == null ? null : founder.getId(), founder == null ? null : founder.getFullName(),
                profile.getFounderNote(), profile.getAncestralAnniversary(), profile.getSourceNote(), temples, tombs);
    }
}

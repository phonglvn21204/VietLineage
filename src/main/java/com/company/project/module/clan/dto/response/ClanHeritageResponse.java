package com.company.project.module.clan.dto.response;

import com.company.project.module.familytree.entity.GenealogyDate;
import com.company.project.module.location.dto.response.LocationResponse;
import java.util.List;

public record ClanHeritageResponse(Long clanId, long version, boolean configured, String originHistory,
        String ancestralHomeland, Long founderMemberId, String founderName, String founderNote,
        GenealogyDate ancestralAnniversary, String sourceNote,
        List<LocationResponse> ancestralTemples, List<LocationResponse> ancestralTombs) {}

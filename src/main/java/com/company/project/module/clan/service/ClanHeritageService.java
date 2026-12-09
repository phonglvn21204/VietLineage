package com.company.project.module.clan.service;

import com.company.project.module.clan.dto.request.ClanHeritagePatch;
import com.company.project.module.clan.dto.response.ClanHeritageResponse;

public interface ClanHeritageService {
    ClanHeritageResponse get(Long clanId);
    ClanHeritageResponse patch(Long clanId, ClanHeritagePatch request);
}

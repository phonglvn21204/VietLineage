package com.company.project.module.clan.service;

import com.company.project.common.response.PageResponse;
import com.company.project.module.clan.dto.response.AdminClanResponse;
import com.company.project.module.clan.dto.response.AdminClanSummaryResponse;

/**
 * Read-only platform-admin oversight of clans. No mutation endpoint belongs to
 * this interface; ownership changes or suspension require a separate contract.
 */
public interface AdminClanService {

    PageResponse<AdminClanSummaryResponse> clans(int page, int size, String name);

    AdminClanResponse clan(Long id);
}

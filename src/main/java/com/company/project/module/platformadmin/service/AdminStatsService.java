package com.company.project.module.platformadmin.service;

import com.company.project.module.platformadmin.dto.response.AdminStatsResponse;

/** Read-only counts for the platform-admin dashboard. No writes, no locks. */
public interface AdminStatsService {

    AdminStatsResponse overview();
}

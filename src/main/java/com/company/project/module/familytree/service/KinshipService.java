package com.company.project.module.familytree.service;

import com.company.project.module.familytree.dto.response.ClanKinshipResponse;
import com.company.project.module.familytree.dto.response.KinshipResponse;
import com.company.project.module.familytree.enums.KinshipJuniorAddress;
import com.company.project.module.familytree.enums.KinshipMode;
import com.company.project.module.familytree.enums.KinshipVocabulary;
import java.time.LocalDate;

/** Searches all readable family relations; mode is accepted for legacy callers only. */
public interface KinshipService {
    ClanKinshipResponse kinshipInClan(
            Long clanId,
            Long settingsTreeId,
            Long from,
            Long to,
            int maxDepth,
            int maxPaths,
            boolean includeArchived,
            KinshipMode mode,
            LocalDate asOf,
            KinshipVocabulary vocabulary,
            KinshipJuniorAddress juniorAddress);

    ClanKinshipResponse kinshipInClan(
            Long clanId,
            Long settingsTreeId,
            Long from,
            Long to,
            Long linkedClanId,
            int maxDepth,
            int maxPaths,
            boolean includeArchived,
            KinshipMode mode,
            LocalDate asOf,
            KinshipVocabulary vocabulary,
            KinshipJuniorAddress juniorAddress);

    KinshipResponse kinship(
            Long treeId,
            Long from,
            Long to,
            int maxDepth,
            int maxPaths,
            boolean includeArchived,
            KinshipMode mode,
            LocalDate asOf,
            KinshipVocabulary vocabulary,
            KinshipJuniorAddress juniorAddress);
}

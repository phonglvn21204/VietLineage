package com.company.project.module.familytree.service;

import com.company.project.module.familytree.dto.response.KinshipResponse;
import com.company.project.module.familytree.enums.KinshipJuniorAddress;
import com.company.project.module.familytree.enums.KinshipMode;
import com.company.project.module.familytree.enums.KinshipVocabulary;

import java.time.LocalDate;

public interface KinshipService {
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

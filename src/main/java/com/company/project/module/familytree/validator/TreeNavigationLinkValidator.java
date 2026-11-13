package com.company.project.module.familytree.validator;

import com.company.project.module.familytree.exception.GenealogyException;
import java.util.List;
import org.springframework.http.HttpStatus;

public final class TreeNavigationLinkValidator {
    private TreeNavigationLinkValidator() {}

    public static void invitation(Long memberId, String label, int expiresInDays) {
        if (memberId == null || memberId <= 0 || label == null || label.isBlank() || label.length() > 80
                || expiresInDays < 1 || expiresInDays > 30) {
            throw invalid();
        }
    }

    public static void acceptance(Long treeId, Long focusId) {
        if (treeId == null || treeId <= 0 || focusId == null || focusId <= 0) {
            throw invalid();
        }
    }

    public static void memberIds(List<Long> ids) {
        if (ids == null || ids.isEmpty() || ids.size() > 1000
                || ids.stream().anyMatch(id -> id == null || id <= 0)) {
            throw invalid();
        }
    }

    public static boolean code(String code) {
        return code != null && code.matches("TNL-[A-F0-9]{32}");
    }

    private static GenealogyException invalid() {
        return new GenealogyException("INVALID_TREE_NAVIGATION_LINK", "Invalid tree navigation link",
                HttpStatus.BAD_REQUEST);
    }
}

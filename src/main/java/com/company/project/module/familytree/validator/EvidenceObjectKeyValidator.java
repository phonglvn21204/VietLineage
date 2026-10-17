package com.company.project.module.familytree.validator;

import com.company.project.common.exception.BadRequestException;

import java.util.regex.Pattern;

/** Validates private evidence object keys against the server-generated key scheme. */
public final class EvidenceObjectKeyValidator {
    private static final Pattern KEY =
            Pattern.compile("evidence(-pending)?/[0-9]+/[0-9a-f-]{36}\\.(pdf|jpg|png|webp)");

    private EvidenceObjectKeyValidator() {}

    public static void checkKey(String key) {
        if (key == null || !KEY.matcher(key).matches()) {
            throw new BadRequestException("Invalid private object key");
        }
    }

    public static void requirePendingKey(String key) {
        if (!key.startsWith("evidence-pending/")) {
            throw new BadRequestException("Only pending keys can receive an upload");
        }
    }

    public static void requireSealedKey(String key) {
        if (!key.startsWith("evidence/")) {
            throw new BadRequestException("Pending files cannot be downloaded");
        }
    }

    public static void checkEvidenceId(Long id) {
        if (id == null || id < 1) {
            throw new BadRequestException("Invalid evidence ID");
        }
    }
}

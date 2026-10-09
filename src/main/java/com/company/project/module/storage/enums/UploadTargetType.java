package com.company.project.module.storage.enums;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

/**
 * Supported target domains for presigned uploads in VietLineage.
 */
@Getter
@RequiredArgsConstructor
public enum UploadTargetType {
    USER_AVATAR(5 * 1024 * 1024L, "avatars/users"),
    CLAN_AVATAR(5 * 1024 * 1024L, "avatars/clans"),
    FAMILY_MEMBER_AVATAR(5 * 1024 * 1024L, "avatars/members"),
    MEDIA_ASSET(20 * 1024 * 1024L, "media"),
    DOCUMENT_EVIDENCE(25 * 1024 * 1024L, "documents");

    private final long maxSizeBytes;
    private final String folderPrefix;
}


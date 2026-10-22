package com.company.project.module.website.support;

import com.company.project.module.website.dto.request.CreateAccessCodeRequest;
import com.company.project.module.website.entity.AccessCode;
import com.company.project.module.website.entity.ClanWebsite;
import com.company.project.module.website.entity.Post;
import com.company.project.module.website.enums.WebsiteVisibility;
import com.company.project.module.website.model.LocalSharingScope;
import com.company.project.module.website.model.LocalGrantReview;
import java.time.Instant;

public interface WebsiteSharingPolicy {
    void requireApproved();
    byte[] limiterSecret();

    default boolean publicDisabled() {
        return false;
    }

    default void requireAudience(ClanWebsite website, WebsiteVisibility audience, String title, String description) {
        requireApproved();
    }

    default void requireWebsitePublication(ClanWebsite website) {
        requireApproved();
    }

    default void requirePostPublication(Post post) {
        requireApproved();
    }

    default void requireCode(ClanWebsite website, Instant now, CreateAccessCodeRequest request) {
        requireApproved();
    }

    default void requireExchange(ClanWebsite website, AccessCode code) {
        requireApproved();
    }

    default LocalSharingScope localScope(String slug) {
        return null;
    }

    default boolean acceptsLocalGrant(LocalGrantReview grant) {
        return true;
    }
}

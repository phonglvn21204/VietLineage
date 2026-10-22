package com.company.project.module.website.support;

import com.company.project.module.website.exception.WebsiteException;
import org.springframework.stereotype.Component;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;

@Component
@ConditionalOnProperty(name = "app.website.sharing.enabled", havingValue = "false", matchIfMissing = true)
public class UnapprovedWebsiteSharingPolicy implements WebsiteSharingPolicy {
    @Override
    public void requireApproved() {
        throw WebsiteException.unavailable();
    }

    @Override
    public byte[] limiterSecret() {
        throw WebsiteException.unavailable();
    }
}

package com.company.project.module.website.support;

import com.company.project.module.website.exception.WebsiteException;
import org.springframework.stereotype.Component;

@Component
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

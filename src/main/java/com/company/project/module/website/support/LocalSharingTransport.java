package com.company.project.module.website.support;

/** Retains the loopback restriction of the local verification launcher. */
public final class LocalSharingTransport extends WebsiteRequestLimits {
    @Override
    protected boolean acceptsPeer(String peer) {
        return "127.0.0.1".equals(peer);
    }
}
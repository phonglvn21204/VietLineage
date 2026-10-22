package com.company.project.module.website.support;

import com.company.project.module.website.entity.ClanWebsite;
import com.company.project.module.website.entity.Post;
import com.company.project.module.website.enums.WebsiteVisibility;
import com.company.project.module.website.exception.WebsiteException;
import jakarta.annotation.PreDestroy;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.Base64;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/** Deployment policy; owner publication acknowledgement and current ACL remain mandatory. */
@Component
@ConditionalOnProperty(name = "app.website.sharing.enabled", havingValue = "true")
public final class ConfiguredWebsiteSharingPolicy implements WebsiteSharingPolicy, AutoCloseable {
    private final byte[] key;
    private final boolean publicEnabled;
    private volatile boolean closed;

    public ConfiguredWebsiteSharingPolicy(
            @Value("${app.website.sharing.limiter-key:}") String encodedKey,
            @Value("${app.website.sharing.public-enabled:false}") boolean publicEnabled,
            @Value("${app.jwt.secret:}") String jwtSecret,
            @Value("${app.otp.pepper:}") String otpPepper) {
        byte[] decoded;
        try {
            decoded = Base64.getDecoder().decode(encodedKey);
        } catch (IllegalArgumentException ex) {
            throw new IllegalStateException("Website sharing requires an independent Base64 key of at least 32 bytes");
        }
        if (decoded.length < 32 || sameKey(decoded, encodedKey, jwtSecret) || sameKey(decoded, encodedKey, otpPepper)) {
            throw new IllegalStateException("Website sharing requires an independent Base64 key of at least 32 bytes");
        }
        this.key = decoded;
        this.publicEnabled = publicEnabled;
    }

    private static boolean sameKey(byte[] decoded, String encoded, String other) {
        if (encoded.equals(other) || MessageDigest.isEqual(decoded, other.getBytes(StandardCharsets.UTF_8))) {
            return true;
        }
        try {
            return MessageDigest.isEqual(decoded, Base64.getDecoder().decode(other));
        } catch (IllegalArgumentException ignored) {
            return false;
        }
    }

    @Override
    public void requireApproved() {
        if (closed) {
            throw WebsiteException.unavailable();
        }
    }

    @Override
    public synchronized byte[] limiterSecret() {
        requireApproved();
        return key.clone();
    }

    @Override
    public boolean publicDisabled() {
        requireApproved();
        return !publicEnabled;
    }

    @Override
    public void requireAudience(ClanWebsite website, WebsiteVisibility audience, String title, String description) {
        requireApproved();
        if (audience != WebsiteVisibility.PROTECTED && !(publicEnabled && audience == WebsiteVisibility.PUBLIC)) {
            throw WebsiteException.unavailable();
        }
    }

    @Override
    public void requireWebsitePublication(ClanWebsite website) {
        requireAudience(website, website.getVisibility(), website.getTitle(), website.getDescription());
    }

    @Override
    public void requirePostPublication(Post post) {
        requireWebsitePublication(post.getWebsite());
    }

    @Override
    @PreDestroy
    public synchronized void close() {
        closed = true;
        Arrays.fill(key, (byte) 0);
    }
}

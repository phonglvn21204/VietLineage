package com.company.project.module.profileshare.support;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.Base64;

/** Signed, purpose-bound link to a member already selected for a guest website. */
@Component
public class GuestProfileToken {
    private final byte[] key;

    public GuestProfileToken(@Value("${app.jwt.secret}") String secret) {
        this.key = secret.getBytes(StandardCharsets.UTF_8);
    }

    public String issue(long treeId, long memberId, long audienceEpoch) {
        byte[] value = new byte[32];
        ByteBuffer data = ByteBuffer.wrap(value);
        data.put((byte) 0x47).putLong(treeId).putLong(memberId).putInt(Math.toIntExact(audienceEpoch));
        System.arraycopy(signature(value), 0, value, 21, 11);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(value);
    }

    public Claims read(String token) {
        if (token == null || !token.matches("[A-Za-z0-9_-]{43}")) return null;
        try {
            byte[] value = Base64.getUrlDecoder().decode(token);
            if (value.length != 32 || value[0] != 0x47
                    || !MessageDigest.isEqual(Arrays.copyOfRange(value, 21, 32),
                            Arrays.copyOf(signature(value), 11))) return null;
            ByteBuffer data = ByteBuffer.wrap(value);
            data.get();
            long treeId = data.getLong();
            long memberId = data.getLong();
            int audienceEpoch = data.getInt();
            return treeId > 0 && memberId > 0 && audienceEpoch >= 0
                    ? new Claims(treeId, memberId, audienceEpoch) : null;
        } catch (IllegalArgumentException ex) {
            return null;
        }
    }

    private byte[] signature(byte[] value) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(key, "HmacSHA256"));
            mac.update("vietlineage-guest-profile-v1".getBytes(StandardCharsets.US_ASCII));
            mac.update(value, 0, 21);
            return mac.doFinal();
        } catch (GeneralSecurityException ex) {
            throw new IllegalStateException("Cannot sign guest profile", ex);
        }
    }

    public record Claims(long treeId, long memberId, int audienceEpoch) {}
}

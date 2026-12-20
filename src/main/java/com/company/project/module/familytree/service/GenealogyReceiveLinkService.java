package com.company.project.module.familytree.service;

import com.company.project.module.clan.service.ClanAuthorization;
import com.company.project.common.exception.BusinessException;
import org.springframework.http.HttpStatus;
import com.company.project.module.familytree.support.GenealogyImportAccess;
import com.company.project.module.user.enums.UserStatus;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.Base64;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional
public class GenealogyReceiveLinkService {
    private final ClanAuthorization caller;
    private final GenealogyImportAccess access;
    private final byte[] secret;

    public GenealogyReceiveLinkService(ClanAuthorization caller, GenealogyImportAccess access,
            @Value("${app.jwt.secret}") String secret) {
        this.caller = caller;
        this.access = access;
        this.secret = secret.getBytes(StandardCharsets.UTF_8);
    }

    public record Link(String token, Instant expiresAt) { }
    public record Recipient(Long clanId, String name, String code, Instant expiresAt) { }

    public Link issue(Long clanId) {
        access.lock(clanId, clanId);
        var clan = access.clan(clanId);
        caller.requireOwner(clan);
        Instant expires = Instant.now().plusSeconds(7 * 86400);
        String payload = clanId + ":" + clan.getOwner().getId() + ":" + clan.getOwnershipVersion()
                + ":" + expires.getEpochSecond();
        String encoded = Base64.getUrlEncoder().withoutPadding()
                .encodeToString(payload.getBytes(StandardCharsets.UTF_8));
        return new Link(encoded + "." + sign(encoded), expires);
    }

    public Recipient resolve(Long sourceClanId, String token) {
        if (token == null || token.length() > 512) throw receiveError("INVALID");
        try {
            String[] parts = token.split("\\.", -1);
            if (parts.length != 2 || !MessageDigest.isEqual(sign(parts[0]).getBytes(StandardCharsets.UTF_8),
                    parts[1].getBytes(StandardCharsets.UTF_8))) throw receiveError("INVALID");
            String[] payload = new String(Base64.getUrlDecoder().decode(parts[0]), StandardCharsets.UTF_8).split(":");
            if (payload.length != 4) throw receiveError("INVALID");
            long targetId = Long.parseLong(payload[0]);
            Instant expires = Instant.ofEpochSecond(Long.parseLong(payload[3]));
            if (sourceClanId == null) throw receiveError("INVALID");
            if (!expires.isAfter(Instant.now())) throw receiveError("EXPIRED");
            access.lock(sourceClanId, targetId);
            caller.requireOwner(access.clan(sourceClanId));
            if (sourceClanId == targetId) throw receiveError("SAME_CLAN");
            var target = access.clan(targetId);
            if (target.getOwner() == null || target.getOwner().getStatus() != UserStatus.ACTIVE
                    || target.getOwner().getId() != Long.parseLong(payload[1])
                    || target.getOwnershipVersion() != Long.parseLong(payload[2])) throw receiveError("OWNER_CHANGED");
            return new Recipient(targetId, target.getName(), target.getCode(), expires);
        } catch (IllegalArgumentException ex) {
            throw receiveError("INVALID");
        }
    }

    private BusinessException receiveError(String reason) {
        return new BusinessException("RECEIVE_CODE_" + reason, "Receive code could not be resolved", HttpStatus.BAD_REQUEST);
    }

    private String sign(String payload) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret, "HmacSHA256"));
            return Base64.getUrlEncoder().withoutPadding().encodeToString(
                    mac.doFinal(("genealogy-receive-v1:" + payload).getBytes(StandardCharsets.UTF_8)));
        } catch (java.security.GeneralSecurityException ex) {
            throw new IllegalStateException("Receive link signing unavailable", ex);
        }
    }
}

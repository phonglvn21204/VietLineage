package com.company.project.module.auth.entity;

import com.company.project.common.entity.BaseEntity;
import com.company.project.module.user.entity.User;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.time.Instant;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * Server-side refresh token record. Only the SHA-256 hash is stored,
 * never the plaintext token. Rotation revokes the old row on each use.
 *
 * <p>Token family: every row belongs to the login session ({@code familyId})
 * that minted its chain; each successful rotation links the consumed row to
 * its successor ({@code replacedByTokenHash}), so R1 -&gt; R2 -&gt; R3 is
 * traceable. A row that is revoked WITH a successor is a rotated token —
 * presenting it again means reuse and kills the whole family. A row revoked
 * WITHOUT a successor died of another cause (logout, password change/reset,
 * family kill) and stays a plain 401.
 */
@Entity
@Table(name = "refresh_tokens")
@Getter @Setter @Builder
@NoArgsConstructor @AllArgsConstructor
public class RefreshToken extends BaseEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false)
    private User user;

    @Column(name = "token_hash", nullable = false, unique = true, length = 64)
    private String tokenHash;

    @Column(nullable = false, unique = true)
    private String jti;

    /**
     * Login session this row belongs to. Fresh UUID per login; every
     * successor minted by rotation inherits it, so independent logins
     * (devices) never share a family.
     */
    @Column(name = "family_id", nullable = false, length = 36)
    private String familyId;

    /**
     * SHA-256 of the successor token, set only when this row is consumed by
     * a successful rotation. Null means "not rotated" — the revocation (if
     * any) came from logout, password change/reset, or a family kill.
     */
    @Column(name = "replaced_by_token_hash", length = 64)
    private String replacedByTokenHash;

    @Column(name = "expires_at", nullable = false)
    private Instant expiresAt;

    @Column(name = "revoked_at")
    private Instant revokedAt;

    public boolean isRevoked() {
        return revokedAt != null;
    }

    public boolean isExpired() {
        return Instant.now().isAfter(expiresAt);
    }

    /** Consumed by a successful rotation: reuse of this row signals theft. */
    public boolean isRotated() {
        return revokedAt != null && replacedByTokenHash != null;
    }
}


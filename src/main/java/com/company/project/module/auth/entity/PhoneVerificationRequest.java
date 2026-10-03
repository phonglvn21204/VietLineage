package com.company.project.module.auth.entity;

import com.company.project.common.entity.BaseEntity;
import com.company.project.module.auth.enums.PhoneVerificationStatus;
import com.company.project.module.user.entity.User;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import java.time.Instant;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * Tracks a pending Twilio Verify SMS OTP request for a specific user.
 * One row per user ({@code user_id} is unique). The row is created/updated
 * when the user requests an OTP and is cleared when verification succeeds.
 *
 * <p>Design principles:
 * <ul>
 *   <li>{@code pendingPhone} is stored server-side so the {@code /verify}
 *       endpoint never trusts the phone from the client.</li>
 *   <li>{@code sentAt} gives a persistent cooldown timer that survives
 *       restarts and works across multiple JVM instances sharing one DB.</li>
 *   <li>{@code sendCount} + {@code windowStart} implement a sliding hourly
 *       cap without a separate history table.</li>
 * </ul>
 */
@Entity
@Table(
    name = "phone_verification_requests",
    uniqueConstraints = @UniqueConstraint(name = "uq_pvr_user_id", columnNames = "user_id")
)
@Getter @Setter @Builder
@NoArgsConstructor @AllArgsConstructor
public class PhoneVerificationRequest extends BaseEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false)
    private User user;

    @Column(name = "request_id", length = 36)
    private String requestId;

    @Builder.Default
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private PhoneVerificationStatus status = PhoneVerificationStatus.RESERVED;

    /**
     * Normalized E.164 phone number awaiting verification (e.g. {@code +84912345678}).
     * Nullable so we can clear the pending state on success without losing
     * rate-limit history.
     */
    @Column(name = "pending_phone", length = 20)
    private String pendingPhone;

    /** Timestamp of the last {@code Verification.creator(...).create()} call. */
    @Column(name = "sent_at", nullable = false)
    private Instant sentAt;

    /**
     * Number of OTP sends within the current hourly window
     * ({@link #windowStart}). Reset when {@code windowStart} is older than
     * 1 hour.
     */
    @Builder.Default
    @Column(name = "send_count", nullable = false)
    private int sendCount = 0;

    /**
     * Start of the current hourly counting window. When
     * {@code Instant.now().isAfter(windowStart + 1 hour)}, the window resets.
     */
    @Column(name = "window_start", nullable = false)
    private Instant windowStart;
}


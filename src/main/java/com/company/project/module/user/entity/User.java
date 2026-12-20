package com.company.project.module.user.entity;

import com.company.project.common.entity.BaseEntity;
import com.company.project.module.audit.entity.AuditLog;
import com.company.project.module.audit.entity.SecurityLog;
import com.company.project.module.clan.entity.ClanCommitteeMembership;
import com.company.project.module.clan.entity.ClanMembership;
import com.company.project.module.donation.entity.Donation;
import com.company.project.module.familytree.entity.ChangeProposal;
import com.company.project.module.familytree.entity.ChangeReview;
import com.company.project.module.familytree.entity.FamilyMember;
import com.company.project.module.familytree.entity.ModificationHistory;
import com.company.project.module.invitation.entity.Invitation;
import com.company.project.module.moderation.entity.Report;
import com.company.project.module.notification.entity.Notification;
import com.company.project.module.notification.entity.NotificationPreference;
import com.company.project.module.subscription.entity.SubscriptionOrder;
import com.company.project.module.user.enums.UserStatus;
import com.company.project.module.user.enums.PlatformRole;
import com.company.project.module.website.entity.AccessLog;
import com.company.project.module.website.entity.Post;
import jakarta.persistence.*;
import lombok.*;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

@Entity
@Table(
        name = "users",
        uniqueConstraints = {
                @UniqueConstraint(name = "uk_users_verified_phone", columnNames = "verified_phone"),
                @UniqueConstraint(name = "uk_users_google_subject", columnNames = "google_subject")
        }
)
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class User extends BaseEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true)
    private String email;

    @Column(nullable = false)
    private String passwordHash;

    /**
     * Stable subject from verified Google ID Token; null for password-only accounts.
     */
    @Column(name = "google_subject", length = 255)
    private String googleSubject;

    /**
     * Whether the account owner proved email ownership. New rows are inserted
     * as {@code false} (see UserServiceImpl); rows predating this column read
     * {@code true} from the DDL default, so historically valid accounts are
     * never locked by the login gate.
     */
    @Column(name = "email_verified", nullable = false, columnDefinition = "boolean default true")
    private boolean emailVerified;

    /**
     * When the current password was set; null for rows created before it existed.
     */
    private Instant passwordChangedAt;

    private Instant lastInteractiveAt;

    private String fullName;

    private String phone;

    /**
     * Whether the account owner has verified ownership of {@link #phone}.
     * New rows and legacy rows both default to {@code false} — an existing phone
     * value is NOT considered verified until Twilio confirms it (Task 9.2).
     * DDL default is false so rows predating this column are also unverified.
     */
    @Column(name = "phone_verified", nullable = false, columnDefinition = "boolean default false")
    private boolean phoneVerified;

    /**
     * Stored separately to enforce a database-level UNIQUE constraint on verified numbers
     * while allowing multiple users to have the same UNVERIFIED phone number.
     * Null if phoneVerified is false.
     */
    @Column(name = "verified_phone", length = 20)
    private String verifiedPhone;

    private String avatarUrl;

    @Enumerated(EnumType.STRING)
    private UserStatus status;

    @Builder.Default
    @Enumerated(EnumType.STRING)
    // Default 'USER' mirrors V13: legacy rows inserted without the column
    // (tc23b-style) must backfill from the DDL default, not fail NOT NULL.
    @Column(nullable = false, length = 32, columnDefinition = "varchar(32) default 'USER'")
    private PlatformRole platformRole = PlatformRole.USER;

    @Builder.Default
    @OneToMany(mappedBy = "user", fetch = FetchType.LAZY)
    private List<ClanMembership> memberships = new ArrayList<>();

    @Builder.Default
    @OneToMany(mappedBy = "inviter", fetch = FetchType.LAZY)
    private List<Invitation> sentInvitations = new ArrayList<>();

    @Builder.Default
    @OneToMany(mappedBy = "user", fetch = FetchType.LAZY)
    private List<FamilyMember> familyMembers = new ArrayList<>();

    @Builder.Default
    @OneToMany(mappedBy = "reporter", fetch = FetchType.LAZY)
    private List<Report> reports = new ArrayList<>();

    @Builder.Default
    @OneToMany(mappedBy = "proposer", fetch = FetchType.LAZY)
    private List<ChangeProposal> proposals = new ArrayList<>();

    @Builder.Default
    @OneToMany(mappedBy = "reviewer", fetch = FetchType.LAZY)
    private List<ChangeReview> reviews = new ArrayList<>();

    @Builder.Default
    @OneToMany(mappedBy = "actor", fetch = FetchType.LAZY)
    private List<ModificationHistory> modificationHistories = new ArrayList<>();

    @Builder.Default
    @OneToMany(mappedBy = "author", fetch = FetchType.LAZY)
    private List<Post> posts = new ArrayList<>();

    @Builder.Default
    @OneToMany(mappedBy = "user", fetch = FetchType.LAZY)
    private List<NotificationPreference> notificationPreferences = new ArrayList<>();

    @Builder.Default
    @OneToMany(mappedBy = "user", fetch = FetchType.LAZY)
    private List<Notification> notifications = new ArrayList<>();

    @Builder.Default
    @OneToMany(mappedBy = "buyer", fetch = FetchType.LAZY)
    private List<SubscriptionOrder> orders = new ArrayList<>();

    @Builder.Default
    @OneToMany(mappedBy = "donor", fetch = FetchType.LAZY)
    private List<Donation> donations = new ArrayList<>();

    @Builder.Default
    @OneToMany(mappedBy = "user", fetch = FetchType.LAZY)
    private List<SecurityLog> securityLogs = new ArrayList<>();

    @Builder.Default
    @OneToMany(mappedBy = "user", fetch = FetchType.LAZY)
    private List<AccessLog> accessLogs = new ArrayList<>();

    @Builder.Default
    @OneToMany(mappedBy = "actor", fetch = FetchType.LAZY)
    private List<AuditLog> auditLogs = new ArrayList<>();

    @Builder.Default
    @OneToMany(mappedBy = "user", fetch = FetchType.LAZY)
    private List<ClanCommitteeMembership> committeeMemberships = new ArrayList<>();

    @Builder.Default
    @OneToMany(mappedBy = "invitee", fetch = FetchType.LAZY)
    private List<Invitation> receivedInvitations = new ArrayList<>();
}


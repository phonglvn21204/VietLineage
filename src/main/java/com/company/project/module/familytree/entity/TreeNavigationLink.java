package com.company.project.module.familytree.entity;

import com.company.project.common.entity.BaseEntity;
import com.company.project.module.clan.entity.Clan;
import com.company.project.module.familytree.enums.TreeNavigationStatus;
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
import jakarta.persistence.Version;
import java.time.Instant;
import lombok.Getter;
import lombok.Setter;

@Entity
@Table(name = "tree_navigation_links")
@Getter
@Setter
public class TreeNavigationLink extends BaseEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Version
    private long version;

    @Column(name = "code_hash", nullable = false, unique = true, length = 64)
    private String codeHash;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "source_clan_id", nullable = false)
    private Clan sourceClan;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "source_member_id", nullable = false)
    private FamilyMember sourceMember;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "target_clan_id")
    private Clan targetClan;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "target_tree_id")
    private FamilyTree targetTree;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "target_focus_member_id")
    private FamilyMember targetFocusMember;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "approved_by_user_id")
    private User approvedBy;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private TreeNavigationStatus status;

    @Column(nullable = false, length = 80)
    private String label;

    @Column(name = "expires_at", nullable = false)
    private Instant expiresAt;

    private Instant approvedAt;
    private Instant revokedAt;
}

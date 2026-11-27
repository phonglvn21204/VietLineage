package com.company.project.module.profileshare.entity;

import com.company.project.common.entity.BaseEntity;
import com.company.project.module.familytree.entity.FamilyMember;
import com.company.project.module.familytree.entity.MemberAccountLink;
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
import jakarta.persistence.UniqueConstraint;
import jakarta.persistence.Version;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import java.time.Instant;

@Entity
@Table(name = "profile_shares", uniqueConstraints = {
        @UniqueConstraint(name = "uk_profile_share_member", columnNames = "member_id"),
        @UniqueConstraint(name = "uk_profile_share_user", columnNames = "user_id"),
        @UniqueConstraint(name = "uk_profile_share_token", columnNames = "token_hash")})
@Getter
@Setter
@NoArgsConstructor
public class ProfileShare extends BaseEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Version
    @Column(nullable = false)
    private long version;
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "member_id")
    private FamilyMember member;
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "user_id")
    private User user;
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "created_by_id", nullable = false)
    private User createdBy;
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "account_link_id")
    private MemberAccountLink accountLink;
    private Long memberVersion;
    @Column(length = 64)
    private String tokenHash;
    @Column(nullable = false, length = 256)
    private String selectedFields;
    private Instant expiresAt;
    @Column(nullable = false)
    private boolean consentConfirmed;
}

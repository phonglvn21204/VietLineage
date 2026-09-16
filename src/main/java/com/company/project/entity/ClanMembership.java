package com.company.project.entity;

import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDateTime;
import com.company.project.entity.enums.MembershipStatus;

@Entity
@Table(name = "clan_memberships",
        uniqueConstraints = @UniqueConstraint(name = "uk_clan_memberships_user_clan", columnNames = {"user_id", "clan_id"}))
@Getter @Setter @Builder
@NoArgsConstructor @AllArgsConstructor
public class ClanMembership extends BaseEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "user_id", nullable = false)
    private User user;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "clan_id", nullable = false)
    private Clan clan;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "role_id")
    private ClanRole role;

    @Enumerated(EnumType.STRING)
    private MembershipStatus status;

    private LocalDateTime joinedAt;
}

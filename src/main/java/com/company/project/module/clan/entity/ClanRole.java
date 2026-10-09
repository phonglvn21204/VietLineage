package com.company.project.module.clan.entity;

import com.company.project.common.entity.BaseEntity;
import com.company.project.module.clan.enums.ClanRoleType;
import jakarta.persistence.*;
import lombok.*;

import java.util.ArrayList;
import java.util.List;

@Entity
@Table(name = "clan_roles",
        uniqueConstraints = @UniqueConstraint(name = "uk_clan_roles_clan_code", columnNames = {"clan_id", "code"}))
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ClanRole extends BaseEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "clan_id", nullable = false)
    private Clan clan;

    @Column(nullable = false)
    private String name;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private ClanRoleType code;

    private String description;

    @Builder.Default
    @OneToMany(mappedBy = "role", fetch = FetchType.LAZY)
    private List<ClanMembership> memberships = new ArrayList<>();
}


package com.company.project.module.familytree.entity;

import com.company.project.common.entity.BaseEntity;
import com.company.project.module.clan.entity.Clan;
import com.company.project.module.familytree.enums.ClanSharingGrantStatus;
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
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "clan_sharing_grants")
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ClanSharingGrant extends BaseEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "granter_clan_id", nullable = false)
    private Clan granterClan;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "grantee_clan_id", nullable = false)
    private Clan granteeClan;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "link_request_id", nullable = false)
    private GenealogyLinkRequest linkRequest;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 32)
    private ClanSharingGrantStatus status;

    @Column(name = "revision", nullable = false)
    @Builder.Default
    private long revision = 1L;
}

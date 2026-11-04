package com.company.project.module.familytree.entity;

import com.company.project.common.entity.BaseEntity;
import com.company.project.module.clan.entity.Clan;
import com.company.project.module.familytree.enums.GenealogyLinkStatus;
import com.company.project.module.familytree.enums.ParentRole;
import com.company.project.module.familytree.enums.ParentageKind;
import com.company.project.module.familytree.enums.RelationshipType;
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
import java.time.LocalDateTime;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "genealogy_link_requests")
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class GenealogyLinkRequest extends BaseEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "source_clan_id", nullable = false)
    private Clan sourceClan;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "target_clan_id", nullable = false)
    private Clan targetClan;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "source_member_id", nullable = false)
    private FamilyMember sourceMember;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "target_member_id", nullable = false)
    private FamilyMember targetMember;

    @Enumerated(EnumType.STRING)
    @Column(name = "relationship_type", nullable = false, length = 32)
    private RelationshipType relationshipType;

    @Enumerated(EnumType.STRING)
    @Column(name = "parent_role", length = 32)
    private ParentRole parentRole;

    @Enumerated(EnumType.STRING)
    @Column(name = "parentage_kind", length = 32)
    private ParentageKind parentageKind;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 32)
    private GenealogyLinkStatus status;

    @Column(name = "revision", nullable = false)
    @Builder.Default
    private long revision = 1L;

    @Column(name = "note", columnDefinition = "text")
    private String note;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "proposed_by", nullable = false)
    private User proposedBy;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "decided_by")
    private User decidedBy;

    @Column(name = "proposed_at", nullable = false)
    private LocalDateTime proposedAt;

    @Column(name = "decided_at")
    private LocalDateTime decidedAt;
}

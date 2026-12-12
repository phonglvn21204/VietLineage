package com.company.project.module.familytree.entity;

import com.company.project.common.entity.BaseEntity;
import com.company.project.module.familytree.enums.GenealogyVisibility;
import com.company.project.module.familytree.enums.ParentRole;
import com.company.project.module.familytree.enums.ParentageKind;
import com.company.project.module.familytree.enums.PartnershipState;
import com.company.project.module.familytree.enums.RelationshipStatus;
import com.company.project.module.familytree.enums.RelationshipType;

import jakarta.persistence.AttributeOverride;
import jakarta.persistence.AttributeOverrides;
import jakarta.persistence.Column;
import jakarta.persistence.Embedded;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import jakarta.persistence.Version;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import org.hibernate.annotations.Check;
import org.hibernate.annotations.ColumnDefault;

@Entity
@Table(
        name = "family_relationships",
        indexes = {
            @Index(name = "idx_relationship_tree_status", columnList = "family_tree_id,status"),
            @Index(name = "idx_relationship_scope_from", columnList = "family_tree_id,from_member_id,status,relationship_type,id"),
            @Index(name = "idx_relationship_scope_to", columnList = "family_tree_id,to_member_id,status,relationship_type,id")
        },
        uniqueConstraints =
                @UniqueConstraint(
                        name = "uk_relationship_canonical",
                        columnNames = {"family_tree_id", "canonical_key"}))
@Check(constraints = "status <> 'ACCEPTED' OR from_member_id <> to_member_id")
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class FamilyRelationship extends BaseEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Version
    @Column(nullable = false)
    @ColumnDefault("0")
    @Builder.Default
    private long version = 0;

    // Nullable for legacy rows: the inventory must resolve their tree before acceptance.
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "family_tree_id")
    private FamilyTree familyTree;

    @Enumerated(EnumType.STRING)
    private ParentageKind parentageKind;

    @Enumerated(EnumType.STRING)
    private ParentRole parentRole;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    @ColumnDefault("'DISPUTED'")
    @Builder.Default
    private RelationshipStatus status = RelationshipStatus.PROPOSED;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    @ColumnDefault("'RESTRICTED'")
    @Builder.Default
    private GenealogyVisibility visibility = GenealogyVisibility.MEMBERS_ONLY;

    @Enumerated(EnumType.STRING)
    private PartnershipState partnershipState;

    @Column(length = 2000)
    private String sourceNote;

    /** Owner attestation of an event that already occurred; never inferred from dates. */
    @Column(length = 2000)
    private String historicalRecordReason;

    @Column(length = 255)
    private String canonicalKey;

    @Column(length = 100)
    private String episode;

    @Embedded
    @AttributeOverrides({
        @AttributeOverride(name = "calendar", column = @Column(name = "valid_from_calendar")),
        @AttributeOverride(name = "precision", column = @Column(name = "valid_from_precision")),
        @AttributeOverride(name = "qualifier", column = @Column(name = "valid_from_qualifier")),
        @AttributeOverride(name = "year", column = @Column(name = "valid_from_year")),
        @AttributeOverride(name = "month", column = @Column(name = "valid_from_month")),
        @AttributeOverride(name = "day", column = @Column(name = "valid_from_day")),
        @AttributeOverride(name = "leapMonth", column = @Column(name = "valid_from_leap_month")),
        @AttributeOverride(name = "rangeStart", column = @Column(name = "valid_from_range_start")),
        @AttributeOverride(name = "rangeEnd", column = @Column(name = "valid_from_range_end")),
        @AttributeOverride(name = "rawText", column = @Column(name = "valid_from_raw_text"))
    })
    private GenealogyDate validFrom;

    @Embedded
    @AttributeOverrides({
        @AttributeOverride(name = "calendar", column = @Column(name = "valid_until_calendar")),
        @AttributeOverride(name = "precision", column = @Column(name = "valid_until_precision")),
        @AttributeOverride(name = "qualifier", column = @Column(name = "valid_until_qualifier")),
        @AttributeOverride(name = "year", column = @Column(name = "valid_until_year")),
        @AttributeOverride(name = "month", column = @Column(name = "valid_until_month")),
        @AttributeOverride(name = "day", column = @Column(name = "valid_until_day")),
        @AttributeOverride(name = "leapMonth", column = @Column(name = "valid_until_leap_month")),
        @AttributeOverride(name = "rangeStart", column = @Column(name = "valid_until_range_start")),
        @AttributeOverride(name = "rangeEnd", column = @Column(name = "valid_until_range_end")),
        @AttributeOverride(name = "rawText", column = @Column(name = "valid_until_raw_text"))
    })
    private GenealogyDate validUntil;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "from_member_id", nullable = false)
    private FamilyMember fromMember;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "to_member_id", nullable = false)
    private FamilyMember toMember;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private RelationshipType relationshipType;

    private String description;
    private Integer assertedGenerations;
}

package com.company.project.module.familytree.entity;

import com.company.project.common.entity.BaseEntity;
import com.company.project.module.familytree.enums.RelationshipType;
import jakarta.persistence.*;
import lombok.*;

@Entity
@Table(name = "family_relationships")
@Getter @Setter @Builder
@NoArgsConstructor @AllArgsConstructor
public class FamilyRelationship extends BaseEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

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
}


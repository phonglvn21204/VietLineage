package com.company.project.module.familytree.entity;

import com.company.project.common.entity.BaseEntity;
import com.company.project.module.familytree.enums.DuplicateStatus;
import com.company.project.module.user.entity.User;
import jakarta.persistence.*;
import lombok.*;

@Entity
@Table(name = "duplicate_suggestions")
@Getter @Setter @Builder
@NoArgsConstructor @AllArgsConstructor
public class DuplicateSuggestion extends BaseEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "source_member_id", nullable = false)
    private FamilyMember sourceMember;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "duplicate_member_id", nullable = false)
    private FamilyMember duplicateMember;

    private Double confidenceScore;

    @Enumerated(EnumType.STRING)
    private DuplicateStatus status;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "reviewer_id")
    private User reviewer;

    private String note;
}


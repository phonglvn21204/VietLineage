package com.company.project.module.familytree.entity;

import com.company.project.common.entity.BaseEntity;
import com.company.project.module.familytree.enums.DuplicateStatus;
import com.company.project.module.familytree.enums.DuplicateReviewOrigin;
import com.company.project.module.user.entity.User;

import jakarta.persistence.Entity;
import jakarta.persistence.Column;
import jakarta.persistence.ForeignKey;
import jakarta.persistence.Index;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import jakarta.persistence.Version;

import org.hibernate.annotations.Check;
import org.hibernate.annotations.ColumnDefault;

import java.time.Instant;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "duplicate_suggestions",
        uniqueConstraints = @UniqueConstraint(name = "uk_duplicate_review_pair",
                columnNames = {"family_tree_id", "source_member_id", "duplicate_member_id"}),
        indexes = {
            @Index(name = "idx_duplicate_review_tree_status_id", columnList = "family_tree_id,status,id"),
            @Index(name = "idx_duplicate_review_candidate", columnList = "family_tree_id,duplicate_member_id,id")
        })
@Check(constraints = """
        version >= 0 AND record_origin IN ('LEGACY_UNRECONCILED','MVP') AND (
          (record_origin='LEGACY_UNRECONCILED' AND family_tree_id IS NULL
           AND observed_tree_version IS NULL AND observed_source_version IS NULL
           AND observed_duplicate_version IS NULL AND detection_method IS NULL
           AND context_key IS NULL AND reviewed_at IS NULL)
          OR (record_origin='MVP' AND family_tree_id IS NOT NULL
           AND source_member_id < duplicate_member_id AND reviewer_id IS NOT NULL
           AND status IS NOT NULL AND status IN ('PENDING','CONFIRMED','REJECTED')
           AND observed_tree_version IS NOT NULL AND observed_tree_version >= 0
           AND observed_source_version IS NOT NULL AND observed_source_version >= 0
           AND observed_duplicate_version IS NOT NULL AND observed_duplicate_version >= 0
           AND detection_method IS NOT NULL AND detection_method='EXACT_NORMALIZED_NAME_CONTEXT_V1'
           AND context_key IS NOT NULL AND regexp_like(context_key,'^[0-9a-f]{64}$')
           AND reviewed_at IS NOT NULL AND note IS NULL AND confidence_score IS NULL))
        """)
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class DuplicateSuggestion extends BaseEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Version
    @Column(nullable = false)
    @ColumnDefault("0")
    @Builder.Default
    private long version = 0;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 32)
    @ColumnDefault("'LEGACY_UNRECONCILED'")
    @Builder.Default
    private DuplicateReviewOrigin recordOrigin = DuplicateReviewOrigin.LEGACY_UNRECONCILED;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "family_tree_id", foreignKey = @ForeignKey(name = "fk_duplicate_review_tree"))
    private FamilyTree familyTree;

    private Long observedTreeVersion;
    private Long observedSourceVersion;
    private Long observedDuplicateVersion;

    @Column(length = 64)
    private String detectionMethod;

    @Column(length = 64)
    private String contextKey;

    private Instant reviewedAt;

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

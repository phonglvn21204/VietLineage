package com.company.project.module.familytree.entity;

import com.company.project.common.entity.BaseEntity;
import com.company.project.module.familytree.enums.ReviewDecision;
import com.company.project.module.user.entity.User;
import jakarta.persistence.*;
import lombok.*;

@Entity
@Table(name = "change_reviews")
@Getter @Setter @Builder
@NoArgsConstructor @AllArgsConstructor
public class ChangeReview extends BaseEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "proposal_id", nullable = false)
    private ChangeProposal proposal;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "reviewer_id", nullable = false)
    private User reviewer;

    @Enumerated(EnumType.STRING)
    private ReviewDecision decision;

    @Column(columnDefinition = "TEXT")
    private String comment;
}


package com.company.project.entity;

import jakarta.persistence.*;
import lombok.*;
import com.company.project.entity.enums.ReviewDecision;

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

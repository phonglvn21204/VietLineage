package com.company.project.entity;

import jakarta.persistence.*;
import lombok.*;

import java.util.ArrayList;
import java.util.List;
import com.company.project.entity.enums.ChangeProposalStatus;

@Entity
@Table(name = "change_proposals")
@Getter @Setter @Builder
@NoArgsConstructor @AllArgsConstructor
public class ChangeProposal extends BaseEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "proposer_id", nullable = false)
    private User proposer;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "family_tree_id", nullable = false)
    private FamilyTree familyTree;

    @Column(nullable = false)
    private String title;

    @Column(columnDefinition = "TEXT")
    private String description;

    @Column(columnDefinition = "TEXT")
    private String payloadJson;

    @Enumerated(EnumType.STRING)
    private ChangeProposalStatus status;

    @Builder.Default
    @OneToMany(mappedBy = "proposal", fetch = FetchType.LAZY)
    private List<ChangeReview> reviews = new ArrayList<>();
}

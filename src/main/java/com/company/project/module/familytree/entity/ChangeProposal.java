package com.company.project.module.familytree.entity;

import com.company.project.common.entity.BaseEntity;
import com.company.project.module.familytree.enums.ChangeProposalStatus;
import com.company.project.module.user.entity.User;
import jakarta.persistence.*;
import java.util.ArrayList;
import java.util.List;
import lombok.*;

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


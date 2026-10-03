package com.company.project.module.familytree.entity;

import com.company.project.common.entity.BaseEntity;
import com.company.project.module.clan.entity.Clan;
import jakarta.persistence.*;
import java.util.ArrayList;
import java.util.List;
import lombok.*;

@Entity
@Table(name = "family_trees")
@Getter @Setter @Builder
@NoArgsConstructor @AllArgsConstructor
public class FamilyTree extends BaseEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "clan_id", nullable = false)
    private Clan clan;

    @Column(nullable = false)
    private String name;

    @Column(columnDefinition = "TEXT")
    private String description;

    private String avatarUrl;

    @Builder.Default
    @OneToMany(mappedBy = "familyTree", fetch = FetchType.LAZY)
    private List<FamilyMember> members = new ArrayList<>();

    @Builder.Default
    @OneToMany(mappedBy = "familyTree", fetch = FetchType.LAZY)
    private List<ChangeProposal> proposals = new ArrayList<>();

    @Builder.Default
    @OneToMany(mappedBy = "familyTree", fetch = FetchType.LAZY)
    private List<ModificationHistory> histories = new ArrayList<>();
}


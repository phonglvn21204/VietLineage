package com.company.project.module.familytree.entity;

import com.company.project.common.entity.BaseEntity;
import com.company.project.module.clan.entity.Clan;
import com.company.project.module.familytree.enums.AnniversaryDay30Policy;
import com.company.project.module.familytree.enums.AnniversaryLeapPolicy;
import com.company.project.module.familytree.enums.KinshipJuniorAddress;
import com.company.project.module.familytree.enums.KinshipPolicy;
import com.company.project.module.familytree.enums.KinshipTerm;
import com.company.project.module.familytree.enums.KinshipVocabulary;

import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.ForeignKey;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.MapKeyColumn;
import jakarta.persistence.MapKeyEnumerated;
import jakarta.persistence.OneToMany;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import org.hibernate.annotations.ColumnDefault;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

@Entity
@Table(name = "family_trees")
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class FamilyTree extends BaseEntity {
    @Builder.Default
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, columnDefinition = "varchar(255) default 'UNSPECIFIED'")
    private AnniversaryLeapPolicy anniversaryLeapPolicy = AnniversaryLeapPolicy.UNSPECIFIED;

    @Builder.Default
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, columnDefinition = "varchar(255) default 'UNSPECIFIED'")
    private AnniversaryDay30Policy anniversaryDay30Policy = AnniversaryDay30Policy.UNSPECIFIED;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Version
    @Column(nullable = false)
    @ColumnDefault("0")
    @Builder.Default
    private long version = 0;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    @ColumnDefault("'PARENT_ORDER'")
    @Builder.Default
    private KinshipPolicy kinshipPolicy = KinshipPolicy.PARENT_ORDER;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 32)
    @ColumnDefault("'NORTHERN'")
    @Builder.Default
    private KinshipVocabulary kinshipVocabulary = KinshipVocabulary.NORTHERN;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    @ColumnDefault("'CHAU'")
    @Builder.Default
    private KinshipJuniorAddress kinshipJuniorAddress = KinshipJuniorAddress.CHAU;

    @ElementCollection
    @CollectionTable(
            name = "family_tree_kinship_terms",
            joinColumns = @JoinColumn(name = "tree_id", nullable = false),
            foreignKey = @ForeignKey(name = "fk_family_tree_kinship_terms_tree"))
    @MapKeyEnumerated(EnumType.STRING)
    @MapKeyColumn(name = "term_code", nullable = false, length = 64)
    @Column(name = "label", nullable = false, length = 40)
    @Builder.Default
    private Map<KinshipTerm, String> kinshipTermOverrides = new EnumMap<>(KinshipTerm.class);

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

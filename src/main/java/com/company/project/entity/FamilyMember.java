package com.company.project.entity;

import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import com.company.project.entity.enums.Gender;

@Entity
@Table(name = "family_members")
@Getter @Setter @Builder
@NoArgsConstructor @AllArgsConstructor
public class FamilyMember extends BaseEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "family_tree_id", nullable = false)
    private FamilyTree familyTree;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "user_id")
    private User user;

    @Column(nullable = false)
    private String fullName;

    @Enumerated(EnumType.STRING)
    private Gender gender;

    private LocalDate dateOfBirth;

    private LocalDate dateOfDeath;

    @Column(columnDefinition = "TEXT")
    private String biography;

    private String hometown;

    private String avatarUrl;

    private Integer generationLevel;

    @Builder.Default
    @OneToMany(mappedBy = "familyMember", fetch = FetchType.LAZY)
    private List<SourceEvidence> evidences = new ArrayList<>();

    @Builder.Default
    @OneToMany(mappedBy = "fromMember", fetch = FetchType.LAZY)
    private List<FamilyRelationship> outgoingRelationships = new ArrayList<>();

    @Builder.Default
    @OneToMany(mappedBy = "toMember", fetch = FetchType.LAZY)
    private List<FamilyRelationship> incomingRelationships = new ArrayList<>();

    @Builder.Default
    @OneToMany(mappedBy = "sourceMember", fetch = FetchType.LAZY)
    private List<DuplicateSuggestion> sourceSuggestions = new ArrayList<>();

    @Builder.Default
    @OneToMany(mappedBy = "duplicateMember", fetch = FetchType.LAZY)
    private List<DuplicateSuggestion> duplicateSuggestions = new ArrayList<>();

    @Builder.Default
    @OneToMany(mappedBy = "relatedMember", fetch = FetchType.LAZY)
    private List<Event> relatedEvents = new ArrayList<>();

    @Builder.Default
    @ManyToMany(fetch = FetchType.LAZY)
    @JoinTable(
        name = "family_member_media",
        joinColumns = @JoinColumn(name = "family_member_id"),
        inverseJoinColumns = @JoinColumn(name = "media_asset_id")
    )
    private List<MediaAsset> mediaAssets = new ArrayList<>();
}

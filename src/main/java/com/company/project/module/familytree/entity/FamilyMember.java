package com.company.project.module.familytree.entity;

import com.company.project.common.entity.BaseEntity;
import com.company.project.module.event.entity.Event;
import com.company.project.module.familytree.enums.Gender;
import com.company.project.module.familytree.enums.GenealogyVisibility;
import com.company.project.module.familytree.enums.LifeStatus;
import com.company.project.module.familytree.exception.GenealogyException;
import com.company.project.module.familytree.support.VietnameseNameNormalizer;
import com.company.project.module.media.entity.MediaAsset;
import com.company.project.module.user.entity.User;

import jakarta.persistence.AttributeOverride;
import jakarta.persistence.AttributeOverrides;
import jakarta.persistence.Column;
import jakarta.persistence.Embedded;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.JoinTable;
import jakarta.persistence.ManyToMany;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToMany;
import jakarta.persistence.PostLoad;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreRemove;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import jakarta.persistence.Transient;
import jakarta.persistence.UniqueConstraint;
import jakarta.persistence.Version;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import org.hibernate.annotations.ColumnDefault;
import org.hibernate.annotations.OptimisticLock;
import org.springframework.http.HttpStatus;

import java.text.Normalizer;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

@Entity
@Table(
        name = "family_members",
        uniqueConstraints =
                @UniqueConstraint(
                        name = "uk_member_tree_id",
                        columnNames = {"family_tree_id", "id"}),
        indexes =
                @Index(
                        name = "idx_member_tree_visibility",
                        columnList = "family_tree_id,archived,visibility"))
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class FamilyMember extends BaseEntity {
    /** Canonical genealogy continues in this tree after an approved cross-clan import. */
    private Long importedToTreeId;

    @Transient
    private Long importedTreeAtLoad;

    @PostLoad
    private void rememberImport() {
        importedTreeAtLoad = importedToTreeId;
    }

    @PreRemove
    private void retainImportedHistory() {
        if (importedToTreeId != null) {
            throw new GenealogyException(
                    "IMPORTED_HISTORY_READ_ONLY",
                    "Imported source genealogy is retained as history", HttpStatus.CONFLICT);
        }
    }

    public void requireEditableGenealogy() {
        retainImportedHistory();
    }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Version
    @Column(nullable = false)
    @ColumnDefault("0")
    @Builder.Default
    private long version = 0;

    private String normalizedName;
    private String foldedName;
    private String normalizedHometown;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    @ColumnDefault("'UNKNOWN'")
    @Builder.Default
    private LifeStatus lifeStatus = LifeStatus.UNKNOWN;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    @ColumnDefault("'RESTRICTED'")
    @Builder.Default
    private GenealogyVisibility visibility = GenealogyVisibility.MEMBERS_ONLY;

    @Column(nullable = false)
    @ColumnDefault("false")
    @Builder.Default
    private boolean archived = false;

    @Column(nullable = false)
    @ColumnDefault("false")
    @Builder.Default
    private boolean unknownName = false;

    private LocalDateTime archivedAt;

    @Column(nullable = false, columnDefinition = "boolean default false")
    private boolean erasurePending;

    @Column(nullable = false, columnDefinition = "boolean default false")
    private boolean directIdentifiersRemoved;

    private LocalDateTime identifiersRemovedAt;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "merged_into_id")
    private FamilyMember mergedInto;

    @Builder.Default
    @OneToMany(mappedBy = "member", fetch = FetchType.LAZY)
    @OptimisticLock(excluded = true)
    private List<MemberName> names = new ArrayList<>();

    @Embedded
    @AttributeOverrides({
        @AttributeOverride(name = "calendar", column = @Column(name = "birth_calendar")),
        @AttributeOverride(name = "precision", column = @Column(name = "birth_precision")),
        @AttributeOverride(name = "qualifier", column = @Column(name = "birth_qualifier")),
        @AttributeOverride(name = "year", column = @Column(name = "birth_year")),
        @AttributeOverride(name = "month", column = @Column(name = "birth_month")),
        @AttributeOverride(name = "day", column = @Column(name = "birth_day")),
        @AttributeOverride(name = "leapMonth", column = @Column(name = "birth_leap_month")),
        @AttributeOverride(name = "rangeStart", column = @Column(name = "birth_range_start")),
        @AttributeOverride(name = "rangeEnd", column = @Column(name = "birth_range_end")),
        @AttributeOverride(name = "rawText", column = @Column(name = "birth_raw_text"))
    })
    private GenealogyDate birthDate;

    @Embedded
    @AttributeOverrides({
        @AttributeOverride(name = "calendar", column = @Column(name = "death_calendar")),
        @AttributeOverride(name = "precision", column = @Column(name = "death_precision")),
        @AttributeOverride(name = "qualifier", column = @Column(name = "death_qualifier")),
        @AttributeOverride(name = "year", column = @Column(name = "death_year")),
        @AttributeOverride(name = "month", column = @Column(name = "death_month")),
        @AttributeOverride(name = "day", column = @Column(name = "death_day")),
        @AttributeOverride(name = "leapMonth", column = @Column(name = "death_leap_month")),
        @AttributeOverride(name = "rangeStart", column = @Column(name = "death_range_start")),
        @AttributeOverride(name = "rangeEnd", column = @Column(name = "death_range_end")),
        @AttributeOverride(name = "rawText", column = @Column(name = "death_raw_text"))
    })
    private GenealogyDate deathDate;

    @Embedded
    @AttributeOverrides({
        @AttributeOverride(name = "calendar", column = @Column(name = "anniversary_calendar")),
        @AttributeOverride(name = "precision", column = @Column(name = "anniversary_precision")),
        @AttributeOverride(name = "qualifier", column = @Column(name = "anniversary_qualifier")),
        @AttributeOverride(name = "year", column = @Column(name = "anniversary_year")),
        @AttributeOverride(name = "month", column = @Column(name = "anniversary_month")),
        @AttributeOverride(name = "day", column = @Column(name = "anniversary_day")),
        @AttributeOverride(name = "leapMonth", column = @Column(name = "anniversary_leap_month")),
        @AttributeOverride(name = "rangeStart", column = @Column(name = "anniversary_range_start")),
        @AttributeOverride(name = "rangeEnd", column = @Column(name = "anniversary_range_end")),
        @AttributeOverride(name = "rawText", column = @Column(name = "anniversary_raw_text"))
    })
    private GenealogyDate deathAnniversary;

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

    @Column(length = 512)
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
            inverseJoinColumns = @JoinColumn(name = "media_asset_id"))
    private List<MediaAsset> mediaAssets = new ArrayList<>();

    @PrePersist
    @PreUpdate
    private void updateSearchValues() {
        if (importedTreeAtLoad != null && !erasurePending && !directIdentifiersRemoved) {
            retainImportedHistory();
        }
        normalizedName = VietnameseNameNormalizer.search(fullName);
        foldedName =
                fullName == null
                        ? null
                        : Normalizer.normalize(fullName, Normalizer.Form.NFC)
                                .toLowerCase(Locale.ROOT);
        normalizedHometown = VietnameseNameNormalizer.search(hometown);
    }
}

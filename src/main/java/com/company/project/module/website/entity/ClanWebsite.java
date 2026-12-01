package com.company.project.module.website.entity;

import com.company.project.common.entity.BaseEntity;
import com.company.project.module.clan.entity.Clan;
import com.company.project.module.website.enums.WebsiteVisibility;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OneToOne;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import jakarta.persistence.Version;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

@Entity
@Table(name = "clan_websites", uniqueConstraints = {
        @UniqueConstraint(name = "uk_clan_websites_clan", columnNames = "clan_id"),
        @UniqueConstraint(name = "uk_clan_websites_slug", columnNames = "slug")})
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ClanWebsite extends BaseEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @OneToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "clan_id", nullable = false)
    private Clan clan;

    private String slug;

    private String title;

    @Column(columnDefinition = "TEXT")
    private String description;

    private String theme;

    @Column(name = "selection_json", columnDefinition = "TEXT")
    private String selectionJson;

    private Boolean isPublished;

    @Version
    private long version;

    @Builder.Default
    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private WebsiteVisibility visibility = WebsiteVisibility.PRIVATE;

    private long audienceEpoch;

    private long accessEpoch;

    private Long publishedOwnerId;

    private Instant publishedAt;

    private Long publishedAudienceEpoch;

    @Builder.Default
    @OneToMany(mappedBy = "website", fetch = FetchType.LAZY)
    private List<Post> posts = new ArrayList<>();

    @Builder.Default
    @OneToMany(mappedBy = "website", fetch = FetchType.LAZY)
    private List<AccessCode> accessCodes = new ArrayList<>();
}


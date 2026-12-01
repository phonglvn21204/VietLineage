package com.company.project.module.website.entity;

import com.company.project.common.entity.BaseEntity;
import com.company.project.module.media.entity.MediaAsset;
import com.company.project.module.user.entity.User;
import com.company.project.module.website.enums.PostStatus;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToMany;
import jakarta.persistence.Enumerated;
import jakarta.persistence.EnumType;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import jakarta.persistence.Version;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.util.ArrayList;
import java.util.List;
import java.time.Instant;

@Entity
@Table(name = "posts", uniqueConstraints = @UniqueConstraint(name = "uk_posts_website_slug", columnNames = {"website_id", "slug"}))
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class Post extends BaseEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Version
    @Column(nullable = false)
    private long version;

    private Instant publishedAt;
    private Long publishedOwnerId;
    private Long publishedAudienceEpoch;
    private Long publishedVersion;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "website_id", nullable = false)
    private ClanWebsite website;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "author_id", nullable = false)
    private User author;

    @Column(nullable = false)
    private String title;

    private String slug;

    @Column(columnDefinition = "TEXT")
    private String content;

    private String excerpt;

    private String coverImageUrl;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "cover_asset_id")
    private MediaAsset coverAsset;

    @Column(columnDefinition = "TEXT")
    private String contentBlocksJson;

    @Enumerated(EnumType.STRING)
    private PostStatus status;

    @Builder.Default
    @OneToMany(mappedBy = "post", fetch = FetchType.LAZY)
    private List<PostProperty> properties = new ArrayList<>();
}


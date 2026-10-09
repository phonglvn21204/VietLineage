package com.company.project.module.website.entity;

import com.company.project.common.entity.BaseEntity;
import com.company.project.module.clan.entity.Clan;
import jakarta.persistence.*;
import lombok.*;

import java.util.ArrayList;
import java.util.List;

@Entity
@Table(name = "clan_websites")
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
    @JoinColumn(name = "clan_id", nullable = false, unique = true)
    private Clan clan;

    @Column(unique = true)
    private String slug;

    private String title;

    @Column(columnDefinition = "TEXT")
    private String description;

    private String theme;

    private Boolean isPublished;

    @Builder.Default
    @OneToMany(mappedBy = "website", fetch = FetchType.LAZY)
    private List<Post> posts = new ArrayList<>();

    @Builder.Default
    @OneToMany(mappedBy = "website", fetch = FetchType.LAZY)
    private List<AccessCode> accessCodes = new ArrayList<>();
}


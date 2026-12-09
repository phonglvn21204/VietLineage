package com.company.project.module.clan.entity;

import com.company.project.common.entity.BaseEntity;
import com.company.project.module.event.entity.Event;
import com.company.project.module.familytree.entity.FamilyTree;
import com.company.project.module.invitation.entity.Invitation;
import com.company.project.module.location.entity.Location;
import com.company.project.module.media.entity.MediaAlbum;
import com.company.project.module.user.entity.User;
import com.company.project.module.website.entity.ClanWebsite;
import jakarta.persistence.*;
import lombok.*;

import java.util.ArrayList;
import java.util.List;

@Entity
@Table(name = "clans")
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class Clan extends BaseEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private String name;

    @Column(nullable = false, unique = true)
    private String code;

    private String description;

    private String avatarUrl;

    private String coverUrl;

    @Column(nullable = false)
    private long ownershipVersion;

    /**
     * Trusted owner issued ONLY by createClan. Null for all pre-hardening clans.
     */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "owner_id")
    private User owner;

    @Builder.Default
    @OneToMany(mappedBy = "clan", fetch = FetchType.LAZY)
    private List<ClanMembership> memberships = new ArrayList<>();

    @Builder.Default
    @OneToMany(mappedBy = "clan", fetch = FetchType.LAZY)
    private List<Invitation> invitations = new ArrayList<>();

    @Builder.Default
    @OneToMany(mappedBy = "clan", fetch = FetchType.LAZY)
    private List<FamilyTree> familyTrees = new ArrayList<>();

    @Builder.Default
    @OneToMany(mappedBy = "clan", fetch = FetchType.LAZY)
    private List<MediaAlbum> mediaAlbums = new ArrayList<>();

    @Builder.Default
    @OneToMany(mappedBy = "clan", fetch = FetchType.LAZY)
    private List<Event> events = new ArrayList<>();

    @Builder.Default
    @OneToMany(mappedBy = "clan", fetch = FetchType.LAZY)
    private List<Location> locations = new ArrayList<>();

    @Builder.Default
    @OneToMany(mappedBy = "clan", fetch = FetchType.LAZY)
    private List<ClanCommitteeTerm> committeeTerms = new ArrayList<>();

    @OneToOne(mappedBy = "clan", fetch = FetchType.LAZY)
    private ClanWebsite website;
}


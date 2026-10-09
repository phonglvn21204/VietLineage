package com.company.project.module.media.entity;

import com.company.project.common.entity.BaseEntity;
import com.company.project.module.event.entity.Event;
import com.company.project.module.familytree.entity.FamilyMember;
import com.company.project.module.media.enums.MediaType;
import com.company.project.module.restoration.entity.RestorationRequest;
import com.company.project.module.user.entity.User;
import jakarta.persistence.*;
import lombok.*;

import java.util.ArrayList;
import java.util.List;

@Entity
@Table(name = "media_assets")
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class MediaAsset extends BaseEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "album_id")
    private MediaAlbum album;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "uploader_id")
    private User uploader;

    private String fileUrl;

    private String thumbnailUrl;

    @Enumerated(EnumType.STRING)
    private MediaType mediaType;

    private Long fileSize;

    private String mimeType;

    private String caption;

    @Builder.Default
    @OneToMany(mappedBy = "originalMedia", fetch = FetchType.LAZY)
    private List<RestorationRequest> restorationRequests = new ArrayList<>();

    @OneToOne(mappedBy = "restoredMedia", fetch = FetchType.LAZY)
    private RestorationRequest restorationResult;

    @Builder.Default
    @ManyToMany(mappedBy = "mediaAssets", fetch = FetchType.LAZY)
    private List<FamilyMember> familyMembers = new ArrayList<>();

    @Builder.Default
    @ManyToMany(mappedBy = "mediaAssets", fetch = FetchType.LAZY)
    private List<Event> events = new ArrayList<>();
}


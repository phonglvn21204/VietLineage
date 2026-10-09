package com.company.project.module.restoration.entity;

import com.company.project.common.entity.BaseEntity;
import com.company.project.module.media.entity.MediaAsset;
import com.company.project.module.restoration.enums.RestorationStatus;
import com.company.project.module.user.entity.User;
import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDateTime;

@Entity
@Table(name = "restoration_requests")
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class RestorationRequest extends BaseEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "original_media_id", nullable = false)
    private MediaAsset originalMedia;

    @OneToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "restored_media_id", unique = true)
    private MediaAsset restoredMedia;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "requester_id")
    private User requester;

    @Enumerated(EnumType.STRING)
    private RestorationStatus status;

    @Column(columnDefinition = "TEXT")
    private String note;

    @Column(columnDefinition = "TEXT")
    private String resultNote;

    private LocalDateTime requestedAt;
}


package com.company.project.entity;

import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDateTime;
import com.company.project.entity.enums.RestorationStatus;

@Entity
@Table(name = "restoration_requests")
@Getter @Setter @Builder
@NoArgsConstructor @AllArgsConstructor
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

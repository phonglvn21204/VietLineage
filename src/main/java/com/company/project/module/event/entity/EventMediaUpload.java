package com.company.project.module.event.entity;

import com.company.project.common.entity.BaseEntity;
import com.company.project.module.event.enums.EventMediaUploadStatus;
import com.company.project.module.media.entity.MediaAsset;
import com.company.project.module.user.entity.User;
import jakarta.persistence.Column;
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
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.Check;
import org.hibernate.annotations.OnDelete;
import org.hibernate.annotations.OnDeleteAction;

import java.time.Instant;

@Entity
@Table(name = "event_media_uploads", uniqueConstraints = {
        @UniqueConstraint(name = "uk_event_media_upload_source", columnNames = "source_key"),
        @UniqueConstraint(name = "uk_event_media_upload_sealed", columnNames = "sealed_key"),
        @UniqueConstraint(name = "uk_event_media_upload_asset", columnNames = "asset_id")})
@Check(name = "ck_event_media_upload", constraints = "event_version >= 0 and file_size between 1 and 20971520 "
        + "and content_type in ('image/jpeg','image/png','image/webp','image/gif') "
        + "and ((status='PENDING' and claim_token is null and lease_until is null and sealed_key is null and asset_id is null) "
        + "or (status='VERIFYING' and claim_token is not null and lease_until is not null and sealed_key is not null and asset_id is null) "
        + "or (status='VERIFIED' and claim_token is null and lease_until is null and sealed_key is not null and asset_id is not null))")
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class EventMediaUpload extends BaseEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    // Only upload bookkeeping is removed with a deleted draft. Neither the asset nor cloud object is cascaded.
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "event_id", nullable = false, foreignKey = @ForeignKey(name = "fk_event_media_upload_event"))
    @OnDelete(action = OnDeleteAction.CASCADE)
    private Event event;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "uploader_id", nullable = false, foreignKey = @ForeignKey(name = "fk_event_media_upload_user"))
    private User uploader;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "asset_id", foreignKey = @ForeignKey(name = "fk_event_media_upload_asset"))
    private MediaAsset asset;

    @Column(nullable = false)
    private long eventVersion;

    private Long sourceMemberId;

    @Column(nullable = false)
    private String sourceKey;

    private String sealedKey;

    @Column(nullable = false)
    private String contentType;

    @Column(nullable = false)
    private long fileSize;

    @Column(nullable = false)
    private Instant expiresAt;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 32)
    @Builder.Default
    private EventMediaUploadStatus status = EventMediaUploadStatus.PENDING;

    @Column(length = 36)
    private String claimToken;

    private Instant leaseUntil;
}

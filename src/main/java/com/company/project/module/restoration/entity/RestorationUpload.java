package com.company.project.module.restoration.entity;

import com.company.project.common.entity.BaseEntity;
import com.company.project.module.restoration.enums.RestorationUploadStatus;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.Instant;
import lombok.Getter;
import lombok.Setter;

@Entity
@Table(name = "restoration_uploads")
@Getter
@Setter
public class RestorationUpload extends BaseEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Version
    private Long version;
    private Long clanId;
    private Long uploaderId;
    @Enumerated(EnumType.STRING)
    private RestorationUploadStatus status;
    private String sourceKey;
    private String sealedKey;
    private String normalizedKey;
    private String contentType;
    private long fileSize;
    private String checksum;
    private Long mediaAssetId;
    private Instant expiresAt;
    private String claimToken;
    private Instant leaseUntil;
}

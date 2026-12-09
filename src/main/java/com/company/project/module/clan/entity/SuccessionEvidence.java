package com.company.project.module.clan.entity;

import com.company.project.common.entity.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;
import jakarta.persistence.Version;
import java.time.Instant;

@Entity
@Table(name = "succession_evidence")
@Getter
@Setter
public class SuccessionEvidence extends BaseEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Version
    @Column(nullable = false)
    private long version;
    @Column(nullable = false)
    private Long requestId;
    @Column(nullable = false)
    private Long uploaderUserId;
    @Column(nullable = false)
    private long requestRevision;
    @Column(nullable = false, length = 100)
    private String contentType;
    @Column(nullable = false)
    private long sizeBytes;
    @Column(nullable = false, length = 512)
    private String pendingKey;
    @Column(length = 512)
    private String sealedKey;
    @Column(nullable = false, length = 16)
    private String state;
    @Column(nullable = false)
    private Instant expiresAt;
}

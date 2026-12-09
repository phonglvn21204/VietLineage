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
@Table(name = "succession_requests")
@Getter
@Setter
public class SuccessionRequest extends BaseEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Version
    @Column(nullable = false)
    private long version;
    @Column(nullable = false)
    private Long clanId;
    private Long branchId;
    @Column(nullable = false, length = 80)
    private String scopeKey;
    @Column(nullable = false)
    private Long ownerUserId;
    @Column(nullable = false)
    private long ownerVersion;
    @Column(nullable = false)
    private Long holderUserId;
    @Column(nullable = false)
    private long holderVersion;
    @Column(nullable = false)
    private Long candidateUserId;
    @Column(nullable = false)
    private Long requesterUserId;
    private Long planId;
    private Long planVersion;
    @Column(nullable = false)
    private boolean backupCandidate;
    @Column(nullable = false)
    private long revision;
    private Long candidateAcceptedRevision;
    @Column(nullable = false, length = 32)
    private String status;
    @Column(nullable = false, length = 32)
    private String triggerType;
    @Column(nullable = false, length = 4000)
    private String description;
    private Instant windowEndsAt;
    @Column(length = 64)
    private String windowCouncilKey;
    private Instant completedAt;
}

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

@Entity
@Table(name = "succession_plans")
@Getter
@Setter
public class SuccessionPlan extends BaseEntity {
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
    private Long holderUserId;
    @Column(nullable = false)
    private long holderVersion;
    @Column(nullable = false)
    private long revision;
    @Column(nullable = false)
    private Long primaryUserId;
    private Long backupUserId;
    private Long primaryAcceptedRevision;
    private Long backupAcceptedRevision;
    @Column(nullable = false)
    private boolean revoked;
}

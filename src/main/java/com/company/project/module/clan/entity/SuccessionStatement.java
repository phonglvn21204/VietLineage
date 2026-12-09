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

@Entity
@Table(name = "succession_statements")
@Getter
@Setter
public class SuccessionStatement extends BaseEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(nullable = false)
    private Long requestId;
    @Column(nullable = false)
    private long revision;
    @Column(nullable = false)
    private Long actorUserId;
    @Column(nullable = false, length = 32)
    private String kind;
    @Column(nullable = false)
    private boolean evidenceVerified;
    @Column(nullable = false)
    private boolean backupVerified;
    @Column(length = 64)
    private String authorityKey;
    @Column(length = 2000)
    private String reason;
}

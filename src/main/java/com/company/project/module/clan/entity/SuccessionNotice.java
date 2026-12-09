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
@Table(name = "succession_notices")
@Getter
@Setter
public class SuccessionNotice extends BaseEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(nullable = false)
    private Long clanId;
    @Column(nullable = false)
    private Long recipientUserId;
    @Column(nullable = false, length = 16)
    private String referenceType;
    @Column(nullable = false)
    private Long referenceId;
    @Column(nullable = false)
    private Long notificationId;
    @Column(nullable = false, length = 200)
    private String sourceKey;
}

package com.company.project.module.familytree.entity;

import com.company.project.common.entity.BaseEntity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

import lombok.Getter;
import lombok.Setter;

@Entity
@Table(name = "genealogy_imports")
@Getter
@Setter
public class GenealogyImport extends BaseEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Version private long version;
    private Long sourceClanId;
    private Long targetClanId;
    private Long sourceTreeId;
    private Long sourceBranchId;
    private Long targetTreeId;
    private Long sourceOwnerId;
    private Long targetOwnerId;
    private long sourceOwnerEpoch;
    private long targetOwnerEpoch;
    private String status;

    @Column(columnDefinition = "TEXT")
    private String sourceDisclosureJson;

    @Column(columnDefinition = "TEXT")
    private String targetDisclosureJson;

    @Column(columnDefinition = "TEXT")
    private String planJson;

    private String previewHash;
    private String sourceConfirmation;
    private String targetConfirmation;

    @Column(columnDefinition = "TEXT")
    private String resultJson;
}

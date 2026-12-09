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
@Table(name = "genealogy_import_mappings")
@Getter
@Setter
public class GenealogyImportMapping extends BaseEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Version private long version;
    private Long importId;
    private String kind;
    private Long sourceId;
    private Long targetId;
    private long sourceVersion;

    @Column(columnDefinition = "TEXT")
    private String provenanceJson;
}

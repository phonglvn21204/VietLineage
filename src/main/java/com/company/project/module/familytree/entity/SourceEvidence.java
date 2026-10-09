package com.company.project.module.familytree.entity;

import com.company.project.common.entity.BaseEntity;
import com.company.project.module.familytree.enums.GenealogyVisibility;
import com.company.project.module.user.entity.User;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;

@Entity
@Table(name = "source_evidences")
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class SourceEvidence extends BaseEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Version
    @Column(nullable = false, columnDefinition = "bigint default 0")
    private long version;

    @Builder.Default
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, columnDefinition = "varchar(255) default 'RESTRICTED'")
    private GenealogyVisibility visibility = GenealogyVisibility.RESTRICTED;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "provided_by_id")
    private User providedBy;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "checked_by_id")
    private User checkedBy;

    @Column(length = 512)
    private String privateObjectKey;

    private Long fileSize;
    private String fileContentType;
    private LocalDateTime fileVerifiedAt;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "family_member_id", nullable = false)
    private FamilyMember familyMember;

    @Column(nullable = false)
    private String title;

    @Column(columnDefinition = "TEXT")
    private String description;

    private String sourceType;

    @Column(length = 2000)
    private String sourceUrl;

    private String fileUrl;
}

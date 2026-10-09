package com.company.project.module.familytree.entity;

import com.company.project.common.entity.BaseEntity;
import com.company.project.module.familytree.enums.GenealogyVisibility;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import org.hibernate.annotations.ColumnDefault;

@Entity
@Table(
        name = "member_names",
        uniqueConstraints =
                @UniqueConstraint(
                        name = "uk_member_name_value",
                        columnNames = {"member_id", "name_value", "name_type"}),
        indexes =
                @Index(name = "idx_member_names_search", columnList = "member_id,normalized_value"))
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class MemberName extends BaseEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "member_id", nullable = false)
    private FamilyMember member;

    @Column(name = "name_value", nullable = false, length = 255)
    private String value;

    @Column(nullable = false, length = 255)
    private String normalizedValue;

    @Column(columnDefinition = "TEXT")
    private String sourceNote;

    @Builder.Default
    @Column(nullable = false, length = 50)
    private String nameType = "ALIAS";

    @Builder.Default
    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    @ColumnDefault("'RESTRICTED'")
    private GenealogyVisibility visibility = GenealogyVisibility.MEMBERS_ONLY;
}

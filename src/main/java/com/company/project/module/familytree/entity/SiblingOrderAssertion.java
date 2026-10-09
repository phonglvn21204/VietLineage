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
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import jakarta.persistence.Version;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import org.hibernate.annotations.Check;

@Entity
@Table(
        name = "sibling_order_assertions",
        uniqueConstraints =
                @UniqueConstraint(
                        name = "uk_sibling_order",
                        columnNames = {"parent_id", "older_member_id", "younger_member_id"}))
@Check(constraints = "older_member_id <> younger_member_id")
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class SiblingOrderAssertion extends BaseEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Version
    @Column(nullable = false, columnDefinition = "bigint default 0")
    private long version;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "parent_id", nullable = false)
    private FamilyMember parent;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "older_member_id", nullable = false)
    private FamilyMember olderMember;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "younger_member_id", nullable = false)
    private FamilyMember youngerMember;

    @Column(nullable = false, length = 2000)
    private String sourceNote;

    @Builder.Default
    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private GenealogyVisibility visibility = GenealogyVisibility.MEMBERS_ONLY;
}

package com.company.project.module.familytree.entity;

import com.company.project.common.entity.BaseEntity;
import com.company.project.module.user.entity.User;
import com.company.project.module.familytree.enums.BranchStatus;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.ForeignKey;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import jakarta.persistence.Version;
import org.hibernate.annotations.ColumnDefault;
import lombok.Getter;
import lombok.Setter;

@Entity
@Table(name = "family_branches", uniqueConstraints = @UniqueConstraint(
        name = "uk_branch_root", columnNames = {"tree_id", "root_member_id"}))
@Getter
@Setter
public class FamilyBranch extends BaseEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Version
    private long version;
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "tree_id", nullable = false, foreignKey = @ForeignKey(name = "fk_branch_tree"))
    private FamilyTree tree;
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "root_member_id", foreignKey = @ForeignKey(name = "fk_branch_root"))
    private FamilyMember rootMember;
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "parent_branch_id", foreignKey = @ForeignKey(name = "fk_branch_parent"))
    private FamilyBranch parentBranch;
    @Column(nullable = false, length = 255)
    private String name;
    @Column(length = 2000)
    private String description;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private BranchStatus status = BranchStatus.ACTIVE;
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "head_user_id", foreignKey = @ForeignKey(name = "fk_branch_head"))
    private User headUser;
    @Column(nullable = false)
    private long leadershipVersion;
    @Column(nullable = false)
    @ColumnDefault("false")
    private boolean managementEnabled;
}

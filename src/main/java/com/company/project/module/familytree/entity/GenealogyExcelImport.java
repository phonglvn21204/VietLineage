package com.company.project.module.familytree.entity;

import com.company.project.common.entity.BaseEntity;
import jakarta.persistence.*;
import lombok.*;

@Entity
@Table(name = "genealogy_excel_imports", uniqueConstraints = {
        @UniqueConstraint(name = "uk_excel_import_tree_idempotency", columnNames = {"tree_id", "idempotency_key"}),
        @UniqueConstraint(name = "uk_excel_import_tree_file_sha", columnNames = {"tree_id", "file_sha256"})})
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class GenealogyExcelImport extends BaseEntity {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Version @Column(nullable = false)
    private long version;
    @Column(name = "clan_id", nullable = false)
    private Long clanId;
    @Column(name = "tree_id", nullable = false)
    private Long treeId;
    @Column(name = "actor_user_id", nullable = false)
    private Long actorUserId;
    @Column(nullable = false, length = 128)
    private String idempotencyKey;
    @Column(nullable = false, length = 64)
    private String fileSha256;
    @Column(nullable = false, length = 64)
    private String previewHash;
    @Column(nullable = false)
    private long treeVersionBefore;
    @Column(nullable = false)
    private long treeVersionAfter;
    @Column(nullable = false)
    private int importedMemberCount;
    @Column(nullable = false)
    private int importedRelationshipCount;
    @Column(nullable = false, length = 32)
    private String status;
    @Column(nullable = false, columnDefinition = "TEXT")
    private String resultJson;
}

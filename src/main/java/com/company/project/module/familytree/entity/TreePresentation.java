package com.company.project.module.familytree.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.Getter;
import lombok.Setter;
import org.hibernate.annotations.OnDelete;
import org.hibernate.annotations.OnDeleteAction;

@Entity
@Table(name = "tree_presentations", uniqueConstraints = @UniqueConstraint(columnNames = {"tree_id", "view_key"}))
@Getter
@Setter
public class TreePresentation {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "tree_id", nullable = false)
    @OnDelete(action = OnDeleteAction.CASCADE)
    private FamilyTree tree;
    @Column(name = "view_key", nullable = false, length = 512)
    private String viewKey;
    // Incremented while holding the tree lock, independently of genealogy graph versions.
    @Column(nullable = false)
    private long version;
    @Column(name = "document_json", nullable = false, columnDefinition = "text")
    private String documentJson;
}

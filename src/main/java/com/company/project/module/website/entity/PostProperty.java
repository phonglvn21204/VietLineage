package com.company.project.module.website.entity;

import com.company.project.common.entity.BaseEntity;
import jakarta.persistence.*;
import lombok.*;

@Entity
@Table(name = "post_properties")
@Getter @Setter @Builder
@NoArgsConstructor @AllArgsConstructor
public class PostProperty extends BaseEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "post_id", nullable = false)
    private Post post;

    @Column(nullable = false)
    private String propertyKey;

    @Column(columnDefinition = "TEXT")
    private String propertyValue;
}


package com.company.project.module.website.entity;

import com.company.project.common.entity.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import jakarta.persistence.Version;
import lombok.Getter;
import lombok.Setter;

@Entity
@Table(name = "website_themes", uniqueConstraints = @UniqueConstraint(name = "uk_website_themes_code", columnNames = "code"))
@Getter
@Setter
public class WebsiteTheme extends BaseEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 64, updatable = false)
    private String code;

    @Column(nullable = false, length = 120)
    private String name;

    @Column(nullable = false, length = 1000)
    private String description;

    @Column(length = 2048)
    private String previewImageUrl;

    @Column(nullable = false, columnDefinition = "TEXT")
    private String configuration;

    @Column(nullable = false)
    private boolean active;

    @Version
    private long version;
}

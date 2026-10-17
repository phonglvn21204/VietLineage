package com.company.project.module.website.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import java.time.Instant;

@Entity
@Table(name = "website_access_grants", uniqueConstraints = @UniqueConstraint(name = "uk_website_grants_digest", columnNames = "token_digest"))
@Getter
@Setter
@NoArgsConstructor
public class WebsiteAccessGrant {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(nullable = false)
    private Long websiteId;
    @Column(nullable = false)
    private Long accessCodeId;
    @Column(nullable = false, length = 64)
    private String tokenDigest;
    @Column(nullable = false)
    private Instant issuedAt;
    @Column(nullable = false)
    private Instant expiresAt;
    @Column(nullable = false)
    private long audienceEpoch;
    @Column(nullable = false)
    private long accessEpoch;
}

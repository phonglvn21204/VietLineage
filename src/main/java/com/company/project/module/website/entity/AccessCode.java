package com.company.project.module.website.entity;

import com.company.project.common.entity.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToMany;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import jakarta.persistence.Version;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

@Entity
@Table(name = "access_codes", uniqueConstraints = {
        @UniqueConstraint(name = "uk_access_codes_digest", columnNames = "code_digest"),
        @UniqueConstraint(name = "uk_access_codes_scope", columnNames = {"id", "website_id"})})
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AccessCode extends BaseEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "website_id", nullable = false)
    private ClanWebsite website;

    @Column(unique = true)
    private String code;

    @Version
    @Column(nullable = false)
    private long version;

    @Column(nullable = false)
    private boolean trustedIssuance;

    @Column(length = 64)
    private String codeDigest;
    private Instant issuedAt;
    private Instant validUntil;
    private Long issuingOwnerId;
    private Long issuedAudienceEpoch;
    private Long issuedAccessEpoch;

    private String note;

    private Integer maxUses;

    private Integer usedCount;

    private LocalDateTime expiresAt;

    private Boolean isActive;

    @Builder.Default
    @OneToMany(mappedBy = "accessCode", fetch = FetchType.LAZY)
    private List<AccessLog> accessLogs = new ArrayList<>();
}


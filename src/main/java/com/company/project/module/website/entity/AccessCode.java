package com.company.project.module.website.entity;

import com.company.project.common.entity.BaseEntity;
import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

@Entity
@Table(name = "access_codes")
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

    @Column(nullable = false, unique = true)
    private String code;

    private String note;

    private Integer maxUses;

    private Integer usedCount;

    private LocalDateTime expiresAt;

    private Boolean isActive;

    @Builder.Default
    @OneToMany(mappedBy = "accessCode", fetch = FetchType.LAZY)
    private List<AccessLog> accessLogs = new ArrayList<>();
}


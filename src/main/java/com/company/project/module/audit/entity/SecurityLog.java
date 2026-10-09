package com.company.project.module.audit.entity;

import com.company.project.common.entity.BaseEntity;
import com.company.project.module.user.entity.User;
import jakarta.persistence.*;
import lombok.*;

@Entity
@Table(name = "security_logs")
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class SecurityLog extends BaseEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "user_id", nullable = false)
    private User user;

    private String eventType;

    private String ipAddress;

    private String userAgent;

    @Column(columnDefinition = "TEXT")
    private String details;
}


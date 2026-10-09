package com.company.project.module.notification.entity;

import com.company.project.common.entity.BaseEntity;
import com.company.project.module.notification.enums.NotificationChannel;
import com.company.project.module.user.entity.User;
import jakarta.persistence.*;
import lombok.*;

@Entity
@Table(name = "notification_preferences")
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class NotificationPreference extends BaseEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "user_id", nullable = false)
    private User user;

    private String eventType;

    @Enumerated(EnumType.STRING)
    private NotificationChannel channel;

    private Boolean enabled;
}


package com.company.project.entity;

import jakarta.persistence.*;
import lombok.*;
import com.company.project.entity.enums.NotificationChannel;

@Entity
@Table(name = "notification_preferences")
@Getter @Setter @Builder
@NoArgsConstructor @AllArgsConstructor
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

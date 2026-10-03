package com.company.project.module.notification.entity;

import com.company.project.common.entity.BaseEntity;
import com.company.project.module.event.entity.Event;
import com.company.project.module.notification.enums.NotificationChannel;
import jakarta.persistence.*;
import lombok.*;

@Entity
@Table(name = "notification_rules")
@Getter @Setter @Builder
@NoArgsConstructor @AllArgsConstructor
public class NotificationRule extends BaseEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "event_id", nullable = false)
    private Event event;

    private String name;

    private Integer triggerBeforeMinutes;

    @Enumerated(EnumType.STRING)
    private NotificationChannel channel;

    @Column(columnDefinition = "TEXT")
    private String template;

    private Boolean enabled;
}


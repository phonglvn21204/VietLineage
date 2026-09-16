package com.company.project.entity;

import jakarta.persistence.*;
import lombok.*;
import com.company.project.entity.enums.NotificationChannel;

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

package com.company.project.entity;

import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDateTime;
import com.company.project.entity.enums.NotificationChannel;
import com.company.project.entity.enums.NotificationStatus;

@Entity
@Table(name = "notification_deliveries")
@Getter @Setter @Builder
@NoArgsConstructor @AllArgsConstructor
public class NotificationDelivery extends BaseEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "notification_id", nullable = false)
    private Notification notification;

    @Enumerated(EnumType.STRING)
    private NotificationChannel channel;

    @Enumerated(EnumType.STRING)
    private NotificationStatus status;

    private LocalDateTime sentAt;

    private String failureReason;
}

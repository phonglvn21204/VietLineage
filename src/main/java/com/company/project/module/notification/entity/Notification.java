package com.company.project.module.notification.entity;

import com.company.project.common.entity.BaseEntity;
import com.company.project.module.notification.enums.NotificationStatus;
import com.company.project.module.user.entity.User;
import jakarta.persistence.*;
import lombok.*;

import java.util.ArrayList;
import java.util.List;

@Entity
@Table(name = "notifications")
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class Notification extends BaseEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "user_id", nullable = false)
    private User user;

    @Column(nullable = false)
    private String title;

    @Column(columnDefinition = "TEXT")
    private String content;

    private String type;

    @Enumerated(EnumType.STRING)
    private NotificationStatus status;

    @Builder.Default
    @OneToMany(mappedBy = "notification", fetch = FetchType.LAZY)
    private List<NotificationDelivery> deliveries = new ArrayList<>();
}


package com.company.project.module.notification.repository;

import com.company.project.module.notification.entity.NotificationPreference;
import com.company.project.module.notification.enums.NotificationChannel;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface NotificationPreferenceRepository extends JpaRepository<NotificationPreference, Long> {
    Optional<NotificationPreference> findByUserIdAndEventTypeAndChannel(
            Long userId, String eventType, NotificationChannel channel);
}

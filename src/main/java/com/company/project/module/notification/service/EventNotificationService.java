package com.company.project.module.notification.service;

import com.company.project.common.response.PageResponse;
import com.company.project.module.event.enums.EventType;
import com.company.project.module.notification.dto.request.NotificationPreferenceRequest;
import com.company.project.module.notification.dto.response.EventNotificationResponse;
import com.company.project.module.notification.dto.response.NotificationPreferenceResponse;

import java.util.List;

public interface EventNotificationService {
    List<NotificationPreferenceResponse> preferences(Long callerId);
    NotificationPreferenceResponse preference(Long callerId, EventType type, NotificationPreferenceRequest request);
    PageResponse<EventNotificationResponse> inbox(Long callerId, int page, int size);
    void read(Long callerId, Long notificationId);
}

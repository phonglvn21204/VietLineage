package com.company.project.module.notification.service.impl;

import com.company.project.common.exception.BusinessException;
import com.company.project.module.familytree.support.BranchAccess;
import com.company.project.common.exception.UnauthorizedException;
import com.company.project.common.response.PageResponse;
import com.company.project.module.event.enums.EventType;
import com.company.project.module.event.support.EventAuthorization;
import com.company.project.module.notification.dto.request.NotificationPreferenceRequest;
import com.company.project.module.notification.dto.response.EventNotificationResponse;
import com.company.project.module.notification.dto.response.NotificationPreferenceResponse;
import com.company.project.module.notification.entity.NotificationPreference;
import com.company.project.module.notification.enums.NotificationChannel;
import com.company.project.module.notification.enums.NotificationStatus;
import com.company.project.module.notification.exception.NotificationException;
import com.company.project.module.notification.repository.EventReminderJobRepository;
import com.company.project.module.notification.repository.NotificationPreferenceRepository;
import com.company.project.module.notification.repository.NotificationRepository;
import com.company.project.module.notification.repository.NotificationRuleRepository;
import com.company.project.module.notification.service.EventNotificationService;
import com.company.project.module.notification.support.ReminderEventGuard;
import com.company.project.module.user.enums.UserStatus;
import com.company.project.module.user.repository.UserRepository;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.util.Arrays;
import java.util.List;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
class EventNotificationServiceImpl implements EventNotificationService {
    private final EventAuthorization auth;
    private final BranchAccess branches;
    private final UserRepository users;
    private final NotificationPreferenceRepository preferences;
    private final EventReminderJobRepository jobs;
    private final NotificationRuleRepository rules;
    private final NotificationRepository notifications;
    private final ReminderEventGuard guard;
    private final EntityManager em;

    @Override
    public List<NotificationPreferenceResponse> preferences(Long callerId) {
        auth.caller(callerId);
        return Arrays.stream(EventType.values()).map(type -> new NotificationPreferenceResponse(type,
                NotificationChannel.IN_APP, preferences.findByUserIdAndEventTypeAndChannel(callerId,
                        type.name(), NotificationChannel.IN_APP).map(p -> Boolean.TRUE.equals(p.getEnabled())).orElse(true))).toList();
    }

    @Override
    @Transactional
    public NotificationPreferenceResponse preference(Long callerId, EventType type, NotificationPreferenceRequest request) {
        var user = users.findByIdAndStatus(callerId, UserStatus.ACTIVE)
                .orElseThrow(() -> new UnauthorizedException("Account is not active"));
        auth.caller(callerId);
        var preference = preferences.findByUserIdAndEventTypeAndChannel(callerId, type.name(), NotificationChannel.IN_APP)
                .orElseGet(() -> NotificationPreference.builder().user(user).eventType(type.name())
                        .channel(NotificationChannel.IN_APP).build());
        preference.setEnabled(request.enabled());
        preferences.saveAndFlush(preference);
        return new NotificationPreferenceResponse(type, NotificationChannel.IN_APP, request.enabled());
    }

    @Override
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public PageResponse<EventNotificationResponse> inbox(Long callerId, int page, int size) {
        auth.caller(callerId);
        var result = jobs.inbox(callerId, branches.audienceBranches(callerId), PageRequest.of(page, size));
        return PageResponse.from(result, result.stream().map(row -> new EventNotificationResponse(
                row.getId(), row.getEventId(), row.getTitle(), NotificationStatus.valueOf(row.getStatus()), row.getCreatedAt())).toList());
    }

    @Override
    @Transactional
    public void read(Long callerId, Long notificationId) {
        var caller = auth.caller(callerId);
        if (notificationId == null || notificationId <= 0) {
            throw NotificationException.invalidRequest();
        }
        Long id = jobs.visibleJobId(callerId, notificationId, branches.audienceBranches(callerId)).orElseThrow(NotificationException::notFound);
        Long ruleId = jobs.ruleId(id).orElseThrow(NotificationException::notFound);
        var context = rules.eventContext(ruleId);
        if (context.isEmpty()) {
            throw NotificationException.notFound();
        }
        try {
            guard.lock((Long) context.get(0)[0], (Long) context.get(0)[1]);
        } catch (BusinessException hidden) {
            throw NotificationException.notFound();
        }
        jobs.locked(id).orElseThrow(NotificationException::notFound);
        em.refresh(caller, LockModeType.PESSIMISTIC_WRITE);
        if (caller.getStatus() != UserStatus.ACTIVE) {
            throw new UnauthorizedException("Account is not active");
        }
        em.createNativeQuery("select id from clan_memberships where user_id=:userId and clan_id=:clanId for update")
                .setParameter("userId", callerId).setParameter("clanId", context.get(0)[0]).getResultList();
        jobs.visibleJobId(callerId, notificationId, branches.audienceBranches(callerId)).orElseThrow(NotificationException::notFound);
        var notification = notifications.findById(notificationId).orElseThrow(NotificationException::notFound);
        notification.setStatus(NotificationStatus.READ);
        notifications.flush();
    }
}

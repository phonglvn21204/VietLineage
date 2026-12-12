package com.company.project.module.notification.repository;

import com.company.project.module.notification.entity.NotificationRule;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface NotificationRuleRepository extends JpaRepository<NotificationRule, Long> {
    Optional<NotificationRule> findByEventIdAndDispatchKey(Long eventId, String dispatchKey);
    List<NotificationRule> findByEventIdOrderById(Long eventId);

    Optional<NotificationRule> findByIdAndEventId(Long id, Long eventId);

    @Query(value = "select id from notification_rules where channel='IN_APP' and dispatch_at is null and id > :after "
            + "order by id limit 100", nativeQuery = true)
    List<Long> batchIds(@Param("after") long after);

    @Query("select r.event.clan.id, r.event.id from NotificationRule r where r.id = :id")
    List<Object[]> eventContext(@Param("id") Long id);
}

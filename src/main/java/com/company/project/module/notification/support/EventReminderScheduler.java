package com.company.project.module.notification.support;

import com.company.project.module.notification.service.ReminderWorker;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;

import java.time.Instant;

@Configuration
@EnableScheduling
@ConditionalOnProperty(name = "app.event-reminders.enabled", havingValue = "true")
@RequiredArgsConstructor
@Slf4j
public class EventReminderScheduler {
    private final ReminderWorker worker;
    private long cursor;

    @Scheduled(fixedDelayString = "${app.event-reminders.delay-ms:30000}")
    public void tick() {
        try {
            Instant now = Instant.now();
            cursor = worker.planBatch(cursor, now);
            for (var claim : worker.claim(now, 100)) {
                worker.deliver(claim, Instant.now());
            }
        } catch (RuntimeException failure) {
            log.warn("Reminder tick failed: type={}", failure.getClass().getSimpleName());
        }
    }
}

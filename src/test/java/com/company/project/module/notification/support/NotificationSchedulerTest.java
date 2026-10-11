package com.company.project.module.notification.support;

import com.company.project.module.notification.service.ReminderWorker;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class NotificationSchedulerTest {
    @Test
    void schedulerIsAbsentByDefault() {
        ReminderWorker worker = mock(ReminderWorker.class);
        new ApplicationContextRunner().withUserConfiguration(EventReminderScheduler.class)
                .withBean(ReminderWorker.class, () -> worker).run(context -> {
                    assertThat(context).doesNotHaveBean(EventReminderScheduler.class);
                    verifyNoInteractions(worker);
                });
    }

    @Test
    void explicitOptInRunsActualScheduledTaskAndClosesItsContext() {
        ReminderWorker worker = mock(ReminderWorker.class);
        CountDownLatch ran = new CountDownLatch(1);
        when(worker.planBatch(anyLong(), any())).thenReturn(0L);
        doAnswer(call -> {
            ran.countDown();
            return List.of();
        }).when(worker).claim(any(), anyInt());
        new ApplicationContextRunner().withUserConfiguration(EventReminderScheduler.class)
                .withBean(ReminderWorker.class, () -> worker)
                .withPropertyValues("app.event-reminders.enabled=true", "app.event-reminders.delay-ms=600000")
                .run(context -> {
                    assertThat(context).hasSingleBean(EventReminderScheduler.class);
                    assertThat(ran.await(5, TimeUnit.SECONDS)).isTrue();
                });
    }
}

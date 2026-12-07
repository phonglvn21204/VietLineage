package com.company.project.module.restoration;

import com.company.project.module.restoration.service.RestorationProcessingService;
import com.company.project.module.restoration.support.RestorationWorker;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.scheduling.annotation.ScheduledAnnotationBeanPostProcessor;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

class RestorationWorkerTest {
    @Test
    void enabledWorkerSchedulesWithoutAnyOtherModule() {
        new ApplicationContextRunner().withUserConfiguration(RestorationWorker.class)
                .withBean(RestorationProcessingService.class, () -> mock(RestorationProcessingService.class))
                .withPropertyValues("app.restoration.worker.enabled=true", "app.restoration.worker.delay-ms=60000")
                .run(context -> {
                    assertThat(context).hasSingleBean(RestorationWorker.class);
                    var scheduler = context.getBean(ScheduledAnnotationBeanPostProcessor.class);
                    assertThat(scheduler.getScheduledTasks()).hasSize(1);
                });
    }
}

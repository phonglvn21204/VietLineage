package com.company.project.module.restoration.support;

import com.company.project.module.restoration.service.RestorationProcessingService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.stereotype.Component;

@Component
@EnableScheduling
@RequiredArgsConstructor
@Slf4j
@ConditionalOnProperty(name = "app.restoration.worker.enabled", havingValue = "true")
public class RestorationWorker {
    private final RestorationProcessingService processing;

    @Scheduled(fixedDelayString = "${app.restoration.worker.delay-ms:5000}")
    public void run() {
        long started = System.nanoTime();
        log.debug("Restoration worker pass started");
        try {
            processing.tick();
            log.debug("Restoration worker pass completed durationMs={}",
                    (System.nanoTime() - started) / 1_000_000);
        } catch (RuntimeException ex) {
            log.error("Restoration worker pass failed durationMs={}; durable requests retained",
                    (System.nanoTime() - started) / 1_000_000, ex);
        }
    }
}

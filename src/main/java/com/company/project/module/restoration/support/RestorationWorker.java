package com.company.project.module.restoration.support;

import com.company.project.module.restoration.service.RestorationProcessingService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
@Slf4j
@ConditionalOnProperty(name = "app.restoration.worker.enabled", havingValue = "true")
public class RestorationWorker {
    private final RestorationProcessingService processing;

    @Scheduled(fixedDelayString = "${app.restoration.worker.delay-ms:5000}")
    public void run() {
        try {
            processing.tick();
        } catch (RuntimeException ex) {
            log.warn("Restoration worker pass failed; durable requests retained");
        }
    }
}

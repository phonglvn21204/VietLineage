package com.company.project.module.clan.support;

import com.company.project.module.clan.repository.InactivitySuccessionRepository;
import com.company.project.module.clan.service.InactivitySuccessionService;
import java.util.List;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.data.domain.PageRequest;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.stereotype.Component;

@Component
@EnableScheduling
@RequiredArgsConstructor
@Slf4j
@ConditionalOnProperty(name = "app.inactivity-succession.enabled", havingValue = "true", matchIfMissing = true)
public class InactivitySuccessionWorker {
    private final InactivitySuccessionRepository policies;
    private final InactivitySuccessionService service;

    @Scheduled(fixedDelayString = "${app.inactivity-succession.delay-ms:3600000}",
            initialDelayString = "${app.inactivity-succession.initial-delay-ms:30000}")
    public void tick() {
        long after = 0;
        while (true) {
            var ids = policies.scan(after, List.of("PENDING", "ACTIVE", "WAITING"), PageRequest.of(0, 100));
            if (ids.isEmpty()) { return; }
            for (Long id : ids) {
                try {
                    service.evaluate(id);
                } catch (RuntimeException ex) {
                    log.warn("Inactivity succession evaluation failed for clanId={}, type={}", id, ex.getClass().getSimpleName());
                }
                after = id;
            }
        }
    }
}

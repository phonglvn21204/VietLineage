package com.company.project.module.clan.support;

import java.time.Clock;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class SuccessionClockConfig {
    @Bean
    public Clock successionClock() {
        return Clock.systemUTC();
    }
}

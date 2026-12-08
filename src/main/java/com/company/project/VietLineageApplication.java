package com.company.project;

import com.company.project.common.time.BusinessTime;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Bean;
import org.springframework.data.auditing.DateTimeProvider;
import org.springframework.data.jpa.repository.config.EnableJpaAuditing;

import java.util.Optional;

@SpringBootApplication
@EnableJpaAuditing(dateTimeProviderRef = "utcAuditTime")
public class VietLineageApplication {
    @Bean
    DateTimeProvider utcAuditTime() {
        return () -> Optional.of(BusinessTime.nowUtc());
    }

    public static void main(String[] args) {
        SpringApplication.run(VietLineageApplication.class, args);
    }
}


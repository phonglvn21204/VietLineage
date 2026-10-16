package com.company.project.module.moderation;

import com.company.project.module.moderation.support.ReportQuotaPolicy;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

import java.util.Optional;

@TestConfiguration
class SyntheticReportQuotaConfiguration {
    @Bean
    @Primary
    SyntheticQuotaPolicy syntheticQuotaPolicy() {
        return new SyntheticQuotaPolicy();
    }

    static class SyntheticQuotaPolicy implements ReportQuotaPolicy {
        volatile Scope binding;

        @Override
        public Optional<Scope> scope() {
            return Optional.ofNullable(binding);
        }
    }
}

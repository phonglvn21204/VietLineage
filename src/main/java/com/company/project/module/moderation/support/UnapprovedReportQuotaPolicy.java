package com.company.project.module.moderation.support;

import org.springframework.stereotype.Component;

import java.util.Optional;

@Component
public class UnapprovedReportQuotaPolicy implements ReportQuotaPolicy {
    @Override
    public Optional<Scope> scope() {
        return Optional.empty();
    }
}

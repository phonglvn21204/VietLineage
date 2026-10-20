package com.company.project.module.moderation.support;

import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;

public final class ReportPages {
    public static final int MAX_OFFSET = 100_000;
    public static final int MAX_CONTEXT_ACTORS = 256;

    private ReportPages() {
    }

    public static PageRequest receipts(int page, int size) {
        if (page < 0 || size < 1 || size > 100 || (long) page * size > MAX_OFFSET) {
            throw new IllegalArgumentException("Invalid report page");
        }
        return PageRequest.of(page, size, Sort.by(Sort.Order.desc("submittedAt"), Sort.Order.desc("id")));
    }
}

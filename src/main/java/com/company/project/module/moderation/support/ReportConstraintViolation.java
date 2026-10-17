package com.company.project.module.moderation.support;

import org.hibernate.exception.ConstraintViolationException;

import java.util.Locale;
import java.util.Set;

public final class ReportConstraintViolation {
    private static final Set<String> UNIQUE = Set.of("uk_report_request", "uk_report_open");
    private static final Set<String> REFERENCES = Set.of("fk_report_live_website", "fk_report_live_post",
            "fk_report_live_tree", "fk_report_live_member", "fk_report_live_relationship");

    private ReportConstraintViolation() {
    }

    public static String recognizedName(Throwable error) {
        for (Throwable cause = error; cause != null; cause = cause.getCause()) {
            if (cause instanceof ConstraintViolationException constraint && constraint.getConstraintName() != null) {
                String name = constraint.getConstraintName().toLowerCase(Locale.ROOT);
                if (("23505".equals(constraint.getSQLState()) && UNIQUE.contains(name))
                        || ("23503".equals(constraint.getSQLState()) && REFERENCES.contains(name))) {
                    return name;
                }
            }
        }
        return null;
    }
}

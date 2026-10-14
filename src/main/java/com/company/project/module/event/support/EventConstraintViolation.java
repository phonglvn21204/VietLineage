package com.company.project.module.event.support;

import org.hibernate.exception.ConstraintViolationException;

import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class EventConstraintViolation {
    // Known inbound Event FKs from immutable V1 and the Donation V2 expansion.
    private static final Set<String> DEPENDENCY_FKS = Set.of(
            "fkelftp4x6uecyry3nbjg8wv3rn", "fkfmuc0iur9gdu3nnlxjmslbito", "fkh1op3uneorrw24lyv4eya6mg3",
            "fk_campaign_event", "fk_campaign_event_scope");
    private static final Pattern H2_CONSTRAINT = Pattern.compile("^\"?([A-Za-z_][A-Za-z0-9_]*):");

    private EventConstraintViolation() {
    }

    public static boolean deleteDependency(Throwable error) {
        for (Throwable cause = error; cause != null; cause = cause.getCause()) {
            if (cause instanceof ConstraintViolationException constraint
                    && "23503".equals(constraint.getSQLState()) && knownConstraint(constraint)) {
                return true;
            }
        }
        return false;
    }

    private static boolean knownConstraint(ConstraintViolationException constraint) {
        String name = constraint.getConstraintName();
        if (name == null) {
            return false;
        }
        if (DEPENDENCY_FKS.contains(name.toLowerCase(Locale.ROOT))) {
            return true;
        }
        // H2's Hibernate metadata includes a quoted identifier followed by ": table ...".
        // Match only that anchored identifier for this vendor, never search arbitrary SQL text.
        if (constraint.getSQLException().getClass().getName()
                .equals("org.h2.jdbc.JdbcSQLIntegrityConstraintViolationException")) {
            Matcher match = H2_CONSTRAINT.matcher(name);
            return match.find() && DEPENDENCY_FKS.contains(match.group(1).toLowerCase(Locale.ROOT));
        }
        return false;
    }
}

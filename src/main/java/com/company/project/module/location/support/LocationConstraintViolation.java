package com.company.project.module.location.support;

import org.hibernate.exception.ConstraintViolationException;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class LocationConstraintViolation {
    // Existing V1 and JPA-generated events.location_id FK; no schema rename is needed.
    private static final String EVENT_LOCATION_FK = "fk7a9tiyl3gaugxrtjc2m97awui";
    private static final Pattern H2_CONSTRAINT = Pattern.compile("^\"?([A-Za-z_][A-Za-z0-9_]*):");

    private LocationConstraintViolation() {
    }

    public static boolean eventReference(Throwable error) {
        for (Throwable cause = error; cause != null; cause = cause.getCause()) {
            if (cause instanceof ConstraintViolationException constraint
                    && "23503".equals(constraint.getSQLState()) && matches(constraint)) {
                return true;
            }
        }
        return false;
    }

    private static boolean matches(ConstraintViolationException constraint) {
        String name = constraint.getConstraintName();
        if (name == null) {
            return false;
        }
        if ((EVENT_LOCATION_FK.equals(name.toLowerCase(Locale.ROOT)) || "fk_heritage_location".equals(name.toLowerCase(Locale.ROOT)))) {
            return true;
        }
        if (constraint.getSQLException().getClass().getName()
                .equals("org.h2.jdbc.JdbcSQLIntegrityConstraintViolationException")) {
            Matcher match = H2_CONSTRAINT.matcher(name);
            return match.find() && (EVENT_LOCATION_FK.equals(match.group(1).toLowerCase(Locale.ROOT)) || "fk_heritage_location".equals(match.group(1).toLowerCase(Locale.ROOT)));
        }
        return false;
    }
}

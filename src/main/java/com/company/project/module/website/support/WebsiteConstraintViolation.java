package com.company.project.module.website.support;

import org.hibernate.exception.ConstraintViolationException;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class WebsiteConstraintViolation {
    private static final Set<String> UNIQUE = Set.of("uk_clan_websites_clan", "uk_clan_websites_slug", "uk_posts_website_slug", "uk_website_themes_code");
    private static final Pattern H2_INDEX = Pattern.compile(
            "^\"?public\\.(uk_clan_websites_(?:clan|slug))_index_[a-z0-9]+ on public\\.clan_websites\\(");
    private static final Pattern H2_POST_INDEX = Pattern.compile(
            "^\"?public\\.(uk_posts_website_slug)_index_[a-z0-9]+ on public\\.posts\\(");

    private static final Pattern H2_THEME_INDEX = Pattern.compile(
            "^\"?public\\.(uk_website_themes_code)_index_[a-z0-9]+ on public\\.website_themes\\(");

    private WebsiteConstraintViolation() {
    }

    public static String uniqueName(Throwable error) {
        for (Throwable cause = error; cause != null; cause = cause.getCause()) {
            if (cause instanceof ConstraintViolationException constraint && "23505".equals(constraint.getSQLState())
                    && constraint.getConstraintName() != null) {
                String name = constraint.getConstraintName().toLowerCase(Locale.ROOT);
                if (UNIQUE.contains(name)) {
                    return name;
                }
                if (constraint.getSQLException().getClass().getName()
                        .equals("org.h2.jdbc.JdbcSQLIntegrityConstraintViolationException")) {
                    Matcher match = H2_INDEX.matcher(name);
                    if (match.find()) {
                        return match.group(1);
                    }
                    match = H2_THEME_INDEX.matcher(name);
                    if (match.find()) {
                        return match.group(1);
                    }
                    match = H2_POST_INDEX.matcher(name);
                    if (match.find()) {
                        return match.group(1);
                    }
                }
            }
        }
        return null;
    }
}

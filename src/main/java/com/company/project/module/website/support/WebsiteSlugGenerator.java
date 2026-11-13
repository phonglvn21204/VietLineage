package com.company.project.module.website.support;

import java.text.Normalizer;
import java.util.Locale;
import java.util.regex.Pattern;

public final class WebsiteSlugGenerator {
    private static final Pattern COMBINING_MARKS = Pattern.compile("\\p{InCombiningDiacriticalMarks}+");
    private static final Pattern NON_ALPHANUMERIC = Pattern.compile("[^a-z0-9]+");
    private static final Pattern MULTI_HYPHENS = Pattern.compile("-+");

    private WebsiteSlugGenerator() {
    }

    public static String slugify(String input) {
        if (input == null || input.trim().isEmpty()) {
            return "clan";
        }
        String text = input.trim().replace("đ", "d").replace("Đ", "d");
        String normalized = Normalizer.normalize(text, Normalizer.Form.NFD);
        String withoutMarks = COMBINING_MARKS.matcher(normalized).replaceAll("");
        String lower = withoutMarks.toLowerCase(Locale.ROOT);
        String hyphens = NON_ALPHANUMERIC.matcher(lower).replaceAll("-");
        String collapsed = MULTI_HYPHENS.matcher(hyphens).replaceAll("-");
        String trimmed = collapsed.replaceAll("^-+|-+$", "");

        if (trimmed.length() < 3) {
            trimmed = "clan-" + trimmed;
            trimmed = trimmed.replaceAll("^-+|-+$", "");
        }
        if (trimmed.length() > 63) {
            trimmed = trimmed.substring(0, 63).replaceAll("-+$", "");
        }
        if (WebsiteInput.RESERVED.contains(trimmed)) {
            trimmed = trimmed + "-clan";
        }
        return trimmed;
    }
}

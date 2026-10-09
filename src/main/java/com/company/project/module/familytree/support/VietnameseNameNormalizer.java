package com.company.project.module.familytree.support;

import com.company.project.common.exception.BadRequestException;

import java.text.Normalizer;
import java.util.Locale;
import java.util.regex.Pattern;

public final class VietnameseNameNormalizer {
    private static final Pattern SPACES =
            Pattern.compile("[\\s\\p{Z}]+", Pattern.UNICODE_CHARACTER_CLASS);
    private static final Pattern MARKS = Pattern.compile("\\p{M}+");

    private VietnameseNameNormalizer() {}

    public static String display(String text) {
        if (text == null) {
            throw new BadRequestException("Name is required");
        }
        String value =
                SPACES.matcher(Normalizer.normalize(text, Normalizer.Form.NFC))
                        .replaceAll(" ")
                        .strip();
        if (value.isEmpty()
                || value.length() > 255
                || value.codePoints().anyMatch(Character::isISOControl)) {
            throw new BadRequestException(
                    "Name must contain 1 to 255 characters without control characters");
        }
        return value;
    }

    public static String search(String text) {
        if (text == null) {
            return "";
        }
        String nfd = Normalizer.normalize(text, Normalizer.Form.NFD);
        return SPACES.matcher(
                        MARKS.matcher(nfd)
                                .replaceAll("")
                                .replace('đ', 'd')
                                .replace('Đ', 'D')
                                .toLowerCase(Locale.ROOT))
                .replaceAll(" ")
                .strip();
    }
}

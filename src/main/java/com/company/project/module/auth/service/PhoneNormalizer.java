package com.company.project.module.auth.service;

import com.company.project.common.exception.BadRequestException;
import com.google.i18n.phonenumbers.NumberParseException;
import com.google.i18n.phonenumbers.PhoneNumberUtil;
import com.google.i18n.phonenumbers.Phonenumber.PhoneNumber;
import org.springframework.stereotype.Component;

/**
 * Validates and normalizes phone numbers to E.164 format using Google's
 * libphonenumber library.
 *
 * <p>Default region is {@code VN} (Vietnam), so local formats like
 * {@code 0912345678} are resolved as Vietnamese numbers and normalized to
 * {@code +84912345678}. Numbers already in E.164 (starting with {@code +})
 * are parsed region-agnostically, so {@code +84912345678} and
 * {@code 0912345678} produce the same output.
 *
 * <p>Invalid or unparseable numbers throw {@link BadRequestException} rather
 * than silently producing a wrong E.164 string.
 */
@Component
public class PhoneNormalizer {

    private static final String DEFAULT_REGION = "VN";
    private static final PhoneNumberUtil PHONE_UTIL = PhoneNumberUtil.getInstance();

    /**
     * Masks all but the first 4 characters for safe log/message inclusion.
     */
    private static String mask(String phone) {
        if (phone.length() <= 4) return "***";
        return phone.substring(0, 4) + "***";
    }

    /**
     * Parses {@code raw} and returns its E.164 representation.
     *
     * @param raw phone string as entered by the user (e.g. {@code 0912345678}
     *            or {@code +84912345678})
     * @return normalized E.164 string (e.g. {@code +84912345678})
     * @throws BadRequestException if the number cannot be parsed or is not
     *                             a valid number
     */
    public String normalize(String raw) {
        if (raw == null || raw.isBlank()) {
            throw new BadRequestException("Phone number must not be blank");
        }
        String trimmed = raw.strip();
        try {
            PhoneNumber parsed = PHONE_UTIL.parse(trimmed, DEFAULT_REGION);
            if (!PHONE_UTIL.isValidNumber(parsed)) {
                throw new BadRequestException("Invalid phone number: " + mask(trimmed));
            }
            if (parsed.getCountryCode() != 84) {
                throw new BadRequestException("Only Vietnamese phone numbers are supported");
            }
            return PHONE_UTIL.format(parsed, PhoneNumberUtil.PhoneNumberFormat.E164);
        } catch (NumberParseException e) {
            throw new BadRequestException("Invalid phone number format: " + mask(trimmed));
        }
    }
}


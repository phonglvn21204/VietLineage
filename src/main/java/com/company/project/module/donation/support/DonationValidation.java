package com.company.project.module.donation.support;

import com.company.project.module.donation.exception.DonationException;

import java.math.BigDecimal;
import java.math.RoundingMode;

public final class DonationValidation {
    public static final BigDecimal MAX_AMOUNT = new BigDecimal("999999999999");
    public static final String CURRENCY = "VND";
    public static final int MAX_MESSAGE_LENGTH = 255;

    private DonationValidation() {
    }

    public static BigDecimal amount(BigDecimal value) {
        BigDecimal result = wholeNonNegative(value);
        if (result.signum() == 0 || result.compareTo(MAX_AMOUNT) > 0) {
            throw DonationException.invalidRequest();
        }
        return result;
    }

    public static BigDecimal recordedAmount(BigDecimal value) {
        BigDecimal result = wholeNonNegative(value);
        if (result.compareTo(MAX_AMOUNT) > 0) {
            throw DonationException.invalidRequest();
        }
        return result;
    }

    public static BigDecimal wholeNonNegative(BigDecimal value) {
        if (value == null || value.signum() < 0) {
            throw DonationException.invalidRequest();
        }
        try {
            return value.setScale(0, RoundingMode.UNNECESSARY);
        } catch (ArithmeticException ex) {
            throw DonationException.invalidRequest();
        }
    }

    public static String currency(String value) {
        if (!CURRENCY.equals(value)) {
            throw DonationException.invalidRequest();
        }
        return value;
    }

    public static long version(long value) {
        if (value < 0) {
            throw DonationException.invalidRequest();
        }
        return value;
    }

    public static String message(String value) {
        if (value == null) {
            return null;
        }
        String result = value.trim();
        if (result.length() > MAX_MESSAGE_LENGTH) {
            throw DonationException.invalidRequest();
        }
        return result.isEmpty() ? null : result;
    }
}

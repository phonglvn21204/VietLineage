package com.company.project.module.moderation.support;

import java.math.BigInteger;
import java.time.Duration;
import java.time.Instant;

public final class ReportQuotaTokens {
    public static final long TOKEN_UNITS = 60_000_000L;

    private ReportQuotaTokens() {
    }

    public static long refill(long credit, int ratePerMinute, int burst, Instant previous, Instant now) {
        long ceiling = Math.multiplyExact((long) burst, TOKEN_UNITS);
        if (ratePerMinute <= 0 || burst <= 0 || credit < 0 || credit > ceiling || now.isBefore(previous)) {
            throw new IllegalArgumentException("Invalid Report quota refill");
        }
        Duration elapsed = Duration.between(previous, now);
        BigInteger micros = BigInteger.valueOf(elapsed.getSeconds()).multiply(BigInteger.valueOf(1_000_000))
                .add(BigInteger.valueOf(elapsed.getNano() / 1_000));
        BigInteger refill = micros.multiply(BigInteger.valueOf(ratePerMinute)).add(BigInteger.valueOf(credit));
        return refill.min(BigInteger.valueOf(ceiling)).longValueExact();
    }
}

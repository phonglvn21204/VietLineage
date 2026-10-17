package com.company.project.module.moderation;

import com.company.project.module.moderation.support.ReportQuotaTokens;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ReportQuotaTokensTest {
    private static final Instant TIME = Instant.parse("2026-10-15T00:00:00Z");

    @ParameterizedTest
    @CsvSource({"60,10", "20,5", "300,30", "600,60"})
    void approvedRatesUseExactMicrosecondUnits(int rate, int burst) {
        assertThat(ReportQuotaTokens.refill(0, rate, burst, TIME, TIME.plusNanos(1000))).isEqualTo(rate);
        assertThat(ReportQuotaTokens.refill(0, rate, burst, TIME, TIME.plusNanos(999))).isZero();
        assertThat(ReportQuotaTokens.refill(0, rate, burst, TIME, TIME.plusSeconds(60)))
                .isEqualTo(burst * ReportQuotaTokens.TOKEN_UNITS);
    }

    @Test
    void enormousElapsedTimeClampsWithoutMultiplicationOverflow() {
        assertThat(ReportQuotaTokens.refill(0, Integer.MAX_VALUE, Integer.MAX_VALUE, Instant.MIN, Instant.MAX))
                .isEqualTo(Integer.MAX_VALUE * ReportQuotaTokens.TOKEN_UNITS);
    }

    @Test
    void backwardsClockDoesNotRefillOrResetUsage() {
        assertThatThrownBy(() -> ReportQuotaTokens.refill(10, 60, 10, TIME, TIME.minusNanos(1)))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @ParameterizedTest
    @CsvSource({"-1,60,10", "600000001,60,10", "0,0,10", "0,60,0", "0,-1,10"})
    void invalidCreditOrParametersAreRejected(long credit, int rate, int burst) {
        assertThatThrownBy(() -> ReportQuotaTokens.refill(credit, rate, burst, TIME, TIME))
                .isInstanceOf(IllegalArgumentException.class);
    }
}

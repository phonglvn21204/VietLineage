package com.company.project.module.subscription.validator;

import com.company.project.module.subscription.exception.SubscriptionException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.time.LocalDateTime;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PlatformAdminInputBoundaryTest {
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final String PLAN = "{\"code\":\"PREMIUM\",\"name\":\"Synthetic plan\",\"price\":5000,\"currency\":\"VND\","
            + "\"durationDays\":365,\"maxTrees\":3,\"maxMembers\":200,\"maxRetroRestorations\":10,\"saleEnabled\":true,\"reasonCode\":\"ADMIN_SET\"}";

    @ParameterizedTest
    @MethodSource("invalidPlanFields")
    void planCreationRejectsUnsupportedPricesQuotasAndAuditFields(String field, String raw) throws Exception {
        ObjectNode payload = (ObjectNode) JSON.readTree(PLAN);
        payload.set(field, JSON.readTree(raw));
        assertThatThrownBy(() -> PlatformAdminInput.plan(payload.toString(), true)).isInstanceOf(SubscriptionException.class);
    }

    static Stream<Arguments> invalidPlanFields() {
        return Stream.of(Arguments.of("code", "\"FREE\""), Arguments.of("code", "\"lower\""),
                Arguments.of("code", "null"), Arguments.of("code", "\"A\""), Arguments.of("code", "\"" + "A".repeat(101) + "\""),
                Arguments.of("version", "0"), Arguments.of("sourceRevisionId", "null"),
                Arguments.of("price", "null"), Arguments.of("price", "\"5000\""), Arguments.of("price", "0"),
                Arguments.of("price", "-1"), Arguments.of("price", "10000000000"), Arguments.of("price", "5000.1"),
                Arguments.of("price", "4999"), Arguments.of("currency", "\"USD\""),
                Arguments.of("saleEnabled", "\"true\""), Arguments.of("durationDays", "0"), Arguments.of("durationDays", "3651"),
                Arguments.of("maxTrees", "-1"), Arguments.of("maxMembers", "1000001"),
                Arguments.of("maxRetroRestorations", "1.5"), Arguments.of("maxTrees", "9223372036854775808"),
                Arguments.of("reasonCode", "\"lower\""), Arguments.of("reasonCode", "\"A\""),
                Arguments.of("name", "\" \""), Arguments.of("description", "123"),
                Arguments.of("description", "\"" + "x".repeat(4001) + "\""),
                Arguments.of("note", "\"" + "x".repeat(501) + "\""), Arguments.of("unknown", "true"));
    }

    @Test
    void unsoldPlanCanUseSmallWholePriceAndMaximumValidQuotas() throws Exception {
        ObjectNode payload = (ObjectNode) JSON.readTree(PLAN);
        payload.put("price", 1).put("saleEnabled", false).put("durationDays", 3650)
                .put("maxTrees", 1000000).put("maxMembers", 0).put("maxRetroRestorations", 1000000);
        payload.putNull("description").putNull("note");
        var command = PlatformAdminInput.plan(payload.toString(), true);
        assertThat(command.code()).isEqualTo("PREMIUM");
        assertThat(command.version()).isNull();
        assertThat(command.terms().price()).isEqualByComparingTo("1");
        assertThat(command.terms().durationDays()).isEqualTo(3650);
        assertThat(command.terms().maxTrees()).isEqualTo(1000000);
        assertThat(command.terms().maxMembers()).isZero();
        assertThat(command.terms().saleEnabled()).isFalse();
    }

    @ParameterizedTest
    @ValueSource(strings = {"code", "missing-sale", "negative-version", "bad-source", "missing-version"})
    void planUpdatesNeedTheCurrentVersionAndCannotChangeTheCode(String invalid) throws Exception {
        ObjectNode payload = (ObjectNode) JSON.readTree(PLAN);
        payload.remove("code");
        payload.put("version", 0);
        switch (invalid) {
            case "code" -> payload.putNull("code");
            case "missing-sale" -> payload.remove("saleEnabled");
            case "negative-version" -> payload.put("version", -1);
            case "bad-source" -> payload.put("sourceRevisionId", 0);
            case "missing-version" -> payload.remove("version");
            default -> throw new IllegalArgumentException(invalid);
        }
        assertThatThrownBy(() -> PlatformAdminInput.plan(payload.toString(), false)).isInstanceOf(SubscriptionException.class);
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "null", "[]", "{}", "{} {}", "{\"code\":\"PREMIUM\",\"code\":\"OTHER\"}"})
    void malformedOrAmbiguousCommandsCannotBeAccepted(String raw) {
        assertThatThrownBy(() -> PlatformAdminInput.plan(raw, true)).isInstanceOf(SubscriptionException.class);
    }

    @Test
    void rawUtf8PayloadHasABoundedBudget() {
        String body = "{\"note\":\"" + "ệ".repeat(6000) + "\"}";
        assertThatThrownBy(() -> PlatformAdminInput.settings(body)).isInstanceOf(SubscriptionException.class);
    }

    @ParameterizedTest
    @ValueSource(strings = {"1999-12-31T23:59:59", "3000-01-01T00:00:00", "2026-12-01", "2026-12-01T00:00:00Z", "not-a-time"})
    void adminTimeFiltersAreLocalAndWithinTheDocumentedYears(String raw) {
        assertThatThrownBy(() -> PlatformAdminInput.time(raw)).isInstanceOf(SubscriptionException.class);
    }

    @Test
    void validTimeBoundsAndAbsentFilterArePreserved() {
        assertThat(PlatformAdminInput.time(null)).isNull();
        assertThat(PlatformAdminInput.time(" ")).isNull();
        assertThat(PlatformAdminInput.time("2000-01-01T00:00:00")).isEqualTo(LocalDateTime.of(2000, 1, 1, 0, 0));
        assertThat(PlatformAdminInput.time("2999-12-31T23:59:59")).isEqualTo(LocalDateTime.of(2999, 12, 31, 23, 59, 59));
    }
}

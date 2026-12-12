package com.company.project.module.eventfinance.validator;

import com.company.project.module.eventfinance.exception.EventFinanceException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.HttpHeaders;
import org.springframework.util.LinkedMultiValueMap;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class EventFinanceInputBoundaryTest {
    private static final ObjectMapper JSON = new ObjectMapper();
    private final EventFinanceInput input = new EventFinanceInput(JSON);

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"null", "true", "[]", "{", "{} {}"})
    void malformedOrNonObjectPayloadsAreRejected(String raw) {
        assertThatThrownBy(() -> input.read(raw, Set.of())).isInstanceOf(EventFinanceException.class);
    }

    @Test
    void rawSizeLimitIsEnforcedBeforeParsing() {
        assertThatThrownBy(() -> input.read(" ".repeat(32769), Set.of())).isInstanceOf(EventFinanceException.class);
        assertThat(input.read("{}" + " ".repeat(32766), Set.of()).isObject()).isTrue();
    }

    static Stream<Arguments> invalidCashFields() {
        return Stream.of(
                Arguments.of("expectedVersion", "null"), Arguments.of("expectedVersion", "-1"),
                Arguments.of("expectedVersion", "1.5"), Arguments.of("expectedVersion", "9223372036854775808"),
                Arguments.of("donorId", "0"), Arguments.of("donorId", "null"),
                Arguments.of("collectedById", "0"), Arguments.of("collectedById", "\"1\""),
                Arguments.of("receiptNumber", "null"), Arguments.of("receiptNumber", "true"),
                Arguments.of("receiptNumber", "\"  \""), Arguments.of("receiptNumber", "\"bad\\nheader\""),
                Arguments.of("amount", "0"), Arguments.of("amount", "1000000000000"),
                Arguments.of("receivedAt", "\"2026-01-01\""), Arguments.of("receivedAt", "\"0000-01-01T00:00:00\""),
                Arguments.of("receivedAt", "\"2026-02-30T00:00:00\""), Arguments.of("note", "null"));
    }

    @ParameterizedTest(name = "{0}={1}")
    @MethodSource("invalidCashFields")
    void cashCannotAcceptImpreciseIdentifiersAmountsOrDates(String field, String raw) throws Exception {
        ObjectNode cash = (ObjectNode) JSON.readTree("""
                {"expectedVersion":0,"donorId":1,"collectedById":2,"receiptNumber":"R1",
                 "amount":1,"receivedAt":"2026-01-01T00:00:00","note":"Synthetic note"}
                """);
        cash.set(field, JSON.readTree(raw));
        assertThatThrownBy(() -> input.cash(cash.toString())).isInstanceOf(EventFinanceException.class);
    }

    @ParameterizedTest
    @ValueSource(strings = {"NO_ITEMS", "NULL_ITEMS", "WRONG_ITEMS", "EMPTY_ITEMS", "TOO_MANY_ITEMS", "ZERO_TOTAL", "NAME_TOO_LONG", "DESCRIPTION_TYPE", "UNKNOWN_ENV"})
    void invalidBudgetsCannotBecomeAPlan(String scenario) throws Exception {
        ObjectNode body = (ObjectNode) JSON.readTree("""
                {"name":"Budget","purpose":"Meeting","environment":"SANDBOX", "items":[{"name":"Flowers","quantity":1,"unitCost":1}]}
                """);
        var row = (ObjectNode) body.path("items").get(0);
        switch (scenario) {
            case "NO_ITEMS" -> body.remove("items");
            case "NULL_ITEMS" -> body.putNull("items");
            case "WRONG_ITEMS" -> body.putObject("items");
            case "EMPTY_ITEMS" -> body.putArray("items");
            case "TOO_MANY_ITEMS" -> {
                var many = body.putArray("items");
                for (int i = 0; i < 101; i++) {
                    many.add(row.deepCopy());
                }
            }
            case "ZERO_TOTAL" -> row.put("unitCost", 0);
            case "NAME_TOO_LONG" -> body.put("name", "a".repeat(256));
            case "DESCRIPTION_TYPE" -> row.put("description", 12);
            case "UNKNOWN_ENV" -> body.put("environment", "TEST");
            default -> throw new IllegalArgumentException(scenario);
        }
        assertThatThrownBy(() -> input.plan(body.toString(), false)).isInstanceOf(EventFinanceException.class);
    }

    @Test
    void revisionMayAddItemsButCannotRepeatAnIdOrExceedTheCombinedLimit() throws Exception {
        var revision = input.budgetRevision("""
                {"expectedVersion":0,"reason":"Additional item","items":[{"id":1,"quantity":1,"unitCost":0}],
                 "newItems":[{"name":"New","quantity":1,"unitCost":10}]}
                """);
        assertThat(revision.items()).hasSize(1);
        assertThat(revision.newItems()).hasSize(1);
        for (String rows : List.of("null", "{}", "[]", "[{\"id\":1,\"quantity\":1,\"unitCost\":0},{\"id\":1,\"quantity\":1,\"unitCost\":0}]")) {
            String raw = "{\"expectedVersion\":0,\"reason\":\"Reason\",\"items\":" + rows + "}";
            assertThatThrownBy(() -> input.budgetRevision(raw)).isInstanceOf(EventFinanceException.class);
        }
        ObjectNode body = (ObjectNode) JSON.readTree("{\"expectedVersion\":0,\"reason\":\"Reason\",\"items\":[{\"id\":1,\"quantity\":1,\"unitCost\":0}]}");
        body.putObject("newItems");
        assertThatThrownBy(() -> input.budgetRevision(body.toString())).isInstanceOf(EventFinanceException.class);
        var extra = body.putArray("newItems");
        for (int i = 0; i < 100; i++) {
            extra.addObject().put("name", "New").put("quantity", 1).put("unitCost", 1);
        }
        assertThatThrownBy(() -> input.budgetRevision(body.toString())).isInstanceOf(EventFinanceException.class);
    }

    @Test
    void collectionDeadlineDistinguishesExplicitRemovalFromAnOmittedCommand() {
        assertThat(input.collectionDeadline("{\"expectedVersion\":0,\"reason\":\"Remove deadline\",\"closesAt\":null}").closesAt()).isNull();
        assertThat(input.collectionDeadline("{\"expectedVersion\":0,\"reason\":\"Close\",\"closesAt\":\"2026-12-31T12:00:00\"}").closesAt())
                .isEqualTo("2026-12-31T12:00:00");
        assertThatThrownBy(() -> input.collectionDeadline("{\"expectedVersion\":0,\"reason\":\"Missing\"}"))
                .isInstanceOf(EventFinanceException.class);
    }

    @ParameterizedTest
    @ValueSource(strings = {"NO_KEY", "MULTIPLE_KEYS", "BAD_KEY", "NO_CONTENT_TYPE", "BAD_CONTENT_TYPE", "MALFORMED_CONTENT_TYPE", "QUERY"})
    void commandsRequireExactlyOneValidKeyAndJsonWithoutQueryParameters(String scenario) {
        var headers = new HttpHeaders();
        headers.set(HttpHeaders.CONTENT_TYPE, "application/json");
        headers.set("Idempotency-Key", "synthetic-key");
        var query = new LinkedMultiValueMap<String, String>();
        switch (scenario) {
            case "NO_KEY" -> headers.remove("Idempotency-Key");
            case "MULTIPLE_KEYS" -> headers.add("Idempotency-Key", "another-key");
            case "BAD_KEY" -> headers.set("Idempotency-Key", "bad key");
            case "NO_CONTENT_TYPE" -> headers.remove(HttpHeaders.CONTENT_TYPE);
            case "BAD_CONTENT_TYPE" -> headers.set(HttpHeaders.CONTENT_TYPE, "text/plain");
            case "MALFORMED_CONTENT_TYPE" -> headers.set(HttpHeaders.CONTENT_TYPE, "broken");
            case "QUERY" -> query.add("override", "true");
            default -> throw new IllegalArgumentException(scenario);
        }
        assertThatThrownBy(() -> input.key(headers, query)).isInstanceOf(EventFinanceException.class);
    }

    @ParameterizedTest
    @ValueSource(strings = {"MISSING", "EMPTY", "MULTIPLE", "NEGATIVE", "NOT_NUMBER", "OVERFLOW", "ZERO_SIZE", "LARGE_SIZE", "UNKNOWN"})
    void malformedPaginationCannotReachRepositoryQueries(String scenario) {
        var query = new LinkedMultiValueMap<String, String>();
        switch (scenario) {
            case "MISSING" -> query.put("page", null);
            case "EMPTY" -> query.put("page", List.of());
            case "MULTIPLE" -> query.put("page", List.of("1", "2"));
            case "NEGATIVE" -> query.add("page", "-1");
            case "NOT_NUMBER" -> query.add("page", "x");
            case "OVERFLOW" -> query.add("page", "9999999999");
            case "ZERO_SIZE" -> query.add("size", "0");
            case "LARGE_SIZE" -> query.add("size", "101");
            case "UNKNOWN" -> query.add("other", "1");
            default -> throw new IllegalArgumentException(scenario);
        }
        assertThatThrownBy(() -> input.page(query)).isInstanceOf(EventFinanceException.class);
    }
}

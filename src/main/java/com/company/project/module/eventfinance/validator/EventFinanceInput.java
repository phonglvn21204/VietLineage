package com.company.project.module.eventfinance.validator;

import com.company.project.module.eventfinance.dto.request.EventFinanceRequests;
import com.company.project.module.eventfinance.exception.EventFinanceException;
import com.company.project.module.storage.support.PrivateFinancialObjects;
import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import lombok.RequiredArgsConstructor;

import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.util.MultiValueMap;

import java.io.IOException;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

@Component
@RequiredArgsConstructor
public class EventFinanceInput {
    public static final BigDecimal MAX_AMOUNT = new BigDecimal("999999999999");
    private final ObjectMapper mapper;

    public JsonNode read(String raw, Set<String> allowed) {
        if (raw == null || raw.length() > 32768) {
            throw EventFinanceException.invalid();
        }
        try {
            JsonNode body =
                    mapper.readerFor(JsonNode.class)
                            .with(JsonParser.Feature.STRICT_DUPLICATE_DETECTION)
                            .with(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
                            .readValue(raw);
            object(body, allowed);
            return body;
        } catch (IOException failure) {
            throw EventFinanceException.invalid();
        }
    }

    public EventFinanceRequests.Plan plan(String raw, boolean update) {
        JsonNode n =
                read(
                        raw,
                        update
                                ? Set.of(
                                        "expectedVersion",
                                        "name",
                                        "purpose",
                                        "environment",
                                        "items")
                                : Set.of("name", "purpose", "environment", "items"));
        JsonNode rows = n.get("items");
        if (rows == null || !rows.isArray() || rows.isEmpty() || rows.size() > 100) {
            throw EventFinanceException.invalid();
        }
        List<EventFinanceRequests.BudgetItem> items = new ArrayList<>();
        BigDecimal total = BigDecimal.ZERO;
        for (JsonNode row : rows) {
            var item = budgetItem(row);
            total = total.add(item.unitCost().multiply(BigDecimal.valueOf(item.quantity())));
            items.add(item);
        }
        if (total.signum() <= 0 || total.compareTo(MAX_AMOUNT) > 0) {
            throw EventFinanceException.invalid();
        }
        return new EventFinanceRequests.Plan(
                update ? integer(n, "expectedVersion") : null,
                text(n, "name", 255, true),
                text(n, "purpose", 2000, true),
                choice(n, "environment", Set.of("SANDBOX", "LIVE")),
                List.copyOf(items));
    }

    public EventFinanceRequests.BudgetRevision budgetRevision(String raw) {
        JsonNode n = read(raw, Set.of("expectedVersion", "reason", "items", "newItems"));
        JsonNode rows = n.get("items");
        if (rows == null || !rows.isArray() || rows.isEmpty() || rows.size() > 100) {
            throw EventFinanceException.invalid();
        }
        var items = new ArrayList<EventFinanceRequests.BudgetRevisionItem>();
        var ids = new HashSet<Long>();
        for (JsonNode row : rows) {
            object(row, Set.of("id", "quantity", "unitCost"));
            long id = id(row, "id", true);
            long quantity = integer(row, "quantity");
            if (!ids.add(id) || quantity < 1 || quantity > 1_000_000) {
                throw EventFinanceException.invalid();
            }
            items.add(new EventFinanceRequests.BudgetRevisionItem(
                    id, quantity, money(row, "unitCost", true)));
        }
        var newItems = new ArrayList<EventFinanceRequests.BudgetItem>();
        JsonNode additions = n.get("newItems");
        if (additions != null) {
            if (!additions.isArray() || rows.size() + additions.size() > 100) {
                throw EventFinanceException.invalid();
            }
            for (JsonNode row : additions) {
                newItems.add(budgetItem(row));
            }
        }
        return new EventFinanceRequests.BudgetRevision(integer(n, "expectedVersion"),
                text(n, "reason", 2000, true), List.copyOf(items), List.copyOf(newItems));
    }

    private EventFinanceRequests.BudgetItem budgetItem(JsonNode row) {
        object(row, Set.of("name", "description", "quantity", "unitCost", "assigneeId"));
        long quantity = integer(row, "quantity");
        if (quantity < 1 || quantity > 1_000_000) {
            throw EventFinanceException.invalid();
        }
        return new EventFinanceRequests.BudgetItem(
                text(row, "name", 255, true), text(row, "description", 2000, false),
                quantity, money(row, "unitCost", true), id(row, "assigneeId", false));
    }

    public EventFinanceRequests.CollectionDeadline collectionDeadline(String raw) {
        JsonNode n = read(raw, Set.of("expectedVersion", "reason", "closesAt"));
        if (!n.has("closesAt")) {
            throw EventFinanceException.invalid();
        }
        return new EventFinanceRequests.CollectionDeadline(integer(n, "expectedVersion"),
                text(n, "reason", 2000, true), n.get("closesAt").isNull() ? null : date(n, "closesAt"));
    }

    public EventFinanceRequests.Cash cash(String raw) {
        JsonNode n =
                read(
                        raw,
                        Set.of(
                                "expectedVersion",
                                "donorId",
                                "collectedById",
                                "receiptNumber",
                                "amount",
                                "receivedAt",
                                "note"));
        return new EventFinanceRequests.Cash(
                integer(n, "expectedVersion"),
                id(n, "donorId", true),
                id(n, "collectedById", true),
                text(n, "receiptNumber", 128, true),
                money(n, "amount", false),
                date(n, "receivedAt"),
                text(n, "note", 2000, true));
    }

    public EventFinanceRequests.Expense expense(String raw) {
        JsonNode n =
                read(
                        raw,
                        Set.of(
                                "expectedVersion",
                                "budgetItemId",
                                "description",
                                "payee",
                                "method",
                                "amount"));
        return new EventFinanceRequests.Expense(
                integer(n, "expectedVersion"),
                id(n, "budgetItemId", true),
                text(n, "description", 2000, true),
                text(n, "payee", 255, true),
                choice(n, "method", Set.of("BANK_TRANSFER", "CASH")),
                money(n, "amount", false));
    }

    public EventFinanceRequests.Action action(String raw, Set<String> actions) {
        JsonNode n =
                read(
                        raw,
                        Set.of(
                                "expectedVersion",
                                "action",
                                "reason",
                                "proofId",
                                "amount",
                                "reference",
                                "occurredAt"));
        String action = choice(n, "action", actions);
        boolean transfer =
                Set.of("CONFIRM", "REFUND", "RECORD_PAYMENT", "RECORD_RETURN").contains(action);
        boolean amount = Set.of("REFUND", "RECORD_RETURN").contains(action);
        Set<String> allowed =
                amount
                        ? Set.of(
                                "expectedVersion",
                                "action",
                                "reason",
                                "proofId",
                                "amount",
                                "reference",
                                "occurredAt")
                        : action.equals("RECORD_PAYMENT")
                                ? Set.of(
                                        "expectedVersion",
                                        "action",
                                        "reason",
                                        "proofId",
                                        "reference",
                                        "occurredAt")
                                : action.equals("CONFIRM")
                                        ? Set.of("expectedVersion", "action", "reason", "proofId")
                                        : Set.of("expectedVersion", "action", "reason");
        object(n, allowed);
        return new EventFinanceRequests.Action(
                integer(n, "expectedVersion"),
                action,
                text(n, "reason", 2000, true),
                transfer ? id(n, "proofId", true) : null,
                amount ? money(n, "amount", false) : null,
                transfer && !action.equals("CONFIRM") ? text(n, "reference", 128, true) : null,
                transfer && !action.equals("CONFIRM") ? date(n, "occurredAt") : null);
    }

    public EventFinanceRequests.Proof proof(String raw) {
        JsonNode n =
                read(
                        raw,
                        Set.of(
                                "expectedVersion",
                                "purpose",
                                "cashContributionId",
                                "expenseId",
                                "mime",
                                "sizeBytes"));
        String purpose =
                choice(
                        n,
                        "purpose",
                        Set.of("CASH_RECEIPT", "CASH_REFUND", "EXPENSE_PAYMENT", "EXPENSE_RETURN"));
        Long cash = id(n, "cashContributionId", false);
        Long expense = id(n, "expenseId", false);
        if (purpose.startsWith("CASH_")
                ? cash == null || expense != null
                : expense == null || cash != null) {
            throw EventFinanceException.invalid();
        }
        String mime =
                choice(
                        n,
                        "mime",
                        Set.of("image/jpeg", "image/png", "image/webp", "application/pdf"));
        long size = integer(n, "sizeBytes");
        PrivateFinancialObjects.validate(mime, size);
        return new EventFinanceRequests.Proof(
                integer(n, "expectedVersion"), purpose, cash, expense, mime, size);
    }

    public long version(String raw) {
        return integer(read(raw, Set.of("expectedVersion")), "expectedVersion");
    }

    public EventFinanceRequests.Progress progress(String raw) {
        JsonNode n = read(raw, Set.of("expectedVersion", "workState"));
        return new EventFinanceRequests.Progress(
                integer(n, "expectedVersion"),
                choice(n, "workState", Set.of("TODO", "IN_PROGRESS", "DONE")));
    }

    public String key(HttpHeaders headers, MultiValueMap<String, String> query) {
        json(headers, query);
        List<String> keys = headers.get("Idempotency-Key");
        if (keys == null || keys.size() != 1 || !keys.get(0).matches("[A-Za-z0-9._:-]{1,128}")) {
            throw EventFinanceException.invalid();
        }
        return keys.get(0);
    }

    public void json(HttpHeaders headers, MultiValueMap<String, String> query) {
        noQuery(query);
        try {
            String type = headers.getFirst(HttpHeaders.CONTENT_TYPE);
            if (type == null
                    || !MediaType.APPLICATION_JSON.includes(MediaType.parseMediaType(type))) {
                throw EventFinanceException.invalid();
            }
        } catch (IllegalArgumentException failure) {
            throw EventFinanceException.invalid();
        }
    }

    public PageRequest page(MultiValueMap<String, String> query) {
        if (!Set.of("page", "size").containsAll(query.keySet())) {
            throw EventFinanceException.invalid();
        }
        int page = parameter(query, "page", 0);
        int size = parameter(query, "size", 20);
        if (size < 1 || size > 100 || (long) page * size > Integer.MAX_VALUE) {
            throw EventFinanceException.invalid();
        }
        return PageRequest.of(page, size, Sort.by(Sort.Direction.DESC, "id"));
    }

    public void noQuery(MultiValueMap<String, String> query) {
        if (!query.isEmpty()) {
            throw EventFinanceException.invalid();
        }
    }

    private int parameter(MultiValueMap<String, String> query, String key, int defaultValue) {
        if (!query.containsKey(key)) {
            return defaultValue;
        }
        List<String> values = query.get(key);
        if (values == null || values.size() != 1 || !values.get(0).matches("[0-9]{1,10}")) {
            throw EventFinanceException.invalid();
        }
        try {
            return Integer.parseInt(values.get(0));
        } catch (NumberFormatException failure) {
            throw EventFinanceException.invalid();
        }
    }

    private void object(JsonNode body, Set<String> allowed) {
        if (body == null || !body.isObject()) {
            throw EventFinanceException.invalid();
        }
        body.fieldNames()
                .forEachRemaining(
                        key -> {
                            if (!allowed.contains(key)) {
                                throw EventFinanceException.invalid();
                            }
                        });
    }

    private String text(JsonNode n, String key, int max, boolean required) {
        JsonNode value = n.get(key);
        if (value == null || value.isNull()) {
            if (required) {
                throw EventFinanceException.invalid();
            }
            return null;
        }
        if (!value.isTextual()) {
            throw EventFinanceException.invalid();
        }
        String result = value.textValue().strip();
        if (result.isBlank()
                || result.length() > max
                || result.codePoints().anyMatch(Character::isISOControl)) {
            throw EventFinanceException.invalid();
        }
        return result;
    }

    private String choice(JsonNode n, String key, Set<String> allowed) {
        String value = text(n, key, 40, true);
        if (!allowed.contains(value)) {
            throw EventFinanceException.invalid();
        }
        return value;
    }

    private long integer(JsonNode n, String key) {
        JsonNode value = n.get(key);
        if (value == null
                || !value.isIntegralNumber()
                || !value.canConvertToLong()
                || value.longValue() < 0) {
            throw EventFinanceException.invalid();
        }
        return value.longValue();
    }

    private Long id(JsonNode n, String key, boolean required) {
        if (!required && !n.hasNonNull(key)) {
            return null;
        }
        long result = integer(n, key);
        if (result == 0) {
            throw EventFinanceException.invalid();
        }
        return result;
    }

    private BigDecimal money(JsonNode n, String key, boolean zero) {
        BigDecimal value = BigDecimal.valueOf(integer(n, key));
        if ((!zero && value.signum() == 0) || value.compareTo(MAX_AMOUNT) > 0) {
            throw EventFinanceException.invalid();
        }
        return value;
    }

    private LocalDateTime date(JsonNode n, String key) {
        String value = text(n, key, 19, true);
        if (!value.matches("[0-9]{4}-[0-9]{2}-[0-9]{2}T[0-9]{2}:[0-9]{2}:[0-9]{2}")) {
            throw EventFinanceException.invalid();
        }
        try {
            LocalDateTime parsed = LocalDateTime.parse(value);
            if (parsed.getYear() < 1) {
                throw EventFinanceException.invalid();
            }
            return parsed;
        } catch (DateTimeParseException failure) {
            throw EventFinanceException.invalid();
        }
    }
}

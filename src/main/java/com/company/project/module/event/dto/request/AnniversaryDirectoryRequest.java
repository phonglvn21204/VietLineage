package com.company.project.module.event.dto.request;

import com.company.project.module.event.exception.EventException;
import org.springframework.util.MultiValueMap;

import java.time.DateTimeException;
import java.time.LocalDate;
import java.util.Set;

public record AnniversaryDirectoryRequest(
        int year, Integer month, LocalDate from, LocalDate to, String search, int page, int size) {
    public AnniversaryDirectoryRequest {
        if (year < 1900 || year > 2098 || month != null && (month < 1 || month > 12)
                || page < 0 || size < 1 || size > 100 || (long) page * size > Integer.MAX_VALUE
                || search != null && (search.length() > 120 || search.codePoints().anyMatch(Character::isISOControl))
                || (from == null) != (to == null)
                || from != null && (from.isAfter(to) || from.getYear() != year || to.getYear() != year)) {
            throw EventException.invalidRequest();
        }
    }

    public static AnniversaryDirectoryRequest fromQuery(MultiValueMap<String, String> query) {
        EventListRequest.requireParameters(query, Set.of("year", "month", "from", "to", "search", "page", "size"));
        String year = query.getFirst("year");
        if (year == null || !year.matches("[0-9]{4}")) {
            throw EventException.invalidRequest();
        }
        try {
            return new AnniversaryDirectoryRequest(Integer.parseInt(year),
                    query.containsKey("month") ? integer(query, "month", 0) : null,
                    date(query, "from"), date(query, "to"), query.getFirst("search"),
                    integer(query, "page", 0), integer(query, "size", 20));
        } catch (NumberFormatException | DateTimeException ex) {
            throw EventException.invalidRequest();
        }
    }

    private static int integer(MultiValueMap<String, String> query, String key, int fallback) {
        String value = query.getFirst(key);
        if (value == null) {
            return fallback;
        }
        if (!value.matches("[0-9]+")) {
            throw EventException.invalidRequest();
        }
        return Integer.parseInt(value);
    }

    private static LocalDate date(MultiValueMap<String, String> query, String key) {
        String value = query.getFirst(key);
        if (value == null) {
            return null;
        }
        if (!value.matches("[0-9]{4}-[0-9]{2}-[0-9]{2}")) {
            throw EventException.invalidRequest();
        }
        return LocalDate.parse(value);
    }

    public boolean includes(LocalDate date) {
        return date.getYear() == year && (month == null || date.getMonthValue() == month)
                && (from == null || !date.isBefore(from) && !date.isAfter(to));
    }
}

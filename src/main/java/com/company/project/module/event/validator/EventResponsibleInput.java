package com.company.project.module.event.validator;

import com.company.project.module.event.dto.request.EventListRequest;
import com.company.project.module.event.exception.EventException;
import java.util.Set;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.util.MultiValueMap;

public final class EventResponsibleInput {
    private EventResponsibleInput() {}

    public static Pageable page(MultiValueMap<String, String> query) {
        EventListRequest.requireParameters(query, Set.of("page", "size"));
        int page = integer(query.getFirst("page"), 0);
        int size = integer(query.getFirst("size"), 20);
        if (page < 0 || size < 1 || size > 100 || (long) page * size > Integer.MAX_VALUE)
            throw EventException.invalidRequest();
        return PageRequest.of(page, size);
    }

    private static int integer(String value, int fallback) {
        if (value == null) return fallback;
        if (!value.matches("[0-9]+")) throw EventException.invalidRequest();
        try { return Integer.parseInt(value); }
        catch (NumberFormatException ex) { throw EventException.invalidRequest(); }
    }
}

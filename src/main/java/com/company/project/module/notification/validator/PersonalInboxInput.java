package com.company.project.module.notification.validator;

import com.company.project.module.notification.exception.NotificationException;
import java.util.Set;
import org.springframework.util.MultiValueMap;

public record PersonalInboxInput(int page, int size, String category, String status, Long clanId, String search, boolean oldest) {
    public static PersonalInboxInput parse(MultiValueMap<String, String> query) {
        Set<String> allowed = Set.of("page", "size", "category", "status", "clanId", "q", "sort");
        if (!allowed.containsAll(query.keySet()) || query.values().stream().anyMatch(v -> v == null || v.size() != 1 || v.get(0) == null)) {
            throw NotificationException.invalidRequest();
        }
        try {
            int page = Integer.parseInt(value(query, "page", "0"));
            int size = Integer.parseInt(value(query, "size", "20"));
            String category = value(query, "category", "ALL");
            String status = value(query, "status", "ALL");
            String sort = value(query, "sort", "newest");
            Long clan = query.containsKey("clanId") ? Long.valueOf(query.getFirst("clanId")) : null;
            String search = value(query, "q", "").trim();
            if (page < 0 || (long) page * size > Integer.MAX_VALUE || size < 1 || size > 100
                    || clan != null && clan <= 0 || search.length() > 120
                    || !Set.of("ALL", "EVENT", "DONATION", "SUCCESSION").contains(category)
                    || !Set.of("ALL", "UNREAD", "READ").contains(status)
                    || !Set.of("newest", "oldest").contains(sort)) {
                throw NotificationException.invalidRequest();
            }
            return new PersonalInboxInput(page, size, category, status, clan, search, "oldest".equals(sort));
        } catch (NumberFormatException ex) {
            throw NotificationException.invalidRequest();
        }
    }

    private static String value(MultiValueMap<String, String> query, String key, String fallback) {
        return query.containsKey(key) ? query.getFirst(key) : fallback;
    }
}

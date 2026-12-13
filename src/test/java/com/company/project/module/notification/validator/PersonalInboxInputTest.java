package com.company.project.module.notification.validator;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.company.project.module.notification.exception.NotificationException;
import org.junit.jupiter.api.Test;
import org.springframework.util.LinkedMultiValueMap;

class PersonalInboxInputTest {
    @Test
    void parsesDefaultsAndValidatedFilters() {
        var defaults = PersonalInboxInput.parse(new LinkedMultiValueMap<>());
        assertThat(defaults).isEqualTo(new PersonalInboxInput(0, 20, "ALL", "ALL", null, "", false));
        var query = new LinkedMultiValueMap<String, String>();
        query.add("page", "2");
        query.add("size", "10");
        query.add("category", "DONATION");
        query.add("status", "UNREAD");
        query.add("clanId", "5");
        query.add("q", "  receipt ");
        query.add("sort", "oldest");
        assertThat(PersonalInboxInput.parse(query)).isEqualTo(
                new PersonalInboxInput(2, 10, "DONATION", "UNREAD", 5L, "receipt", true));
    }

    @Test
    void rejectsMalformedAndOutOfRangeQueryValues() {
        for (String[] entry : new String[][] {
                {"unknown", "x"}, {"page", "not-number"}, {"page", "2147483647"}, {"page", "-1"},
                {"size", "0"}, {"size", "101"}, {"clanId", "0"}, {"clanId", "nope"},
                {"category", "OTHER"}, {"status", "PENDING"}, {"sort", "random"},
                {"q", "x".repeat(121)}}) {
            var query = new LinkedMultiValueMap<String, String>();
            query.add(entry[0], entry[1]);
            assertThatThrownBy(() -> PersonalInboxInput.parse(query))
                    .as("%s=%s", entry[0], entry[1]).isInstanceOf(NotificationException.class);
        }
        var duplicate = new LinkedMultiValueMap<String, String>();
        duplicate.add("page", "0");
        duplicate.add("page", "1");
        assertThatThrownBy(() -> PersonalInboxInput.parse(duplicate)).isInstanceOf(NotificationException.class);
        var nullValue = new LinkedMultiValueMap<String, String>();
        nullValue.add("page", null);
        assertThatThrownBy(() -> PersonalInboxInput.parse(nullValue)).isInstanceOf(NotificationException.class);
    }
}

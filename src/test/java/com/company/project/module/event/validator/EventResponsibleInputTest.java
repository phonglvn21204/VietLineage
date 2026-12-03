package com.company.project.module.event.validator;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.company.project.module.event.exception.EventException;
import org.junit.jupiter.api.Test;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;

class EventResponsibleInputTest {
    @Test
    void usesSafeDefaultsAndAcceptsBoundedExplicitPage() {
        assertThat(EventResponsibleInput.page(params()).getPageNumber()).isZero();
        assertThat(EventResponsibleInput.page(params()).getPageSize()).isEqualTo(20);

        MultiValueMap<String, String> query = params();
        query.add("page", "2");
        query.add("size", "50");
        assertThat(EventResponsibleInput.page(query).getPageNumber()).isEqualTo(2);
        assertThat(EventResponsibleInput.page(query).getPageSize()).isEqualTo(50);
    }

    @Test
    void rejectsUnknownDuplicateAndInvalidParameters() {
        MultiValueMap<String, String> unknown = params();
        unknown.add("filter", "x");
        assertInvalid(unknown);

        MultiValueMap<String, String> duplicate = params();
        duplicate.add("size", "20");
        duplicate.add("size", "20");
        assertInvalid(duplicate);

        for (String value : new String[] {"-1", "x", "2147483648"}) {
            MultiValueMap<String, String> query = params();
            query.add("page", value);
            assertInvalid(query);
        }
        for (String value : new String[] {"0", "101", "x", "2147483648"}) {
            MultiValueMap<String, String> query = params();
            query.add("size", value);
            assertInvalid(query);
        }

        MultiValueMap<String, String> overflow = params();
        overflow.add("page", "2147483647");
        overflow.add("size", "2");
        assertInvalid(overflow);
    }

    private MultiValueMap<String, String> params() {
        return new LinkedMultiValueMap<>();
    }

    private void assertInvalid(MultiValueMap<String, String> query) {
        assertThatThrownBy(() -> EventResponsibleInput.page(query)).isInstanceOf(EventException.class);
    }
}

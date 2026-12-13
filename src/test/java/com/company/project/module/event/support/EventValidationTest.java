package com.company.project.module.event.support;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.company.project.module.event.enums.EventType;
import com.company.project.module.event.exception.EventException;
import java.time.LocalDateTime;
import org.junit.jupiter.api.Test;

class EventValidationTest {
    @Test
    void normalizesNamesAndOptionalDescriptions() {
        assertThat(EventValidation.name("  Family event  ")).isEqualTo("Family event");
        assertThat(EventValidation.description("  notes\ncontinued  ")).isEqualTo("notes\ncontinued");
        assertThat(EventValidation.description(" \t ")).isNull();
        assertThatThrownBy(() -> EventValidation.name("\u00a0")).isInstanceOf(EventException.class);
        assertThat(EventValidation.description("\u00a0")).isNull();
        assertThat(EventValidation.description("tab\tand\rcarriage")).isEqualTo("tab\tand\rcarriage");
        assertThat(EventValidation.description(null)).isNull();
        assertThat(EventValidation.type(EventType.OTHER)).isEqualTo(EventType.OTHER);
        assertThat(EventValidation.referenceId(null)).isNull();
        assertThat(EventValidation.referenceId(2L)).isEqualTo(2L);
        assertThatCode(() -> EventValidation.version(0)).doesNotThrowAnyException();
        assertThatCode(() -> EventValidation.times(LocalDateTime.now().withNano(0), null)).doesNotThrowAnyException();
    }

    @Test
    void rejectsInvalidNamesDescriptionsReferencesVersionsAndTimes() {
        for (String name : new String[] {null, " \t ", "bad\u0001name", "x".repeat(256)}) {
            assertThatThrownBy(() -> EventValidation.name(name)).isInstanceOf(EventException.class);
        }
        assertThatThrownBy(() -> EventValidation.type(null)).isInstanceOf(EventException.class);
        assertThatThrownBy(() -> EventValidation.referenceId(0L)).isInstanceOf(EventException.class);
        assertThatThrownBy(() -> EventValidation.version(-1)).isInstanceOf(EventException.class);
        assertThatThrownBy(() -> EventValidation.description("x".repeat(5001))).isInstanceOf(EventException.class);
        assertThatThrownBy(() -> EventValidation.description("bad\u0001text")).isInstanceOf(EventException.class);
        assertThatThrownBy(() -> EventValidation.times(null, LocalDateTime.now())).isInstanceOf(EventException.class);
        assertThatThrownBy(() -> EventValidation.times(LocalDateTime.now().withNano(0), LocalDateTime.now().withNano(0)))
                .isInstanceOf(EventException.class);
        assertThatThrownBy(() -> EventValidation.date(LocalDateTime.of(2026, 1, 1, 0, 0, 0, 1)))
                .isInstanceOf(EventException.class);
    }
}

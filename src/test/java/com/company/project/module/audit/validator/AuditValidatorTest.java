package com.company.project.module.audit.validator;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThat;

import com.company.project.common.exception.ValidationException;
import com.company.project.module.audit.model.AuditEntry;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;

class AuditValidatorTest {
    @Test
    void acceptsBoundedAuditEntryAndAdminFilters() {
        AuditEntryValidator.validate(
                new AuditEntry(
                        7L,
                        "UPDATE_USER",
                        "USER",
                        9L,
                        Map.of("version", 2L, "active", true, "label", "OK")));

        assertThatCode(() -> AdminAuditInput.page(0, 100)).doesNotThrowAnyException();
        assertThat(AdminAuditInput.action("UPDATE_USER_1")).isEqualTo("UPDATE_USER_1");
        assertThat(AdminAuditInput.entityType("FamilyMember")).isEqualTo("FamilyMember");
        assertThat(AdminAuditInput.identifier(3L)).isEqualTo(3L);
        assertThat(AdminAuditInput.time("2026-12-03T10:15:30"))
                .isEqualTo(LocalDateTime.of(2026, 12, 3, 10, 15, 30));
        assertThat(AdminAuditInput.action(null)).isNull();
        assertThat(AdminAuditInput.time(" ")).isNull();
    }

    @Test
    void rejectsMalformedAuditEntriesAndAdminBounds() {
        assertThatThrownBy(() -> AuditEntryValidator.validate(null))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> AuditEntryValidator.validate(new AuditEntry(0L, "A", "USER", 1L, Map.of())))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> AuditEntryValidator.validate(new AuditEntry(1L, "bad", "USER", 1L, Map.of())))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> AuditEntryValidator.validate(new AuditEntry(1L, "A", "USER", 1L, Map.of("Bad", 1))))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> AuditEntryValidator.validate(new AuditEntry(1L, "A", "USER", 1L, Map.of("value", new Object()))))
                .isInstanceOf(IllegalArgumentException.class);

        Map<String, Object> tooMany = new HashMap<>();
        for (int i = 0; i < 33; i++) {
            tooMany.put("field" + i, i);
        }
        assertThatThrownBy(() -> AuditEntryValidator.validate(new AuditEntry(1L, "A", "USER", 1L, tooMany)))
                .isInstanceOf(IllegalArgumentException.class);

        assertThatThrownBy(() -> AdminAuditInput.page(-1, 10)).isInstanceOf(ValidationException.class);
        assertThatThrownBy(() -> AdminAuditInput.page(0, 0)).isInstanceOf(ValidationException.class);
        assertThatThrownBy(() -> AdminAuditInput.page(1001, 100)).isInstanceOf(ValidationException.class);
        assertThatThrownBy(() -> AdminAuditInput.action("bad-value")).isInstanceOf(ValidationException.class);
        assertThatThrownBy(() -> AdminAuditInput.entityType("1TYPE")).isInstanceOf(ValidationException.class);
        assertThatThrownBy(() -> AdminAuditInput.identifier(0L)).isInstanceOf(ValidationException.class);
        assertThatThrownBy(() -> AdminAuditInput.time("not-a-date")).isInstanceOf(ValidationException.class);
        assertThatThrownBy(() -> AdminAuditInput.time("1999-01-01T00:00:00"))
                .isInstanceOf(ValidationException.class);
    }
}

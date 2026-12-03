package com.company.project.module.familytree.validator;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.company.project.common.exception.BadRequestException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class EvidenceObjectKeyValidatorTest {
    private static final String UUID = "550e8400-e29b-41d4-a716-446655440000";

    @Test
    void acceptsPendingAndSealedKeysAndPositiveIds() {
        EvidenceObjectKeyValidator.checkKey("evidence-pending/12/" + UUID + ".pdf");
        EvidenceObjectKeyValidator.checkKey("evidence/12/" + UUID + ".webp");
        EvidenceObjectKeyValidator.requirePendingKey("evidence-pending/12/" + UUID + ".pdf");
        EvidenceObjectKeyValidator.requireSealedKey("evidence/12/" + UUID + ".webp");
        EvidenceObjectKeyValidator.checkEvidenceId(1L);
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "",
                "evidence/12/not-a-uuid.pdf",
                "evidence/12/550e8400-e29b-41d4-a716-446655440000.txt",
                "other/12/550e8400-e29b-41d4-a716-446655440000.pdf"
            })
    void rejectsMalformedObjectKeys(String key) {
        assertThatThrownBy(() -> EvidenceObjectKeyValidator.checkKey(key))
                .isInstanceOf(BadRequestException.class);
    }

    @Test
    void rejectsWrongKeyStateAndInvalidIds() {
        assertThatThrownBy(() -> EvidenceObjectKeyValidator.checkKey(null))
                .isInstanceOf(BadRequestException.class);
        assertThatThrownBy(() -> EvidenceObjectKeyValidator.requirePendingKey("evidence/12/" + UUID + ".pdf"))
                .isInstanceOf(BadRequestException.class);
        assertThatThrownBy(
                        () ->
                                EvidenceObjectKeyValidator.requireSealedKey(
                                        "evidence-pending/12/" + UUID + ".pdf"))
                .isInstanceOf(BadRequestException.class);
        assertThatThrownBy(() -> EvidenceObjectKeyValidator.checkEvidenceId(null))
                .isInstanceOf(BadRequestException.class);
        assertThatThrownBy(() -> EvidenceObjectKeyValidator.checkEvidenceId(0L))
                .isInstanceOf(BadRequestException.class);
        assertThatThrownBy(() -> EvidenceObjectKeyValidator.checkEvidenceId(-1L))
                .isInstanceOf(BadRequestException.class);
    }
}

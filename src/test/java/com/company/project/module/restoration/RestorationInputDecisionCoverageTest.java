package com.company.project.module.restoration;

import com.company.project.module.restoration.exception.RestorationException;
import com.company.project.module.restoration.validator.RestorationInput;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class RestorationInputDecisionCoverageTest {
    @Test
    void uploadAcceptsOnlyExactAllowedFieldsAndIntegralSizes() {
        assertThat(RestorationInput.upload("{\"contentType\":\"image/png\",\"fileSize\":1}").fileSize())
                .isEqualTo(1);
        assertThat(RestorationInput.upload("{\"contentType\":\"image/jpeg\",\"fileSize\":10485760}")
                .fileSize()).isEqualTo(10485760);

        assertInvalid(() -> RestorationInput.upload(null));
        assertInvalid(() -> RestorationInput.upload("[]"));
        assertInvalid(() -> RestorationInput.upload("{\"contentType\":\"image/webp\",\"fileSize\":1}"));
        assertInvalid(() -> RestorationInput.upload("{\"contentType\":\"image/png\",\"fileSize\":0}"));
        assertInvalid(() -> RestorationInput.upload("{\"contentType\":\"image/png\",\"fileSize\":1.0}"));
        assertInvalid(() -> RestorationInput.upload("{\"contentType\":\"image/png\",\"fileSize\":10485761}"));
        assertInvalid(() -> RestorationInput.upload("{\"contentType\":\"image/png\",\"fileSize\":1,\"extra\":true}"));
        assertInvalid(() -> RestorationInput.upload("{\"contentType\":\"image/png\",\"fileSize\":1,\"fileSize\":2}"));
    }

    @Test
    void creationAndVersionRequireValidEnumsAndNonnegativeLongs() {
        assertThat(RestorationInput.create("{\"uploadId\":1,\"uploadVersion\":0,\"mode\":\"RESTORE\"}")
                .uploadId()).isEqualTo(1L);
        assertThat(RestorationInput.version("{\"expectedVersion\":0}")).isZero();
        assertThat(RestorationInput.version("{\"expectedVersion\":9223372036854775807}")).isEqualTo(Long.MAX_VALUE);

        assertInvalid(() -> RestorationInput.create("{\"uploadId\":0,\"uploadVersion\":0,\"mode\":\"RESTORE\"}"));
        assertInvalid(() -> RestorationInput.create("{\"uploadId\":1,\"uploadVersion\":-1,\"mode\":\"RESTORE\"}"));
        assertInvalid(() -> RestorationInput.create("{\"uploadId\":1,\"uploadVersion\":0,\"mode\":\"UNKNOWN\"}"));
        assertInvalid(() -> RestorationInput.create("{\"uploadId\":1,\"uploadVersion\":0}"));
        assertInvalid(() -> RestorationInput.version("{\"expectedVersion\":-1}"));
        assertInvalid(() -> RestorationInput.version("{\"expectedVersion\":1.5}"));
        assertInvalid(() -> RestorationInput.version("{\"expectedVersion\":9223372036854775808}"));
    }

    @Test
    void paginationAndIdempotencyKeyBoundariesAreEnforced() {
        RestorationInput.page(0, 1);
        RestorationInput.page(1000, 100);
        RestorationInput.key("Abcd_123");
        RestorationInput.key("A".repeat(64));

        assertInvalid(() -> RestorationInput.page(-1, 1));
        assertInvalid(() -> RestorationInput.page(0, 0));
        assertInvalid(() -> RestorationInput.page(0, 101));
        assertInvalid(() -> RestorationInput.page(1001, 100));
        assertInvalid(() -> RestorationInput.key(null));
        assertInvalid(() -> RestorationInput.key("short"));
        assertInvalid(() -> RestorationInput.key("has space1"));
        assertInvalid(() -> RestorationInput.key("A".repeat(65)));
    }

    private static void assertInvalid(Runnable action) {
        assertThatThrownBy(action::run).isInstanceOf(RestorationException.class);
    }
}

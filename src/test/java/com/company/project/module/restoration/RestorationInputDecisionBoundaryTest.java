package com.company.project.module.restoration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.company.project.module.restoration.exception.RestorationException;
import com.company.project.module.restoration.validator.RestorationInput;
import org.junit.jupiter.api.Test;

class RestorationInputDecisionBoundaryTest {
    @Test
    void uploadAcceptsSupportedMimeAndFileSizeBoundaries() {
        assertThat(RestorationInput.upload("{\"contentType\":\"image/jpeg\",\"fileSize\":1}").fileSize()).isEqualTo(1);
        assertThat(RestorationInput.upload("{\"contentType\":\"image/png\",\"fileSize\":" + RestorationInput.INPUT_BYTES + "}").fileSize())
                .isEqualTo(RestorationInput.INPUT_BYTES);
        assertInvalid(() -> RestorationInput.upload("{\"contentType\":\"image/gif\",\"fileSize\":1}"));
        assertInvalid(() -> RestorationInput.upload("{\"contentType\":\"image/png\",\"fileSize\":0}"));
        assertInvalid(() -> RestorationInput.upload("{\"contentType\":\"image/png\",\"fileSize\":" + (RestorationInput.INPUT_BYTES + 1L) + "}"));
    }

    @Test
    void createRequiresPositiveUploadIdNonnegativeVersionAndKnownMode() {
        var request = RestorationInput.create("{\"uploadId\":1,\"uploadVersion\":0,\"mode\":\"RESTORE\"}");
        assertThat(request.uploadId()).isEqualTo(1L);
        assertThat(request.uploadVersion()).isZero();

        assertInvalid(() -> RestorationInput.create("{\"uploadId\":0,\"uploadVersion\":0,\"mode\":\"RESTORE\"}"));
        assertInvalid(() -> RestorationInput.create("{\"uploadId\":1,\"uploadVersion\":-1,\"mode\":\"RESTORE\"}"));
        assertInvalid(() -> RestorationInput.create("{\"uploadId\":1,\"uploadVersion\":0,\"mode\":\"UNKNOWN\"}"));
        assertInvalid(() -> RestorationInput.create("{\"uploadId\":1,\"uploadVersion\":0,\"mode\":null}"));
    }

    @Test
    void versionKeyAndPageBoundaryRulesAreStrict() {
        assertThat(RestorationInput.version("{\"expectedVersion\":0}")).isZero();
        assertInvalid(() -> RestorationInput.version("{\"expectedVersion\":-1}"));

        RestorationInput.key("Abcd_123");
        RestorationInput.key("A".repeat(64));
        assertInvalid(() -> RestorationInput.key(null));
        assertInvalid(() -> RestorationInput.key("1234567"));
        assertInvalid(() -> RestorationInput.key("A".repeat(65)));
        assertInvalid(() -> RestorationInput.key("bad key!"));

        RestorationInput.page(0, 1);
        RestorationInput.page(1000, 100);
        assertInvalid(() -> RestorationInput.page(-1, 20));
        assertInvalid(() -> RestorationInput.page(0, 0));
        assertInvalid(() -> RestorationInput.page(0, 101));
        assertInvalid(() -> RestorationInput.page(1001, 100));
    }

    @Test
    void parserRejectsNullOversizeWrongShapeWrongCountUnknownDuplicateAndTrailing() {
        assertInvalid(() -> RestorationInput.version(null));
        assertInvalid(() -> RestorationInput.version("x".repeat(2049)));
        assertInvalid(() -> RestorationInput.version("[]"));
        assertInvalid(() -> RestorationInput.version("{}"));
        assertInvalid(() -> RestorationInput.version("{\"other\":0}"));
        assertInvalid(() -> RestorationInput.version("{\"expectedVersion\":0,\"expectedVersion\":1}"));
        assertInvalid(() -> RestorationInput.version("{\"expectedVersion\":0}{}"));
    }

    private void assertInvalid(Runnable action) {
        assertThatThrownBy(action::run).isInstanceOf(RestorationException.class);
    }
}

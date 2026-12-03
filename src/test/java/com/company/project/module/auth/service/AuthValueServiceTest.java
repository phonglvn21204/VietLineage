package com.company.project.module.auth.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.company.project.common.exception.BadRequestException;
import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;

class AuthValueServiceTest {
    @Test
    void normalizesVietnamesePhonesAndRejectsInvalidNumbers() {
        PhoneNormalizer normalizer = new PhoneNormalizer();

        assertThat(normalizer.normalize("0912 345 678")).isEqualTo("+84912345678");
        assertThat(normalizer.normalize("+84912345678")).isEqualTo("+84912345678");
        assertThatThrownBy(() -> normalizer.normalize(" ")).isInstanceOf(BadRequestException.class);
        assertThatThrownBy(() -> normalizer.normalize("+14155552671"))
                .isInstanceOf(BadRequestException.class);
        assertThatThrownBy(() -> normalizer.normalize("not-a-phone"))
                .isInstanceOf(BadRequestException.class);
    }

    @Test
    void hashesLegacyAndDomainSeparatedOtpFlows() {
        MockEnvironment environment = new MockEnvironment();
        OtpHashService service = new OtpHashService("test-pepper", environment);
        service.validate();

        String legacy = service.hash("123456");
        String email = service.hash("email-verification", "123456");
        assertThat(legacy).hasSize(64).isEqualTo(service.hash("123456"));
        assertThat(email).hasSize(64).isNotEqualTo(legacy);
        assertThat(service.matches("123456", legacy)).isTrue();
        assertThat(service.matches("000000", legacy)).isFalse();
        assertThat(service.matches("email-verification", "123456", email)).isTrue();
        assertThat(service.matches("password-reset", "123456", email)).isFalse();
    }

    @Test
    void postgresProfileRejectsTheDevelopmentOtpPepper() {
        MockEnvironment environment = new MockEnvironment().withProperty("spring.profiles.active", "postgres");
        environment.setActiveProfiles("postgres");
        OtpHashService service =
                new OtpHashService("dev-only-otp-pepper-change-in-production", environment);

        assertThatThrownBy(service::validate).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void mailQueueGuardTracksDownAndRecoveryStates() {
        MailQueueOutageGuard guard = new MailQueueOutageGuard();

        assertThat(guard.isDown()).isFalse();
        guard.markDown();
        assertThat(guard.isDown()).isTrue();
        guard.markUp();
        assertThat(guard.isDown()).isFalse();
    }
}

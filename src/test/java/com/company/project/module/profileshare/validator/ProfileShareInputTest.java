package com.company.project.module.profileshare.validator;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.company.project.common.exception.BadRequestException;
import java.time.Instant;
import org.junit.jupiter.api.Test;

class ProfileShareInputTest {
    @Test
    void parsesMemberAndUserSharesWithOptionalValues() {
        String expiry = Instant.now().plusSeconds(3600).toString();
        var member = ProfileShareInput.parse(
                ProfileShareInput.body("{\"fields\":[\"fullName\",\"birthDate\"],\"expiresAt\":\""
                        + expiry + "\",\"expectedVersion\":2,\"expectedMemberVersion\":4,"
                        + "\"consentConfirmed\":true}"), true);
        assertThat(member.fields()).containsExactlyInAnyOrder("fullName", "birthDate");
        assertThat(member.expectedMemberVersion()).isEqualTo(4);
        assertThat(member.consentConfirmed()).isTrue();

        var user = ProfileShareInput.parse(
                ProfileShareInput.body("{\"fields\":[\"fullName\"]}"), false);
        assertThat(user.expectedVersion()).isNull();
        assertThat(user.consentConfirmed()).isFalse();
        assertThat(ProfileShareInput.revokeVersion(ProfileShareInput.body("{\"expectedVersion\":3}")))
                .isEqualTo(3);
    }

    @Test
    void rejectsUnknownDuplicateExpiredAndInvalidShareInput() {
        assertThatThrownBy(() -> ProfileShareInput.body("{\"fields\":[\"fullName\"]} trailing"))
                .isInstanceOf(BadRequestException.class);
        assertThatThrownBy(() -> ProfileShareInput.parse(
                ProfileShareInput.body("{\"fields\":[\"fullName\",\"fullName\"]}"), false))
                .isInstanceOf(BadRequestException.class);
        assertThatThrownBy(() -> ProfileShareInput.parse(
                ProfileShareInput.body("{\"fields\":[\"biography\"]}"), false))
                .isInstanceOf(BadRequestException.class);
        assertThatThrownBy(() -> ProfileShareInput.parse(
                ProfileShareInput.body("{\"fields\":[\"fullName\"]}"), true))
                .isInstanceOf(BadRequestException.class);
        assertThatThrownBy(() -> ProfileShareInput.parse(
                ProfileShareInput.body("{\"fields\":[\"fullName\"],\"expectedMemberVersion\":-1}"), true))
                .isInstanceOf(BadRequestException.class);
        assertThatThrownBy(() -> ProfileShareInput.parse(
                ProfileShareInput.body("{\"fields\":[\"fullName\"],\"expiresAt\":\"2000-01-01T00:00:00Z\"}"), false))
                .isInstanceOf(BadRequestException.class);
        assertThatThrownBy(() -> ProfileShareInput.revokeVersion(ProfileShareInput.body("{}")))
                .isInstanceOf(BadRequestException.class);
    }

    @Test
    void validatesShareTokens() {
        assertThat(ProfileShareInput.token("A".repeat(43))).isTrue();
        assertThat(ProfileShareInput.token("A".repeat(42))).isFalse();
        assertThat(ProfileShareInput.token(null)).isFalse();
        assertThat(ProfileShareInput.token("+".repeat(43))).isFalse();
    }
}

package com.company.project.module.profileshare;

import com.company.project.module.profileshare.support.GuestProfileToken;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.assertThat;

class GuestProfileTokenTest {
    @Test
    void signedLinkCarriesTreeMemberAndAudienceWithoutAllowingTampering() {
        GuestProfileToken links = new GuestProfileToken("test-secret-with-at-least-thirty-two-characters");
        String token = links.issue(12, 34, 5);
        assertThat(token).hasSize(43);
        assertThat(links.read(token)).isEqualTo(new GuestProfileToken.Claims(12, 34, 5));
        String altered = token.substring(0, 8) + (token.charAt(8) == 'A' ? 'B' : 'A') + token.substring(9);
        assertThat(links.read(altered)).isNull();
        assertThat(new GuestProfileToken("another-secret-with-at-least-thirty-two-characters").read(token))
                .isNull();
    }
}

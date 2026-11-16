package com.company.project.module.donation.validator;

import com.company.project.module.donation.exception.DonationException;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class SePayCallbackBodyTest {
    private final SePayCallbackBody reader = new SePayCallbackBody();

    @Test
    void readsStrictUtf8WithinByteLimit() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setContent("{\"content\":\"Ủng hộ\"}".getBytes(StandardCharsets.UTF_8));
        assertThat(reader.read(request)).isEqualTo("{\"content\":\"Ủng hộ\"}");
    }

    @Test
    void rejectsOversizedCompressedAndMalformedBodies() {
        MockHttpServletRequest large = new MockHttpServletRequest();
        large.setContent(new byte[16385]);
        assertThatThrownBy(() -> reader.read(large)).isInstanceOf(DonationException.class);
        MockHttpServletRequest compressed = new MockHttpServletRequest();
        compressed.addHeader("Content-Encoding", "gzip");
        assertThatThrownBy(() -> reader.read(compressed)).isInstanceOf(DonationException.class);
        MockHttpServletRequest malformed = new MockHttpServletRequest();
        malformed.setContent(new byte[]{(byte) 0xc3, (byte) 0x28});
        assertThatThrownBy(() -> reader.read(malformed)).isInstanceOf(DonationException.class);
    }
}

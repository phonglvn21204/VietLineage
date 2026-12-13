package com.company.project.module.donation.support;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.company.project.module.donation.exception.DonationException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.LocalDateTime;
import java.util.Set;
import org.junit.jupiter.api.Test;

class DonationJsonInputTest {
    private final DonationJsonInput input = new DonationJsonInput(new ObjectMapper());
    private final ObjectMapper mapper = new ObjectMapper();

    @Test
    void readsOnlyObjectPayloadsWithUniqueAllowedFields() {
        assertThat(input.read("{\"name\":\"ok\"}", Set.of("name")).get("name").textValue()).isEqualTo("ok");
        for (String raw : new String[] {null, "null", "[]", "{} {}", "{\"name\":1,\"name\":2}", "{\"other\":1}"}) {
            assertThatThrownBy(() -> input.read(raw, Set.of("name")))
                    .as("raw=%s", raw).isInstanceOf(DonationException.class);
        }
    }

    @Test
    void validatesTextOptionalityTypeAndLength() throws Exception {
        var body = mapper.readTree("{\"text\":\"  valid  \",\"empty\":null,\"number\":1}");
        assertThat(DonationJsonInput.text(body, "text", 5, true)).isEqualTo("valid");
        assertThat(DonationJsonInput.text(body, "empty", 5, false)).isNull();
        assertThatThrownBy(() -> DonationJsonInput.text(body, "missing", 5, true)).isInstanceOf(DonationException.class);
        assertThatThrownBy(() -> DonationJsonInput.text(body, "number", 5, false)).isInstanceOf(DonationException.class);
        assertThatThrownBy(() -> DonationJsonInput.text(mapper.readTree("{\"x\":\"\\n\"}"), "x", 5, false))
                .isInstanceOf(DonationException.class);
    }

    @Test
    void parsesStrictDateAndPositiveIdentifiers() throws Exception {
        var body = mapper.readTree("{\"version\":0,\"id\":7,\"date\":\"2026-12-14T12:30:00\"}");
        assertThat(DonationJsonInput.version(body, "version")).isZero();
        assertThat(DonationJsonInput.id(body, "id")).isEqualTo(7L);
        assertThat(DonationJsonInput.id(body, "missing")).isNull();
        assertThat(DonationJsonInput.date(body, "date")).isEqualTo(LocalDateTime.of(2026, 12, 14, 12, 30));
        assertThat(DonationJsonInput.date(mapper.readTree("{\"date\":null}"), "date")).isNull();
        for (String raw : new String[] {"-1", "1.5", "9223372036854775808", "\"1\""}) {
            var invalid = mapper.readTree("{\"n\":" + raw + "}");
            assertThatThrownBy(() -> DonationJsonInput.version(invalid, "n")).isInstanceOf(DonationException.class);
        }
        for (String date : new String[] {"0000-01-01T00:00:00", "2026-02-30T00:00:00", "2026-01-01T00:00", ""}) {
            var invalid = mapper.createObjectNode().put("date", date);
            assertThatThrownBy(() -> DonationJsonInput.date(invalid, "date")).isInstanceOf(DonationException.class);
        }
        assertThatThrownBy(() -> DonationJsonInput.id(mapper.readTree("{\"id\":0}"), "id"))
                .isInstanceOf(DonationException.class);
    }
}

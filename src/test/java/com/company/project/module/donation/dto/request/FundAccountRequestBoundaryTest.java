package com.company.project.module.donation.dto.request;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.company.project.module.donation.exception.DonationException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

class FundAccountRequestBoundaryTest {
    private final ObjectMapper mapper = new ObjectMapper();

    @Test
    void patchAllowsOnlyProvidedMutableFieldsAndRetainsExplicitFalse() throws Exception {
        var request = FundAccountRequest.fromJson(mapper.readTree("{\"enabled\":false,\"expectedVersion\":3}"), true);
        assertThat(request.enabled()).isFalse();
        assertThat(request.expectedVersion()).isEqualTo(3);
        assertThat(request.bankSource()).isNull();
        assertThat(request.accountNumber()).isNull();
        var holder = FundAccountRequest.fromJson(mapper.readTree("{\"holderName\":\"Owner\",\"expectedVersion\":0}"), true);
        assertThat(holder.holderName()).isEqualTo("Owner");
    }

    @Test
    void rejectsIncompletePatchAndNonBooleanEnabledValue() throws Exception {
        for (String raw : new String[] {"{}", "{\"enabled\":true}",
                "{\"holderName\":\"Owner\",\"enabled\":1,\"expectedVersion\":0}"}) {
            assertThatThrownBy(() -> FundAccountRequest.fromJson(mapper.readTree(raw), true))
                    .as("raw=%s", raw).isInstanceOf(DonationException.class);
        }
    }
}

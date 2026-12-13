package com.company.project.module.donation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.company.project.module.donation.dto.request.BankHubEventRequest;
import com.company.project.module.donation.exception.DonationException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.time.Instant;
import org.junit.jupiter.api.Test;

class BankHubEventRequestDecisionBoundaryTest {
    private final ObjectMapper json = new ObjectMapper();

    @Test
    void acceptsEverySupportedEventAndActivationSemantics() {
        for (String type : new String[]{"BANK_ACCOUNT_LINKED", "BANK_ACCOUNT_REACTIVATED",
                "BANK_ACCOUNT_UNLINKED", "BANK_ACCOUNT_INACTIVATED"}) {
            ObjectNode body = valid(type);
            BankHubEventRequest request = BankHubEventRequest.fromJson(body);
            assertThat(request.eventType()).isEqualTo(type);
            assertThat(request.eventXid()).isEqualTo("event-xid");
            assertThat(request.bankAccountXid()).isEqualTo("account-xid");
            assertThat(request.linkTokenXid()).isEqualTo("link-xid");
            assertThat(request.activates()).isEqualTo(
                    "BANK_ACCOUNT_LINKED".equals(type) || "BANK_ACCOUNT_REACTIVATED".equals(type));
        }
    }

    @Test
    void optionalLinkTokenMayBeNull() {
        ObjectNode body = valid("BANK_ACCOUNT_LINKED");
        body.with("metadata").putNull("link_token_xid");
        assertThat(BankHubEventRequest.fromJson(body).linkTokenXid()).isNull();
    }

    @Test
    void rejectsWrongVersionAndUnknownEvent() {
        ObjectNode badVersion = valid("BANK_ACCOUNT_LINKED");
        badVersion.put("version", "2.0");
        assertInvalid(badVersion);

        ObjectNode badEvent = valid("BANK_ACCOUNT_LINKED");
        badEvent.put("event", "OTHER");
        assertInvalid(badEvent);
    }

    @Test
    void rejectsZeroFutureAndMalformedTimestamps() {
        ObjectNode zero = valid("BANK_ACCOUNT_LINKED");
        zero.put("timestamp", 0);
        assertInvalid(zero);

        ObjectNode future = valid("BANK_ACCOUNT_LINKED");
        future.put("timestamp", Instant.now().getEpochSecond() + 301);
        assertInvalid(future);

        ObjectNode string = valid("BANK_ACCOUNT_LINKED");
        string.put("timestamp", "123");
        assertInvalid(string);
    }

    @Test
    void rejectsMissingOrNonObjectMetadataAndRequiredProviderIds() {
        ObjectNode missing = valid("BANK_ACCOUNT_LINKED");
        missing.remove("metadata");
        assertInvalid(missing);

        ObjectNode scalar = valid("BANK_ACCOUNT_LINKED");
        scalar.put("metadata", "bad");
        assertInvalid(scalar);

        ObjectNode noAccount = valid("BANK_ACCOUNT_LINKED");
        noAccount.with("metadata").remove("bank_account_xid");
        assertInvalid(noAccount);

        ObjectNode noEvent = valid("BANK_ACCOUNT_LINKED");
        noEvent.remove("xid");
        assertInvalid(noEvent);
    }

    private ObjectNode valid(String type) {
        ObjectNode body = json.createObjectNode();
        body.put("version", "1.0");
        body.put("event", type);
        body.put("timestamp", Instant.now().getEpochSecond());
        body.put("xid", "event-xid");
        ObjectNode metadata = body.putObject("metadata");
        metadata.put("bank_account_xid", "account-xid");
        metadata.put("link_token_xid", "link-xid");
        return body;
    }

    private void assertInvalid(ObjectNode body) {
        assertThatThrownBy(() -> BankHubEventRequest.fromJson(body)).isInstanceOf(DonationException.class);
    }
}

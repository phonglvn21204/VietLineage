package com.company.project.module.donation;

import com.company.project.module.donation.entity.DonationCommand;
import com.company.project.module.donation.repository.DonationCommandRepository;
import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.test.mock.mockito.SpyBean;
import org.springframework.dao.DataIntegrityViolationException;

import java.sql.SQLException;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;

class DonationRollbackIntegrationTest extends DonationFinancialFixture {
    @SpyBean private DonationCommandRepository commands;

    @ParameterizedTest
    @ValueSource(strings = {"receipt", "refund"})
    void unrelatedCommandPersistenceFailureRollsBackEveryFinancialWrite(String action) throws Exception {
        JsonNode d = "receipt".equals(action) ? pending(reader, campaign(), 100) : received(100);
        Long requestId = null;
        if ("refund".equals(action)) {
            JsonNode request = refundRequest(d, 100);
            requestId = request.at("/entry/refundRequestId").asLong();
            d = approve(request.path("donation"), requestId, 100).path("donation");
        }
        JsonNode p = proof(d, "receipt".equals(action) ? "REVIEW" : "REFUND_TRANSFER", requestId);
        long id = d.path("id").asLong();
        long beforeEntries = count("donation_financial_entries", id);
        long beforeBank = count("donation_bank_transactions", id);
        long beforeCommands = count("donation_commands", id);
        String key = UUID.randomUUID().toString();
        doThrow(new DataIntegrityViolationException("Synthetic private database detail",
                new SQLException("Synthetic private SQL detail", "23505"))).when(commands).saveAndFlush(any(DonationCommand.class));
        var body = bankBody(d, 100, p, UUID.randomUUID().toString());
        String path;
        if ("receipt".equals(action)) {
            path = dp(d) + "/reviews";
            body.put("decision", "CONFIRM_RECEIPT");
        } else {
            path = dp(d) + "/refund-requests/" + requestId + "/transfers";
            body.put("expectedRequestVersion", 1);
        }
        api(owner, "POST", path, body, key, 500);
        var state = saved(d);
        assertThat(state.getVersion()).isEqualTo(d.path("version").asLong());
        assertThat(state.getConfirmedAmount()).isEqualByComparingTo(d.path("confirmedAmount").asText());
        assertThat(state.getRefundedAmount()).isEqualByComparingTo(d.path("refundedAmount").asText());
        assertThat(state.getReservedRefundAmount()).isEqualByComparingTo(d.path("reservedRefundAmount").asText());
        assertThat(count("donation_financial_entries", id)).isEqualTo(beforeEntries);
        assertThat(count("donation_bank_transactions", id)).isEqualTo(beforeBank);
        assertThat(count("donation_commands", id)).isEqualTo(beforeCommands);
        assertThat(jdbc.queryForObject("select count(*) from donation_proofs where id=?", Long.class, p.path("id").asLong())).isEqualTo(1);
        if (requestId != null) {
            assertThat(jdbc.queryForObject("select status from donation_refund_requests where id=?", String.class, requestId)).isEqualTo("APPROVED");
        }
    }

    private long count(String table, long donationId) {
        // Table names are fixed test constants, never request input.
        return jdbc.queryForObject("select count(*) from " + table + " where donation_id=?", Long.class, donationId);
    }
}

package com.company.project.module.donation;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class DonationRefundReceiptIntegrationTest extends DonationFinancialFixture {
    private record Transfer(JsonNode donation, long transferId, long requestId) {
    }

    private Transfer transfer(int amount) throws Exception {
        JsonNode d = received(amount);
        JsonNode r = refundRequest(d, amount);
        d = r.path("donation");
        long requestId = r.at("/entry/refundRequestId").asLong();
        d = approve(d, requestId, amount).path("donation");
        JsonNode p = proof(d, "REFUND_TRANSFER", requestId);
        JsonNode result = api(owner, "POST", dp(d) + "/refund-requests/" + requestId + "/transfers",
                bankBody(d, amount, p, UUID.randomUUID().toString()).put("expectedRequestVersion", 1), 200);
        return new Transfer(result.path("donation"), result.at("/entry/id").asLong(), requestId);
    }

    private String receipt(JsonNode d, long transfer) {
        return dp(d) + "/refund-transfers/" + transfer + "/receipt";
    }

    @Test
    void awaitingStateIsVisibleToDonorAndOwnerButOnlyDonorMayAcknowledge() throws Exception {
        Transfer t = transfer(80);
        String path = receipt(t.donation(), t.transferId());
        JsonNode donor = api(reader, "GET", path, null, 200);
        assertThat(donor.path("state").asText()).isEqualTo("AWAITING_CONFIRMATION");
        assertThat(donor.path("amount").asInt()).isEqualTo(80);
        assertThat(donor.path("source").asText()).isEqualTo("MANUAL");
        assertThat(donor.path("refundRequestId").asLong()).isEqualTo(t.requestId());
        assertThat(donor.path("version").asLong()).isZero();
        assertThat(donor.path("allowedStates").toString()).contains("RECEIVED", "NOT_RECEIVED");
        assertThat(api(owner, "GET", path, null, 200).path("allowedStates").size()).isZero();
        api(newUser(), "GET", path, null, 404);
        api(owner, "POST", path, Map.of("expectedVersion", 0L, "state", "RECEIVED"), 403);
        api(reader, "POST", path,
                Map.of("expectedVersion", 0L, "state", "UNDER_REVIEW", "reason", "owner only"), 403);
        api(reader, "POST", path, Map.of("expectedVersion", 0L, "state", "AWAITING_CONFIRMATION"), 400);
    }

    @Test
    void replayReturnsAuthoritativeStateAndChangedBodyConflicts() throws Exception {
        Transfer t = transfer(80);
        String path = receipt(t.donation(), t.transferId());
        String key = UUID.randomUUID().toString();
        JsonNode first = api(reader, "POST", path,
                Map.of("expectedVersion", 0L, "state", "RECEIVED"), key, 200);
        assertThat(first.path("state").asText()).isEqualTo("RECEIVED");
        JsonNode replay = api(reader, "POST", path,
                Map.of("expectedVersion", 0L, "state", "RECEIVED"), key, 200);
        assertThat(replay.path("version").asLong()).isEqualTo(first.path("version").asLong());
        assertThat(replay.path("history").size()).isEqualTo(1);
        api(reader, "POST", path,
                Map.of("expectedVersion", 0L, "state", "NOT_RECEIVED", "reason", "changed"), key, 409);
        api(reader, "POST", path,
                Map.of("expectedVersion", 0L, "state", "RECEIVED"), UUID.randomUUID().toString(), 409);
        api(reader, "POST", path,
                Map.of("expectedVersion", first.path("version").asLong(), "state", "NOT_RECEIVED",
                        "reason", "late"), 409);
    }

    @Test
    void disputeProofIsBoundToTransferAndOwnerResolvesThenDonorReconfirms() throws Exception {
        Transfer t = transfer(80);
        String path = receipt(t.donation(), t.transferId());
        long donationVersion = t.donation().path("version").asLong();
        JsonNode ticket = api(reader, "POST", path + "/proof-uploads",
                Map.of("expectedVersion", donationVersion, "mime", "image/png", "sizeBytes", 100), 201);
        JsonNode proof = api(reader, "POST",
                path + "/proof-uploads/" + ticket.path("ticketId").asLong() + "/finalize",
                Map.of("expectedVersion", donationVersion), 200);
        assertThat(proof.path("purpose").asText()).isEqualTo("REFUND_DISPUTE");
        long proofId = proof.path("id").asLong();
        JsonNode disputed = api(reader, "POST", path,
                Map.of("expectedVersion", 0L, "state", "NOT_RECEIVED", "reason", "Chua nhan duoc tien",
                        "proofId", proofId), 200);
        assertThat(disputed.path("state").asText()).isEqualTo("NOT_RECEIVED");
        assertThat(disputed.at("/history/0/proofId").asLong()).isEqualTo(proofId);
        api(reader, "GET", path + "/proofs/" + proofId + "/download", null, 200);
        api(owner, "GET", path + "/proofs/" + proofId + "/download", null, 200);
        api(newUser(), "GET", path + "/proofs/" + proofId + "/download", null, 404);
        long first = disputed.path("version").asLong();
        JsonNode review = api(owner, "POST", path,
                Map.of("expectedVersion", first, "state", "UNDER_REVIEW", "reason", "Dang doi soat"), 200);
        long second = review.path("version").asLong();
        JsonNode reconfirm = api(owner, "POST", path,
                Map.of("expectedVersion", second, "state", "AWAITING_RECONFIRMATION",
                        "reason", "Da kiem tra"), 200);
        long third = reconfirm.path("version").asLong();
        api(reader, "POST", path,
                Map.of("expectedVersion", third, "state", "NOT_RECEIVED", "reason", "Van chua nhan",
                        "proofId", proofId), 400);
        JsonNode received = api(reader, "POST", path,
                Map.of("expectedVersion", third, "state", "RECEIVED"), 200);
        assertThat(received.path("state").asText()).isEqualTo("RECEIVED");
    }

    @Test
    void acknowledgementDoesNotChangeRecordedMoneyOrJournal() throws Exception {
        Transfer t = transfer(80);
        String path = receipt(t.donation(), t.transferId());
        JsonNode before = api(reader, "GET", dp(t.donation()), null, 200);
        long entries = jdbc.queryForObject(
                "select count(*) from donation_financial_entries where donation_id=?",
                Long.class, t.donation().path("id").asLong());
        api(reader, "POST", path, Map.of("expectedVersion", 0L, "state", "RECEIVED"), 200);
        JsonNode after = api(reader, "GET", dp(t.donation()), null, 200);
        assertThat(after.path("confirmedAmount").asInt()).isEqualTo(before.path("confirmedAmount").asInt());
        assertThat(after.path("refundedAmount").asInt()).isEqualTo(before.path("refundedAmount").asInt());
        assertThat(after.path("reservedRefundAmount").asInt())
                .isEqualTo(before.path("reservedRefundAmount").asInt());
        assertThat(jdbc.queryForObject(
                "select count(*) from donation_financial_entries where donation_id=?",
                Long.class, t.donation().path("id").asLong())).isEqualTo(entries);
    }
}

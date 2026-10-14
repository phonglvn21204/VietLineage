package com.company.project.module.donation;

import com.company.project.module.donation.entity.DonationProofUpload;
import com.company.project.module.clan.entity.Clan;
import com.company.project.module.storage.dto.response.PrivateMediaFileResponse;
import com.company.project.module.donation.repository.DonationProofUploadRepository;
import com.company.project.module.user.entity.User;
import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import java.util.Map;
import java.time.Instant;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class DonationProofIntegrationTest extends DonationFinancialFixture {
    @Autowired private DonationProofUploadRepository uploads;

    @Test
    void authorizationIsRecheckedAfterDownloadSigning() throws Exception {
        JsonNode d = pending(reader, campaign(), 100);
        JsonNode p = proof(d, "REVIEW", null);
        User replacement = newUser();
        doAnswer(call -> {
            assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isFalse();
            tx(() -> em.find(Clan.class, clan.getId()).setOwner(replacement));
            return new PrivateMediaFileResponse("https://synthetic.invalid/download", "GET", Instant.now().plusSeconds(50), Map.of());
        }).when(proofStore).download(anyString());
        api(owner, "GET", dp(d) + "/proofs/" + p.path("id").asLong() + "/download", null, 404);
    }

    @Test
    void ownerLossDuringSealingCannotPublishProof() throws Exception {
        JsonNode d = pending(reader, campaign(), 100);
        JsonNode t = ticket(d, owner, true);
        User replacement = newUser();
        doAnswer(call -> {
            assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isFalse();
            tx(() -> em.find(Clan.class, clan.getId()).setOwner(replacement));
            return call.getArgument(1);
        }).when(proofStore).seal(anyString(), anyString(), anyString(), anyLong());
        api(owner, "POST", dp(d) + "/proof-uploads/" + t.path("ticketId").asLong() + "/finalize",
                Map.of("expectedVersion", 0), 403);
        assertThat(jdbc.queryForObject("select count(*) from donation_proofs where donation_id=?", Long.class, d.path("id").asLong())).isZero();
    }

    private JsonNode ticket(JsonNode d, User actor, boolean ownerProof) throws Exception {
        return api(actor, "POST", dp(d) + (ownerProof ? "/proof-uploads" : "/receipt-uploads"),
                ownerProof ? Map.of("expectedVersion", d.path("version").asLong(), "purpose", "REVIEW", "mime", "image/png", "sizeBytes", 100)
                        : Map.of("expectedVersion", d.path("version").asLong(), "mime", "image/png", "sizeBytes", 100), 201);
    }

    @Test
    void reserveAndClaimCommitBeforeMockStorageAndFinalizationIsAppendOnlyReplay() throws Exception {
        JsonNode d = pending(reader, campaign(), 100);
        JsonNode t = ticket(d, reader, false);
        String finalize = dp(d) + "/receipt-uploads/" + t.path("ticketId").asLong() + "/finalize";
        JsonNode p = api(reader, "POST", finalize, Map.of("expectedVersion", 0), 200);
        assertThat(api(reader, "POST", finalize, Map.of("expectedVersion", 0), 200)).isEqualTo(p);
        verify(proofStore).seal(anyString(), anyString(), anyString(), anyLong());
        assertThat(jdbc.queryForObject("select count(*) from donation_proofs where donation_id=?", Long.class, d.path("id").asLong())).isEqualTo(1);
        assertThat(saved(d).getConfirmedAmount()).isEqualByComparingTo("0");
        api(reader, "GET", dp(d) + "/receipts/" + p.path("id").asLong() + "/download", null, 200);
        api(owner, "GET", dp(d) + "/receipts/" + p.path("id").asLong() + "/download", null, 200);
        api(newUser(), "GET", dp(d) + "/receipts/" + p.path("id").asLong() + "/download", null, 404);
        assertThat(p.toString()).doesNotContain("sealedKey", "actorId", "private/", "email", "phone");
    }

    @Test
    void ownerCannotFinalizeDonorTicketAndDonorCannotUploadOwnerBasis() throws Exception {
        JsonNode d = pending(reader, campaign(), 100);
        JsonNode t = ticket(d, reader, false);
        api(owner, "POST", dp(d) + "/receipt-uploads/" + t.path("ticketId").asLong() + "/finalize", Map.of("expectedVersion", 0), 403);
        api(reader, "POST", dp(d) + "/proof-uploads",
                Map.of("expectedVersion", 0, "purpose", "REVIEW", "mime", "image/png", "sizeBytes", 100), 403);
        JsonNode p = proof(d, "REVIEW", null);
        api(reader, "GET", dp(d) + "/proofs/" + p.path("id").asLong() + "/download", null, 403);
        api(owner, "GET", dp(d) + "/receipts/" + p.path("id").asLong() + "/download", null, 404);
    }

    @Test
    void crossDonationTicketAndProofCannotBeAdopted() throws Exception {
        JsonNode c = campaign();
        JsonNode a = pending(reader, c, 100);
        JsonNode b = pending(reader, c, 100);
        JsonNode t = ticket(a, owner, true);
        api(owner, "POST", dp(b) + "/proof-uploads/" + t.path("ticketId").asLong() + "/finalize", Map.of("expectedVersion", 0), 404);
        JsonNode p = proof(a, "REVIEW", null);
        api(owner, "POST", dp(b) + "/reviews", bankBody(b, 100, p, "FAKE-REFERENCE").put("decision", "CONFIRM_RECEIPT"), 400);
        api(owner, "GET", dp(b) + "/proofs/" + p.path("id").asLong() + "/download", null, 404);
    }

    @ParameterizedTest
    @ValueSource(strings = {"image/svg+xml", "application/pdf", "image/gif", "text/html"})
    void unsupportedMimeIsRejectedBeforeProvider(String mime) throws Exception {
        JsonNode d = pending(reader, campaign(), 100);
        api(reader, "POST", dp(d) + "/receipt-uploads", Map.of("expectedVersion", 0, "mime", mime, "sizeBytes", 100), 400);
        assertThat(jdbc.queryForObject("select count(*) from donation_proof_uploads where donation_id=?", Long.class, d.path("id").asLong())).isZero();
    }

    @ParameterizedTest
    @ValueSource(longs = {0, -1, 5242881})
    void sizeMustBeBounded(long size) throws Exception {
        JsonNode d = pending(reader, campaign(), 100);
        api(reader, "POST", dp(d) + "/receipt-uploads", Map.of("expectedVersion", 0, "mime", "image/png", "sizeBytes", size), 400);
    }

    @Test
    void unavailableRealStorageDoesNotCreateTickets() throws Exception {
        JsonNode d = pending(reader, campaign(), 100);
        when(proofStore.available()).thenReturn(false);
        api(reader, "POST", dp(d) + "/receipt-uploads", Map.of("expectedVersion", 0, "mime", "image/png", "sizeBytes", 100), 503);
        assertThat(jdbc.queryForObject("select count(*) from donation_proof_uploads where donation_id=?", Long.class, d.path("id").asLong())).isZero();
    }

    @Test
    void providerFailurePersistsFailedTicketWithoutFinancialSideEffect() throws Exception {
        JsonNode d = pending(reader, campaign(), 100);
        JsonNode t = ticket(d, reader, false);
        doThrow(new IllegalStateException("synthetic provider failure")).when(proofStore).seal(anyString(), anyString(), anyString(), anyLong());
        api(reader, "POST", dp(d) + "/receipt-uploads/" + t.path("ticketId").asLong() + "/finalize", Map.of("expectedVersion", 0), 500);
        DonationProofUpload saved = uploads.findById(t.path("ticketId").asLong()).orElseThrow();
        assertThat(saved.getState()).isEqualTo("FAILED");
        assertThat(saved.getProofId()).isNull();
        assertThat(saved(d).getVersion()).isZero();
    }

    @Test
    void staleDonationDuringSealingCannotBecomeVerified() throws Exception {
        JsonNode d = pending(reader, campaign(), 100);
        JsonNode t = ticket(d, reader, false);
        doAnswer(call -> {
            assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isFalse();
            var executor = Executors.newSingleThreadExecutor();
            try {
                executor.submit(() -> api(reader, "POST", dp(d) + "/issues", command(d), 200)).get(10, TimeUnit.SECONDS);
            } finally {
                executor.shutdownNow();
                assertThat(executor.awaitTermination(10, TimeUnit.SECONDS)).isTrue();
            }
            return call.getArgument(1);
        }).when(proofStore).seal(anyString(), anyString(), anyString(), anyLong());
        api(reader, "POST", dp(d) + "/receipt-uploads/" + t.path("ticketId").asLong() + "/finalize", Map.of("expectedVersion", 0), 409);
        assertThat(uploads.findById(t.path("ticketId").asLong()).orElseThrow().getState()).isEqualTo("FAILED");
        assertThat(jdbc.queryForObject("select count(*) from donation_proofs where donation_id=?", Long.class, d.path("id").asLong())).isZero();
    }
}

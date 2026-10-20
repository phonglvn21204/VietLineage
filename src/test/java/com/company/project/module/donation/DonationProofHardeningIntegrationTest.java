package com.company.project.module.donation;

import com.company.project.module.clan.entity.Clan;
import com.company.project.module.storage.dto.response.PrivateMediaFileResponse;
import com.company.project.module.user.entity.User;
import com.company.project.module.user.enums.UserStatus;
import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.time.Instant;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.verifyNoInteractions;

class DonationProofHardeningIntegrationTest extends DonationFinancialFixture {
    @Test
    void ownerLossDuringUploadSigningCannotReturnTicketUrl() throws Exception {
        JsonNode d = pending(reader, campaign(), 100);
        User replacement = newUser();
        doAnswer(call -> {
            assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isFalse();
            tx(() -> em.find(Clan.class, clan.getId()).setOwner(replacement));
            return new PrivateMediaFileResponse("https://synthetic.invalid/upload", "PUT", Instant.now().plusSeconds(240), Map.of());
        }).when(proofStore).upload(anyString(), anyString(), anyLong());
        api(owner, "POST", dp(d) + "/proof-uploads", Map.of("expectedVersion", 0, "purpose", "REVIEW", "mime", "image/png", "sizeBytes", 100), 403);
        assertThat(jdbc.queryForObject("select count(*) from donation_proofs where donation_id=?", Long.class, d.path("id").asLong())).isZero();
        assertThat(saved(d).getVersion()).isZero();
    }

    @ParameterizedTest
    @ValueSource(strings = {"upload", "seal", "download"})
    void userDeactivationDuringProviderIoSuppressesAllReturnedAccess(String phase) throws Exception {
        JsonNode d = pending(reader, campaign(), 100);
        JsonNode ticket = null;
        JsonNode p = null;
        if (!"upload".equals(phase)) {
            ticket = api(reader, "POST", dp(d) + "/receipt-uploads", Map.of("expectedVersion", 0, "mime", "image/png", "sizeBytes", 100), 201);
        }
        if ("download".equals(phase)) {
            p = api(reader, "POST", dp(d) + "/receipt-uploads/" + ticket.path("ticketId").asLong() + "/finalize", Map.of("expectedVersion", 0), 200);
        }
        if ("upload".equals(phase)) {
            doAnswer(call -> {
                deactivate();
                return new PrivateMediaFileResponse("https://synthetic.invalid/upload", "PUT", Instant.now().plusSeconds(240), Map.of());
            }).when(proofStore).upload(anyString(), anyString(), anyLong());
            api(reader, "POST", dp(d) + "/receipt-uploads", Map.of("expectedVersion", 0, "mime", "image/png", "sizeBytes", 100), 401);
        } else if ("seal".equals(phase)) {
            doAnswer(call -> {
                deactivate();
                return call.getArgument(1);
            }).when(proofStore).seal(anyString(), anyString(), anyString(), anyLong());
            api(reader, "POST", dp(d) + "/receipt-uploads/" + ticket.path("ticketId").asLong() + "/finalize", Map.of("expectedVersion", 0), 401);
        } else {
            doAnswer(call -> {
                deactivate();
                return new PrivateMediaFileResponse("https://synthetic.invalid/download", "GET", Instant.now().plusSeconds(50), Map.of());
            }).when(proofStore).download(anyString());
            api(reader, "GET", dp(d) + "/receipts/" + p.path("id").asLong() + "/download", null, 401);
        }
        assertThat(jdbc.queryForObject("select count(*) from donation_proofs where donation_id=?", Long.class, d.path("id").asLong()))
                .isEqualTo("download".equals(phase) ? 1 : 0);
        assertThat(saved(d).getVersion()).isZero();
    }

    private void deactivate() {
        assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isFalse();
        tx(() -> em.find(User.class, reader.getId()).setStatus(UserStatus.INACTIVE));
    }

    @Test
    void verifiedReplayNeverTransfersOriginalActorRightsToNewOwner() throws Exception {
        JsonNode d = pending(reader, campaign(), 100);
        JsonNode ticket = api(owner, "POST", dp(d) + "/proof-uploads",
                Map.of("expectedVersion", 0, "purpose", "REVIEW", "mime", "image/png", "sizeBytes", 100), 201);
        String path = dp(d) + "/proof-uploads/" + ticket.path("ticketId").asLong() + "/finalize";
        JsonNode p = api(owner, "POST", path, Map.of("expectedVersion", 0), 200);
        User replacement = newUser();
        tx(() -> em.find(Clan.class, clan.getId()).setOwner(replacement));
        clearInvocations(proofStore);
        api(owner, "POST", path, Map.of("expectedVersion", 0), 403);
        api(replacement, "POST", path, Map.of("expectedVersion", 0), 403);
        api(owner, "GET", dp(d) + "/proofs/" + p.path("id").asLong() + "/download", null, 404);
        verifyNoInteractions(proofStore);
        api(replacement, "GET", dp(d) + "/proofs/" + p.path("id").asLong() + "/download", null, 200);
        assertThat(jdbc.queryForObject("select count(*) from donation_proofs where donation_id=?", Long.class, d.path("id").asLong())).isEqualTo(1);
    }

    @Test
    void differentClanOwnerCannotReadHistoryOrSignProof() throws Exception {
        JsonNode d = pending(reader, campaign(), 100);
        JsonNode p = proof(d, "REVIEW", null);
        User otherOwner = newUser();
        newClan(otherOwner);
        clearInvocations(proofStore);
        api(otherOwner, "GET", dp(d) + "/history", null, 404);
        api(otherOwner, "GET", dp(d) + "/proofs/" + p.path("id").asLong() + "/download", null, 404);
        verifyNoInteractions(proofStore);
    }
}

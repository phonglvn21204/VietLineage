package com.company.project.module.event;

import com.company.project.module.event.entity.Event;
import com.company.project.module.event.repository.EventMediaUploadRepository;
import com.company.project.module.media.repository.MediaAssetRepository;
import com.company.project.module.storage.dto.response.PrivateMediaFileResponse;
import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.AfterEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.time.Instant;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

abstract class EventMediaFixture extends EventIntegrationFixture {
    @Autowired protected EventMediaUploadRepository uploads;
    @Autowired protected MediaAssetRepository assets;

    @BeforeEach
    void storageMock() {
        when(storage.privateMediaUpload(anyString(), anyString(), anyLong())).thenAnswer(call -> {
            outsideTransaction();
            assertThat((String) call.getArgument(0)).matches("event-media-pending/[1-9][0-9]*/[0-9a-f-]{36}\\.(jpg|png|webp|gif)");
            return file("PUT");
        });
        when(storage.sealPrivateMedia(anyString(), anyString(), anyString(), anyLong())).thenAnswer(call -> {
            outsideTransaction();
            assertThat((String) call.getArgument(1)).matches("event-media/[1-9][0-9]*/[0-9a-f-]{36}\\.(jpg|png|webp|gif)");
            return call.getArgument(1);
        });
        when(storage.privateMediaDownload(anyString())).thenAnswer(call -> {
            outsideTransaction();
            return file("GET");
        });
    }

    @Override
    @AfterEach
    void noExternalProviders() {
        verifyNoInteractions(twilio, mail, goong, files);
    }

    protected void outsideTransaction() {
        assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isFalse();
    }

    protected PrivateMediaFileResponse file(String method) {
        return new PrivateMediaFileResponse("https://private.invalid/mock-only", method,
                Instant.now().plusSeconds(60), Map.of("Content-Type", "image/png"));
    }

    protected String media(Event event) {
        return path(event) + "/media";
    }

    protected long issue(Event event) throws Exception {
        long version = events.findById(event.getId()).orElseThrow().getVersion();
        return send(owner, "POST", media(event) + "/uploads", Map.of("contentType", "image/png", "fileSize", 12,
                "expectedVersion", version), 201).at("/data/uploadId").longValue();
    }

    protected JsonNode finish(Event event, long uploadId, long version, int status) throws Exception {
        return send(owner, "POST", media(event) + "/uploads/" + uploadId + "/finalize",
                Map.of("expectedVersion", version), status);
    }

    protected long verified(Event event) throws Exception {
        long version = events.findById(event.getId()).orElseThrow().getVersion();
        return finish(event, issue(event), version, 200).at("/data/media/id").longValue();
    }
}

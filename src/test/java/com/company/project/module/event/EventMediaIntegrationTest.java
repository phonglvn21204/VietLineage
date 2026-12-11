package com.company.project.module.event;

import com.company.project.common.exception.ServiceUnavailableException;
import com.company.project.module.event.entity.Event;
import com.company.project.module.event.entity.EventMediaUpload;
import com.company.project.module.event.enums.EventMediaUploadStatus;
import com.company.project.module.event.enums.EventStatus;
import com.company.project.module.familytree.entity.FamilyMember;
import com.company.project.module.location.enums.LocationVisibility;
import com.company.project.module.media.entity.MediaAsset;
import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.time.Instant;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;

class EventMediaIntegrationTest extends EventMediaFixture {
    @Test
    void hiddenProfileAttachmentCannotBypassMediaPrivacyViaEvent() throws Exception {
        Event event = event(EventStatus.PUBLISHED);
        long assetId = verified(event);
        var privatePerson = newMember(tree, "Restricted attachment fixture");
        tx(() -> {
            var person = members.findById(privatePerson.getId()).orElseThrow();
            person.getMediaAssets().add(assets.findById(assetId).orElseThrow());
            person.setArchived(true);
        });
        assertThat(send(reader, "GET", media(event), null, 200).at("/data/totalElements").asLong()).isZero();
        send(reader, "GET", media(event) + "/" + assetId + "/download", null, 404);
        verify(storage, never()).privateMediaDownload(anyString());
        assertThat(send(owner, "GET", media(event), null, 200).at("/data/totalElements").asLong()).isEqualTo(1);
        send(owner, "GET", media(event) + "/" + assetId + "/download", null, 200);
    }

    @ParameterizedTest
    @ValueSource(strings = {"image/jpeg", "image/png", "image/webp", "image/gif"})
    void supportedImagesAcceptTwentyMegabyteBoundary(String mime) throws Exception {
        Event event = event(EventStatus.DRAFT);
        long ticket = send(owner, "POST", media(event) + "/uploads", Map.of("contentType", mime,
                "fileSize", 20971520, "expectedVersion", 0), 201).at("/data/uploadId").longValue();
        long asset = finish(event, ticket, 0, 200).at("/data/media/id").longValue();
        assertThat(assets.findById(asset).orElseThrow().getMimeType()).isEqualTo(mime);
        assertThat(assets.findById(asset).orElseThrow().getFileSize()).isEqualTo(20971520);
    }

    @Test
    void unexpectedSealedKeyCannotCreateAssetOrLink() throws Exception {
        Event event = event(EventStatus.DRAFT);
        long ticket = issue(event);
        doReturn("unexpected-key").when(storage).sealPrivateMedia(anyString(), anyString(), anyString(), anyLong());
        finish(event, ticket, 0, 409);
        assertThat(events.countMedia(event.getId())).isZero();
        assertThat(events.findById(event.getId()).orElseThrow().getVersion()).isZero();
        assertThat(uploads.findById(ticket).orElseThrow().getStatus()).isEqualTo(EventMediaUploadStatus.PENDING);
    }

    @Test
    void finalizeCreatesPrivateAssetAndLinkOnceAndProviderRunsOutsideTransactions() throws Exception {
        Event event = event(EventStatus.DRAFT);
        long ticket = issue(event);
        assertThat(events.countMedia(event.getId())).isZero();
        assertThat(uploads.findById(ticket).orElseThrow().getStatus()).isEqualTo(EventMediaUploadStatus.PENDING);
        JsonNode finalized = finish(event, ticket, 0, 200);
        long assetId = finalized.at("/data/media/id").longValue();
        assertThat(finalized.at("/data/eventVersion").longValue()).isEqualTo(1);
        assertThat(finalized.toString()).doesNotContain("fileUrl", "sourceKey", "sealedKey", "uploader", "email", "phone");
        MediaAsset asset = assets.findById(assetId).orElseThrow();
        assertThat(asset.getFileUrl()).isNull();
        assertThat(asset.getThumbnailUrl()).isNull();
        assertThat(asset.getFileSize()).isEqualTo(12);
        assertThat(uploads.findById(ticket).orElseThrow().getStatus()).isEqualTo(EventMediaUploadStatus.VERIFIED);
        assertThat(finish(event, ticket, 0, 200).at("/data/media/id").longValue()).isEqualTo(assetId);
        assertThat(events.countMedia(event.getId())).isEqualTo(1);
        assertThat(events.findById(event.getId()).orElseThrow().getVersion()).isEqualTo(1);
        verify(storage).sealPrivateMedia(anyString(), anyString(), anyString(), anyLong());
    }

    @Test
    void detachPreservesAssetAndRetryDoesNotRestoreLinkAndReattachConsumesVersion() throws Exception {
        Event event = event(EventStatus.DRAFT);
        long ticket = issue(event);
        long assetId = finish(event, ticket, 0, 200).at("/data/media/id").longValue();
        send(owner, "DELETE", media(event) + "/" + assetId + "?expectedVersion=1", null, 204);
        assertThat(assets.existsById(assetId)).isTrue();
        finish(event, ticket, 0, 404);
        send(owner, "GET", media(event) + "/" + assetId + "/download", null, 404);
        assertThat(events.countMedia(event.getId())).isZero();
        send(owner, "POST", media(event) + "/" + assetId, Map.of("expectedVersion", 2), 200);
        assertThat(events.countMedia(event.getId())).isEqualTo(1);
        send(owner, "POST", media(event) + "/" + assetId, Map.of("expectedVersion", 2), 409);
        assertThat(events.findById(event.getId()).orElseThrow().getVersion()).isEqualTo(3);
    }

    @Test
    void listAndDownloadUsePublishedMemberAclAndNeverReturnPublicMetadata() throws Exception {
        Event event = event(EventStatus.DRAFT);
        long assetId = verified(event);
        send(reader, "GET", media(event), null, 404);
        send(reader, "GET", media(event) + "/" + assetId + "/download", null, 404);
        send(owner, "POST", path(event) + "/publish", Map.of("expectedVersion", 1), 200);
        JsonNode list = send(reader, "GET", media(event), null, 200);
        assertThat(ids(list)).containsExactly(assetId);
        assertThat(list.at("/data/totalElements").longValue()).isEqualTo(1);
        assertThat(list.toString()).doesNotContain("fileUrl", "thumbnailUrl", "private.invalid", "sourceKey", "sealedKey");
        assertThat(send(reader, "GET", media(event) + "/" + assetId + "/download", null, 200)
                .at("/data/httpMethod").asText()).isEqualTo("GET");
        send(reader, "DELETE", media(event) + "/" + assetId + "?expectedVersion=2", null, 403);
    }

    @Test
    void pagingCountsOnlyManagedAttachedAssetsAndDoesNotDuplicate() throws Exception {
        Event event = event(EventStatus.PUBLISHED);
        long a = verified(event);
        long b = verified(event);
        tx(() -> {
            MediaAsset legacy = new MediaAsset();
            legacy.setFileUrl("https://public.invalid/legacy");
            em.persist(legacy);
            em.find(Event.class, event.getId()).getMediaAssets().add(legacy);
        });
        JsonNode first = send(reader, "GET", media(event) + "?size=1", null, 200);
        JsonNode second = send(reader, "GET", media(event) + "?page=1&size=1", null, 200);
        assertThat(ids(first)).containsExactly(a);
        assertThat(ids(second)).containsExactly(b);
        assertThat(first.at("/data/totalElements").longValue()).isEqualTo(2);
        assertThat(second.at("/data/totalElements").longValue()).isEqualTo(2);
        assertThat(ids(send(reader, "GET", media(event) + "?page=2&size=1", null, 200))).isEmpty();
    }

    @Test
    void genericPublicAssetAndOtherEventTicketCannotBeAdopted() throws Exception {
        Event source = event(EventStatus.DRAFT);
        Event target = event(EventStatus.DRAFT);
        long asset = verified(source);
        send(owner, "POST", media(target) + "/" + asset, Map.of("expectedVersion", 0), 404);
        long ticket = issue(source);
        finish(target, ticket, 0, 404);
        MediaAsset legacy = assets.saveAndFlush(new MediaAsset());
        send(owner, "POST", media(target) + "/" + legacy.getId(), Map.of("expectedVersion", 0), 404);
        assertThat(events.countMedia(target.getId())).isZero();
    }

    @Test
    void nonOwnerAndOutsiderCannotIssueOrFinalize() throws Exception {
        Event event = event(EventStatus.PUBLISHED);
        send(reader, "POST", media(event) + "/uploads", Map.of("contentType", "image/png", "fileSize", 12,
                "expectedVersion", 0), 403);
        long ticket = issue(event);
        send(reader, "POST", media(event) + "/uploads/" + ticket + "/finalize", Map.of("expectedVersion", 0), 403);
        send(newUser(), "GET", media(event), null, 404);
        verify(storage, never()).sealPrivateMedia(anyString(), anyString(), anyString(), anyLong());
    }

    @ParameterizedTest
    @ValueSource(strings = {"application/pdf", "video/mp4", "image/svg+xml", "IMAGE/PNG"})
    void unsupportedFilesFailBeforeStorage(String mime) throws Exception {
        Event event = event(EventStatus.DRAFT);
        send(owner, "POST", media(event) + "/uploads", Map.of("contentType", mime, "fileSize", 12,
                "expectedVersion", 0), 400);
        verify(storage, never()).privateMediaUpload(anyString(), anyString(), anyLong());
    }

    @ParameterizedTest
    @ValueSource(longs = {-1, 0, 20971521, Long.MAX_VALUE})
    void invalidSizesFailBeforeStorage(long size) throws Exception {
        Event event = event(EventStatus.DRAFT);
        send(owner, "POST", media(event) + "/uploads", Map.of("contentType", "image/png", "fileSize", size,
                "expectedVersion", 0), 400);
        verify(storage, never()).privateMediaUpload(anyString(), anyString(), anyLong());
    }

    @Test
    void strictInputRejectsClientKeysAndUnknownQuery() throws Exception {
        Event event = event(EventStatus.DRAFT);
        send(owner, "POST", media(event) + "/uploads", Map.of("contentType", "image/png", "fileSize", 12,
                "expectedVersion", 0, "objectKey", "arbitrary"), 400);
        send(owner, "GET", media(event) + "?sort=id", null, 400);
        send(owner, "GET", media(event) + "?page=1&page=2", null, 400);
        send(owner, "GET", media(event) + "?size=101", null, 400);
    }

    @Test
    void expiredTicketAndStaleEventDoNotContactStorage() throws Exception {
        Event event = event(EventStatus.DRAFT);
        long expired = issue(event);
        tx(() -> em.find(EventMediaUpload.class, expired).setExpiresAt(Instant.now().minusSeconds(1)));
        finish(event, expired, 0, 409);
        long stale = issue(event);
        send(owner, "PATCH", path(event), Map.of("expectedVersion", 0, "name", "Changed"), 200);
        finish(event, stale, 0, 409);
        verify(storage, never()).sealPrivateMedia(anyString(), anyString(), anyString(), anyLong());
        assertThat(events.countMedia(event.getId())).isZero();
    }

    @Test
    void storageFailureReleasesClaimWithoutCreatingAssetAndAllowsRetry() throws Exception {
        Event event = event(EventStatus.DRAFT);
        long ticket = issue(event);
        doThrow(new ServiceUnavailableException("Private media storage is unavailable"))
                .when(storage).sealPrivateMedia(anyString(), anyString(), anyString(), anyLong());
        finish(event, ticket, 0, 503);
        assertThat(uploads.findById(ticket).orElseThrow().getStatus()).isEqualTo(EventMediaUploadStatus.PENDING);
        assertThat(events.countMedia(event.getId())).isZero();
        assertThat(events.findById(event.getId()).orElseThrow().getVersion()).isZero();
        doAnswer(call -> call.getArgument(1)).when(storage).sealPrivateMedia(anyString(), anyString(), anyString(), anyLong());
        finish(event, ticket, 0, 200);
    }

    @Test
    void cancelledEventAllowsReadButRejectsEveryMutation() throws Exception {
        Event event = event(EventStatus.PUBLISHED);
        long asset = verified(event);
        long ticket = issue(event);
        send(owner, "POST", path(event) + "/cancel", Map.of("expectedVersion", 1), 200);
        send(reader, "GET", media(event), null, 200);
        send(reader, "GET", media(event) + "/" + asset + "/download", null, 200);
        finish(event, ticket, 2, 409);
        send(owner, "POST", media(event) + "/" + asset, Map.of("expectedVersion", 2), 409);
        send(owner, "DELETE", media(event) + "/" + asset + "?expectedVersion=2", null, 409);
    }

    @Test
    void realPrivacyWorkflowHidesMediaAndPreventsRestoration() throws Exception {
        Event event = event(EventStatus.DRAFT, START, null, member, null);
        long asset = verified(event);
        long ticket = issue(event);
        JsonNode request = privacyRequest();
        JsonNode hold = send(owner, "POST", privacyBase() + "/" + request.path("id").longValue() + "/process",
                privacyBody(request, false), 200).path("data");
        send(owner, "GET", media(event), null, 404);
        send(owner, "GET", media(event) + "/" + asset + "/download", null, 404);
        finish(event, ticket, 1, 409);
        send(owner, "POST", media(event) + "/" + asset, Map.of("expectedVersion", 1), 409);
        send(owner, "POST", privacyBase() + "/" + hold.path("id").longValue() + "/process",
                privacyBody(hold, true), 200);
        assertThat(events.countMedia(event.getId())).isZero();
        assertThat(assets.existsById(asset)).isTrue();
        send(owner, "GET", media(event), null, 404);
    }

    @Test
    void realMergeDoesNotSilentlyRebindMediaToDifferentMember() throws Exception {
        Event event = event(EventStatus.PUBLISHED, START, null, member, null);
        long asset = verified(event);
        FamilyMember target = newMember(tree, "Synthetic target");
        send(owner, "POST", treeBase() + "/merge", mergeBody(target), 200);
        assertThat(ids(send(owner, "GET", media(event), null, 200))).isEmpty();
        send(owner, "GET", media(event) + "/" + asset + "/download", null, 404);
        send(owner, "POST", media(event) + "/" + asset,
                Map.of("expectedVersion", events.findById(event.getId()).orElseThrow().getVersion()), 404);
        long version = events.findById(event.getId()).orElseThrow().getVersion();
        send(owner, "DELETE", media(event) + "/" + asset + "?expectedVersion=" + version, null, 204);
        assertThat(events.countMedia(event.getId())).isZero();
        assertThat(assets.existsById(asset)).isTrue();
    }

    @Test
    void locationVisibilityRechecksDownloadAndCount() throws Exception {
        Event event = event(EventStatus.PUBLISHED, START, null, null, location);
        long asset = verified(event);
        send(owner, "PATCH", locationPath(), Map.of("visibility", LocationVisibility.PRIVATE.name()), 200);
        send(reader, "GET", media(event), null, 404);
        send(reader, "GET", media(event) + "/" + asset + "/download", null, 404);
        send(owner, "GET", media(event), null, 200);
        verify(storage, never()).privateMediaDownload(anyString());
    }

    @Test
    void deletingDraftCascadesOnlyTicketsAndNotDetachedAsset() throws Exception {
        Event event = event(EventStatus.DRAFT);
        long asset = verified(event);
        send(owner, "DELETE", path(event) + "?expectedVersion=1", null, 409);
        send(owner, "DELETE", media(event) + "/" + asset + "?expectedVersion=1", null, 204);
        long ticket = issue(event);
        send(owner, "DELETE", path(event) + "?expectedVersion=2", null, 204);
        assertThat(uploads.existsById(ticket)).isFalse();
        assertThat(assets.existsById(asset)).isTrue();
    }
}

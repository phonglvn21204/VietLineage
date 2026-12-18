package com.company.project.module.restoration.support;

import com.company.project.module.restoration.enums.RestorationStatus;
import com.company.project.module.restoration.repository.RestorationRequestRepository;
import com.company.project.module.restoration.service.RestorationStorage;
import com.company.project.module.storage.dto.response.PrivateMediaFileResponse;
import java.util.Objects;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** Resolves opaque album references only after the caller has passed the media read policy. */
@Component
@RequiredArgsConstructor
public class RestorationAlbumFiles {
    private final RestorationRequestRepository requests;
    private final RestorationStorage storage;

    public static String reference(long requestId) {
        return "restoration-result:" + requestId;
    }

    @Transactional(readOnly = true)
    public PrivateMediaFileResponse download(String reference, Long uploaderId) {
        if (reference == null || !reference.matches("restoration-result:[1-9][0-9]{0,18}")) return null;
        long id;
        try {
            id = Long.parseLong(reference.substring("restoration-result:".length()));
        } catch (NumberFormatException ex) {
            return null;
        }
        var request = requests.findById(id).orElse(null);
        if (request == null || request.getStatus() != RestorationStatus.DONE
                || request.getRequester() == null || uploaderId == null
                || !uploaderId.equals(request.getRequester().getId())) return null;
        var asset = request.getRestoredMedia();
        if (asset == null || asset.getAlbum() == null
                || !Objects.equals(asset.getAlbum().getClan().getId(), request.getClanId())
                || !reference.equals(asset.getFileUrl()) || request.getResultKey() == null) return null;
        return storage.download(request.getResultKey());
    }
}

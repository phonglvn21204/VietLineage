package com.company.project.module.donation.support;

import com.company.project.module.storage.dto.response.PrivateMediaFileResponse;

public interface DonationProofStore {
    boolean available();
    PrivateMediaFileResponse upload(String key, String mime, long size);
    String seal(String pendingKey, String sealedKey, String mime, long size);
    PrivateMediaFileResponse download(String sealedKey);
}

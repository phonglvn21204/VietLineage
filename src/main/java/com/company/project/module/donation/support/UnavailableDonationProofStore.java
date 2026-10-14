package com.company.project.module.donation.support;

import com.company.project.module.donation.exception.DonationException;
import com.company.project.module.storage.dto.response.PrivateMediaFileResponse;
import org.springframework.stereotype.Component;

@Component
public class UnavailableDonationProofStore implements DonationProofStore {
    @Override
    public boolean available() {
        return false;
    }

    @Override
    public PrivateMediaFileResponse upload(String key, String mime, long size) {
        throw DonationException.proofUnavailable();
    }

    @Override
    public String seal(String pendingKey, String sealedKey, String mime, long size) {
        throw DonationException.proofUnavailable();
    }

    @Override
    public PrivateMediaFileResponse download(String sealedKey) {
        throw DonationException.proofUnavailable();
    }
}

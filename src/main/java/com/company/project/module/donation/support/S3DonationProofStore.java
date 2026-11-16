package com.company.project.module.donation.support;

import com.company.project.module.storage.dto.response.PrivateMediaFileResponse;
import com.company.project.module.storage.support.PrivateFinancialObjects;

import lombok.RequiredArgsConstructor;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "app.donation.proof.provider", havingValue = "s3")
public class S3DonationProofStore implements DonationProofStore {
    private final PrivateFinancialObjects objects;

    @Override
    public boolean available() {
        return objects.available();
    }

    @Override
    public PrivateMediaFileResponse upload(String key, String mime, long size) {
        return objects.upload(key, mime, size);
    }

    @Override
    public String seal(String pendingKey, String sealedKey, String mime, long size) {
        return objects.seal(pendingKey, sealedKey, mime, size);
    }

    @Override
    public PrivateMediaFileResponse download(String sealedKey) {
        return objects.download(sealedKey);
    }
}

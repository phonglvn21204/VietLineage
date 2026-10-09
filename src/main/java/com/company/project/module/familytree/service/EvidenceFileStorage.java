package com.company.project.module.familytree.service;

import com.company.project.module.familytree.dto.response.EvidenceFileResponse;

public interface EvidenceFileStorage {
    EvidenceFileResponse upload(String key, String contentType, long size);

    String verify(String key, String contentType, long size);

    EvidenceFileResponse download(String key);

    void purgeEvidence(Long evidenceId);
}

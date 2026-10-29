package com.company.project.module.restoration.service;

import com.company.project.module.storage.dto.response.PrivateMediaFileResponse;
import java.util.Optional;

public interface RestorationStorage {
    void requireReady();
    PrivateMediaFileResponse upload(String key, String mime, long size);
    byte[] readUpload(String key, String mime, long size);
    void write(String key, byte[] bytes, String mime);
    Optional<byte[]> read(String key);
    PrivateMediaFileResponse download(String key);
}

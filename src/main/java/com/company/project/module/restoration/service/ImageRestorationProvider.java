package com.company.project.module.restoration.service;

import com.company.project.module.restoration.enums.RestorationMode;
import com.company.project.module.restoration.model.RestorationProviderConfig;

public interface ImageRestorationProvider {
    String code();
    boolean ready(RestorationProviderConfig config);
    byte[] restore(byte[] source, RestorationMode mode, RestorationProviderConfig config);
}

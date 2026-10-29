package com.company.project.module.restoration.service;
public interface RestorationProcessingService {
    void process(Long id);
    void reconcile(Long id);
    void tick();
}

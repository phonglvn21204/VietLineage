package com.company.project.module.donation.service;

public interface SePayReconciliationService {
    /** Returns the number of whole pages durably admitted to the shared transaction inbox. */
    int sweep(int maximumAccounts, int maximumPagesPerAccount);
}

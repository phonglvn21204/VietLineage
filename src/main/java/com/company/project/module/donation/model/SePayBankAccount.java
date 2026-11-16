package com.company.project.module.donation.model;

import java.util.List;

public record SePayBankAccount(String xid, String companyXid, String brandName, String bankBin,
        String bankCode, String accountHolderName, String accountNumber, boolean bankApiConnected,
        boolean active, List<SePayVirtualAccount> virtualAccounts) {
    public SePayBankAccount {
        virtualAccounts = List.copyOf(virtualAccounts);
    }
}

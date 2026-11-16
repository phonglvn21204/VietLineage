package com.company.project.module.donation.support;

import com.company.project.module.donation.exception.BankHubException;
import com.company.project.module.donation.model.SePayBankAccount;
import com.company.project.module.donation.model.SePayVirtualAccount;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Pure provider-data validation; webhook/FE fields never reach the fund identity.
 * Provider routing: https://developer.sepay.vn/vi/bankhub/tong-quan and
 * https://developer.sepay.vn/vi/tien-ich-khac/tao-qr-code .
 * VietinBank's SEVQR prefix belongs to the transfer description, never the account number.
 */
public record BankHubVerifiedAccount(String xid, String companyId, String bankCode, String accountNumber,
        String holderName, boolean active, String qrAccountNumber, String qrHolderName) {
    public static BankHubVerifiedAccount from(SePayBankAccount account) {
        if (account == null) {
            throw BankHubException.unavailable();
        }
        String xid = bounded(account.xid(), 128);
        String company = bounded(account.companyXid(), 128);
        String code = bounded(account.bankCode(), 64);
        String number = bounded(account.accountNumber(), 64);
        String holder = bounded(account.accountHolderName(), 255);
        String route = code.replaceAll("[^a-zA-Z0-9]", "").toUpperCase(Locale.ROOT);
        String brand = account.brandName() == null ? "" : account.brandName()
                .replaceAll("[^a-zA-Z0-9]", "").toUpperCase(Locale.ROOT);
        Set<String> virtualBanks = Set.of("OCB", "BIDV", "KIENLONGBANK", "KIENLONG", "KLB", "MSB");
        String qrNumber = number;
        String qrHolder = holder;
        if (virtualBanks.contains(route) || virtualBanks.contains(brand)) {
            List<SePayVirtualAccount> virtual = account.virtualAccounts().stream()
                    .filter(SePayVirtualAccount::active).toList();
            // Choosing one of several provider sub-accounts silently could route money to the wrong receiver.
            if (virtual.size() != 1) {
                qrNumber = null;
            } else {
                qrNumber = bounded(virtual.get(0).subAccount(), 128);
                if (virtual.get(0).subHolderName() != null && !virtual.get(0).subHolderName().isBlank()) {
                    qrHolder = bounded(virtual.get(0).subHolderName(), 255);
                }
            }
        }
        return new BankHubVerifiedAccount(xid, company, code, number, holder,
                account.active() && account.bankApiConnected(), qrNumber, qrHolder);
    }

    private static String bounded(String value, int maximum) {
        if (value == null || value.isBlank() || value.length() > maximum
                || value.codePoints().anyMatch(Character::isISOControl)) {
            throw BankHubException.unavailable();
        }
        return value;
    }
}

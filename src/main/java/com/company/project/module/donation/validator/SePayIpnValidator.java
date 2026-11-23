package com.company.project.module.donation.validator;

import com.company.project.common.exception.BadRequestException;
import com.company.project.common.integration.sepay.SePayBankHubProtocol;
import com.company.project.common.integration.sepay.SePayIncomingTransaction;
import com.company.project.module.donation.exception.DonationException;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class SePayIpnValidator {
    private final SePayBankHubProtocol protocol;

    public SePayIncomingTransaction parse(String raw) {
        try {
            return protocol.parse(raw);
        } catch (BadRequestException ex) {
            throw DonationException.invalidRequest();
        }
    }

    public SePayIncomingTransaction normalize(String account, String transaction, String gateway,
            String number, String va, String code, String content, String direction, BigDecimal amount,
            String reference, LocalDateTime date) {
        try {
            return protocol.normalize(account, transaction, gateway, number, va, code, content, direction, amount, reference, date);
        } catch (BadRequestException ex) {
            throw DonationException.invalidRequest();
        }
    }
}

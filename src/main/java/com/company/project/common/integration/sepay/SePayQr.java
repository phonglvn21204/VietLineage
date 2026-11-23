package com.company.project.common.integration.sepay;

import java.math.BigDecimal;
import java.util.Locale;
import java.util.Set;
import org.springframework.web.util.UriComponentsBuilder;

public final class SePayQr {
    private SePayQr() {
    }

    public static String content(String bankCode, String paymentCode) {
        return Set.of("ICB", "CTG", "VIETINBANK").contains(bankCode.toUpperCase(Locale.ROOT))
                ? "SEVQR " + paymentCode : paymentCode;
    }

    public static String url(String account, String bankCode, BigDecimal amount, String content) {
        return UriComponentsBuilder.fromHttpUrl("https://vietqr.app/img")
                .queryParam("acc", account).queryParam("bank", bankCode)
                .queryParam("amount", amount.setScale(0).toPlainString()).queryParam("des", content)
                .build().encode().toUriString();
    }
}

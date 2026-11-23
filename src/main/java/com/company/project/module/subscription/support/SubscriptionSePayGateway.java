package com.company.project.module.subscription.support;

import com.company.project.common.integration.sepay.SePayQr;
import com.company.project.module.subscription.dto.response.SubscriptionTransferResponse;
import com.company.project.module.subscription.entity.SubscriptionOrder;
import com.company.project.module.subscription.exception.SubscriptionException;
import java.util.Set;
import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/** Platform recipient configured on the server. Never derive it from a clan or request. */
@Component
@ConfigurationProperties(prefix = "app.subscription.sepay")
@Getter
@Setter
public class SubscriptionSePayGateway {
    // Retain the existing SQL column/history; ordinary webhooks identify transactions by id, not Bank Hub XID.
    public static final String WEBHOOK_NAMESPACE = "SEPAY_WEBHOOK";
    private boolean enabled;
    private String environment = "SANDBOX";
    private String ipnApiKey = "";
    private String bankCode = "";
    private String accountNumber = "";
    private String virtualAccount = "";
    private String holderName = "";

    public void requireAvailable() {
        if (!enabled || !Set.of("SANDBOX", "LIVE").contains(environment)
                || !valid(ipnApiKey, 512)
                || !bankCode.matches("[A-Za-z0-9]{2,32}") || !accountNumber.matches("[0-9]{6,64}")
                || !valid(holderName, 255) || !virtualAccount.matches("[A-Za-z0-9]{0,64}")) {
            throw SubscriptionException.payment();
        }
    }

    public void snapshot(SubscriptionOrder order) {
        requireAvailable();
        order.setPaymentEnvironment(environment);
        order.setPaymentBankAccountXid(WEBHOOK_NAMESPACE);
        order.setPaymentBankCode(bankCode);
        order.setPaymentAccountNumber(accountNumber);
        order.setPaymentVirtualAccount(virtualAccount.isEmpty() ? null : virtualAccount);
        order.setPaymentHolderName(holderName);
    }

    public SubscriptionTransferResponse instructions(SubscriptionOrder order) {
        if (!enabled || !environment.equals(order.getPaymentEnvironment())) {
            return null;
        }
        String number = order.getPaymentVirtualAccount() == null
                ? order.getPaymentAccountNumber() : order.getPaymentVirtualAccount();
        String content = SePayQr.content(order.getPaymentBankCode(), order.getOrderCode());
        return new SubscriptionTransferResponse(order.getPaymentEnvironment(), order.getPaymentBankCode(), number,
                order.getPaymentHolderName(), order.getAmount(), content,
                SePayQr.url(number, order.getPaymentBankCode(), order.getAmount(), content));
    }

    private boolean valid(String value, int max) {
        return value != null && !value.isBlank() && value.length() <= max && value.equals(value.strip())
                && value.codePoints().noneMatch(Character::isISOControl);
    }
}

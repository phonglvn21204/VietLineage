package com.company.project.module.subscription;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.company.project.module.subscription.entity.SubscriptionOrder;
import com.company.project.module.subscription.exception.SubscriptionException;
import com.company.project.module.subscription.support.SubscriptionSePayGateway;
import java.math.BigDecimal;
import org.junit.jupiter.api.Test;

class SubscriptionSePayGatewayDecisionBoundaryTest {
    @Test
    void availabilityRejectsEveryIndependentConfigurationBoundary() {
        SubscriptionSePayGateway gateway = validGateway();

        gateway.setEnabled(false);
        assertUnavailable(gateway);
        gateway = validGateway();
        gateway.setEnvironment("OTHER");
        assertUnavailable(gateway);
        gateway = validGateway();
        gateway.setIpnApiKey(null);
        assertUnavailable(gateway);
        gateway = validGateway();
        gateway.setIpnApiKey(" key");
        assertUnavailable(gateway);
        gateway = validGateway();
        gateway.setIpnApiKey("x".repeat(513));
        assertUnavailable(gateway);
        gateway = validGateway();
        gateway.setBankCode("A");
        assertUnavailable(gateway);
        gateway = validGateway();
        gateway.setBankCode("MB-");
        assertUnavailable(gateway);
        gateway = validGateway();
        gateway.setAccountNumber("12345");
        assertUnavailable(gateway);
        gateway = validGateway();
        gateway.setAccountNumber("12345A");
        assertUnavailable(gateway);
        gateway = validGateway();
        gateway.setHolderName(" ");
        assertUnavailable(gateway);
        gateway = validGateway();
        gateway.setVirtualAccount("BAD VALUE");
        assertUnavailable(gateway);
    }

    @Test
    void availabilityAcceptsBothEnvironmentsAndBoundaryLengths() {
        SubscriptionSePayGateway sandbox = validGateway();
        sandbox.requireAvailable();

        SubscriptionSePayGateway live = validGateway();
        live.setEnvironment("LIVE");
        live.setIpnApiKey("x".repeat(512));
        live.setBankCode("A".repeat(32));
        live.setAccountNumber("1".repeat(64));
        live.setHolderName("H".repeat(255));
        live.setVirtualAccount("V".repeat(64));
        live.requireAvailable();
    }

    @Test
    void snapshotUsesNullForEmptyVirtualAccountAndPreservesConfiguredRecipient() {
        SubscriptionSePayGateway gateway = validGateway();
        SubscriptionOrder order = SubscriptionOrder.builder().build();

        gateway.snapshot(order);

        assertThat(order.getPaymentEnvironment()).isEqualTo("SANDBOX");
        assertThat(order.getPaymentBankAccountXid()).isEqualTo(SubscriptionSePayGateway.WEBHOOK_NAMESPACE);
        assertThat(order.getPaymentBankCode()).isEqualTo("MB");
        assertThat(order.getPaymentAccountNumber()).isEqualTo("0000123456");
        assertThat(order.getPaymentVirtualAccount()).isNull();
        assertThat(order.getPaymentHolderName()).isEqualTo("VIETLINEAGE");
    }

    @Test
    void snapshotKeepsNonEmptyVirtualAccount() {
        SubscriptionSePayGateway gateway = validGateway();
        gateway.setVirtualAccount("VA123456");
        SubscriptionOrder order = SubscriptionOrder.builder().build();

        gateway.snapshot(order);

        assertThat(order.getPaymentVirtualAccount()).isEqualTo("VA123456");
    }

    @Test
    void instructionsReturnNullWhenDisabledOrEnvironmentNoLongerMatchesSnapshot() {
        SubscriptionOrder order = order();

        SubscriptionSePayGateway disabled = validGateway();
        disabled.setEnabled(false);
        assertThat(disabled.instructions(order)).isNull();

        SubscriptionSePayGateway changed = validGateway();
        changed.setEnvironment("LIVE");
        assertThat(changed.instructions(order)).isNull();
    }

    @Test
    void instructionsPreferVirtualAccountAndOtherwiseUseBaseAccount() {
        SubscriptionSePayGateway gateway = validGateway();
        SubscriptionOrder base = order();

        var first = gateway.instructions(base);
        assertThat(first).isNotNull();
        assertThat(first.accountNumber()).isEqualTo("0000123456");
        assertThat(first.amount()).isEqualByComparingTo("12000");
        assertThat(first.transferContent()).contains("ORDER123");
        assertThat(first.qrUrl()).contains("0000123456");

        base.setPaymentVirtualAccount("VA999");
        var virtual = gateway.instructions(base);
        assertThat(virtual).isNotNull();
        assertThat(virtual.accountNumber()).isEqualTo("VA999");
        assertThat(virtual.qrUrl()).contains("VA999");
    }

    private SubscriptionOrder order() {
        return SubscriptionOrder.builder()
                .orderCode("ORDER123")
                .amount(new BigDecimal("12000"))
                .paymentEnvironment("SANDBOX")
                .paymentBankCode("MB")
                .paymentAccountNumber("0000123456")
                .paymentHolderName("VIETLINEAGE")
                .build();
    }

    private SubscriptionSePayGateway validGateway() {
        SubscriptionSePayGateway gateway = new SubscriptionSePayGateway();
        gateway.setEnabled(true);
        gateway.setEnvironment("SANDBOX");
        gateway.setIpnApiKey("synthetic-key");
        gateway.setBankCode("MB");
        gateway.setAccountNumber("0000123456");
        gateway.setVirtualAccount("");
        gateway.setHolderName("VIETLINEAGE");
        return gateway;
    }

    private void assertUnavailable(SubscriptionSePayGateway gateway) {
        assertThatThrownBy(gateway::requireAvailable).isInstanceOf(SubscriptionException.class);
    }
}

package com.company.project.module.subscription.support;

import com.company.project.module.subscription.entity.SubscriptionOrder;
import com.company.project.module.subscription.exception.SubscriptionException;
import java.math.BigDecimal;
import java.util.function.Consumer;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class SubscriptionSePayGatewayDecisionTest {
    @Test
    void snapshotUsesOnlyServerRecipientAndInstructionsHonorAvailability() {
        SubscriptionSePayGateway gateway = configured();
        SubscriptionOrder order = new SubscriptionOrder();
        order.setOrderCode("VLS0123456789ABCDEF");
        order.setAmount(BigDecimal.valueOf(100000));
        gateway.snapshot(order);
        assertThat(order.getPaymentBankAccountXid()).isEqualTo(SubscriptionSePayGateway.WEBHOOK_NAMESPACE);
        assertThat(order.getPaymentAccountNumber()).isEqualTo("123456789");
        assertThat(order.getPaymentVirtualAccount()).isNull();
        var instructions = gateway.instructions(order);
        assertThat(instructions.accountNumber()).isEqualTo("123456789");
        assertThat(instructions.qrUrl()).contains("amount=100000");
        gateway.setVirtualAccount("VA123456");
        gateway.snapshot(order);
        assertThat(gateway.instructions(order).accountNumber()).isEqualTo("VA123456");
        gateway.setEnabled(false);
        assertThat(gateway.instructions(order)).isNull();
        gateway.setEnabled(true);
        gateway.setEnvironment("LIVE");
        assertThat(gateway.instructions(order)).isNull();
    }

    @Test
    void invalidServerRecipientConfigurationCannotBeSnapshotted() {
        @SuppressWarnings("unchecked")
        Consumer<SubscriptionSePayGateway>[] invalid = new Consumer[]{
                (Consumer<SubscriptionSePayGateway>) g -> g.setEnabled(false),
                (Consumer<SubscriptionSePayGateway>) g -> g.setEnvironment("UNKNOWN"),
                (Consumer<SubscriptionSePayGateway>) g -> g.setIpnApiKey(null),
                (Consumer<SubscriptionSePayGateway>) g -> g.setIpnApiKey(" "),
                (Consumer<SubscriptionSePayGateway>) g -> g.setIpnApiKey("x".repeat(513)),
                (Consumer<SubscriptionSePayGateway>) g -> g.setIpnApiKey(" token"),
                (Consumer<SubscriptionSePayGateway>) g -> g.setIpnApiKey("bad\nkey"),
                (Consumer<SubscriptionSePayGateway>) g -> g.setBankCode("!"),
                (Consumer<SubscriptionSePayGateway>) g -> g.setAccountNumber("abc"),
                (Consumer<SubscriptionSePayGateway>) g -> g.setHolderName(null),
                (Consumer<SubscriptionSePayGateway>) g -> g.setHolderName(" "),
                (Consumer<SubscriptionSePayGateway>) g -> g.setHolderName("x".repeat(256)),
                (Consumer<SubscriptionSePayGateway>) g -> g.setVirtualAccount("bad account")
        };
        for (Consumer<SubscriptionSePayGateway> change : invalid) {
            SubscriptionSePayGateway gateway = configured();
            change.accept(gateway);
            assertThatThrownBy(() -> gateway.snapshot(new SubscriptionOrder()))
                    .isInstanceOf(SubscriptionException.class);
        }
    }

    private SubscriptionSePayGateway configured() {
        SubscriptionSePayGateway gateway = new SubscriptionSePayGateway();
        gateway.setEnabled(true);
        gateway.setEnvironment("SANDBOX");
        gateway.setIpnApiKey("private-test-key");
        gateway.setBankCode("VCB");
        gateway.setAccountNumber("123456789");
        gateway.setHolderName("Platform Owner");
        return gateway;
    }
}

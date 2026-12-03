package com.company.project.module.donation.validator;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.company.project.module.donation.exception.DonationException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

class DonationValidatorTest {
    private final ObjectMapper mapper = new ObjectMapper();

    @Test
    void readsValidSandboxPaymentAndRefundRequests() throws Exception {
        var payment =
                SandboxPaymentValidator.read(
                        mapper.readTree("{\"expectedVersion\":2,\"senderAccountNumber\":\"123456789\"}"));
        assertThat(payment.expectedVersion()).isEqualTo(2);
        assertThat(payment.senderAccountNumber()).isEqualTo("123456789");

        var refund =
                SandboxRefundValidator.read(
                        mapper.readTree("{\"expectedVersion\":3,\"expectedRequestVersion\":4,\"amount\":150}"));
        assertThat(refund.amount()).hasToString("150");
        assertThat(refund.expectedRequestVersion()).isEqualTo(4);
    }

    @Test
    void validatesRefundDestinationOnlyWhenProvided() throws Exception {
        RefundDestinationValidator.validate(mapper.readTree("{}"));
        RefundDestinationValidator.validate(
                mapper.readTree(
                        "{\"destinationBankCode\":\"VCB\",\"destinationAccountNumber\":\"123456\",\"destinationHolderName\":\"Nguyen Van A\"}"));

        assertThatThrownBy(
                        () ->
                                RefundDestinationValidator.validate(
                                        mapper.readTree(
                                                "{\"destinationBankCode\":\"vcb\",\"destinationAccountNumber\":\"123456\",\"destinationHolderName\":\"Nguyen Van A\"}")))
                .isInstanceOf(DonationException.class);
        assertThatThrownBy(
                        () ->
                                RefundDestinationValidator.validate(
                                        mapper.readTree(
                                                "{\"destinationBankCode\":\"VCB\",\"destinationAccountNumber\":\"12\",\"destinationHolderName\":\"A\"}")))
                .isInstanceOf(DonationException.class);
    }

    @Test
    void rejectsMalformedSandboxInputs() throws Exception {
        assertThatThrownBy(
                        () ->
                                SandboxPaymentValidator.read(
                                        mapper.readTree("{\"expectedVersion\":1,\"senderAccountNumber\":\"123\"}")))
                .isInstanceOf(DonationException.class);
        assertThatThrownBy(
                        () ->
                                SandboxRefundValidator.read(
                                        mapper.readTree("{\"expectedVersion\":1,\"expectedRequestVersion\":1,\"amount\":1.5}")))
                .isInstanceOf(DonationException.class);
    }
}

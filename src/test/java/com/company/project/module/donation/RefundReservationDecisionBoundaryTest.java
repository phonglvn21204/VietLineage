package com.company.project.module.donation;

import com.company.project.module.donation.enums.RefundRequestStatus;
import com.company.project.module.donation.exception.DonationException;
import com.company.project.module.donation.model.RefundReservation;
import java.math.BigDecimal;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class RefundReservationDecisionBoundaryTest {
    private static final BigDecimal HUNDRED = new BigDecimal("100");

    @Test
    void everyPersistableRefundStateHasConsistentAccounting() {
        assertState(new RefundReservation(HUNDRED, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO,
                RefundRequestStatus.REQUESTED), "0");
        assertState(new RefundReservation(HUNDRED, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO,
                RefundRequestStatus.REJECTED), "0");
        assertState(new RefundReservation(HUNDRED, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO,
                RefundRequestStatus.WITHDRAWN), "0");
        assertState(new RefundReservation(HUNDRED, new BigDecimal("80"), BigDecimal.ZERO, BigDecimal.ZERO,
                RefundRequestStatus.APPROVED), "80");
        assertState(new RefundReservation(HUNDRED, new BigDecimal("80"), new BigDecimal("30"), BigDecimal.ZERO,
                RefundRequestStatus.PARTIALLY_COMPLETED), "50");
        assertState(new RefundReservation(HUNDRED, new BigDecimal("80"), new BigDecimal("80"), BigDecimal.ZERO,
                RefundRequestStatus.COMPLETED), "0");
        assertState(new RefundReservation(HUNDRED, new BigDecimal("80"), BigDecimal.ZERO, new BigDecimal("80"),
                RefundRequestStatus.RELEASED), "0");
        assertState(new RefundReservation(HUNDRED, new BigDecimal("80"), new BigDecimal("30"), new BigDecimal("50"),
                RefundRequestStatus.PARTIALLY_RELEASED), "0");
    }

    @Test
    void constructorRejectsEachBrokenAccountingInvariant() {
        assertInvalid(HUNDRED, new BigDecimal("101"), BigDecimal.ZERO, BigDecimal.ZERO,
                RefundRequestStatus.APPROVED);
        assertInvalid(HUNDRED, new BigDecimal("80"), new BigDecimal("60"), new BigDecimal("21"),
                RefundRequestStatus.PARTIALLY_RELEASED);
        assertInvalid(HUNDRED, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, null);

        assertInvalid(HUNDRED, BigDecimal.ONE, BigDecimal.ZERO, BigDecimal.ZERO, RefundRequestStatus.REQUESTED);
        assertInvalid(HUNDRED, BigDecimal.ONE, BigDecimal.ZERO, BigDecimal.ZERO, RefundRequestStatus.REJECTED);
        assertInvalid(HUNDRED, BigDecimal.ONE, BigDecimal.ZERO, BigDecimal.ZERO, RefundRequestStatus.WITHDRAWN);
        assertInvalid(HUNDRED, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, RefundRequestStatus.APPROVED);
        assertInvalid(HUNDRED, new BigDecimal("80"), BigDecimal.ZERO, BigDecimal.ZERO,
                RefundRequestStatus.PARTIALLY_COMPLETED);
        assertInvalid(HUNDRED, new BigDecimal("80"), new BigDecimal("80"), BigDecimal.ZERO,
                RefundRequestStatus.PARTIALLY_COMPLETED);
        assertInvalid(HUNDRED, new BigDecimal("80"), new BigDecimal("30"), BigDecimal.ONE,
                RefundRequestStatus.PARTIALLY_COMPLETED);
        assertInvalid(HUNDRED, new BigDecimal("80"), new BigDecimal("79"), BigDecimal.ZERO,
                RefundRequestStatus.COMPLETED);
        assertInvalid(HUNDRED, new BigDecimal("80"), BigDecimal.ONE, new BigDecimal("79"),
                RefundRequestStatus.RELEASED);
        assertInvalid(HUNDRED, new BigDecimal("80"), BigDecimal.ZERO, new BigDecimal("80"),
                RefundRequestStatus.PARTIALLY_RELEASED);
        assertInvalid(HUNDRED, new BigDecimal("80"), new BigDecimal("30"), new BigDecimal("49"),
                RefundRequestStatus.PARTIALLY_RELEASED);
    }

    @Test
    void transitionsPreserveReservedFundsAndReachOnlyLegalStates() {
        RefundReservation requested = new RefundReservation(HUNDRED, BigDecimal.ZERO, BigDecimal.ZERO,
                BigDecimal.ZERO, RefundRequestStatus.REQUESTED);

        RefundReservation approved = requested.approve(new BigDecimal("80"));
        assertThat(approved.status()).isEqualTo(RefundRequestStatus.APPROVED);
        assertThat(approved.outstanding()).isEqualByComparingTo("80");

        RefundReservation partial = approved.transfer(new BigDecimal("30"));
        assertThat(partial.status()).isEqualTo(RefundRequestStatus.PARTIALLY_COMPLETED);
        assertThat(partial.completed()).isEqualByComparingTo("30");
        assertThat(partial.outstanding()).isEqualByComparingTo("50");

        RefundReservation completed = partial.transfer(new BigDecimal("50"));
        assertThat(completed.status()).isEqualTo(RefundRequestStatus.COMPLETED);
        assertThat(completed.outstanding()).isZero();

        RefundReservation released = approved.release();
        assertThat(released.status()).isEqualTo(RefundRequestStatus.RELEASED);
        assertThat(released.released()).isEqualByComparingTo("80");

        RefundReservation partlyReleased = partial.release();
        assertThat(partlyReleased.status()).isEqualTo(RefundRequestStatus.PARTIALLY_RELEASED);
        assertThat(partlyReleased.completed()).isEqualByComparingTo("30");
        assertThat(partlyReleased.released()).isEqualByComparingTo("50");

        assertThat(requested.rejectOrWithdraw(RefundRequestStatus.REJECTED).status())
                .isEqualTo(RefundRequestStatus.REJECTED);
        assertThat(requested.rejectOrWithdraw(RefundRequestStatus.WITHDRAWN).status())
                .isEqualTo(RefundRequestStatus.WITHDRAWN);
    }

    @Test
    void illegalTransitionsDoNotCreateAReplacementReservation() {
        RefundReservation requested = new RefundReservation(HUNDRED, BigDecimal.ZERO, BigDecimal.ZERO,
                BigDecimal.ZERO, RefundRequestStatus.REQUESTED);
        RefundReservation approved = requested.approve(new BigDecimal("80"));
        RefundReservation completed = approved.transfer(new BigDecimal("80"));

        assertThatThrownBy(() -> approved.approve(BigDecimal.TEN)).isInstanceOf(DonationException.class);
        assertThatThrownBy(() -> requested.transfer(BigDecimal.TEN)).isInstanceOf(DonationException.class);
        assertThatThrownBy(() -> approved.transfer(new BigDecimal("81"))).isInstanceOf(DonationException.class);
        assertThatThrownBy(requested::release).isInstanceOf(DonationException.class);
        assertThatThrownBy(completed::release).isInstanceOf(DonationException.class);
        assertThatThrownBy(() -> requested.rejectOrWithdraw(RefundRequestStatus.APPROVED))
                .isInstanceOf(DonationException.class);
        assertThatThrownBy(() -> approved.rejectOrWithdraw(RefundRequestStatus.REJECTED))
                .isInstanceOf(DonationException.class);
    }

    private void assertState(RefundReservation reservation, String outstanding) {
        assertThat(reservation.outstanding()).isEqualByComparingTo(outstanding);
    }

    private void assertInvalid(BigDecimal requested, BigDecimal approved, BigDecimal completed, BigDecimal released,
            RefundRequestStatus status) {
        assertThatThrownBy(() -> new RefundReservation(requested, approved, completed, released, status))
                .isInstanceOf(DonationException.class);
    }
}

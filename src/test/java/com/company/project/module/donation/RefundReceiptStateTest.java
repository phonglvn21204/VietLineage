package com.company.project.module.donation;

import com.company.project.module.donation.model.RefundReceiptState;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RefundReceiptStateTest {
    @Test
    void onlyDonorCanAcknowledgeOrDispute() {
        var pending = RefundReceiptState.AWAITING_CONFIRMATION;
        assertTrue(pending.allows(RefundReceiptState.RECEIVED, true, false));
        assertTrue(pending.allows(RefundReceiptState.NOT_RECEIVED, true, false));
        assertFalse(pending.allows(RefundReceiptState.RECEIVED, false, true));
        assertFalse(pending.allows(RefundReceiptState.NOT_RECEIVED, false, true));
    }

    @Test
    void ownerReviewsThenDonorReconfirms() {
        assertTrue(RefundReceiptState.NOT_RECEIVED.allows(RefundReceiptState.UNDER_REVIEW, false, true));
        assertFalse(RefundReceiptState.NOT_RECEIVED.allows(RefundReceiptState.UNDER_REVIEW, true, false));
        assertTrue(RefundReceiptState.UNDER_REVIEW.allows(RefundReceiptState.AWAITING_RECONFIRMATION, false, true));
        assertTrue(RefundReceiptState.AWAITING_RECONFIRMATION.allows(RefundReceiptState.NOT_RECEIVED, true, false));
        assertTrue(RefundReceiptState.AWAITING_RECONFIRMATION.allows(RefundReceiptState.RECEIVED, true, false));
        assertFalse(RefundReceiptState.RECEIVED.allows(RefundReceiptState.NOT_RECEIVED, true, false));
    }
}

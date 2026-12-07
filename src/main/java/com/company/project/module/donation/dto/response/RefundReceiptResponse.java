package com.company.project.module.donation.dto.response;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

public record RefundReceiptResponse(Long transferEntryId, Long refundRequestId, BigDecimal amount,
        String source, long version, String state, List<String> allowedStates, List<Event> history) {
    public record Event(Long id, Long actorId, String state, String reason, LocalDateTime recordedAt, Long proofId) {
    }
}

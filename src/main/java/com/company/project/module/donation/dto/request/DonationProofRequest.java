package com.company.project.module.donation.dto.request;

import com.company.project.module.donation.enums.DonationProofPurpose;
import com.company.project.module.donation.exception.DonationException;
import com.company.project.module.donation.support.DonationJsonInput;
import com.fasterxml.jackson.databind.JsonNode;
import java.util.Set;

public record DonationProofRequest(long expectedVersion, DonationProofPurpose purpose, Long refundRequestId,
        String mime, long sizeBytes, Long transferEntryId) {
    public DonationProofRequest(long expectedVersion, DonationProofPurpose purpose, Long refundRequestId,
            String mime, long sizeBytes) {
        this(expectedVersion, purpose, refundRequestId, mime, sizeBytes, null);
    }

    public static DonationProofRequest dispute(JsonNode body, Long transferEntryId) {
        var input = read(body, false);
        return new DonationProofRequest(input.expectedVersion(), DonationProofPurpose.REFUND_DISPUTE,
                null, input.mime(), input.sizeBytes(), transferEntryId);
    }

    public static DonationProofRequest read(JsonNode body, boolean owner) {
        long version = DonationJsonInput.version(body, "expectedVersion");
        String mime = DonationJsonInput.text(body, "mime", 32, true);
        long size = DonationJsonInput.version(body, "sizeBytes");
        DonationProofPurpose purpose = DonationProofPurpose.DONOR_RECEIPT;
        if (owner) {
            try {
                purpose = DonationProofPurpose.valueOf(DonationJsonInput.text(body, "purpose", 32, true));
            } catch (IllegalArgumentException ex) {
                throw DonationException.invalidRequest();
            }
            if (purpose == DonationProofPurpose.DONOR_RECEIPT || purpose == DonationProofPurpose.REFUND_DISPUTE) {
                throw DonationException.invalidRequest();
            }
        }
        Long request = DonationJsonInput.id(body, "refundRequestId");
        if ((purpose == DonationProofPurpose.REFUND_TRANSFER) != (request != null)
                || size < 1 || size > 5242880 || !Set.of("image/jpeg", "image/png", "image/webp").contains(mime)) {
            throw DonationException.invalidRequest();
        }
        return new DonationProofRequest(version, purpose, request, mime, size);
    }
}

package com.company.project.module.donation.service;

import com.company.project.module.donation.dto.request.DonationProofRequest;
import com.company.project.module.donation.dto.response.DonationProofResponse;
import com.company.project.module.donation.dto.response.DonationProofTicketResponse;

public interface DonationProofService {
    DonationProofTicketResponse reserve(Long caller, Long donation, DonationProofRequest request);
    DonationProofResponse finalizeUpload(Long caller, Long donation, Long ticket, long expectedVersion, boolean owner);
    DonationProofTicketResponse download(Long caller, Long donation, Long proof, boolean owner);
}

package com.company.project.module.donation.controller;

import com.company.project.common.exception.UnauthorizedException;
import com.company.project.common.response.ApiResponse;
import com.company.project.module.donation.dto.request.BankHubEventRequest;
import com.company.project.module.donation.exception.BankHubException;
import com.company.project.module.donation.service.BankHubService;
import com.company.project.module.donation.support.DonationJsonInput;
import com.company.project.module.donation.support.SePayBankHubProperties;
import com.company.project.module.donation.validator.SePayCallbackBody;
import jakarta.servlet.http.HttpServletRequest;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
public class BankHubEventController {
    private final BankHubService service;
    private final SePayBankHubProperties properties;
    private final DonationJsonInput input;
    private final SePayCallbackBody bodyReader;

    @PostMapping(value = "/api/v1/integrations/sepay/bank-events", consumes = MediaType.APPLICATION_JSON_VALUE)
    public ApiResponse<Void> receive(@RequestHeader(value = "X-Secret-Key", required = false) String secret,
            HttpServletRequest request) {
        if (!properties.isEnabled() || properties.getEventsSecretKey() == null || properties.getEventsSecretKey().isBlank()) {
            throw BankHubException.unavailable();
        }
        if (secret == null || !MessageDigest.isEqual(secret.getBytes(StandardCharsets.UTF_8),
                properties.getEventsSecretKey().getBytes(StandardCharsets.UTF_8))) {
            throw new UnauthorizedException("Invalid bank event authentication");
        }
        BankHubEventRequest event = BankHubEventRequest.fromJson(input.read(bodyReader.read(request),
                Set.of("timestamp", "xid", "version", "event", "metadata")));
        service.receiveEvent(event);
        return ApiResponse.success(null);
    }
}
